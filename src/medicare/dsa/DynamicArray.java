package medicare.dsa;

/** Mảng động lưu các phần tử liên tiếp. Khi đầy, tăng gấp đôi dung lượng để giảm số lần phải sao chép. */
public final class DynamicArray<T> {
    // Mảng thật có thể còn chỗ trống. size chỉ đếm các ô đang chứa phần tử.
    private Object[] data = new Object[8];
    private int size;

    public int size() { return size; }

    /** Thêm cuối mảng tốn O(1) trung bình phân bổ. Riêng lần nới mảng cần sao chép n phần tử. */
    public void add(T value) {
        if (size == data.length) {
            Object[] larger = new Object[size * 2];
            for (int i = 0; i < size; i++) larger[i] = data[i];
            data = larger;
        }
        data[size++] = value;
    }

    // Dù mảng còn chỗ, chỉ các vị trí từ 0 đến size - 1 mới có dữ liệu hợp lệ.
    private void check(int i) {
        if (i < 0 || i >= size) throw new IndexOutOfBoundsException(i);
    }

    @SuppressWarnings("unchecked")
    public T get(int i) {
        check(i);
        return (T) data[i];
    }

    public void set(int i, T value) {
        check(i);
        data[i] = value;
    }

    /**
     * Giữ giá trị để trả về rồi dồn các phần tử bên phải sang trái.
     * Xóa cuối như trong MinHeap mất O(1). Xóa đầu mảng mất O(n).
     */
    public T remove(int i) {
        T item = get(i);
        for (int j = i + 1; j < size; j++) data[j - 1] = data[j];
        // Xóa tham chiếu ở ô cuối cũ để Java có thể thu hồi đối tượng khi không còn nơi nào dùng.
        data[--size] = null;
        return item;
    }
}
