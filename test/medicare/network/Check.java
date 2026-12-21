package medicare.network;

/** Kiểm tra trực tiếp để vẫn phát hiện lỗi ngay cả khi chạy Java không có cờ -ea. */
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
