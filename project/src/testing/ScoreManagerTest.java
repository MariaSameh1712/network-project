
package testing;

import quiz.QuizManager;
import scoring.Leaderboard;
import scoring.PlayerResult;
import scoring.ScoreManager;

public class ScoreManagerTest {

    public static void main(String[] args) {

        // Create QuizManager
        QuizManager quiz = new QuizManager();

        // Add questions
        quiz.addQuestion("Q1", 2);
        quiz.addQuestion("Q2", 1);
        quiz.addQuestion("Q3", 0);
        quiz.addQuestion("Q4", 3);
        quiz.addQuestion("Q5", 1);

        // Start quiz
        quiz.startQuiz();

        // Create ScoreManager
        ScoreManager manager = new ScoreManager(quiz);

        // Add players
        manager.addPlayer("P101", "Omar");
        manager.addPlayer("P102", "Ali");

        // Submit answers for Omar
        System.out.println("Omar answers:");

        System.out.println(manager.submitAnswer("P101", "Q1", 2));
        System.out.println(manager.submitAnswer("P101", "Q2", 0));
        System.out.println(manager.submitAnswer("P101", "Q3", 0));

        // Try duplicate answer
        System.out.println("Duplicate answer:");
        System.out.println(manager.submitAnswer("P101", "Q1", 2));

        // Submit answers for Ali
        System.out.println("Ali answers:");

        System.out.println(manager.submitAnswer("P102", "Q1", 1));
        System.out.println(manager.submitAnswer("P102", "Q2", 1));

        // Display Omar result
        PlayerResult omar = manager.getPlayerScore("P101");

        System.out.println("\nOmar Result:");
        System.out.println("Score: " + omar.getScore());
        System.out.println("Correct: " + omar.getCorrectCount());
        System.out.println("Wrong: " + omar.getWrongCount());
        System.out.println("Submitted: " + omar.getSubmittedCount());
        System.out.println("Accuracy: " + omar.getAccuracy() + "%");

        // Display Ali result
        PlayerResult ali = manager.getPlayerScore("P102");

        System.out.println("\nAli Result:");
        System.out.println("Score: " + ali.getScore());
        System.out.println("Correct: " + ali.getCorrectCount());
        System.out.println("Wrong: " + ali.getWrongCount());
        System.out.println("Submitted: " + ali.getSubmittedCount());
        System.out.println("Accuracy: " + ali.getAccuracy() + "%");
        Leaderboard leaderboard = new Leaderboard(manager);

        System.out.println("\nLeaderboard:");

       for (PlayerResult player : leaderboard.getRankings()) {

       System.out.println(
        player.getRank() + " - " +
        player.getPlayerName() + " - " +
        player.getScore()
    );
   }
}
    
}
