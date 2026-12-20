package medicare.dsa;

/** Contiguous storage with geometric growth. */
public final class DynamicArray<T> {
    private Object[] data = new Object[8];
    private int size;

    public int size() { return size; }

    public void add(T value) {
        if (size == data.length) {
            Object[] larger = new Object[size * 2];
            for (int i = 0; i < size; i++) larger[i] = data[i];
            data = larger;
        }
        data[size++] = value;
    }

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

    public T remove(int i) {
        T item = get(i);
        for (int j = i + 1; j < size; j++) data[j - 1] = data[j];
        data[--size] = null;
        return item;
    }
}
