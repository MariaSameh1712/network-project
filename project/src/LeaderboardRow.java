package client;

/** One leaderboard line received from the server. */
public class LeaderboardRow {
    public final int rank;
    public final String playerId;
    public final String name;
    public final int score;
    public final int correct;
    public final int wrong;

    public LeaderboardRow(int rank, String playerId, String name, int score, int correct, int wrong) {
        this.rank = rank; this.playerId = playerId; this.name = name;
        this.score = score; this.correct = correct; this.wrong = wrong;
    }

    /**
     * Parses "rank;playerId;name;score;correct;wrong". The name may contain ';'
     * (first two and last three fields are fixed). Returns null if malformed.
     */
    public static LeaderboardRow parse(String item) {
        String[] f = item.split(";", -1);
        if (f.length < 6) return null;
        try {
            StringBuilder name = new StringBuilder();
            for (int i = 2; i < f.length - 3; i++) { if (i > 2) name.append(';'); name.append(f[i]); }
            return new LeaderboardRow(Integer.parseInt(f[0].trim()), f[1], name.toString(),
                    Integer.parseInt(f[f.length - 3].trim()), Integer.parseInt(f[f.length - 2].trim()),
                    Integer.parseInt(f[f.length - 1].trim()));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
