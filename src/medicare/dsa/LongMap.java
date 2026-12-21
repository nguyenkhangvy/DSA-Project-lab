package medicare.dsa;

/** Bảng băm xử lý va chạm bằng danh sách liên kết. Giá trị null có nghĩa là không tìm thấy khóa. */
public final class LongMap<V> {
    private static final class Node<V> {
        final long key;
        V value;
        Node<V> next;

        Node(long key, V value, Node<V> next) {
            this.key = key;
            this.value = value;
            this.next = next;
        }
    }

    @SuppressWarnings("unchecked")
    private Node<V>[] buckets = (Node<V>[]) new Node<?>[16];
    private int size;

    public int size() { return size; }

    // Trộn hai nửa của khóa 64 bit. Số ngăn luôn là lũy thừa của 2 nên có thể dùng mặt nạ bit để chọn ngăn.
    private int index(long key) {
        int h = (int) (key ^ (key >>> 32));
        return (h ^ (h >>> 16)) & (buckets.length - 1);
    }

    /** Chỉ duyệt chuỗi trong ngăn của khóa. Trung bình O(1) nếu khóa phân bố đều, xấu nhất O(n). */
    public V get(long key) {
        for (Node<V> n = buckets[index(key)]; n != null; n = n.next) {
            if (n.key == key) return n.value;
        }
        return null;
    }

    /** Khóa đã có thì thay giá trị. Khi nhiều khóa rơi vào cùng ngăn, nối nút mới vào đầu chuỗi. */
    public void put(long key, V value) {
        if (value == null) throw new IllegalArgumentException("Null value");
        int i = index(key);
        for (Node<V> n = buckets[i]; n != null; n = n.next) {
            if (n.key == key) {
                n.value = value;
                return;
            }
        }
        buckets[i] = new Node<>(key, value, buckets[i]);
        // Khi số khóa vượt 75% số ngăn, tăng số ngăn để hạn chế chuỗi va chạm dài.
        if (++size > buckets.length * 3 / 4) grow();
    }

    @SuppressWarnings("unchecked")
    // Đổi kích thước làm thay đổi kết quả index, vì thế phải tính lại vị trí từng nút.
    private void grow() {
        Node<V>[] old = buckets;
        buckets = (Node<V>[]) new Node<?>[old.length * 2];
        for (Node<V> head : old) {
            while (head != null) {
                // Giữ đường tới nút kế tiếp của chuỗi cũ trước khi nối head vào chuỗi mới.
                Node<V> next = head.next;
                int i = index(head.key);
                head.next = buckets[i];
                buckets[i] = head;
                head = next;
            }
        }
    }

    /** Nối nút trước với nút sau để bỏ khóa. Nếu xóa ngay đầu chuỗi thì đổi đầu ngăn. */
    public V remove(long key) {
        int i = index(key);
        Node<V> previous = null;
        for (Node<V> n = buckets[i]; n != null; n = n.next) {
            if (n.key == key) {
                if (previous == null) buckets[i] = n.next;
                else previous.next = n.next;
                size--;
                return n.value;
            }
            previous = n;
        }
        return null;
    }
}
