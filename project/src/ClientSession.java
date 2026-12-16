package client;

import common.Protocol;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Everything the participant application knows about the current session.
 * It is updated ONLY from messages sent by the server (apply) and is read by the screens.
 * Always used on the Swing Event Dispatch Thread.
 */
public class ClientSession {
    public enum QuizStatus { NOT_JOINED, WAITING, RUNNING, FINISHED }

    // identity
    String playerId = "";
    String playerName = "";
    String quizTitle = "QuizArena Quiz";
    QuizStatus status = QuizStatus.NOT_JOINED;

    // quiz
    int questionCount;
    int durationSeconds;
    int remainingSeconds;
    final List<QuestionData> questions = new ArrayList<>();
    int currentIndex;
    final Set<String> acceptedAnswers = new HashSet<>();
    String lastAnswerQuestionId = "";
    boolean lastAnswerAccepted;

    // result (server values only - the client never calculates scores)
    boolean resultReceived;
    int score, correct, wrong, rank;
    List<LeaderboardRow> leaderboard = new ArrayList<>();

    // shared files
    final Map<String, SharedFileInfo> files = new LinkedHashMap<>();
    final Set<String> downloaded = new HashSet<>();
    final Map<String, Integer> progress = new HashMap<>();   // fileId -> 0..100
    final Map<String, String> downloadError = new HashMap<>();

    // network
    int latencyMs = -1;
    boolean connected;
    String lastError = "";

    public String getPlayerId() { return playerId; }
    public String getPlayerName() { return playerName; }
    public String getQuizTitle() { return quizTitle; }
    public QuizStatus getStatus() { return status; }
    public boolean isConnected() { return connected; }
    public int getLatencyMs() { return latencyMs; }

    /** Number of shared files the participant has not downloaded yet. */
    public int pendingFileCount() {
        int n = 0;
        for (String id : files.keySet()) if (!downloaded.contains(id)) n++;
        return n;
    }

    public void reset() {
        playerId = ""; playerName = ""; quizTitle = "QuizArena Quiz"; status = QuizStatus.NOT_JOINED;
        questionCount = 0; durationSeconds = 0; remainingSeconds = 0;
        questions.clear(); currentIndex = 0; acceptedAnswers.clear();
        lastAnswerQuestionId = ""; lastAnswerAccepted = false;
        resultReceived = false; score = correct = wrong = rank = 0;
        leaderboard = new ArrayList<>();
        files.clear(); downloaded.clear(); progress.clear(); downloadError.clear();
        latencyMs = -1; connected = false; lastError = "";
    }

    /** Applies one server message to the session data. Malformed messages are ignored. */
    public void apply(String[] p) {
        String type = Msg.type(p);
        switch (type) {
            case Protocol.JOIN_ACCEPTED:
                playerId = Msg.get(p, 1);
                playerName = Msg.get(p, 2);
                String title = Msg.get(p, 3);          // optional third field
                if (!title.isEmpty()) quizTitle = title;
                status = QuizStatus.WAITING;
                break;
            case Protocol.START_QUIZ:
                questionCount = Msg.getInt(p, 1, 0);
                durationSeconds = Msg.getInt(p, 2, 0);
                remainingSeconds = durationSeconds;
                questions.clear(); currentIndex = 0; acceptedAnswers.clear();
                resultReceived = false;
                status = QuizStatus.RUNNING;
                break;
            case Protocol.QUESTION:
                if (p.length >= 7) {
                    String id = p[1];
                    for (QuestionData q : questions) if (q.id.equals(id)) return;   // ignore duplicates
                    questions.add(new QuestionData(id, p[2], new String[] {p[3], p[4], p[5], p[6]}));
                }
                break;
            case Protocol.TIME_UPDATE:
                remainingSeconds = Math.max(0, Msg.getInt(p, 1, remainingSeconds));
                break;
            case Protocol.ANSWER_RESULT:
                lastAnswerQuestionId = Msg.get(p, 1);
                lastAnswerAccepted = Boolean.parseBoolean(Msg.get(p, 2));
                if (lastAnswerAccepted) acceptedAnswers.add(lastAnswerQuestionId);
                break;
            case Protocol.QUIZ_FINISHED:
                status = QuizStatus.FINISHED;
                break;
            case Protocol.FINAL_RESULT:
                score = Msg.getInt(p, 1, 0);
                correct = Msg.getInt(p, 2, 0);
                wrong = Msg.getInt(p, 3, 0);
                rank = Msg.getInt(p, 4, 0);
                resultReceived = true;
                status = QuizStatus.FINISHED;
                break;
            case Protocol.LEADERBOARD: {
                List<LeaderboardRow> rows = new ArrayList<>();
                for (int i = 1; i < p.length; i++) {
                    LeaderboardRow r = LeaderboardRow.parse(p[i]);
                    if (r != null) rows.add(r);
                }
                leaderboard = rows;
                break;
            }
            case Protocol.FILE_LIST:
                files.clear();
                for (int i = 2; i < p.length; i++) {            // p[1] = count
                    SharedFileInfo f = SharedFileInfo.parse(p[i]);
                    if (f != null) files.put(f.fileId, f);
                }
                break;
            case Protocol.FILE_AVAILABLE: {
                long size = Msg.getLong(p, 3, 0);
                String id = Msg.get(p, 1);
                if (!id.isEmpty()) files.put(id, new SharedFileInfo(id, Msg.get(p, 2), size));
                break;
            }
            case Protocol.FILE_REMOVED:
                files.remove(Msg.get(p, 1));
                break;
            case Protocol.NET_STATS:
                latencyMs = Msg.getInt(p, 1, latencyMs);
                break;
            case Protocol.ERROR:
                lastError = Msg.get(p, 1);
                break;
            default:
                break;
        }
    }
}
