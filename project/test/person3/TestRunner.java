package person3;

import java.util.Objects;

/**
 * Lightweight plain-Java test runner printing PASS/FAIL and exiting non-zero on failure.
 */
public final class TestRunner {

    private int passed = 0;
    private int failed = 0;

    @FunctionalInterface
    public interface ThrowingRunnable {
        void run() throws Exception;
    }

    public void check(String name, boolean condition) {
        if (condition) {
            passed++;
            System.out.println("PASS  " + name);
        } else {
            failed++;
            System.out.println("FAIL  " + name);
        }
    }

    public void checkEquals(String name, Object expected, Object actual) {
        if (Objects.equals(expected, actual)) {
            passed++;
            System.out.println("PASS  " + name);
        } else {
            failed++;
            System.out.println("FAIL  " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
    }

    public void checkThrows(String name, Class<? extends Throwable> expectedType, ThrowingRunnable action) {
        try {
            action.run();
            failed++;
            System.out.println("FAIL  " + name + " (no exception thrown; expected " + expectedType.getSimpleName() + ")");
        } catch (Throwable t) {
            if (expectedType.isInstance(t)) {
                passed++;
                System.out.println("PASS  " + name);
            } else {
                failed++;
                System.out.println("FAIL  " + name + " (expected " + expectedType.getSimpleName()
                        + ", got " + t.getClass().getSimpleName() + ": " + t.getMessage() + ")");
            }
        }
    }

    public void fail(String message) {
        failed++;
        System.out.println("FAIL  " + message);
    }

    public int getPassed() {
        return passed;
    }

    public int getFailed() {
        return failed;
    }
}
