package medicare.dsa;

/** A min heap plus an ID-to-index hash table for arbitrary deletion and key changes. */
public final class IndexedPriorityQueue<T extends IndexedPriorityQueue.Key<T>> {
    public interface Key<T> extends Comparable<T> {
        int id();
    }

    private final DynamicArray<T> heap = new DynamicArray<>();
    private final LongMap<Integer> positions = new LongMap<>();

    public int size() { return heap.size(); }
    public T peek() { return size() == 0 ? null : heap.get(0); }
    public T at(int index) { return heap.get(index); }

    public T find(int id) {
        Integer i = positions.get(id);
        return i == null ? null : heap.get(i);
    }

    public void add(T item) {
        if (find(item.id()) != null) throw new IllegalArgumentException("Duplicate ID");
        heap.add(item);
        repair(size() - 1);
    }

    public void update(T item) {
        Integer i = positions.get(item.id());
        if (i == null) throw new IllegalArgumentException("Unknown ID");
        heap.set(i, item);
        repair(i);
    }

    public T remove(int id) {
        Integer i = positions.remove(id);
        if (i == null) return null;
        T removed = heap.get(i);
        T tail = heap.remove(size() - 1);
        if (i < size()) {
            heap.set(i, tail);
            repair(i);
        }
        return removed;
    }

    private void place(int i, T item) {
        heap.set(i, item);
        positions.put(item.id(), i);
    }

    private void repair(int i) {
        T item = heap.get(i);
        while (i > 0) {
            int parent = (i - 1) / 2;
            if (heap.get(parent).compareTo(item) <= 0) break;
            place(i, heap.get(parent));
            i = parent;
        }
        while (i < size() / 2) {
            int child = 2 * i + 1;
            if (child + 1 < size() && heap.get(child + 1).compareTo(heap.get(child)) < 0) child++;
            if (item.compareTo(heap.get(child)) <= 0) break;
            place(i, heap.get(child));
            i = child;
        }
        place(i, item);
    }
}
