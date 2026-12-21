package medicare.dsa;

/** Hàng đợi ưu tiên có chỉ mục. Min-heap chọn lượt tiếp theo, bảng băm tra vị trí của một lượt theo mã. */
public final class IndexedPriorityQueue<T extends IndexedPriorityQueue.Key<T>> {
    // Mỗi phiếu cần mã duy nhất để tra cứu và compareTo để quyết định phiếu nào được gọi trước.
    public interface Key<T> extends Comparable<T> {
        int id();
    }

    private final DynamicArray<T> heap = new DynamicArray<>();
    // Ví dụ positions.get(42) bằng 3 nghĩa là phiếu V42 đang ở ô heap[3], không phải đứng thứ tư khi gọi.
    private final LongMap<Integer> positions = new LongMap<>();

    public int size() { return heap.size(); }
    /** Xem lượt đầu trong O(1). Nếu chưa tìm được bác sĩ thì cứ để nguyên phiếu này trong hàng. */
    public T peek() { return size() == 0 ? null : heap.get(0); }
    public T at(int index) { return heap.get(index); }

    /** Tra mã lượt khám qua bảng băm để khỏi duyệt cả hàng đợi. */
    public T find(int id) {
        Integer i = positions.get(id);
        return i == null ? null : heap.get(i);
    }

    /** Thêm vào cuối cây rồi đưa phiếu lên đúng vị trí. repair cũng ghi nhận mã mới vào bảng băm. */
    public void add(T item) {
        if (find(item.id()) != null) throw new IllegalArgumentException("Duplicate ID");
        heap.add(item);
        repair(size() - 1);
    }

    /** Thay phiếu cùng mã khi đổi mức ưu tiên. Phiếu có thể phải đi lên hoặc đi xuống cây. */
    public void update(T item) {
        Integer i = positions.get(item.id());
        if (i == null) throw new IllegalArgumentException("Unknown ID");
        heap.set(i, item);
        repair(i);
    }

    /** Hủy hoặc chuyển khoa theo mã. Lấp ô trống bằng phần tử cuối để không phải dồn cả mảng. */
    public T remove(int id) {
        Integer i = positions.remove(id);
        if (i == null) return null;
        T removed = heap.get(i);
        T tail = heap.remove(size() - 1);
        // Nếu phiếu bị xóa vốn nằm cuối thì không còn ô trống nào cần sửa.
        if (i < size()) {
            heap.set(i, tail);
            repair(i);
        }
        return removed;
    }

    /**
     * Mỗi lần di chuyển một phiếu phải sửa cả vị trí trong bảng băm. Bỏ bước này có thể xóa nhầm lượt sau.
     */
    private void place(int i, T item) {
        heap.set(i, item);
        positions.put(item.id(), i);
    }

    /** Khôi phục quy tắc cha đứng trước con. Cây cao O(log n), mỗi lần tra bảng băm trung bình O(1). */
    private void repair(int i) {
        T item = heap.get(i);
        // Nếu phiếu cần gọi sớm hơn cha thì kéo cha xuống một tầng.
        while (i > 0) {
            int parent = (i - 1) / 2;
            if (heap.get(parent).compareTo(item) <= 0) break;
            place(i, heap.get(parent));
            i = parent;
        }
        // Nếu phiếu cần đi xuống, chọn con có ưu tiên cao hơn trong hai con để đưa lên.
        while (i < size() / 2) {
            int child = 2 * i + 1;
            if (child + 1 < size() && heap.get(child + 1).compareTo(heap.get(child)) < 0) child++;
            if (item.compareTo(heap.get(child)) <= 0) break;
            place(i, heap.get(child));
            i = child;
        }
        // Ghi phiếu vào ô cuối cùng, kể cả khi nó đứng yên và chưa từng có trong bảng băm.
        place(i, item);
    }
}
