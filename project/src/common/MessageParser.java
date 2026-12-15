package common;

import java.util.regex.Pattern;

/**
 * Utility for building, parsing, and validating pipe-delimited protocol messages.
 */
public final class MessageParser {

    private static final String DELIMITER_PATTERN = Pattern.quote(Protocol.DELIMITER);

    private MessageParser() {
        // Utility class; do not instantiate.
    }

    /**
     * Parses a raw protocol message into its pipe-delimited parts.
     * Trailing empty fields are preserved using limit {@code -1}.
     *
     * @param rawMessage the raw message string received from the stream
     * @return an array where index 0 is the message type and subsequent elements are fields
     * @throws IllegalArgumentException if {@code rawMessage} is null or empty
     */
    public static String[] parse(String rawMessage) {
        if (rawMessage == null || rawMessage.isEmpty()) {
            throw new IllegalArgumentException("Message must not be null or empty");
        }
        return rawMessage.split(DELIMITER_PATTERN, -1);
    }

    /**
     * Builds a pipe-delimited protocol message from a type and optional fields.
     * Rejects any type or field containing the {@code |} delimiter or null values.
     *
     * @param type   the protocol message type
     * @param fields optional message fields
     * @return the serialized protocol message
     * @throws IllegalArgumentException if {@code type} is null/empty or any value contains {@code |}
     */
    public static String build(String type, String... fields) {
        if (type == null || type.isEmpty()) {
            throw new IllegalArgumentException("Message type must not be null or empty");
        }
        validateField(type);
        if (fields == null || fields.length == 0) {
            return type;
        }
        StringBuilder sb = new StringBuilder(type);
        for (String field : fields) {
            validateField(field);
            sb.append(Protocol.DELIMITER).append(field);
        }
        return sb.toString();
    }

    /**
     * Checks whether a field value is safe to embed in a protocol message
     * (non-null and does not contain the {@code |} delimiter).
     *
     * @param field the field value to check
     * @return {@code true} if valid, {@code false} otherwise
     */
    public static boolean isValidField(String field) {
        return field != null && !field.contains(Protocol.DELIMITER);
    }

    /**
     * Validates that a field is non-null and does not contain the {@code |} delimiter.
     *
     * @param field the field value to validate
     * @throws IllegalArgumentException if {@code field} is null or contains {@code |}
     */
    public static void validateField(String field) {
        if (!isValidField(field)) {
            throw new IllegalArgumentException(
                    "Message field must not be null or contain '" + Protocol.DELIMITER + "'");
        }
    }
}
