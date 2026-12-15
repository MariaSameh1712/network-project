
package testing;

import scoring.PlayerResult;

public class PlayerResultTest {

    public static void main(String[] args) {

        // Create a new player
        PlayerResult player =
            new PlayerResult("P101", "Omar");

        // Submit answers
        player.recordAnswer(true);
        player.recordAnswer(true);
        player.recordAnswer(false);
        player.recordAnswer(true);
        player.recordAnswer(false);

        // Display player results
        System.out.println("Player ID: " + player.getPlayerId());
        System.out.println("Player Name: " + player.getPlayerName());

        System.out.println("Score: " + player.getScore());
        System.out.println("Correct: " + player.getCorrectCount());
        System.out.println("Wrong: " + player.getWrongCount());

        System.out.println("Submitted: " + player.getSubmittedCount());

        System.out.println("Accuracy: " + player.getAccuracy() + "%");
    }
}
