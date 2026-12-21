package medicare.dsa;

/**
 * Hàng đợi vào trước ra trước bằng danh sách liên kết đơn. Dùng cho giường trống và cho các đỉnh chờ
 * duyệt trong BFS. Thêm cuối và lấy đầu đều O(1) vì giữ cả hai đầu của chuỗi.
 */
public final class FifoQueue<T> {
    private static final class Node<T> {
        final T value;
        Node<T> next;

        Node(T value) { this.value = value; }
    }

    private Node<T> head;
    private Node<T> tail;
    private int size;

    public int size() { return size; }
    public boolean isEmpty() { return size == 0; }
    public T peek() { return head == null ? null : head.value; }

    public void add(T value) {
        if (value == null) throw new IllegalArgumentException("Missing value");
        Node<T> node = new Node<>(value);
        if (tail == null) head = node;
        else tail.next = node;
        tail = node;
        size++;
    }

    /** Lấy phần tử vào sớm nhất. Khi hàng vừa rỗng phải xóa cả tail để lần thêm sau bắt đầu chuỗi mới. */
    public T poll() {
        if (head == null) return null;
        T value = head.value;
        head = head.next;
        if (head == null) tail = null;
        size--;
        return value;
    }

    /** Chép theo thứ tự lấy ra để lưu trạng thái mà không làm mất hàng đợi thật. */
    public DynamicArray<T> toArray() {
        DynamicArray<T> result = new DynamicArray<>();
        for (Node<T> n = head; n != null; n = n.next) result.add(n.value);
        return result;
    }
}
