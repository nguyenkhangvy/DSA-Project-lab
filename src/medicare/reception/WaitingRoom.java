package medicare.reception;

import java.time.LocalDateTime;
import medicare.dsa.IndexedPriorityQueue;
import medicare.dsa.MinHeap;

/**
 * Mỗi khoa của mỗi viện có một hàng đợi riêng. Reception cấp số thứ tự chung để so sánh khi chuyển khoa.
 */
public final class WaitingRoom {
    // Mức 1 cảnh báo ngay. Các mức sau chờ 5, 15, 30 và 60 phút. Ô số 0 không dùng.
    private static final int[] WARNING_MINUTES = {0, 0, 5, 15, 30, 60};
    private final IndexedPriorityQueue<Ticket> queue = new IndexedPriorityQueue<>();

    /**
     * joined là lúc vào hàng. levelSince là lúc bắt đầu chờ ở mức hiện tại.
     * Ví dụ vào lúc 8 giờ, nâng mức lúc 8 giờ 10 thì thời gian chờ tổng vẫn tính từ 8 giờ.
     */
    public record Ticket(int id, int priority, LocalDateTime joined, LocalDateTime levelSince,
                         long sequence) implements IndexedPriorityQueue.Key<Ticket> {
        public Ticket {
            if (id < 1 || priority < 1 || priority > 5 || joined == null || levelSince == null
                    || levelSince.isBefore(joined) || sequence < 0) {
                throw new IllegalArgumentException("Invalid queue ticket");
            }
        }

        /**
         * Số mức càng nhỏ càng khẩn. Cùng mức thì ai vào mức đó trước được gọi trước.
         * Nếu cùng giây, dùng số thứ tự rồi đến mã lượt để luôn có kết quả xác định.
         */
        @Override public int compareTo(Ticket other) {
            int result = Integer.compare(priority, other.priority);
            if (result == 0) result = levelSince.compareTo(other.levelSince);
            if (result == 0) result = Long.compare(sequence, other.sequence);
            return result == 0 ? Integer.compare(id, other.id) : result;
        }

        // Cảnh báo chỉ đổi cách hiển thị. Nhân viên mới quyết định có đổi mức hay không.
        public boolean warning(LocalDateTime now) {
            return !now.isBefore(warningAt());
        }
        public LocalDateTime warningAt() {
            return levelSince.plusMinutes(WARNING_MINUTES[priority]);
        }
    }

    public int size() { return queue.size(); }
    // Phiếu đầu hàng thực tế, độc lập với bộ lọc hiển thị trên màn hình.
    public Ticket next() { return queue.peek(); }
    public Ticket find(int visitId) { return queue.find(visitId); }
    public Ticket remove(int visitId) { return queue.remove(visitId); }
    public void add(Ticket ticket) { queue.add(ticket); }

    public void enter(int visitId, int priority, LocalDateTime now, long sequence) {
        add(new Ticket(visitId, priority, now, now, sequence));
    }

    /** Chỉ đặt lại thời điểm xét thứ tự khi mức thực sự thay đổi. Giữ nguyên giờ vào hàng ban đầu. */
    public void changeLevel(int visitId, int priority, LocalDateTime now, long sequence) {
        Ticket original = find(visitId);
        if (original == null || now.isBefore(original.levelSince())) {
            throw new IllegalArgumentException("Visit missing or time moved backwards");
        }
        if (priority != original.priority()) {
            queue.update(new Ticket(visitId, priority, original.joined(), now, sequence));
        }
    }

    /**
     * Chuyển nguyên phiếu khi sửa nhầm khoa hoặc chuyển viện trước khám. Chuyển sau khám sẽ tạo phiếu
     * mới bằng enter.
     */
    public void transferTo(WaitingRoom target, int visitId) {
        Ticket ticket = find(visitId);
        if (ticket == null) throw new IllegalArgumentException("No waiting visit");
        target.add(ticket);
        remove(visitId);
    }

    /**
     * Lấy lần lượt từ bản sao của heap để hiển thị đúng thứ tự mà không làm mất bệnh nhân trong hàng đợi thật.
     */
    public Ticket[] ordered() {
        MinHeap<Ticket> copy = new MinHeap<>();
        for (int i = 0; i < size(); i++) copy.add(queue.at(i));
        // Lấy n lần từ heap sao chép mất O(n log n) và cần O(n) bộ nhớ phụ.
        Ticket[] result = new Ticket[size()];
        for (int i = 0; i < result.length; i++) result[i] = copy.poll();
        return result;
    }
}
