package medicare.dsa;

/**
 * Kiểm tra heap rỗng, giá trị trùng và thứ tự khi lấy hết phần tử. Kiểm tra thêm phép xóa ở giữa mảng động.
 */
public final class HeapTest {
    public static void main(String[] args) {
        MinHeap<Integer> heap = new MinHeap<>();
        assert heap.poll() == null;
        for (int i = 999; i >= 0; i--) heap.add(i / 2);
        for (int i = 0; i < 1000; i++) {
            assert heap.peek() == i / 2;
            assert heap.poll() == i / 2;
        }
        assert heap.isEmpty();
        DynamicArray<Integer> a = new DynamicArray<>();
        for (int i = 0; i < 50; i++) a.add(i);
        assert a.remove(8) == 8;
        assert a.get(8) == 9 && a.size() == 49;
    }
}
