package person3;

import common.MessageParser;
import common.Protocol;
import files.FileManager;
import network.NetworkMonitor;
import quiz.AccessManager;
import quiz.Question;
import quiz.QuizManager;
import scoring.ScoreManager;
import server.QuizServer;
import session.SessionInfo;
import session.SessionManager;
import session.SessionPolicy;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * End-to-end TCP socket verification against {@link QuizServer}.
 */
public final class E2ECheck {

    private E2ECheck() {
    }

    public static void main(String[] args) throws Exception {
        Path tempDir = Files.createTempDirectory("qa_e2e_");
        QuizManager qm = new QuizManager();
        for (int i = 1; i <= 5; i++) {
            qm.addQuestion(new Question("Q" + i, "Question " + i,
                    Arrays.asList("A", "B", "C", "D"), 0));
        }
        AccessManager am = new AccessManager(qm);
        SessionManager sm = new SessionManager();
        FileManager fm = new FileManager(tempDir.toFile());
        ScoreManager scoreManager = new ScoreManager(qm);
        NetworkMonitor nm = new NetworkMonitor();

        QuizServer server = new QuizServer(0, am, qm, sm, fm, scoreManager, nm);
        server.startServer();
        int port = server.getPort();
        String code = am.getAccessCode();
        System.out.println("Server started on port=" + port + " code=" + code);

        try {
            try (Socket sAmira = new Socket("127.0.0.1", port)) {
                sAmira.setSoTimeout(3000);
                DataOutputStream outAmira = new DataOutputStream(sAmira.getOutputStream());
                DataInputStream inAmira = new DataInputStream(sAmira.getInputStream());

                // 1. Valid join under BLOCK_NEW
                sendJoin(outAmira, "Amira", code);
                String resp1 = readNonPing(inAmira);
                System.out.println("1. Valid join -> " + resp1);
                assertStartsWith(resp1, Protocol.JOIN_ACCEPTED + "|");

                // 2. Duplicate join under BLOCK_NEW -> DUPLICATE_SESSION
                try (Socket sDup = new Socket("127.0.0.1", port)) {
                    sDup.setSoTimeout(3000);
                    sendJoin(new DataOutputStream(sDup.getOutputStream()), "amira", code);
                    String resp2 = readNonPing(new DataInputStream(sDup.getInputStream()));
                    System.out.println("2. Duplicate join (BLOCK_NEW) -> " + resp2);
                    assertStartsWith(resp2, Protocol.JOIN_REJECTED + "|" + Protocol.DUPLICATE_SESSION + "|");
                }

                // 3. 25-character name -> NAME_INVALID
                try (Socket sLong = new Socket("127.0.0.1", port)) {
                    sLong.setSoTimeout(3000);
                    sendJoin(new DataOutputStream(sLong.getOutputStream()), "1234567890123456789012345", code);
                    String resp3 = readNonPing(new DataInputStream(sLong.getInputStream()));
                    System.out.println("3. 25-char name -> " + resp3);
                    assertStartsWith(resp3, Protocol.JOIN_REJECTED + "|" + Protocol.NAME_INVALID + "|");
                }
            }

            // 4. REPLACE_OLD flow over real sockets
            sm.setPolicy(SessionPolicy.REPLACE_OLD);
            Socket c1 = new Socket("127.0.0.1", port);
            c1.setSoTimeout(3000);
            DataOutputStream out1 = new DataOutputStream(c1.getOutputStream());
            DataInputStream in1 = new DataInputStream(c1.getInputStream());

            sendJoin(out1, "Omar", code);
            String c1Join = readNonPing(in1);
            System.out.println("4a. Omar client 1 join -> " + c1Join);
            assertStartsWith(c1Join, Protocol.JOIN_ACCEPTED + "|");
            String c1PlayerId = MessageParser.parse(c1Join)[1];

            Socket c2 = new Socket("127.0.0.1", port);
            c2.setSoTimeout(3000);
            DataOutputStream out2 = new DataOutputStream(c2.getOutputStream());
            DataInputStream in2 = new DataInputStream(c2.getInputStream());

            sendJoin(out2, "Omar", code);
            String c2Join = readNonPing(in2);
            System.out.println("4b. Omar client 2 join (REPLACE_OLD) -> " + c2Join);
            assertStartsWith(c2Join, Protocol.JOIN_ACCEPTED + "|");
            String c2PlayerId = MessageParser.parse(c2Join)[1];
            if (c1PlayerId.equals(c2PlayerId)) {
                throw new AssertionError("Expected new playerId for client 2, got same: " + c2PlayerId);
            }

            String c1ClosedMsg = readNonPing(in1);
            System.out.println("4c. Omar client 1 received -> " + c1ClosedMsg);
            assertStartsWith(c1ClosedMsg, Protocol.SESSION_CLOSED + "|");

            boolean c1ClosedByServer = false;
            try {
                readNonPing(in1);
            } catch (IOException expectedClosed) {
                c1ClosedByServer = true;
            } finally {
                c1.close();
            }
            System.out.println("4d. Omar client 1 socket closed by server -> " + c1ClosedByServer);
            if (!c1ClosedByServer) {
                throw new AssertionError("Expected client 1 connection to be closed by server");
            }

            // Wait for server cleanup of c2 after disconnect, then verify Omar can rejoin even under BLOCK_NEW
            c2.close();
            waitUntilSessionRemoved(sm, c2PlayerId, 3000L);
            sm.setPolicy(SessionPolicy.BLOCK_NEW);

            try (Socket c3 = new Socket("127.0.0.1", port)) {
                c3.setSoTimeout(3000);
                sendJoin(new DataOutputStream(c3.getOutputStream()), "Omar", code);
                String c3Join = readNonPing(new DataInputStream(c3.getInputStream()));
                System.out.println("4e. Omar rejoin after client 2 disconnect -> " + c3Join);
                assertStartsWith(c3Join, Protocol.JOIN_ACCEPTED + "|");
            }

            // 5. Join after finishQuiz -> QUIZ_FINISHED
            qm.startQuiz();
            qm.finishQuiz();
            try (Socket sFinished = new Socket("127.0.0.1", port)) {
                sFinished.setSoTimeout(3000);
                sendJoin(new DataOutputStream(sFinished.getOutputStream()), "Sara", code);
                String resp5 = readNonPing(new DataInputStream(sFinished.getInputStream()));
                System.out.println("5. After finishQuiz -> " + resp5);
                assertStartsWith(resp5, Protocol.JOIN_REJECTED + "|" + Protocol.QUIZ_FINISHED_REASON + "|");
            }
        } finally {
            server.stopServer();
            deleteRecursively(tempDir);
        }
        System.out.println("E2E_PASS");
    }

