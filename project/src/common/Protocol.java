package common;

/**
 * Shared network protocol constants for QuizArena.
 * Defines the default port, streaming chunk size, heartbeat interval,
 * message types, delimiters, and rejection reason codes.
 */
public final class Protocol {

    private Protocol() {
        // Utility class; do not instantiate.
    }

    /** Default TCP listening port for QuizServer. */
    public static final int PORT = 5000;

    /** Maximum raw file chunk size in bytes before Base64 encoding (24 KB). */
    public static final int CHUNK_SIZE = 24 * 1024;

    /** Interval in seconds between server PING heartbeats. */
    public static final int PING_INTERVAL_SECONDS = 2;

    /** Maximum UTF byte length supported by DataOutputStream.writeUTF(). */
    public static final int MAX_UTF_BYTES = 65535;

    /** Primary field delimiter separating message type and arguments. */
    public static final String DELIMITER = "|";

    /** Secondary delimiter used inside FILE_LIST entries. */
    public static final String FILE_ENTRY_DELIMITER = ";";

    // ---- Message Types ----

    public static final String JOIN = "JOIN";
    public static final String JOIN_ACCEPTED = "JOIN_ACCEPTED";
    public static final String JOIN_REJECTED = "JOIN_REJECTED";
    public static final String SESSION_CLOSED = "SESSION_CLOSED";

    public static final String START_QUIZ = "START_QUIZ";
    public static final String QUESTION = "QUESTION";
    public static final String ANSWER = "ANSWER";
    public static final String ANSWER_RESULT = "ANSWER_RESULT";
    public static final String SCORE_UPDATE = "SCORE_UPDATE";
    public static final String LEADERBOARD = "LEADERBOARD";
    public static final String TIME_UPDATE = "TIME_UPDATE";
    public static final String QUIZ_FINISHED = "QUIZ_FINISHED";
    public static final String FINAL_RESULT = "FINAL_RESULT";
    public static final String ERROR = "ERROR";

    public static final String FILE_LIST_REQUEST = "FILE_LIST_REQUEST";
    public static final String FILE_LIST = "FILE_LIST";
    public static final String FILE_AVAILABLE = "FILE_AVAILABLE";
    public static final String FILE_REMOVED = "FILE_REMOVED";
    public static final String FILE_REQUEST = "FILE_REQUEST";
    public static final String FILE_START = "FILE_START";
    public static final String FILE_CHUNK = "FILE_CHUNK";
    public static final String FILE_END = "FILE_END";
    public static final String FILE_ERROR = "FILE_ERROR";

    public static final String PING = "PING";
    public static final String PONG = "PONG";
    public static final String NET_STATS = "NET_STATS";

    // ---- JOIN_REJECTED Reason Codes ----

    public static final String INVALID_CODE = "INVALID_CODE";
    public static final String DUPLICATE_SESSION = "DUPLICATE_SESSION";
    public static final String QUIZ_STARTED = "QUIZ_STARTED";
    public static final String QUIZ_FINISHED_REASON = "QUIZ_FINISHED";
    public static final String NAME_INVALID = "NAME_INVALID";
}
