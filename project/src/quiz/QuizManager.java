
//مؤقتتتتتتتتتتتتت

package quiz;

import java.util.HashMap;
import java.util.Map;

public class QuizManager {

    // Quiz status
    private boolean quizRunning;

    // Store questions and their correct options
    private Map<String, Integer> questions;

    // Constructor
    public QuizManager() {

        quizRunning = false;
        questions = new HashMap<>();
    }

    // Check if quiz is running
    public boolean isQuizRunning() {
        return quizRunning;
    }

    // Check if question exists
    public boolean questionExists(String questionId) {
        return questions.containsKey(questionId);
    }

    // Get correct option
    public int getCorrectOption(String questionId) {
        return questions.get(questionId);
    }

    // Temporary method to start quiz
    public void startQuiz() {
        quizRunning = true;
    }

    // Temporary method to stop quiz
    public void stopQuiz() {
        quizRunning = false;
    }

    // Temporary method to add questions
    public void addQuestion(String questionId, int correctOption) {

        if (correctOption >= 0 && correctOption <= 3) {
            questions.put(questionId, correctOption);
        }
    }
}
