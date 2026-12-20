package medicare.dsa;

/** Separate chaining. Null values are reserved for missing keys. */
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

    private int index(long key) {
        int h = (int) (key ^ (key >>> 32));
        return (h ^ (h >>> 16)) & (buckets.length - 1);
    }

    public V get(long key) {
        for (Node<V> n = buckets[index(key)]; n != null; n = n.next) {
            if (n.key == key) return n.value;
        }
        return null;
    }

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
        if (++size > buckets.length * 3 / 4) grow();
    }

    @SuppressWarnings("unchecked")
    private void grow() {
        Node<V>[] old = buckets;
        buckets = (Node<V>[]) new Node<?>[old.length * 2];
        for (Node<V> head : old) {
            while (head != null) {
                Node<V> next = head.next;
                int i = index(head.key);
                head.next = buckets[i];
                buckets[i] = head;
                head = next;
            }
        }
    }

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
