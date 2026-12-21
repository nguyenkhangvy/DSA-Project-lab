package medicare.dsa;

/** Cây nhị phân lưu trong mảng. Mỗi nút không lớn hơn các con nên phần tử nhỏ nhất luôn nằm ở gốc. */
public final class MinHeap<T extends Comparable<T>> {
    private final DynamicArray<T> data = new DynamicArray<>();

    public int size() { return data.size(); }
    public boolean isEmpty() { return size() == 0; }
    public T get(int index) { return data.get(index); }
    /** Xem phần tử nhỏ nhất mà chưa xóa. Ví dụ xem thời điểm xuất viện gần nhất. */
    public T peek() { return isEmpty() ? null : get(0); }

    /** Thêm ở cuối rồi tìm vị trí thích hợp trên đường lên gốc. Có tối đa O(log n) tầng. */
    public void add(T item) {
        if (item == null) throw new IllegalArgumentException("Missing item");
        int i = size();
        data.add(item);
        while (i > 0) {
            // Mảng bắt đầu từ 0. Ví dụ hai ô con 3 và 4 đều có cha ở ô 1.
            int parent = (i - 1) / 2;
            if (get(parent).compareTo(item) <= 0) break;
            // Dời cha xuống ô trống. Giữ item trong biến riêng để chỉ ghi một lần ở cuối.
            data.set(i, get(parent));
            i = parent;
        }
        data.set(i, item);
    }

    /** Lấy và xóa phần tử nhỏ nhất. Dùng phần tử cuối thay gốc rồi đưa xuống đúng tầng trong O(log n). */
    public T poll() {
        if (isEmpty()) return null;
        T first = get(0);
        T last = data.remove(size() - 1);
        // Heap ban đầu chỉ có một phần tử nên không còn gì để đưa xuống.
        if (isEmpty()) return first;
        int i = 0;
        // Từ ô size / 2 trở đi là lá. Chỉ các nút trước mốc này mới có con để so sánh.
        while (i < size() / 2) {
            // Con trái ở 2*i + 1. Nếu có con phải nhỏ hơn thì chọn con phải.
            int child = 2 * i + 1;
            if (child + 1 < size() && get(child + 1).compareTo(get(child)) < 0) child++;
            if (last.compareTo(get(child)) <= 0) break;
            data.set(i, get(child));
            i = child;
        }
        data.set(i, last);
        return first;
    }
}
