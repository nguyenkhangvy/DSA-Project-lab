package medicare.resources;

import medicare.dsa.MinHeap;

/**
 * Đo riêng bước chọn hạn dùng gần nhất trên k nhóm thuốc giả lập.
 * Lấy một nhóm khỏi min-heap mất O(log k), quét mảng chưa sắp xếp mất O(k) mỗi lần chọn.
 * Chạy riêng từ thư mục gốc, vì Test.bat chỉ chạy các lớp có tên kết thúc bằng Test.
 * javac --release 17 -d build/bench src/medicare/dsa/*.java test/medicare/resources/FefoBenchmark.java
 * java -cp build/bench medicare.resources.FefoBenchmark
 */
public final class FefoBenchmark {
    public static void main(String[] args) {
        int[] sizes = {1_000, 5_000, 20_000, 50_000};
        for (int round = 0; round < 2; round++) { // Vòng đầu làm nóng JVM, vòng sau mới ghi kết quả.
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

    /**
     * Sinh hạn dùng giả ngẫu nhiên bằng công thức đồng dư tuyến tính để có thể lặp lại đúng cùng bộ dữ liệu.
     */
    static int[] synthetic(int k) {
        int[] a = new int[k];
        long x = 12345;
        for (int i = 0; i < k; i++) {
            x = (x * 1103515245L + 12345L) & 0x7fffffffL;
            a[i] = (int) (x % 3650);
        }
        return a;
    }

    /** Tổng kiểm tra có trọng số phụ thuộc vào thứ tự lấy thuốc. Hai dãy giống nhau cho cùng tổng. */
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
