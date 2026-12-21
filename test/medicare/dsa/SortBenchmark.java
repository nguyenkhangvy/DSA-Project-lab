package medicare.dsa;

import java.util.Locale;

/** So sánh merge sort với sắp xếp chèn trên cùng dãy khóa giả ngẫu nhiên. Không tính thời gian tạo dữ liệu. */
public final class SortBenchmark {
    private static final int RUNS = 7;

    public static void main(String[] args) {
        System.out.println("events,insertionMedianMs,mergeMedianMs,runs");
        measure(5000, false);
        for (int n : new int[] {10, 100, 1000, 5000, 20000}) measure(n, true);
    }

    private static DynamicArray<Integer> data(int n) {
        DynamicArray<Integer> a = new DynamicArray<>();
        long x = 12345;
        for (int i = 0; i < n; i++) {
            x = (x * 1103515245L + 12345L) & 0x7fffffffL;
            a.add((int) x);
        }
        return a;
    }

    private static void insertion(DynamicArray<Integer> a, MergeSort.Order<Integer> order) {
        for (int i = 1; i < a.size(); i++) {
            Integer value = a.get(i);
            int j = i;
            for (; j > 0 && order.before(value, a.get(j - 1)); j--) a.set(j, a.get(j - 1));
            a.set(j, value);
        }
    }

    private static void measure(int n, boolean print) {
        // Lặp nhiều lần với dãy nhỏ để thời gian đo lớn hơn sai số của đồng hồ.
        int repeat = Math.max(1, 20000 / n);
        double[] slow = new double[RUNS], fast = new double[RUNS];
        for (int r = 0; r < RUNS; r++) {
            for (int k = 0; k < repeat; k++) {
                DynamicArray<Integer> a = data(n), b = data(n);
                long t0 = System.nanoTime();
                insertion(a, (p, q) -> p < q);
                long t1 = System.nanoTime();
                MergeSort.sort(b, (p, q) -> p < q);
                fast[r] += (System.nanoTime() - t1) / 1e6 / repeat;
                slow[r] += (t1 - t0) / 1e6 / repeat;
                for (int i = 0; i < n; i++)
                    if (!a.get(i).equals(b.get(i))) throw new AssertionError("different order");
            }
        }
        if (print) System.out.printf(Locale.ROOT, "%d,%.4f,%.4f,%d%n", n, median(slow), median(fast), RUNS);
    }

    static double median(double[] a) {
        for (int i = 1; i < a.length; i++)
            for (int j = i; j > 0 && a[j] < a[j - 1]; j--) { double t = a[j]; a[j] = a[j - 1]; a[j - 1] = t; }
        return a[a.length / 2];
    }
}