    private static void sendJoin(DataOutputStream out, String name, String code) throws IOException {
        out.writeUTF(MessageParser.build(Protocol.JOIN, name, code));
        out.flush();
    }

    private static String readNonPing(DataInputStream in) throws IOException {
        while (true) {
            String msg = in.readUTF();
            if (!msg.startsWith(Protocol.PING + Protocol.DELIMITER)) {
                return msg;
            }
        }
    }

    private static void waitUntilSessionRemoved(SessionManager sm, String playerId, long timeoutMs)
            throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            boolean stillActive = false;
            for (SessionInfo info : sm.getActiveSessions()) {
                if (playerId.equals(info.getPlayerId())) {
                    stillActive = true;
                    break;
                }
            }
            if (!stillActive) {
                return;
            }
            Thread.sleep(15L);
        }
        throw new AssertionError("Timed out waiting for disconnected session cleanup: " + playerId);
    }

    private static void assertStartsWith(String actual, String prefix) {
        if (actual == null || !actual.startsWith(prefix)) {
            throw new AssertionError("Expected prefix '" + prefix + "', got: " + actual);
        }
    }

    private static void deleteRecursively(Path root) {
        if (root == null || !Files.exists(root)) {
            return;
        }
        try (var stream = Files.walk(root)) {
            stream.sorted((a, b) -> b.compareTo(a))
                    .forEach(path -> {
                        try {
                            Files.deleteIfExists(path);
                        } catch (IOException ignored) {
                        }
                    });
        } catch (IOException ignored) {
        }
    }
}
