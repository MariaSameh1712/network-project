package person3;

/**
 * Combined runner executing all Person 3 backend and GUI tests.
 */
public final class Person3AllTests {

    private Person3AllTests() {
    }

    public static void main(String[] args) {
        TestRunner runner = new TestRunner();

        System.out.println("=== Quiz & Access Tests ===");
        QuizAndAccessTest.runAll(runner);

        System.out.println("\n=== Session Manager Tests ===");
        SessionManagerTest.runAll(runner);

        System.out.println("\n=== File Manager Tests ===");
        FileManagerTest.runAll(runner);

        System.out.println("\n=== Admin Panels GUI Tests ===");
        AdminPanelsTest.runAll(runner);

        System.out.println("\nSummary: Passed=" + runner.getPassed() + ", Failed=" + runner.getFailed());
        if (runner.getFailed() > 0) {
            System.exit(1);
        }
    }
}
