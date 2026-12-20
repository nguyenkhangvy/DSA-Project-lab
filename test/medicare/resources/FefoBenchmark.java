package medicare.resources;

import medicare.dsa.MinHeap;

/**
 * Optional micro-benchmark (not run by Test.bat because the name does not end in Test).
 * Compares picking the earliest expiry with a min-heap (O(log k) per pick) against scanning an
 * unsorted array (O(k) per pick) on k synthetic lots, consuming all lots one by one.
 * Reproduce from repo root:
 *   javac --release 17 -d build/bench src/medicare/dsa/*.java test/medicare/resources/FefoBenchmark.java
 *   java -cp build/bench medicare.resources.FefoBenchmark
 */
public final class FefoBenchmark {
    public static void main(String[] args) {
        int[] sizes = {1_000, 5_000, 20_000, 50_000};
        for (int round = 0; round < 2; round++) { // round 0 warms up the JIT, round 1 is reported
            for (int k : sizes) {
                int[] expiries = synthetic(k);
                long t0 = System.nanoTime();
                long heapSum = heap(expiries);
                long t1 = System.nanoTime();
                long scanSum = scan(expiries);
                long t2 = System.nanoTime();
                if (heapSum != scanSum) throw new AssertionError("different FEFO order");
                if (round == 1)
                    System.out.printf("lots=%6d  heap=%8.2f ms  array-scan=%9.2f ms%n",
                                      k, (t1 - t0) / 1e6, (t2 - t1) / 1e6);
            }
        }
    }

    /** Deterministic pseudo-random expiry day offsets (LCG), no java.util.Random needed. */
    static int[] synthetic(int k) {
        int[] a = new int[k];
        long x = 12345;
        for (int i = 0; i < k; i++) {
            x = (x * 1103515245L + 12345L) & 0x7fffffffL;
            a[i] = (int) (x % 3650);
        }
        return a;
    }

    /** Weighted checksum of pick order: identical orders give identical sums. */
    static long heap(int[] expiries) {
        MinHeap<Integer> h = new MinHeap<>();
        for (int e : expiries) h.add(e);
        long sum = 0;
        for (int i = 0; i < expiries.length; i++) sum += (long) h.poll() * (i + 1);
        return sum;
    }

    static long scan(int[] expiries) {
        int[] a = new int[expiries.length];
        for (int i = 0; i < a.length; i++) a[i] = expiries[i];
        int n = a.length;
        long sum = 0;
        for (int i = 0; i < expiries.length; i++) {
            int best = 0;
            for (int j = 1; j < n; j++) if (a[j] < a[best]) best = j;
            sum += (long) a[best] * (i + 1);
            a[best] = a[--n];
        }
        return sum;
    }
}
