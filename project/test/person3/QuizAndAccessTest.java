package person3;

import common.Protocol;
import quiz.AccessManager;
import quiz.Question;
import quiz.QuizManager;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Unit tests for {@link Question}, {@link QuizManager}, and {@link AccessManager}.
 */
public final class QuizAndAccessTest {

    private QuizAndAccessTest() {
    }

    public static void runAll(TestRunner t) {
        testQuestionValidationAndDefensiveCopies(t);
        testQuizManagerCrudAndSettings(t);
        testQuizManagerStateTransitionsAndLocking(t);
        testQuizManagerScoreManagerContractAndDeprecated(t);
        testAccessManagerCodesAndRejections(t);
    }

    private static Question makeValidQuestion(String id, int correct) {
        return new Question(
                id,
                "Sample question " + id,
                Arrays.asList("Opt A", "Opt B", "Opt C", "Opt D"),
                correct);
    }

    private static void testQuestionValidationAndDefensiveCopies(TestRunner t) {
        List<String> mutableOpts = new ArrayList<>(Arrays.asList("  A1 ", " B1 ", " C1 ", " D1 "));
        Question q = new Question(" Q1 ", "  What is TCP?  ", mutableOpts, 1);
        mutableOpts.set(0, "MUTATED");

        t.checkEquals("Question trims id", "Q1", q.getQuestionId());
        t.checkEquals("Question trims text", "What is TCP?", q.getQuestionText());
        t.checkEquals("Question defensive copy on input", "A1", q.getOptions().get(0));
        t.checkEquals("Question correct index", 1, q.getCorrectOptionIndex());

        t.checkThrows("Question getOptions() is unmodifiable",
                UnsupportedOperationException.class,
                () -> q.getOptions().set(0, "X"));

        t.checkThrows("Question rejects null text",
                IllegalArgumentException.class,
                () -> new Question("Q1", null, Arrays.asList("A", "B", "C", "D"), 0));
        t.checkThrows("Question rejects blank text",
                IllegalArgumentException.class,
                () -> new Question("Q1", "   ", Arrays.asList("A", "B", "C", "D"), 0));
        t.checkThrows("Question rejects '|' in text",
                IllegalArgumentException.class,
                () -> new Question("Q1", "Bad|Text", Arrays.asList("A", "B", "C", "D"), 0));
        t.checkThrows("Question rejects '|' in option",
                IllegalArgumentException.class,
                () -> new Question("Q1", "Ok", Arrays.asList("A", "B|2", "C", "D"), 0));
        t.checkThrows("Question rejects blank option",
                IllegalArgumentException.class,
                () -> new Question("Q1", "Ok", Arrays.asList("A", "  ", "C", "D"), 0));
        t.checkThrows("Question rejects 3 options",
                IllegalArgumentException.class,
                () -> new Question("Q1", "Ok", Arrays.asList("A", "B", "C"), 0));
        t.checkThrows("Question rejects 5 options",
                IllegalArgumentException.class,
                () -> new Question("Q1", "Ok", Arrays.asList("A", "B", "C", "D", "E"), 0));
        t.checkThrows("Question rejects correctOptionIndex = -1",
                IllegalArgumentException.class,
                () -> new Question("Q1", "Ok", Arrays.asList("A", "B", "C", "D"), -1));
        t.checkThrows("Question rejects correctOptionIndex = 4",
                IllegalArgumentException.class,
                () -> new Question("Q1", "Ok", Arrays.asList("A", "B", "C", "D"), 4));
    }

