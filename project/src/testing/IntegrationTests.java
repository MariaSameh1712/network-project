package testing;

import admin.QuizRun;
import client.ClientConnection;
import client.FileDownloader;
import common.MessageParser;
import common.Protocol;
import files.FileManager;
import files.SharedFile;
import network.NetworkMonitor;
import quiz.AccessManager;
import quiz.Question;
import quiz.QuizManager;
import scoring.Leaderboard;
import scoring.ScoreManager;
import server.QuizServer;
import session.SessionManager;
import session.SessionPolicy;
import timer.QuizTimer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

/** Repeatable end-to-end checks using the production TCP client, server and file downloader. */
public final class IntegrationTests {
    private static final long WAIT_SECONDS = 10;

    public static void main(String[] args) throws Exception {
        Path scratch = Files.createTempDirectory("quizarena-integration-");
        try {
            earlyFinishAndTransfer(scratch);
            expiry(scratch);
            System.out.println("PASS: All QuizArena integration checks.");
        } finally {
            try (Stream<Path> paths = Files.walk(scratch)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toArray(Path[]::new)) Files.delete(path);
            }
        }
    }

    private static void earlyFinishAndTransfer(Path scratch) throws Exception {
        QuizServer server = server(scratch.resolve("shared"));
        server.startServer();
        try (QuizRun run = workflow(server, 60);
             Peer invalid = new Peer(server);
             Peer original = new Peer(server);
             Peer omar = new Peer(server);
             Peer lina = new Peer(server);
             Peer youssef = new Peer(server)) {
            invalid.join("Invalid", "not-the-code");
            invalid.expect(Protocol.JOIN_REJECTED, Protocol.INVALID_CODE);
            String code = server.getAccessManager().getAccessCode();
            original.join("Omar", code);
            omar.join("Omar", code);
            String[] first = original.expectEither(Protocol.JOIN_ACCEPTED, Protocol.JOIN_REJECTED);
            String[] second = omar.expectEither(Protocol.JOIN_ACCEPTED, Protocol.JOIN_REJECTED);
            check(!first[0].equals(second[0]), "Exactly one simultaneous duplicate login must be accepted");
            check(Protocol.DUPLICATE_SESSION.equals((first[0].equals(Protocol.JOIN_REJECTED) ? first : second)[1]),
                    "The rejected join must explain the duplicate");
            Peer online = first[0].equals(Protocol.JOIN_ACCEPTED) ? original : omar;
            Peer other = online == original ? omar : original;
            check(server.getSessionManager().getBlockedAttempts() == 1, "Blocked attempt counted once");
            server.getSessionManager().setPolicy(SessionPolicy.REPLACE_OLD);
            other.join("Omar", code);
            String omarId = other.expect(Protocol.JOIN_ACCEPTED)[1];
            online.expect(Protocol.SESSION_CLOSED);
            check(server.getSessionManager().getSecurityLog().size() == 2, "Block and replacement logged");
            lina.join("Lina", code);
            youssef.join("Youssef", code);
            lina.expect(Protocol.JOIN_ACCEPTED);
            String youssefId = youssef.expect(Protocol.JOIN_ACCEPTED)[1];
            check(server.getSessionManager().getActiveSessions().size() == 3, "Three live participants");
            System.out.println("PASS: invalid code, simultaneous duplicate joins, block / replace policies and security log.");

            byte[] payload = new byte[5 * 1024 * 1024];
            new Random(7).nextBytes(payload);
            Path source = Files.write(scratch.resolve("transfer-sample.txt"), payload);
            SharedFile file = server.getFileManager().addFile(source.toFile());
            other.expect(Protocol.FILE_AVAILABLE, file.getFileId());
            other.send(Protocol.FILE_LIST_REQUEST);
            other.expect(Protocol.FILE_LIST, "1");
            BlockingQueue<FileDownloader.State> transfer = new LinkedBlockingQueue<>();
            FileDownloader downloader = new FileDownloader(other.connection, scratch.resolve("downloads").toFile(),
                    (id, percent, state, message) -> transfer.offer(state));
            run.start();
            for (Peer peer : List.of(other, lina, youssef)) {
                String[] start = peer.expect(Protocol.START_QUIZ, "5");
                check("60".equals(start[2]), "Server sends total time");
                for (int i = 1; i <= 5; i++) {
                    String[] question = peer.expect(Protocol.QUESTION, "Q" + i);
                    check(question.length == 7, "Question packet has four options and no answer key");
                }
                peer.expect(Protocol.TIME_UPDATE, "60");
            }
            check(downloader.startDownload(file.getFileId()), "Client requested download");
            other.expect(Protocol.FILE_START, file.getFileId());
            lina.send(Protocol.ANSWER, "Q1", "0");
            youssef.send(Protocol.ANSWER, "Q1", "1");
            check("true".equals(lina.expect(Protocol.ANSWER_RESULT, "Q1")[2]), "Accepted correct answer");
            check("true".equals(youssef.expect(Protocol.ANSWER_RESULT, "Q1")[2]), "Accepted wrong answer");
            check(!transfer.contains(FileDownloader.State.DONE), "Both answers confirmed before the 5 MiB transfer finished");
            lina.send(Protocol.ANSWER, "Q1", "0");
            check("false".equals(lina.expect(Protocol.ANSWER_RESULT, "Q1")[2]), "Repeated answer rejected");
            lina.expect(Protocol.TIME_UPDATE, "59");
            check(lina.expect(Protocol.LEADERBOARD)[1].contains(";Lina;1;1;0"), "Live standings show the new leader");
            other.expect(Protocol.FILE_END, file.getFileId());
            await(() -> transfer.contains(FileDownloader.State.DONE), "Production downloader reaches Saved");
            check(Arrays.equals(payload, Files.readAllBytes(scratch.resolve("downloads").resolve(source.getFileName()))),
                    "Saved file matches all bytes of source");
            check(file.getDownloadCount() == 1, "Admin download count incremented");
            check(server.getFileManager().removeFile(file.getFileId()), "Remove shared file");
            other.expect(Protocol.FILE_REMOVED, file.getFileId());
            System.out.println("PASS: five questions to three clients; 5 MiB download while answers and timer updates continue; file matches and removal arrives.");

            lina.expect(Protocol.NET_STATS);
            await(() -> server.getNetworkMonitor().getStats(omarId) != null, "Network stats visible for live client");
            check(server.getNetworkMonitor().getTotalReceived() > 0 && server.getNetworkMonitor().getTotalSent() > 0,
                    "Counters capture traffic");
            server.getNetworkMonitor().takeSnapshot();
            check(!server.getNetworkMonitor().getLatencyHistory(40).isEmpty(), "Latency history captured");
            youssef.close();
            await(() -> server.getSessionManager().getActiveSessions().stream()
                    .noneMatch(s -> s.getPlayerId().equals(youssefId))
                    && server.getNetworkMonitor().getStats(youssefId) == null, "Disconnect cleans up session and stats");
            check(server.isRunning(), "Server stays up after disconnect");
            check(server.getScoreManager().getPlayerScore(youssefId).getWrongCount() == 1, "Disconnected result retained");
            run.finish();
            lina.expect(Protocol.QUIZ_FINISHED);
            check(lina.expect(Protocol.LEADERBOARD)[1].contains(";Lina;1;1;0"), "Scored leaderboard sent");
            check(Arrays.equals(lina.expect(Protocol.FINAL_RESULT), new String[]{Protocol.FINAL_RESULT,"1","1","0","1"}),
                    "Score, correct, wrong and rank are sent to the participant");
            other.expect(Protocol.FINAL_RESULT);
            lina.send(Protocol.ANSWER, "Q2", "0");
            check("false".equals(lina.expect(Protocol.ANSWER_RESULT, "Q2")[2]), "Late answer rejected");
            check(server.getQuizManager().isQuizFinished(), "Early finish marks quiz finished");
            System.out.println("PASS: heartbeat, counters, history, disconnect, early finish, final results and late-answer rejection.");
        } finally {
            server.stopServer();
        }
        check(server.areExecutorsTerminated(), "Server workers shut down");
    }

    private static void expiry(Path scratch) throws Exception {
        QuizServer server = server(scratch.resolve("shared-expiry"));
        server.startServer();
        try (QuizRun run = workflow(server, 2); Peer peer = new Peer(server)) {
            peer.join("Salma", server.getAccessManager().getAccessCode());
            peer.expect(Protocol.JOIN_ACCEPTED);
            run.start();
            peer.expect(Protocol.START_QUIZ, "5");
            peer.expect(Protocol.TIME_UPDATE, "2");
            peer.expect(Protocol.TIME_UPDATE, "1");
            peer.expect(Protocol.TIME_UPDATE, "0");
            peer.expect(Protocol.QUIZ_FINISHED);
            peer.expect(Protocol.FINAL_RESULT);
            check(server.getQuizManager().isQuizFinished(), "Timer expiry marks quiz finished");
            peer.send(Protocol.ANSWER, "Q1", "0");
            check("false".equals(peer.expect(Protocol.ANSWER_RESULT, "Q1")[2]), "Expired quiz rejects late answers");
            run.finish();
            check(!peer.hasPacket(Protocol.QUIZ_FINISHED, 300), "Finish notifications sent only once");
            System.out.println("PASS: natural timer expiry (2, 1, 0), one finish notification, final result and rejected late answer.");
        } finally {
            server.stopServer();
        }
    }

    private static QuizServer server(Path directory) {
        QuizManager quiz = new QuizManager();
        for (int i = 1; i <= 5; i++) {
            quiz.addQuestion(new Question("Q" + i, "Question " + i, List.of("A", "B", "C", "D"), 0));
        }
        return new QuizServer(0, new AccessManager(quiz), quiz, new SessionManager(),
                new FileManager(directory.toFile()), new ScoreManager(quiz), new NetworkMonitor());
    }

    private static QuizRun workflow(QuizServer server, int seconds) {
        return new QuizRun(server, new QuizTimer(), new Leaderboard(server.getScoreManager()), () -> seconds);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void await(BooleanSupplier condition, String message) throws InterruptedException {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);
        while (!condition.getAsBoolean() && System.nanoTime() < until) Thread.sleep(20);
        check(condition.getAsBoolean(), message);
    }

    private static final class Peer implements AutoCloseable {
        final ClientConnection connection = new ClientConnection();
        final BlockingQueue<String[]> packets = new LinkedBlockingQueue<>();

        Peer(QuizServer server) throws IOException {
            connection.addListener((packet) -> {
                if (!Protocol.FILE_CHUNK.equals(packet[0])) packets.add(packet);
            }, false);
            connection.connect("127.0.0.1", server.getPort());
        }

        void join(String name, String code) { send(Protocol.JOIN, name, code); }
        void send(String type, String... fields) {
            check(connection.sendMessage(MessageParser.build(type, fields)), "Failed to send " + type);
        }

        String[] expect(String type, String... firstField) throws InterruptedException {
            String[] packet = expectEither(type);
            if (firstField.length > 0) check(packet.length > 1 && firstField[0].equals(packet[1]),
                    "Expected " + type + "|" + firstField[0] + " but got " + Arrays.toString(packet));
            return packet;
        }

        String[] expectEither(String... types) throws InterruptedException {
            long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);
            while (System.nanoTime() < until) {
                String[] packet = packets.poll(Math.max(1, until - System.nanoTime()), TimeUnit.NANOSECONDS);
                if (packet == null) break;
                if (List.of(types).contains(packet[0])) return packet;
            }
            throw new AssertionError("Timed out waiting for " + Arrays.toString(types));
        }

        boolean hasPacket(String type, int millis) throws InterruptedException {
            long until = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(millis);
            while (System.nanoTime() < until) {
                String[] packet = packets.poll(Math.max(1, until - System.nanoTime()), TimeUnit.NANOSECONDS);
                if (packet != null && type.equals(packet[0])) return true;
            }
            return false;
        }

        @Override public void close() { connection.disconnect(); }
    }
}
