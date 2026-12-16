package quiz;

import common.Protocol;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Thread-safe manager owning the question bank, quiz configuration, and
 * authoritative quiz lifecycle state ({@link QuizState#WAITING},
 * {@link QuizState#RUNNING}, {@link QuizState#FINISHED}).
 */
public class QuizManager {

    /** Quiz lifecycle states. */
    public enum QuizState {
        WAITING,
        RUNNING,
        FINISHED
    }

    /** Minimum number of valid questions required to start a quiz. */
    public static final int MIN_QUESTIONS = 5;

    /** Default quiz duration in minutes. */
    public static final int DEFAULT_DURATION_MINUTES = 10;

    /** Maximum configurable quiz duration in minutes. */
    public static final int MAX_DURATION_MINUTES = 180;

    private final Map<String, Question> questions = new LinkedHashMap<>();
    private String title = "QuizArena Quiz";
    private int durationMinutes = DEFAULT_DURATION_MINUTES;
    private QuizState state = QuizState.WAITING;
    private int nextIdCounter = 1;

    public synchronized String getTitle() {
        return title;
    }

    /**
     * Updates the quiz title when editing is not locked.
     *
     * @param title non-empty title without {@code |}
     * @throws IllegalStateException    if the quiz is currently RUNNING
     * @throws IllegalArgumentException if {@code title} is null, empty, or contains {@code |}
     */
    public synchronized void setTitle(String title) {
        ensureEditingUnlocked();
        if (title == null) {
            throw new IllegalArgumentException("Quiz title must not be null");
        }
        String trimmed = title.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("Quiz title must not be empty");
        }
        if (trimmed.contains(Protocol.DELIMITER)) {
            throw new IllegalArgumentException(
                    "Quiz title must not contain '" + Protocol.DELIMITER + "'");
        }
        this.title = trimmed;
    }

    public synchronized int getDurationMinutes() {
        return durationMinutes;
    }

    /**
     * Returns the configured quiz duration in seconds for {@code START_QUIZ} broadcasts.
     *
     * @return duration in seconds
     */
    public synchronized int getDurationSeconds() {
        return durationMinutes * 60;
    }

    /**
     * Updates the quiz duration in minutes when editing is not locked.
     *
     * @param durationMinutes duration between 1 and {@value #MAX_DURATION_MINUTES} minutes
     * @throws IllegalStateException    if the quiz is currently RUNNING
     * @throws IllegalArgumentException if {@code durationMinutes} is out of range
     */
    public synchronized void setDurationMinutes(int durationMinutes) {
        ensureEditingUnlocked();
        if (durationMinutes < 1 || durationMinutes > MAX_DURATION_MINUTES) {
            throw new IllegalArgumentException(
                    "Duration must be between 1 and " + MAX_DURATION_MINUTES + " minutes");
        }
        this.durationMinutes = durationMinutes;
    }

    public synchronized int getQuestionCount() {
        return questions.size();
    }

    public synchronized QuizState getState() {
        return state;
    }

    /**
     * Returns {@code true} only while the quiz state is {@link QuizState#RUNNING}.
     */
    public synchronized boolean isQuizRunning() {
        return state == QuizState.RUNNING;
    }

    /**
     * Returns {@code true} when the quiz state is {@link QuizState#FINISHED}.
     */
    public synchronized boolean isQuizFinished() {
        return state == QuizState.FINISHED;
    }

    /**
     * Returns {@code true} only when the quiz is in {@link QuizState#WAITING}
     * and has at least {@link #MIN_QUESTIONS} valid questions.
     */
    public synchronized boolean canStart() {
        return state == QuizState.WAITING && questions.size() >= MIN_QUESTIONS;
    }

    /**
     * Returns {@code false} for null or unknown question IDs.
     */
    public synchronized boolean questionExists(String questionId) {
        return questionId != null && questions.containsKey(questionId);
    }

    /**
     * Returns the correct option index (0-3) for the given question ID.
     *
     * @param questionId the question ID
     * @return correct option index in {@code 0..3}
     * @throws IllegalArgumentException if {@code questionId} is null or unknown
     */
    public synchronized int getCorrectOption(String questionId) {
        if (questionId == null || !questions.containsKey(questionId)) {
            throw new IllegalArgumentException("Unknown question ID: " + questionId);
        }
        return questions.get(questionId).getCorrectOptionIndex();
    }

    /**
     * Generates the next unused sequential question ID (e.g., {@code Q1}, {@code Q2}).
     */
    public synchronized String nextQuestionId() {
        String candidate;
        do {
            candidate = "Q" + nextIdCounter++;
        } while (questions.containsKey(candidate));
        return candidate;
    }

    /**
     * Adds a validated question to the bank.
     * Rejected (returns {@code false}) if editing is locked while RUNNING,
     * if {@code question} is null, or if a question with the same ID already exists.
     */
    public synchronized boolean addQuestion(Question question) {
        if (state == QuizState.RUNNING || question == null) {
            return false;
        }
        if (questions.containsKey(question.getQuestionId())) {
            return false;
        }
        questions.put(question.getQuestionId(), question);
        return true;
    }

    /**
     * Updates an existing question in the bank.
     * Rejected (returns {@code false}) if editing is locked while RUNNING,
     * if {@code question} is null, or if the ID does not exist.
     */
    public synchronized boolean updateQuestion(Question question) {
        if (state == QuizState.RUNNING || question == null) {
            return false;
        }
        if (!questions.containsKey(question.getQuestionId())) {
            return false;
        }
        questions.put(question.getQuestionId(), question);
        return true;
    }

    /**
     * Removes a question by ID.
     * Rejected (returns {@code false}) if editing is locked while RUNNING
     * or if the ID is null/unknown.
     */
    public synchronized boolean removeQuestion(String questionId) {
        if (state == QuizState.RUNNING || questionId == null) {
            return false;
        }
        return questions.remove(questionId) != null;
    }

    /**
     * Returns an unmodifiable snapshot list of all questions in insertion order.
     */
    public synchronized List<Question> getQuestions() {
        return Collections.unmodifiableList(new ArrayList<>(questions.values()));
    }

    /**
     * Returns the question for the given ID, or {@code null} if unknown.
     */
    public synchronized Question getQuestion(String questionId) {
        return questionId == null ? null : questions.get(questionId);
    }

    /**
     * Transitions the quiz from {@link QuizState#WAITING} to {@link QuizState#RUNNING}.
     *
     * @throws IllegalStateException if the quiz is not WAITING or has fewer than
     *                               {@value #MIN_QUESTIONS} valid questions
     */
    public synchronized void startQuiz() {
        if (state != QuizState.WAITING) {
            throw new IllegalStateException("Quiz can only start from WAITING state (current: " + state + ")");
        }
        if (questions.size() < MIN_QUESTIONS) {
            throw new IllegalStateException(
                    "At least " + MIN_QUESTIONS + " questions are required to start (current: "
                            + questions.size() + ")");
        }
        state = QuizState.RUNNING;
    }

    /**
     * Transitions the quiz from {@link QuizState#RUNNING} to {@link QuizState#FINISHED}.
     * Safe to call repeatedly once already {@link QuizState#FINISHED}.
     *
     * @throws IllegalStateException if called while still in {@link QuizState#WAITING}
     */
    public synchronized void finishQuiz() {
        if (state == QuizState.WAITING) {
            throw new IllegalStateException("Cannot finish a quiz that has not started");
        }
        state = QuizState.FINISHED;
    }

    /**
     * Compatibility helper for legacy tests that add ID + correct option only.
     *
     * @deprecated Use {@link #addQuestion(Question)} with full question text and options.
     */
    @Deprecated
    public synchronized boolean addQuestion(String questionId, int correctOption) {
        if (state == QuizState.RUNNING || questionId == null) {
            return false;
        }
        String trimmedId = questionId.trim();
        if (trimmedId.isEmpty() || trimmedId.contains(Protocol.DELIMITER)
                || correctOption < 0 || correctOption >= Question.OPTION_COUNT) {
            return false;
        }
        Question placeholder = new Question(
                trimmedId,
                "Question " + trimmedId,
                Arrays.asList("Option A", "Option B", "Option C", "Option D"),
                correctOption);
        return addQuestion(placeholder);
    }

    /**
     * Compatibility alias delegating to {@link #finishQuiz()}.
     *
     * @deprecated Use {@link #finishQuiz()}.
     */
    @Deprecated
    public synchronized void stopQuiz() {
        finishQuiz();
    }

    private void ensureEditingUnlocked() {
        if (state == QuizState.RUNNING) {
            throw new IllegalStateException("Editing is locked while the quiz is running.");
        }
    }
}
