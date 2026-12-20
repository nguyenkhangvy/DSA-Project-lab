package medicare.network;

/** Explicit checks that still run when the JVM is started without -ea. */
final class Check {
    private Check() {}

    static void that(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    static void equal(Object expected, Object actual, String message) {
        boolean same = expected == null ? actual == null : expected.equals(actual);
        that(same, message + ": expected " + expected + " but was " + actual);
    }

    static void rejects(Runnable action, String message) {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError(message + ": expected IllegalArgumentException");
    }
}
