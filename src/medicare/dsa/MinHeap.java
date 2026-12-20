package medicare.dsa;

/** Array order is heap order. Only the root is guaranteed to be the minimum. */
public final class MinHeap<T extends Comparable<T>> {
    private final DynamicArray<T> data = new DynamicArray<>();

    public int size() { return data.size(); }
    public boolean isEmpty() { return size() == 0; }
    public T get(int index) { return data.get(index); }
    public T peek() { return isEmpty() ? null : get(0); }

    public void add(T item) {
        if (item == null) throw new IllegalArgumentException("Missing item");
        int i = size();
        data.add(item);
        while (i > 0) {
            int parent = (i - 1) / 2;
            if (get(parent).compareTo(item) <= 0) break;
            data.set(i, get(parent));
            i = parent;
        }
        data.set(i, item);
    }

    public T poll() {
        if (isEmpty()) return null;
        T first = get(0);
        T last = data.remove(size() - 1);
        if (isEmpty()) return first;
        int i = 0;
        while (i < size() / 2) {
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
