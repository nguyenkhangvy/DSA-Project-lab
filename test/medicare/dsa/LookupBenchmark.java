package medicare.dsa;

import java.util.Locale;

/** So sánh tìm theo mã trong bảng băm với duyệt tuyến tính. Thứ tự tìm được trộn để không luôn gặp ngay. */
public final class LookupBenchmark {
    private static final int RUNS = 7;
    private static volatile long sink;

    public static void main(String[] args) {
        System.out.println("records,linearMedianNsPerLookup,hashMedianNsPerLookup,runs");
        // Chạy thử đủ mọi cỡ trước để JVM dịch xong hai hàm tìm, sau đó mới ghi kết quả.
        int[] sizes = {10, 100, 1000, 5000, 20000};
        for (int warm = 0; warm < 3; warm++) for (int n : sizes) measure(n, false);
        for (int n : sizes) measure(n, true);
    }

    private static int scan(long[] ids, long key) {
        for (int i = 0; i < ids.length; i++) if (ids[i] == key) return i;
        return -1;
    }

    private static void measure(int n, boolean print) {
        long[] ids = new long[n];
        LongMap<Integer> map = new LongMap<>();
        for (int i = 0; i < n; i++) {
            ids[i] = 79_000_000_000L + i * 7919L; // Khóa số dài giả lập kiểu CCCD.
            map.put(ids[i], i);
        }
        int lookups = 20000;
        double[] linear = new double[RUNS], hash = new double[RUNS];
        for (int r = 0; r < RUNS; r++) {
            long a = 0, b = 0;
            long t0 = System.nanoTime();
            for (int k = 0; k < lookups; k++) a += scan(ids, ids[(int) (k * 7907L % n)]);
            long t1 = System.nanoTime();
            for (int k = 0; k < lookups; k++) b += map.get(ids[(int) (k * 7907L % n)]);
            hash[r] = (System.nanoTime() - t1) / (double) lookups;
            linear[r] = (t1 - t0) / (double) lookups;
            if (a != b) throw new AssertionError("different records");
            sink += a;
        }
        if (print) System.out.printf(Locale.ROOT, "%d,%.1f,%.1f,%d%n",
                n, SortBenchmark.median(linear), SortBenchmark.median(hash), RUNS);
    }
}
