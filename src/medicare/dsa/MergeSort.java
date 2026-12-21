package medicare.dsa;

/**
 * Sắp xếp trộn ổn định. Hai phần tử bằng nhau giữ nguyên thứ tự ban đầu, nhờ vậy lịch sử sắp theo bệnh
 * nhân vẫn giữ sự kiện mới trước sự kiện cũ.
 */
public final class MergeSort {
    /** Trả true khi a phải đứng trước b. Trả false nếu bằng nhau để giữ tính ổn định. */
    public interface Order<T> {
        boolean before(T a, T b);
    }

    private MergeSort() {}

    /**
     * Chép ra mảng làm việc, sắp xếp rồi ghi lại. Số tầng chia đôi luôn là O(log n), mỗi tầng trộn n phần
     * tử nên mọi trường hợp đều O(n log n). Cần thêm O(n) bộ nhớ.
     */
    public static <T> void sort(DynamicArray<T> items, Order<T> order) {
        if (items == null || order == null) throw new IllegalArgumentException("Missing items or order");
        Object[] data = new Object[items.size()];
        for (int i = 0; i < data.length; i++) data[i] = items.get(i);
        split(data, new Object[data.length], 0, data.length, order);
        for (int i = 0; i < data.length; i++) {
            @SuppressWarnings("unchecked") T value = (T) data[i];
            items.set(i, value);
        }
    }

    // Xử lý đoạn [from, to). Đoạn có 0 hoặc 1 phần tử đã có thứ tự nên dừng đệ quy.
    private static <T> void split(Object[] data, Object[] buffer, int from, int to, Order<T> order) {
        if (to - from < 2) return;
        int middle = from + (to - from) / 2;
        split(data, buffer, from, middle, order);
        split(data, buffer, middle, to, order);
        merge(data, buffer, from, middle, to, order);
    }

    /** Hai nửa đã có thứ tự. Mỗi lần so hai phần tử đầu rồi lấy phần tử phải đứng trước. */
    @SuppressWarnings("unchecked")
    private static <T> void merge(Object[] data, Object[] buffer, int from, int middle, int to, Order<T> order) {
        for (int i = from; i < to; i++) buffer[i] = data[i];
        int left = from;
        int right = middle;
        for (int i = from; i < to; i++) {
            // Chỉ lấy bên phải khi nó thật sự đứng trước. Nếu bằng nhau thì lấy bên trái để ổn định.
            boolean takeRight = left == middle
                    || right < to && order.before((T) buffer[right], (T) buffer[left]);
            data[i] = takeRight ? buffer[right++] : buffer[left++];
        }
    }
}
