package medicare.reception;

import java.time.LocalDateTime;

/** Kiểm tra quy tắc gọi bệnh nhân và các mốc cảnh báo của hàng đợi. */
public final class WaitingRoomTest {
    public static void main(String[] args) {
        var t = LocalDateTime.of(2026, 12, 20, 8, 0);
        var a = new WaitingRoom();
        var b = new WaitingRoom();
        a.enter(1, 5, t, 1);
        a.enter(2, 2, t.plusMinutes(50), 2);
        a.changeLevel(1, 2, t.plusHours(1), 3);
        assert a.next().id() == 2;
        a.changeLevel(2, 2, t.plusHours(2), 4);
        assert a.next().id() == 2;
        assert !a.next().warning(t.plusMinutes(54));
        assert a.next().warning(t.plusMinutes(55));
        a.transferTo(b, 2);
        assert b.next().joined().equals(t.plusMinutes(50));
        assert a.size() == 1 && a.next().id() == 1;
        b.remove(2);
        a.enter(2, 2, t.plusHours(3), 5);
        assert a.remove(1).id() == 1;
        assert a.next().id() == 2;

        var room = new WaitingRoom();
        for (int i = 500; i > 0; i--) room.enter(i, i % 5 + 1, t, i);
        for (int i = 1; i <= 500; i += 3) room.changeLevel(i, 1, t.plusMinutes(1), i + 500);
        for (int i = 1; i <= 500; i += 7) assert room.remove(i).id() == i;
        var snapshot = room.ordered();
        assert snapshot.length == 428;
        for (int i = 0; i < snapshot.length; i++) {
            if (i > 0) assert snapshot[i - 1].compareTo(snapshot[i]) < 0;
            assert room.next().equals(snapshot[i]);
            assert room.remove(snapshot[i].id()).equals(snapshot[i]);
        }
        assert room.next() == null;
    }
}
