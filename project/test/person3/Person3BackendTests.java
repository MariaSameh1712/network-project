package person3;

/**
 * Main entry point running all Person 3 backend tests.
 */
public final class Person3BackendTests {

    private Person3BackendTests() {
    }

    public static void main(String[] args) {
        TestRunner runner = new TestRunner();

        System.out.println("=== Quiz & Access Tests ===");
        QuizAndAccessTest.runAll(runner);

        System.out.println("\n=== Session Manager Tests ===");
        SessionManagerTest.runAll(runner);

        System.out.println("\n=== File Manager Tests ===");
        FileManagerTest.runAll(runner);

        System.out.println("\nSummary: Passed=" + runner.getPassed() + ", Failed=" + runner.getFailed());
        if (runner.getFailed() > 0) {
            System.exit(1);
        }
    }
}
