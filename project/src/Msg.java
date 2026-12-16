package client;

import common.MessageParser;

/**
 * Small helpers around the team's common.MessageParser.
 * The client uses ONLY MessageParser.parse() and MessageParser.build() from the shared code;
 * the field-access helpers below live here so the client does not depend on extra shared methods.
 */
final class Msg {
    private Msg() { }

    /** Splits a raw message. Never throws: an empty or invalid message becomes {""}. */
    static String[] parse(String raw) {
        try {
            return MessageParser.parse(raw);
        } catch (IllegalArgumentException e) {
            return new String[] {""};
        }
    }

    /** Builds "TYPE|field|field" (fields are converted with String.valueOf). */
    static String build(String type, Object... fields) {
        String[] f = new String[fields.length];
        for (int i = 0; i < fields.length; i++) f[i] = String.valueOf(fields[i]);
        return MessageParser.build(type, f);
    }

    static String type(String[] parts) { return parts.length == 0 ? "" : parts[0]; }

    /** Part at index, or "" when missing. */
    static String get(String[] parts, int index) {
        return index >= 0 && index < parts.length ? parts[index] : "";
    }

    static int getInt(String[] parts, int index, int fallback) {
        try { return Integer.parseInt(get(parts, index).trim()); } catch (NumberFormatException e) { return fallback; }
    }

    static long getLong(String[] parts, int index, long fallback) {
        try { return Long.parseLong(get(parts, index).trim()); } catch (NumberFormatException e) { return fallback; }
    }
}
