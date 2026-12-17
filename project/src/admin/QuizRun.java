package admin;

import common.MessageParser;
import common.Protocol;
import quiz.Question;
import quiz.QuizManager;
import scoring.Leaderboard;
import scoring.PlayerResult;
import server.ClientHandler;
import server.QuizServer;
import timer.QuizTimer;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntSupplier;

/** Connects the admin controls to the running server without duplicating quiz or scoring rules. */
public final class QuizRun implements AutoCloseable {
    private final QuizServer server;
    private final QuizTimer timer;
    private final Leaderboard leaderboard;
    private final IntSupplier durationSeconds;
    private String lastLiveStandings;

    public QuizRun(QuizServer server, QuizTimer timer, Leaderboard leaderboard) {
        this(server, timer, leaderboard, server.getQuizManager()::getDurationSeconds);
    }

    /** Allows the integration test to exercise real time expiry in seconds rather than minutes. */
    public QuizRun(QuizServer server, QuizTimer timer, Leaderboard leaderboard, IntSupplier durationSeconds) {
        this.server = server;
        this.timer = timer;
        this.leaderboard = leaderboard;
        this.durationSeconds = durationSeconds;
        timer.setBroadcaster(server.getConnectionManager()::broadcast);
        timer.setFinishHandler(reason -> {
            // Give ScoreManager's in-progress submissions time to finish before closing the quiz.
            synchronized (server.getScoreManager()) {
                server.getQuizManager().finishQuiz();
            }
        });
        timer.setCompletionHandler(this::sendResults);
        timer.addTickListener(remaining -> {
            if (remaining > 0) sendLiveStandings();
        });
    }

    public void start() {
        QuizManager quiz = server.getQuizManager();
        List<String> questions = new ArrayList<>();
        int duration = durationSeconds.getAsInt();
        if (!server.isRunning() || duration <= 0) {
            throw new IllegalStateException("Start the server and set a positive duration first.");
        }
        synchronized (quiz) {
            for (Question question : quiz.getQuestions()) {
                List<String> options = question.getOptions();
                String packet = MessageParser.build(Protocol.QUESTION, question.getQuestionId(),
                        question.getQuestionText(), options.get(0), options.get(1), options.get(2), options.get(3));
                if (utfLength(packet) > Protocol.MAX_UTF_BYTES) {
                    throw new IllegalArgumentException("Question " + question.getQuestionId() + " is too long to send.");
                }
                questions.add(packet);
            }
            quiz.startQuiz();
        }
        broadcast(MessageParser.build(Protocol.START_QUIZ, Integer.toString(questions.size()),
                Integer.toString(duration)));
        // The participant's Next button uses its queue of received questions. No answer keys are sent.
        questions.forEach(this::broadcast);
        timer.startTimer(duration);
    }

    public void finish() {
        if (server.getQuizManager().isQuizRunning()) {
            timer.finishNow();
        }
    }

    private void sendResults() {
        List<PlayerResult> rankings = leaderboard.getRankings();
        broadcast(standingsPacket(rankings));
        for (PlayerResult result : rankings) {
            ClientHandler client = server.getConnectionManager().getClient(result.getPlayerId());
            if (client != null) {
                client.sendMessage(MessageParser.build(Protocol.FINAL_RESULT, Integer.toString(result.getScore()),
                        Integer.toString(result.getCorrectCount()), Integer.toString(result.getWrongCount()),
                        Integer.toString(result.getRank())));
            }
        }
    }

    private void sendLiveStandings() {
        String standings = standingsPacket(leaderboard.getRankings());
        if (!standings.equals(lastLiveStandings)) {
            lastLiveStandings = standings;
            broadcast(standings);
        }
    }

    private static String standingsPacket(List<PlayerResult> rankings) {
        StringBuilder standings = new StringBuilder(Protocol.LEADERBOARD);
        int bytes = standings.length();
        for (PlayerResult result : rankings) {
            String row = "|" + result.getRank() + ";" + result.getPlayerId() + ";" + result.getPlayerName()
                    + ";" + result.getScore() + ";" + result.getCorrectCount() + ";" + result.getWrongCount();
            int rowBytes = utfLength(row);
            if (bytes + rowBytes > Protocol.MAX_UTF_BYTES) break;
            standings.append(row);
            bytes += rowBytes;
        }
        return standings.toString();
    }

    private void broadcast(String packet) {
        server.getConnectionManager().broadcast(packet);
    }

    private static int utfLength(String value) {
        int length = 0;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            length += c > 0 && c <= 0x7f ? 1 : c <= 0x7ff ? 2 : 3;
        }
        return length;
    }

    @Override
    public void close() {
        timer.dispose();
    }
}
