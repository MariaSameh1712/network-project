package scoring;


import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

// TODO: Check with Person 3 that QuizManager has:
// isQuizRunning()
// questionExists(String questionId)
// getCorrectOption(String questionId)

import quiz.QuizManager;

public class ScoreManager {

    // Store each player's result
    private Map<String, PlayerResult> playerResults;

    // Store questions already answered by each player
    private Map<String, Set<String>> answeredQuestions;

    // Reference to QuizManager
    private QuizManager quizManager;

    // Constructor
    public ScoreManager(QuizManager quizManager) {

        this.quizManager = quizManager;

        playerResults = new HashMap<>();
        answeredQuestions = new HashMap<>();
    }

    // Register a new player
    public synchronized void addPlayer(String playerId, String playerName) {

        if (playerResults.containsKey(playerId)) {
            return;
        }

        PlayerResult result = new PlayerResult(playerId, playerName);

        playerResults.put(playerId, result);
        answeredQuestions.put(playerId, new HashSet<>());
    }

    // Submit player's answer
    public synchronized boolean submitAnswer(
            String playerId,
            String questionId,
            int selectedOption) {

        // Check if quiz is running
        if (!quizManager.isQuizRunning()) {
            return false;
        }

        // Check if player exists
        if (!playerResults.containsKey(playerId)) {
            return false;
        }

        // Check if question exists
        if (!quizManager.questionExists(questionId)) {
            return false;
        }

        // Check selected option range (0 to 3)
        if (selectedOption < 0 || selectedOption > 3) {
            return false;
        }

        // Check if player already answered this question
        Set<String> answered = answeredQuestions.get(playerId);

        if (answered.contains(questionId)) {
            return false;
        }

        // Get correct option from QuizManager
        int correctOption = quizManager.getCorrectOption(questionId);

        // Compare selected option with correct option
        boolean correct = (selectedOption == correctOption);

        // Update player's result
        playerResults.get(playerId).recordAnswer(correct);

        // Mark question as answered
        answered.add(questionId);

        return true;
    }

    // Get one player's result
   public synchronized PlayerResult getPlayerScore(String playerId) {

        PlayerResult result = playerResults.get(playerId);

        if (result == null) {
            return null;
        }

        // Return a copy to protect original data
        return result.copy();
    }

    // Get all player results
    public synchronized Map<String, PlayerResult> getAllResults() {

        Map<String, PlayerResult> copies = new HashMap<>();

        for (String playerId : playerResults.keySet()) {

            copies.put(
                playerId,
                playerResults.get(playerId).copy()
            );
        }

        return copies;
    }

    // Remove player
    // PERSON 1: do NOT call this on disconnect, the score must stay in the leaderboard
    public synchronized void removePlayer(String playerId) {

        playerResults.remove(playerId);
        answeredQuestions.remove(playerId);
    }
}