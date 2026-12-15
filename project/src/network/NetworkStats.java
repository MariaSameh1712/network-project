package network;

public class NetworkStats {

    private String playerId;
    private int latencyMs;
    private int messagesSent;
    private int messagesReceived;
    private int averageResponseMs;
    private String quality;
    private long lastUpdated;

    public NetworkStats(String playerId, int latencyMs,
                        int messagesSent, int messagesReceived,
                        int averageResponseMs, long lastUpdated) {

        this.playerId = playerId;
        this.latencyMs = latencyMs;
        this.messagesSent = messagesSent;
        this.messagesReceived = messagesReceived;
        this.averageResponseMs = averageResponseMs;
        this.lastUpdated = lastUpdated;
        this.quality = qualityFor(latencyMs);
    }

    // Quality rule used by every screen:
    // GOOD below 60 ms, FAIR below 110 ms, POOR otherwise.
    // Person 2 can reuse this for ConnectionIndicator (optional).
    public static String qualityFor(int latencyMs) {
        if (latencyMs < 60) {
            return "GOOD";
        } else if (latencyMs < 110) {
            return "FAIR";
        }
        return "POOR";
    }

    public String getPlayerId()       { return playerId; }
    public int getLatencyMs()         { return latencyMs; }
    public int getMessagesSent()      { return messagesSent; }
    public int getMessagesReceived()  { return messagesReceived; }
    public int getAverageResponseMs() { return averageResponseMs; }
    public String getQuality()        { return quality; }
    public long getLastUpdated()      { return lastUpdated; }
}