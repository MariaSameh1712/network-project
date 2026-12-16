package session;

import java.util.Objects;

/**
 * Immutable snapshot of an active participant session.
 */
public final class SessionInfo {

    private final String playerId;
    private final String playerName;
    private final String ipAddress;
    private final long connectedAt;

    public SessionInfo(String playerId, String playerName, String ipAddress, long connectedAt) {
        this.playerId = Objects.requireNonNull(playerId, "playerId must not be null");
        this.playerName = Objects.requireNonNull(playerName, "playerName must not be null");
        this.ipAddress = ipAddress != null ? ipAddress : "unknown";
        this.connectedAt = connectedAt;
    }

    public String getPlayerId() {
        return playerId;
    }

    public String getPlayerName() {
        return playerName;
    }

    public String getIpAddress() {
        return ipAddress;
    }

    public long getConnectedAt() {
        return connectedAt;
    }
}
