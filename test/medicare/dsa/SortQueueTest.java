package medicare.dsa;

/** Kiểm tra merge sort ổn định, hàng đợi FIFO khi rỗng rồi dùng lại, và bản sao không làm mất hàng thật. */
public final class SortQueueTest {
    private record Pair(int key, int order) {}

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    public static void main(String[] args) {
        for (int n : new int[] {0, 1, 2, 3, 7, 8, 9, 1000}) {
            DynamicArray<Pair> a = new DynamicArray<>();
            long x = 7;
            int sum = 0;
            for (int i = 0; i < n; i++) {
                x = (x * 1103515245L + 12345L) & 0x7fffffffL;
                a.add(new Pair((int) (x >>> 8) % 20, i)); // Nhiều khóa trùng để thử tính ổn định.
                sum += a.get(i).key();
            }
            MergeSort.sort(a, (p, q) -> p.key() < q.key());
            check(a.size() == n, "size " + n);
            for (int i = 0; i < n; i++) {
                sum -= a.get(i).key();
                if (i == 0) continue;
                Pair p = a.get(i - 1), q = a.get(i);
                check(p.key() < q.key() || p.key() == q.key() && p.order() < q.order(), "stable order at " + i);
            }
            check(sum == 0, "same elements " + n);
        }

        FifoQueue<Integer> q = new FifoQueue<>();
        check(q.poll() == null && q.peek() == null && q.isEmpty(), "empty queue");
        for (int round = 0; round < 3; round++) {
            for (int i = 0; i < 5; i++) q.add(i);
            check(q.toArray().size() == 5 && q.toArray().get(4) == 4 && q.size() == 5, "copy keeps the queue");
            for (int i = 0; i < 5; i++) check(q.peek() == i && q.poll() == i, "first in, first out");
            check(q.isEmpty() && q.poll() == null, "reusable after empty");
        }
        try {
            q.add(null);
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("null rejected");
    }
}
