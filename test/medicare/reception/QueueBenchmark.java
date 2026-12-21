package medicare.reception;

import java.time.LocalDateTime;
import medicare.dsa.IndexedPriorityQueue;
import medicare.reception.WaitingRoom.Ticket;

/** Đo cả quá trình thêm rồi lấy hết phiếu. Tạo dữ liệu và kiểm tra kết quả nằm ngoài khoảng đo. */
public final class QueueBenchmark {
    private static long timed(Ticket[] input, boolean indexed, int[] output) {
        long start = System.nanoTime();
        if (indexed) {
            var q = new IndexedPriorityQueue<Ticket>();
            for (Ticket t : input) q.add(t);
            for (int i=0; i<input.length; i++) output[i]=q.remove(q.peek().id()).id();
        } else {
            // Mốc đối chiếu là mảng sắp xếp khi chèn. Đặt phiếu được gọi trước ở cuối để lấy ra trong O(1).
            Ticket[] data = new Ticket[input.length];
            int count=0;
            for (Ticket t : input) {
                int j=count++;
                while (j>0 && data[j-1].compareTo(t)<0) {
                    data[j]=data[j-1];
                    j--;
                }
                data[j]=t;
            }
            for (int i=0; i<input.length; i++) output[i]=data[--count].id();
        }
        return System.nanoTime()-start;
    }
    // Sắp xếp các lần đo rồi lấy giá trị giữa để một lần chạy quá chậm ít ảnh hưởng đến kết quả.
    private static long median(long[] times) {
        for (int i=1; i<times.length; i++) {
            long value=times[i];
            int j=i;
            while (j>0 && times[j-1]>value) { times[j]=times[j-1]; j--; }
            times[j]=value;
        }
        return times[times.length/2];
    }
    private static void compare(int n, boolean report) {
        Ticket[] input=new Ticket[n];
        var time=LocalDateTime.of(2026,12,20,8,0);
        int seed=1234;
        for (int i=0; i<n; i++) {
            seed=seed*1664525+1013904223;
            input[i]=new Ticket(i+1,1+(seed>>>1)%5,time,time,i);
        }
        int[] a=new int[n], b=new int[n];
        long[] array=new long[5], heap=new long[5];
        for (int run=0; run<5; run++) {
            if (run%2==0) heap[run]=timed(input,true,a);
            array[run]=timed(input,false,b);
            if (run%2!=0) heap[run]=timed(input,true,a);
            for (int i=0; i<n; i++) if (a[i]!=b[i]) throw new AssertionError("Order differs");
        }
        if (report) System.out.println(n+","+median(array)/1000+","+median(heap)/1000+",5");
    }
    public static void main(String[] args) {
        System.out.println("patients,sortedArrayMedianUs,indexedHeapMedianUs,runs");
        for (int i=0; i<5; i++) compare(800,false);
        for (int n : new int[]{100,1000,5000,10000,20000}) compare(n,true);
    }
}
