package quiz;

import common.Protocol;

import java.security.SecureRandom;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Manages quiz access code generation/validation and participant admission checks.
 * <p>
 * Note: {@link #registerPlayer(String, String)} does not receive the access code;
 * callers (such as {@code server.ClientHandler}) must call {@link #validateAccessCode(String)}
 * before calling {@link #registerPlayer(String, String)}.
 * Duplicate-session handling is performed separately by {@code session.SessionManager}.
 */
public class AccessManager {

    /** Maximum allowed length of a trimmed participant name. */
    public static final int MAX_NAME_LENGTH = 24;

    private static final String CODE_PREFIX = "QZ-";
    private static final int CODE_MIN = 1000;
    private static final int CODE_BOUND = 9000;

    /**
     * Unchecked exception thrown when a participant registration request is rejected,
     * carrying a {@link Protocol} rejection reason code.
     */
    public static class AccessRejectedException extends RuntimeException {

        private final String reasonCode;

        public AccessRejectedException(String reasonCode, String message) {
            super(message);
            this.reasonCode = reasonCode;
        }

        public String getReasonCode() {
            return reasonCode;
        }
    }

    private final SecureRandom random = new SecureRandom();
    private final AtomicInteger playerSequence = new AtomicInteger(0);
    private volatile QuizManager quizManager;
    private String accessCode;

    /**
     * Creates an {@code AccessManager} without an attached {@link QuizManager}.
     * Compatible with {@code server.QuizServer}'s no-argument wiring.
     */
    public AccessManager() {
        this(null);
    }

    /**
     * Creates an {@code AccessManager} that also checks quiz lifecycle state
     * via the supplied {@link QuizManager}.
     *
     * @param quizManager optional quiz manager (may be {@code null})
     */
    public AccessManager(QuizManager quizManager) {
        this.quizManager = quizManager;
        this.accessCode = createRandomCode();
    }

    /**
     * Attaches or replaces the {@link QuizManager} used to check quiz state during registration.
     */
    public void setQuizManager(QuizManager quizManager) {
        this.quizManager = quizManager;
    }

    /**
     * Returns the current access code (format {@code QZ-1234}).
     */
    public synchronized String getAccessCode() {
        return accessCode;
    }

    /**
     * Generates, stores, and returns a new access code in {@code QZ-1234} format.
     */
    public synchronized String generateNewAccessCode() {
        this.accessCode = createRandomCode();
        return this.accessCode;
    }

    /**
     * Validates a participant-supplied access code against the active code.
     * Comparison is case-insensitive and ignores leading/trailing whitespace.
     *
     * @param code the candidate access code
     * @return {@code true} if it matches the active code, {@code false} otherwise
     */
    public synchronized boolean validateAccessCode(String code) {
        if (code == null) {
            return false;
        }
        String trimmed = code.trim();
        return !trimmed.isEmpty() && accessCode.equalsIgnoreCase(trimmed);
    }

    /**
     * Validates participant admission and assigns a unique participant ID.
     * <p>
     * Callers must call {@link #validateAccessCode(String)} before invoking this method.
     *
     * @param name      participant display name
     * @param ipAddress client IP address
     * @return unique participant ID (e.g. {@code P-001})
     * @throws AccessRejectedException with {@link Protocol#NAME_INVALID},
     *                                 {@link Protocol#QUIZ_STARTED}, or
     *                                 {@link Protocol#QUIZ_FINISHED_REASON}
     */
    public String registerPlayer(String name, String ipAddress) {
        if (name == null) {
            throw new AccessRejectedException(Protocol.NAME_INVALID, "Participant name is required");
        }
        if (name.contains(Protocol.DELIMITER)) {
            throw new AccessRejectedException(
                    Protocol.NAME_INVALID,
                    "Participant name must not contain '" + Protocol.DELIMITER + "'");
        }
        String trimmedName = name.trim();
        if (trimmedName.isEmpty() || trimmedName.length() > MAX_NAME_LENGTH) {
            throw new AccessRejectedException(
                    Protocol.NAME_INVALID,
                    "Participant name must be between 1 and " + MAX_NAME_LENGTH + " characters");
        }

        QuizManager qm = this.quizManager;
        if (qm != null) {
            if (qm.isQuizRunning()) {
                throw new AccessRejectedException(Protocol.QUIZ_STARTED, "Quiz has already started");
            }
            if (qm.isQuizFinished()) {
                throw new AccessRejectedException(
                        Protocol.QUIZ_FINISHED_REASON,
                        "Quiz has already finished");
            }
        }

        int seq = playerSequence.incrementAndGet();
        return String.format("P-%03d", seq);
    }

    private String createRandomCode() {
        int digits = CODE_MIN + random.nextInt(CODE_BOUND);
        return CODE_PREFIX + digits;
    }
}
