package testing;

import network.NetworkStats;

public class NetworkStatsTest {

    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) {

        // Quality boundaries required by the document
        check("0 ms is GOOD", "GOOD", NetworkStats.qualityFor(0));
        check("59 ms is GOOD", "GOOD", NetworkStats.qualityFor(59));
        check("60 ms is FAIR", "FAIR", NetworkStats.qualityFor(60));
        check("109 ms is FAIR", "FAIR", NetworkStats.qualityFor(109));
        check("110 ms is POOR", "POOR", NetworkStats.qualityFor(110));
        check("5000 ms is POOR", "POOR", NetworkStats.qualityFor(5000));

        // Constructor and getters (different values catch swapped fields)
        NetworkStats s = new NetworkStats("P1", 75, 10, 8, 1200, 123456L);
        check("playerId", "P1", s.getPlayerId());
        check("latencyMs", 75, s.getLatencyMs());
        check("messagesSent", 10, s.getMessagesSent());
        check("messagesReceived", 8, s.getMessagesReceived());
        check("averageResponseMs", 1200, s.getAverageResponseMs());
        check("quality", "FAIR", s.getQuality());
        check("lastUpdated", 123456L, s.getLastUpdated());

        System.out.println("\nPassed: " + passed + ", Failed: " + failed);
        if (failed > 0) System.exit(1);
    }

    private static void check(String name, Object expected, Object actual) {
        if (expected.equals(actual)) {
            passed++;
            System.out.println("PASS  " + name);
        } else {
            failed++;
            System.out.println("FAIL  " + name
                    + " (expected " + expected + ", got " + actual + ")");
        }
    }
}