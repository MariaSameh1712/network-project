package session;

import java.util.Objects;

/**
 * Immutable record of a duplicate-login security event ({@code BLOCKED} or {@code REPLACED}).
 */
public final class SecurityEvent {

    public static final String ACTION_BLOCKED = "BLOCKED";
    public static final String ACTION_REPLACED = "REPLACED";

    private final long time;
    private final String playerName;
    private final String newIp;
    private final String existingIp;
    private final String action;

    public SecurityEvent(long time, String playerName, String newIp, String existingIp, String action) {
        this.time = time;
        this.playerName = Objects.requireNonNull(playerName, "playerName must not be null");
        this.newIp = newIp != null ? newIp : "unknown";
        this.existingIp = existingIp != null ? existingIp : "unknown";
        this.action = Objects.requireNonNull(action, "action must not be null");
    }

    public long getTime() {
        return time;
    }

    public String getPlayerName() {
        return playerName;
    }

    public String getNewIp() {
        return newIp;
    }

    public String getExistingIp() {
        return existingIp;
    }

    public String getAction() {
        return action;
    }
}
