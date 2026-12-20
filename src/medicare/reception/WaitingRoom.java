package medicare.reception;

import java.time.LocalDateTime;
import medicare.dsa.IndexedPriorityQueue;
import medicare.dsa.MinHeap;

/** One per hospital and department. Sequence values come from the shared reception service. */
public final class WaitingRoom {
    private static final int[] WARNING_MINUTES = {0, 0, 5, 15, 30, 60};
    private final IndexedPriorityQueue<Ticket> queue = new IndexedPriorityQueue<>();

    public record Ticket(int id, int priority, LocalDateTime joined, LocalDateTime levelSince,
                         long sequence) implements IndexedPriorityQueue.Key<Ticket> {
        public Ticket {
            if (id < 1 || priority < 1 || priority > 5 || joined == null || levelSince == null
                    || levelSince.isBefore(joined) || sequence < 0) {
                throw new IllegalArgumentException("Invalid queue ticket");
            }
        }

        @Override public int compareTo(Ticket other) {
            int result = Integer.compare(priority, other.priority);
            if (result == 0) result = levelSince.compareTo(other.levelSince);
            if (result == 0) result = Long.compare(sequence, other.sequence);
            return result == 0 ? Integer.compare(id, other.id) : result;
        }

        public boolean warning(LocalDateTime now) {
            return !now.isBefore(levelSince.plusMinutes(WARNING_MINUTES[priority]));
        }
    }

    public int size() { return queue.size(); }
    public Ticket next() { return queue.peek(); }
    public Ticket find(int visitId) { return queue.find(visitId); }
    public Ticket remove(int visitId) { return queue.remove(visitId); }
    public void add(Ticket ticket) { queue.add(ticket); }

    public void enter(int visitId, int priority, LocalDateTime now, long sequence) {
        add(new Ticket(visitId, priority, now, now, sequence));
    }

    public void changeLevel(int visitId, int priority, LocalDateTime now, long sequence) {
        Ticket original = find(visitId);
        if (original == null || now.isBefore(original.levelSince())) {
            throw new IllegalArgumentException("Visit missing or time moved backwards");
        }
        if (priority != original.priority()) {
            queue.update(new Ticket(visitId, priority, original.joined(), now, sequence));
        }
    }

    /** Wrong department or shortage before examination. A referral uses enter instead. */
    public void transferTo(WaitingRoom target, int visitId) {
        Ticket ticket = find(visitId);
        if (ticket == null) throw new IllegalArgumentException("No waiting visit");
        target.add(ticket);
        remove(visitId);
    }

    /** A sorted display snapshot. Reading the heap array directly would show siblings out of order. */
    public Ticket[] ordered() {
        MinHeap<Ticket> copy = new MinHeap<>();
        for (int i = 0; i < size(); i++) copy.add(queue.at(i));
        Ticket[] result = new Ticket[size()];
        for (int i = 0; i < result.length; i++) result[i] = copy.poll();
        return result;
    }
}
