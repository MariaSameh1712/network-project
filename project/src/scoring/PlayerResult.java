
package scoring;

public class PlayerResult {

    // Player information
  private final String playerId;
  private final String playerName;

    // Player score information
    private int score;
    private int correctCount;
    private int wrongCount;
    private int submittedCount;
    private int rank;

    // Constructor
    public PlayerResult(String playerId, String playerName) {

        this.playerId = playerId;
        this.playerName = playerName;

        // Initial values
        this.score = 0;
        this.correctCount = 0;
        this.wrongCount = 0;
        this.submittedCount = 0;
        this.rank = 0;
    }

    // Update player result after an accepted answer
    public synchronized void recordAnswer(boolean correct) {

        submittedCount++;

        if (correct) {
            correctCount++;
            score += 1;
        } else {
            wrongCount++;
        }
    }

    // Calculate accuracy percentage
    public synchronized double getAccuracy() {

        if (submittedCount == 0) {
            return 0;
        }

        return (double) correctCount / submittedCount * 100;
    }

    // Getters
    public String getPlayerId() {
        return playerId;
    }

    public String getPlayerName() {
        return playerName;
    }

    public synchronized int getScore() {
        return score;
    }

    public synchronized int getCorrectCount() {
        return correctCount;
    }

    public synchronized int getWrongCount() {
        return wrongCount;
    }

    public synchronized int getSubmittedCount() {
        return submittedCount;
    }

    public synchronized int getRank() {
        return rank;
    }

    // Set rank
   synchronized void setRank(int rank) {
    this.rank = rank;
    }
    
    public synchronized PlayerResult copy() {
    PlayerResult c = new PlayerResult(playerId, playerName);
    c.score = score;
    c.correctCount = correctCount;
    c.wrongCount = wrongCount;
    c.submittedCount = submittedCount;
    c.rank = rank;
    return c;
}
}
