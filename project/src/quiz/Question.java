package quiz;

import common.Protocol;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Immutable quiz question model containing an identifier, prompt text,
 * four answer options, and the server-only correct option index (0-3).
 */
public final class Question {

    /** Required number of answer options per question. */
    public static final int OPTION_COUNT = 4;

    private final String questionId;
    private final String questionText;
    private final List<String> options;
    private final int correctOptionIndex;

    /**
     * Creates a validated question with defensive copies of its options.
     *
     * @param questionId         unique non-empty question ID without {@code |}
     * @param questionText       non-empty question prompt without {@code |}
     * @param options            list of exactly 4 non-empty option strings without {@code |}
     * @param correctOptionIndex index of the correct option in {@code 0..3}
     * @throws IllegalArgumentException if any field fails validation
     */
    public Question(String questionId,
                    String questionText,
                    List<String> options,
                    int correctOptionIndex) {
        this.questionId = validateText(questionId, "Question ID");
        this.questionText = validateText(questionText, "Question text");

        if (options == null || options.size() != OPTION_COUNT) {
            throw new IllegalArgumentException(
                    "Question must have exactly " + OPTION_COUNT + " options");
        }
        List<String> cleanedOptions = new ArrayList<>(OPTION_COUNT);
        for (int i = 0; i < OPTION_COUNT; i++) {
            cleanedOptions.add(validateText(options.get(i), "Option " + (char) ('A' + i)));
        }
        this.options = Collections.unmodifiableList(cleanedOptions);

        if (correctOptionIndex < 0 || correctOptionIndex >= OPTION_COUNT) {
            throw new IllegalArgumentException(
                    "Correct option index must be between 0 and " + (OPTION_COUNT - 1));
        }
        this.correctOptionIndex = correctOptionIndex;
    }

    private static String validateText(String value, String label) {
        if (value == null) {
            throw new IllegalArgumentException(label + " must not be null");
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException(label + " must not be empty");
        }
        if (trimmed.contains(Protocol.DELIMITER)) {
            throw new IllegalArgumentException(
                    label + " must not contain '" + Protocol.DELIMITER + "'");
        }
        return trimmed;
    }

    public String getQuestionId() {
        return questionId;
    }

    public String getQuestionText() {
        return questionText;
    }

    /**
     * Returns an unmodifiable copy of the four answer options.
     *
     * @return list of 4 option strings
     */
    public List<String> getOptions() {
        return Collections.unmodifiableList(new ArrayList<>(options));
    }

    /**
     * Returns the server-side correct option index (0-3).
     * Never include this value in any message sent to participants.
     *
     * @return correct option index in {@code 0..3}
     */
    public int getCorrectOptionIndex() {
        return correctOptionIndex;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Question)) {
            return false;
        }
        Question other = (Question) o;
        return correctOptionIndex == other.correctOptionIndex
                && questionId.equals(other.questionId)
                && questionText.equals(other.questionText)
                && options.equals(other.options);
    }

    @Override
    public int hashCode() {
        return Objects.hash(questionId, questionText, options, correctOptionIndex);
    }

    @Override
    public String toString() {
        return "Question{questionId='" + questionId + "', questionText='" + questionText + "'}";
    }
}