    private static void testQuizManagerCrudAndSettings(TestRunner t) {
        QuizManager qm = new QuizManager();
        t.checkEquals("Initial state is WAITING", QuizManager.QuizState.WAITING, qm.getState());
        t.check("Initial isQuizRunning is false", !qm.isQuizRunning());
        t.check("Initial canStart is false", !qm.canStart());

        qm.setTitle("  Networking Midterm  ");
        t.checkEquals("Title trimmed", "Networking Midterm", qm.getTitle());
        t.checkThrows("Title rejects '|'", IllegalArgumentException.class, () -> qm.setTitle("A|B"));
        t.checkThrows("Title rejects blank", IllegalArgumentException.class, () -> qm.setTitle("   "));

        qm.setDurationMinutes(15);
        t.checkEquals("Duration minutes", 15, qm.getDurationMinutes());
        t.checkEquals("Duration seconds", 900, qm.getDurationSeconds());
        t.checkThrows("Duration rejects 0", IllegalArgumentException.class, () -> qm.setDurationMinutes(0));
        t.checkThrows("Duration rejects 181", IllegalArgumentException.class, () -> qm.setDurationMinutes(181));

        Question q1 = makeValidQuestion("Q1", 0);
        t.check("addQuestion succeeds", qm.addQuestion(q1));
        t.check("addQuestion rejects duplicate ID", !qm.addQuestion(makeValidQuestion("Q1", 2)));
        t.check("addQuestion rejects null", !qm.addQuestion(null));
        t.checkEquals("nextQuestionId skips existing Q1", "Q2", qm.nextQuestionId());

        Question q1Updated = new Question("Q1", "Updated text", Arrays.asList("1", "2", "3", "4"), 3);
        t.check("updateQuestion succeeds", qm.updateQuestion(q1Updated));
        t.checkEquals("updated question text stored", "Updated text", qm.getQuestion("Q1").getQuestionText());
        t.checkEquals("updated correct option stored", 3, qm.getCorrectOption("Q1"));
        t.check("updateQuestion unknown returns false", !qm.updateQuestion(makeValidQuestion("Q99", 1)));

        t.check("removeQuestion unknown returns false", !qm.removeQuestion("Q99"));
        t.check("removeQuestion Q1 succeeds", qm.removeQuestion("Q1"));
        t.checkEquals("count is 0 after remove", 0, qm.getQuestionCount());
    }

    private static void testQuizManagerStateTransitionsAndLocking(TestRunner t) {
        QuizManager qm = new QuizManager();
        t.checkThrows("finishQuiz from WAITING throws", IllegalStateException.class, qm::finishQuiz);

        for (int i = 1; i <= 4; i++) {
            qm.addQuestion(makeValidQuestion("Q" + i, i % 4));
        }
        t.check("canStart false with 4 questions", !qm.canStart());
        t.checkThrows("startQuiz throws with 4 questions", IllegalStateException.class, qm::startQuiz);

        qm.addQuestion(makeValidQuestion("Q5", 2));
        t.check("canStart true with 5 questions", qm.canStart());

        qm.startQuiz();
        t.checkEquals("State is RUNNING", QuizManager.QuizState.RUNNING, qm.getState());
        t.check("isQuizRunning true", qm.isQuizRunning());
        t.check("canStart false when RUNNING", !qm.canStart());
        t.checkThrows("startQuiz throws when already RUNNING", IllegalStateException.class, qm::startQuiz);

        // Editing locked while RUNNING
        t.check("addQuestion locked while RUNNING", !qm.addQuestion(makeValidQuestion("Q6", 0)));
        t.check("updateQuestion locked while RUNNING", !qm.updateQuestion(makeValidQuestion("Q1", 3)));
        t.check("removeQuestion locked while RUNNING", !qm.removeQuestion("Q1"));
        t.checkThrows("setTitle locked while RUNNING", IllegalStateException.class, () -> qm.setTitle("New Title"));
        t.checkThrows("setDurationMinutes locked while RUNNING", IllegalStateException.class, () -> qm.setDurationMinutes(5));
        t.checkEquals("Question count unchanged while locked", 5, qm.getQuestionCount());

        qm.finishQuiz();
        t.checkEquals("State is FINISHED", QuizManager.QuizState.FINISHED, qm.getState());
        t.check("isQuizRunning false when FINISHED", !qm.isQuizRunning());
        t.check("isQuizFinished true when FINISHED", qm.isQuizFinished());
        t.check("canStart false when FINISHED", !qm.canStart());
        t.checkThrows("startQuiz throws when FINISHED", IllegalStateException.class, qm::startQuiz);
        qm.finishQuiz(); // idempotent
        t.checkEquals("State remains FINISHED", QuizManager.QuizState.FINISHED, qm.getState());
    }

