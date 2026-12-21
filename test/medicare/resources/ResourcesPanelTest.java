package medicare.resources;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Dựng bảng không mở cửa sổ. Kiểm tra việc hiển thị không sửa trạng thái kho và giường. */
public final class ResourcesPanelTest {
    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    public static void main(String[] args) {
        LocalDateTime now = LocalDateTime.of(2026, 12, 20, 9, 30);
        LocalDate day = now.toLocalDate();
        ResourceService s = new ResourceService();
        s.receive(1, 1, 12, day.plusDays(5));
        s.receive(1, 1, 3, day.plusDays(1));
        for (int v = 1; v <= 30; v++) s.admit(1, v, 3, 2, now);
        s.admit(1, 31, 2, 1, now);
        s.admit(1, 32, 5, 1, now);

        ResourcesPanel p = new ResourcesPanel(s);
        p.refresh(1, now);
        check(p.bedRows() == 30, "30 bed rows");
        check(p.waitingRows() == 2, "two waiting");
        check(((Integer) p.pharmacyCell(0, 2)) == 15, "usable stock shown");
        check(p.pharmacyCell(0, 5).equals(day.plusDays(1).toString()), "next expiry shown");
        check(p.summaryText().contains("Free beds 0/30") && p.summaryText().contains("Waiting for bed 2"), "summary");
        s.receive(1, 5, 4, day.plusDays(2));
        p.sortBy(1);
        check((Integer) p.pharmacyCell(0, 2) == 0 && (Integer) p.pharmacyCell(0, 0) == 2, "empty shelves first, by ID");
        check((Integer) p.pharmacyCell(28, 0) == 5 && (Integer) p.pharmacyCell(29, 0) == 1, "largest stock last");
        p.sortBy(2);
        check((Integer) p.pharmacyCell(0, 0) == 1 && (Integer) p.pharmacyCell(1, 0) == 5, "nearest expiry first");
        check((Integer) p.pharmacyCell(2, 0) == 2, "medicines without stock keep ID order");
        p.sortBy(0);
        check((Integer) p.pharmacyCell(0, 0) == 1 && (Integer) p.pharmacyCell(29, 0) == 30, "ID order restored");
        p.refresh(2, now);
        check(p.waitingRows() == 0 && p.summaryText().contains("Free beds 30/30"), "hospital isolation");
        check(s.freeBeds(1) == 0 && s.waitingCount(1) == 2 && s.stock(1, 1, day) == 15, "read-only");
        System.out.println("ResourcesPanelTest OK");
    }
}
