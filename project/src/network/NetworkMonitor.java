package network;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

public class NetworkMonitor {

    // Network data for each connected player
    private final Map<String, PlayerNetworkData> players =
            new ConcurrentHashMap<>();

    // Players already removed (a late record call must not recreate them)
    private final Set<String> removedPlayers =
            ConcurrentHashMap.newKeySet();

    // Global totals: exact even after a player disconnects, and they also
    // count messages that arrive before JOIN_ACCEPTED (playerId == null)
    private final AtomicLong totalSent = new AtomicLong();
    private final AtomicLong totalReceived = new AtomicLong();

    // Average-latency samples for the chart
    private final ArrayDeque<Integer> latencyHistory = new ArrayDeque<>();

    // Get or create player data. Returns null for an invalid or removed
    // player, so callers just ignore it. Never throws.
    private PlayerNetworkData getPlayerData(String playerId) {

        if (playerId == null || playerId.isEmpty()
                || removedPlayers.contains(playerId)) {
            return null;
        }

        return players.computeIfAbsent(
                playerId, id -> new PlayerNetworkData());
    }

    // Record Ping Round Trip Time (latency = rtt / 2)
    public void recordPingRtt(String playerId, long rttMs) {

        if (rttMs < 0) {
            return;
        }

        PlayerNetworkData data = getPlayerData(playerId);
        if (data == null) {
            return;
        }

        synchronized (data) {
            data.latencyMs = (int) Math.min(rttMs / 2, Integer.MAX_VALUE);
            data.hasLatency = true;
            data.lastUpdated = System.currentTimeMillis();
        }
    }

    // Record sent message
    public void recordSent(String playerId) {

        totalSent.incrementAndGet();

        PlayerNetworkData data = getPlayerData(playerId);
        if (data == null) {
            return;
        }

        synchronized (data) {
            data.messagesSent++;
            data.lastUpdated = System.currentTimeMillis();
        }
    }

    // Record received message
    public void recordReceived(String playerId) {

        totalReceived.incrementAndGet();

        PlayerNetworkData data = getPlayerData(playerId);
        if (data == null) {
            return;
        }

        synchronized (data) {
            data.messagesReceived++;
            data.lastUpdated = System.currentTimeMillis();
        }
    }

    // Record answer response time (rolling average of the last 20 values)
    public void recordResponseTime(String playerId, long ms) {

        if (ms < 0) {
            return;
        }

        PlayerNetworkData data = getPlayerData(playerId);
        if (data == null) {
            return;
        }

        synchronized (data) {

            data.responseTimes.addLast(ms);

            if (data.responseTimes.size() > 20) {
                data.responseTimes.removeFirst();
            }

            long total = 0;
            for (long time : data.responseTimes) {
                total += time;
            }

            data.averageResponseMs = (int) Math.min(
                    total / data.responseTimes.size(),
                    Integer.MAX_VALUE);

            data.lastUpdated = System.currentTimeMillis();
        }
    }

    // Get statistics for one player (null if unknown)
    public NetworkStats getStats(String playerId) {

        if (playerId == null) {
            return null;
        }

        PlayerNetworkData data = players.get(playerId);
        if (data == null) {
            return null;
        }

        synchronized (data) {
            return new NetworkStats(
                    playerId,
                    data.latencyMs,
                    data.messagesSent,
                    data.messagesReceived,
                    data.averageResponseMs,
                    data.lastUpdated);
        }
    }

    // Get statistics for all players (stable order, never throws)
    public List<NetworkStats> getAllStats() {

        List<NetworkStats> result = new ArrayList<>();

        for (String playerId : players.keySet()) {
            NetworkStats stats = getStats(playerId);
            if (stats != null) {
                result.add(stats);
            }
        }

        result.sort(Comparator.comparing(NetworkStats::getPlayerId));
        return result;
    }

    // Average latency of players that have a measured latency
    public int getAverageLatency() {

        long total = 0;
        int count = 0;

        for (PlayerNetworkData data : players.values()) {
            synchronized (data) {
                if (data.hasLatency) {
                    total += data.latencyMs;
                    count++;
                }
            }
        }

        return (count == 0) ? 0 : (int) (total / count);
    }

    public long getTotalSent() {
        return totalSent.get();
    }

    public long getTotalReceived() {
        return totalReceived.get();
    }

    // Average response time over the stored samples of all players
    public int getAverageResponseTime() {

        long total = 0;
        long count = 0;

        for (PlayerNetworkData data : players.values()) {
            synchronized (data) {
                for (long time : data.responseTimes) {
                    total += time;
                    count++;
                }
            }
        }

        if (count == 0) {
            return 0;
        }

        return (int) Math.min(total / count, Integer.MAX_VALUE);
    }

    // Called once per second by Person 5's scheduler
    public synchronized void takeSnapshot() {

        latencyHistory.addLast(getAverageLatency());

        // Keep extra samples so the chart can ask for more than 40
        if (latencyHistory.size() > 120) {
            latencyHistory.removeFirst();
        }
    }

    // Last N latency samples (getLatencyHistory(40) for the chart)
    public synchronized List<Integer> getLatencyHistory(int samples) {

        if (samples <= 0) {
            return new ArrayList<>();
        }

        List<Integer> history = new ArrayList<>(latencyHistory);
        int start = Math.max(0, history.size() - samples);

        return new ArrayList<>(history.subList(start, history.size()));
    }

    // Remove player's network data (global totals are not affected)
    public void removePlayer(String playerId) {

        if (playerId == null) {
            return;
        }

        removedPlayers.add(playerId);
        players.remove(playerId);
    }

    // Internal data for each player
    private static class PlayerNetworkData {
        int latencyMs = 0;
        int messagesSent = 0;
        int messagesReceived = 0;
        int averageResponseMs = 0;
        boolean hasLatency = false;
        long lastUpdated = System.currentTimeMillis();
        ArrayDeque<Long> responseTimes = new ArrayDeque<>();
    }
}