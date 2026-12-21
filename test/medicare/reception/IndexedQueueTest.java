package medicare.reception;

import medicare.dsa.IndexedPriorityQueue;
import java.time.LocalDateTime;
import medicare.reception.WaitingRoom.Ticket;

/** Dùng cách duyệt tuyến tính làm kết quả đối chiếu khi xen kẽ gọi, hủy và đổi mức ưu tiên. */
public final class IndexedQueueTest {
    public static void main(String[] args) {
        Ticket[] reference = new Ticket[257];
        var queue = new IndexedPriorityQueue<Ticket>();
        var t = LocalDateTime.of(2026,1,1,0,0);
        int seed = 412;
        for (int step = 0; step < 12000; step++) {
            seed = seed * 1664525 + 1013904223;
            int index = (seed >>> 1) % reference.length;
            int id = 1 + index * 16; // Chọn mã cách nhau 16 để cố ý tạo va chạm trong bảng băm ban đầu.
            Ticket item = new Ticket(id,1+((seed >>> 8)%5),t,t,step);
            if (step%5 == 0 && queue.size()>0) {
                id = queue.peek().id();
                index = (id-1)/16;
                assert queue.remove(id) == reference[index];
                reference[index] = null;
            } else if (step%3 == 0) {
                assert queue.remove(id) == reference[index];
                reference[index] = null;
            } else {
                if (reference[index] == null) queue.add(item);
                else queue.update(item);
                reference[index] = item;
            }
            Ticket minimum = null;
            int count = 0;
            for (Ticket x : reference) {
                if (x == null) continue;
                assert queue.find(x.id()) == x;
                if (minimum == null || x.compareTo(minimum) < 0) minimum = x;
                count++;
            }
            assert queue.peek() == minimum && queue.size() == count;
            for (int i=1; i<count; i++) assert queue.at((i-1)/2).compareTo(queue.at(i))<=0;
        }
    }
}
