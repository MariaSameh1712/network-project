
package scoring;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class Leaderboard {

    private ScoreManager scoreManager;

    // Constructor
    public Leaderboard(ScoreManager scoreManager) {
        this.scoreManager = scoreManager;
    }

    // Get players sorted by score in descending order
    public synchronized List<PlayerResult> getRankings() {

        // TODO: Confirm getAllResults() with the team.
        // This method already exists in our ScoreManager,
        // but it is not listed in the shared document.
        Map<String, PlayerResult> results =
                scoreManager.getAllResults();

        List<PlayerResult> rankings =
                new ArrayList<>(results.values());

        // Sort by score from highest to lowest
        rankings.sort((p1, p2) ->
                Integer.compare(p2.getScore(), p1.getScore()));

        // Assign ranks
        int currentRank = 0;
        int previousScore = -1;

        for (int i = 0; i < rankings.size(); i++) {

            PlayerResult player = rankings.get(i);

            if (i == 0 || player.getScore() != previousScore) {
                currentRank = i + 1;
            }

            player.setRank(currentRank);
            previousScore = player.getScore();
        }

        return rankings;
    }
}