    @SuppressWarnings("deprecation")
    private static void testQuizManagerScoreManagerContractAndDeprecated(TestRunner t) {
        QuizManager qm = new QuizManager();
        t.check("questionExists(null) is false", !qm.questionExists(null));
        t.check("questionExists(unknown) is false", !qm.questionExists("UNKNOWN"));
        t.checkThrows("getCorrectOption(null) throws IllegalArgumentException",
                IllegalArgumentException.class, () -> qm.getCorrectOption(null));
        t.checkThrows("getCorrectOption(unknown) throws IllegalArgumentException",
                IllegalArgumentException.class, () -> qm.getCorrectOption("UNKNOWN"));

        for (int i = 1; i <= 5; i++) {
            t.check("Deprecated addQuestion(String, int) works for Q" + i, qm.addQuestion("Q" + i, i % 4));
        }
        t.check("questionExists(Q3) is true", qm.questionExists("Q3"));
        t.checkEquals("getCorrectOption(Q3)", 3, qm.getCorrectOption("Q3"));

        qm.startQuiz();
        t.check("isQuizRunning true", qm.isQuizRunning());
        qm.stopQuiz();
        t.check("stopQuiz delegates to finishQuiz", qm.isQuizFinished());
    }

    private static void testAccessManagerCodesAndRejections(TestRunner t) {
        QuizManager qm = new QuizManager();
        for (int i = 1; i <= QuizManager.MIN_QUESTIONS; i++) {
            qm.addQuestion(makeValidQuestion("Q" + i, i % 4));
        }

        AccessManager defaultAm = new AccessManager();
        t.check("No-arg AccessManager generates QZ-xxxx code",
                defaultAm.getAccessCode().matches("^QZ-\\d{4}$"));

        AccessManager am = new AccessManager(qm);
        String code = am.getAccessCode();
        t.check("Access code matches QZ-xxxx", code.matches("^QZ-\\d{4}$"));
        t.check("validateAccessCode accepts exact code", am.validateAccessCode(code));
        t.check("validateAccessCode accepts trimmed lowercase code",
                am.validateAccessCode("  " + code.toLowerCase() + " "));
        t.check("validateAccessCode rejects wrong code", !am.validateAccessCode("QZ-0000".equals(code) ? "QZ-0001" : "QZ-0000"));
        t.check("validateAccessCode rejects null", !am.validateAccessCode(null));

        String newCode = am.generateNewAccessCode();
        t.check("generateNewAccessCode matches QZ-xxxx", newCode.matches("^QZ-\\d{4}$"));
        t.check("New code validates", am.validateAccessCode(newCode));

        // Valid join
        String pid1 = am.registerPlayer("Amira", "192.168.1.10");
        String pid2 = am.registerPlayer("123456789012345678901234", "192.168.1.11"); // 24 chars
        t.check("registerPlayer assigns non-empty ID", pid1 != null && !pid1.isEmpty());
        t.check("registerPlayer assigns distinct IDs", !pid1.equals(pid2));

        // NAME_INVALID cases
        checkRejected(t, "null name", am, null, Protocol.NAME_INVALID);
        checkRejected(t, "empty name", am, "   ", Protocol.NAME_INVALID);
        checkRejected(t, "25-char name", am, "1234567890123456789012345", Protocol.NAME_INVALID);
        checkRejected(t, "name with '|'", am, "Omar|Ali", Protocol.NAME_INVALID);

        // QUIZ_STARTED
        qm.startQuiz();
        checkRejected(t, "join while RUNNING", am, "Sara", Protocol.QUIZ_STARTED);

        // QUIZ_FINISHED
        qm.finishQuiz();
        checkRejected(t, "join while FINISHED", am, "Sara", Protocol.QUIZ_FINISHED_REASON);
    }

    private static void checkRejected(TestRunner t,
                                      String label,
                                      AccessManager am,
                                      String name,
                                      String expectedReason) {
        try {
            am.registerPlayer(name, "127.0.0.1");
            t.fail("Expected AccessRejectedException (" + expectedReason + ") for " + label);
        } catch (AccessManager.AccessRejectedException e) {
            t.checkEquals("Rejection reason for " + label, expectedReason, e.getReasonCode());
        }
    }
}
