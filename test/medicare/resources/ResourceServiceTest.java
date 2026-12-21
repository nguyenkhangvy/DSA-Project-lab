package medicare.resources;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;

import medicare.resources.ResourceService.Batch;
import medicare.resources.ResourceService.Discharge;
import medicare.resources.ResourceService.Disease;
import medicare.resources.ResourceService.Item;
import medicare.resources.ResourceService.Waiting;

/** Kiểm tra danh mục, cấp phát thuốc, viện trợ, giường và khôi phục dữ liệu của phân hệ tài nguyên. */
public final class ResourceServiceTest {
    private static final LocalDate D0 = LocalDate.of(2026, 12, 20);
    private static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 20, 8, 0);

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    private static void throwsIae(Runnable r, String what) {
        try {
            r.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Expected IllegalArgumentException: " + what);
    }

    public static void main(String[] args) throws IOException {
        catalog();
        receiveMergeAndExpiry();
        atomicShortage();
        transferPreservesExpiry();
        bedsAndQueue();
        jumpAcrossDays();
        removeWaitingAndDuplicates();
        roundTrip();
        System.out.println("ResourceServiceTest OK");
    }

    static void catalog() {
        ResourceService s = new ResourceService();
        for (int dep = 1; dep <= 5; dep++) {
            Disease[] list = s.diseases(dep);
            check(list.length == 5, "five diseases");
            boolean out = false, in = false;
            for (int i = 0; i < 5; i++) {
                check(list[i].id() == (dep - 1) * 5 + i + 1, "disease id");
                check(list[i].items().length > 0, "prescription present");
                if (list[i].stayDays() == 0) out = true; else in = true;
                for (Item it : list[i].items()) {
                    check(it.quantity() > 0, "positive item");
                    check(s.medicineName(it.medicineId()).length() > 0, "medicine exists");
                }
            }
            check(out && in, "outpatient and inpatient per department");
        }
        check(s.medicineName(1).equals("Febrinol"), "name");
        check(s.medicineId("febrinol") == 1 && s.medicineId("none") == 0, "id by name");
        check(s.disease(1).items()[0].quantity() == 20, "demo disease needs 20 units");
        // Thử sửa bản sao để kiểm tra dữ liệu gốc có được bảo vệ không.
        s.diseases(1)[0].items()[0] = null;
        check(s.diseases(1)[0].items()[0] != null, "catalog immutable");
        throwsIae(() -> s.diseases(0), "department 0");
        throwsIae(() -> s.medicineName(31), "medicine 31");
        for (int h = 1; h <= 5; h++)
            for (int m = 1; m <= 30; m++) check(s.stock(h, m, D0) == 0, "empty inventory");
    }

    static void receiveMergeAndExpiry() {
        ResourceService s = new ResourceService();
        s.receive(1, 1, 5, D0.plusDays(10));
        s.receive(1, 1, 7, D0.plusDays(10));
        s.receive(1, 1, 4, D0.minusDays(1));
        s.receive(1, 1, 3, D0);
        Batch[] b = s.batches(1, 1);
        check(b.length == 3, "same expiry merged");
        check(b[0].expiry().equals(D0.minusDays(1)) && b[2].quantity() == 12, "FEFO view");
        check(s.stock(1, 1, D0) == 15, "expired excluded, printed date usable");
        check(s.stock(1, 1, D0.plusDays(1)) == 12, "after printed date");
        check(s.stock(2, 1, D0) == 0, "hospital isolation");
        throwsIae(() -> s.receive(1, 1, 0, D0), "zero quantity");
        throwsIae(() -> s.receive(1, 1, -3, D0), "negative quantity");
        throwsIae(() -> s.receive(6, 1, 1, D0), "hospital 6");
        throwsIae(() -> s.receive(1, 1, 1, null), "null expiry");
        // Bỏ thuốc đã hết hạn rồi ưu tiên cấp nhóm còn dùng được có hạn gần nhất.
        check(s.dispense(1, new Item[] {new Item(1, 4)}, D0), "dispense");
        b = s.batches(1, 1);
        check(b.length == 1 && b[0].quantity() == 11, "earliest usable lot (3) fully used, then 1 from next");
        check(s.discarded(1, 1) == 4, "expired lot discarded");
    }

    static void atomicShortage() {
        ResourceService s = new ResourceService();
        s.receive(1, 1, 12, D0.plusDays(30));
        s.receive(1, 2, 50, D0.plusDays(30));
        Item[] rx = {new Item(2, 5), new Item(1, 20)};
        check(!s.dispense(1, rx, D0), "short of medicine 1");
        check(s.stock(1, 1, D0) == 12 && s.stock(1, 2, D0) == 50, "no partial deduction");
        // Cộng các dòng cùng loại thuốc trước khi kiểm tra tồn kho.
        check(!s.dispense(1, new Item[] {new Item(1, 7), new Item(1, 7)}, D0), "summed lines short");
        check(s.stock(1, 1, D0) == 12, "still intact");
        throwsIae(() -> s.dispense(1, new Item[] {new Item(1, 0)}, D0), "zero item");
        throwsIae(() -> s.dispense(1, new Item[] {new Item(99, 1)}, D0), "unknown medicine");
        check(s.dispense(1, new Item[0], D0), "empty prescription");
        // Viện 2 chỉ gửi đúng 8 đơn vị còn thiếu.
        s.receive(2, 1, 30, D0.plusDays(5));
        check(s.transfer(2, 1, 1, 8, D0), "aid transfer");
        check(s.dispense(1, rx, D0), "retry succeeds");
        check(s.stock(1, 1, D0) == 0 && s.stock(1, 2, D0) == 45 && s.stock(2, 1, D0) == 22, "conservation");
    }

    static void transferPreservesExpiry() {
        ResourceService s = new ResourceService();
        s.receive(3, 7, 5, D0.minusDays(2));   // Thuốc quá hạn nên không tính vào số lượng dùng được.
        s.receive(3, 7, 4, D0.plusDays(3));
        s.receive(3, 7, 10, D0.plusDays(9));
        s.receive(5, 7, 2, D0.plusDays(9));
        check(!s.transfer(3, 5, 7, 15, D0), "expired units cannot be transferred");
        check(s.stock(3, 7, D0) == 14 && s.batches(3, 7).length == 3, "failed transfer has no effect");
        check(s.transfer(3, 5, 7, 6, D0), "transfer 6");
        Batch[] target = s.batches(5, 7);
        check(target.length == 2, "target lots");
        check(target[0].expiry().equals(D0.plusDays(3)) && target[0].quantity() == 4, "earliest lot moved first");
        check(target[1].expiry().equals(D0.plusDays(9)) && target[1].quantity() == 4, "merged with same expiry");
        check(s.stock(3, 7, D0) == 8 && s.discarded(3, 7) == 5, "source FEFO and discard");
        throwsIae(() -> s.transfer(3, 3, 7, 1, D0), "same hospital");
        throwsIae(() -> s.transfer(3, 5, 7, 0, D0), "zero transfer");
    }

    static void bedsAndQueue() {
        ResourceService s = new ResourceService();
        check(s.freeBeds(1) == 30, "30 beds");
        for (int v = 1; v <= 30; v++) check(s.admit(1, v, 3, 2, T0) == v, "lowest free bed");
        check(s.freeBeds(1) == 0 && s.freeBeds(2) == 30, "full, other hospital untouched");
        check(s.admit(1, 31, 3, 1, T0.plusHours(1)) == 0, "31st patient queued");
        check(s.admit(1, 32, 3, 1, T0.plusHours(1)) == 0, "same priority queued later");
        check(s.admit(1, 33, 1, 1, T0.plusHours(2)) == 0, "critical queued");
        Waiting[] q = s.waiting(1);
        check(q.length == 3 && q[0].visitId() == 33 && q[1].visitId() == 31 && q[2].visitId() == 32,
              "priority, then request time, then sequence");
        throwsIae(() -> s.admit(1, 40, 0, 1, T0.plusHours(2)), "bad priority");
        throwsIae(() -> s.admit(1, 40, 3, 0, T0.plusHours(2)), "outpatient not admitted");
        throwsIae(() -> s.admit(1, 40, 3, 1, T0), "time behind processed time");
        // Sau hai ngày, 30 giường được giải phóng theo thứ tự. Ba người đang chờ nhận giường 1 đến 3.
        Discharge[] d = s.advanceTo(T0.plusDays(2));
        check(d.length == 30, "all discharged");
        for (int i = 0; i < 30; i++) check(d[i].bed() == i + 1 && d[i].at().equals(T0.plusDays(2)), "bed order at same instant");
        check(s.occupant(1, 1) == 33 && s.occupant(1, 2) == 31 && s.occupant(1, 3) == 32, "queue fills freed beds");
        check(s.admittedAt(1, 1).equals(T0.plusDays(2)), "stay starts on allocation");
        check(s.dueAt(1, 1).equals(T0.plusDays(3)), "due = allocation + stay");
        check(s.takeAllocations().length == 3 && s.takeAllocations().length == 0, "allocation log drains");
        check(s.advanceTo(T0.plusDays(2)).length == 0, "same timestamp repeated is safe");
    }

    static void jumpAcrossDays() {
        ResourceService s = new ResourceService();
        for (int v = 1; v <= 30; v++) s.admit(2, v, 5, 1 + (v % 2), T0); // Lượt lẻ nằm hai ngày, lượt chẵn nằm một ngày.
        s.admit(2, 100, 2, 2, T0.plusHours(3));
        s.admit(2, 101, 2, 3, T0.plusHours(4));
        s.admit(2, 102, 4, 1, T0.plusHours(5));
        // Nhảy 10 ngày để kiểm tra nhiều đợt cấp lại giường liên tiếp.
        Discharge[] d = s.advanceTo(T0.plusDays(10));
        check(d.length == 33, "every case discharged, including cascades: " + d.length);
        for (int i = 1; i < d.length; i++) check(!d[i].at().isBefore(d[i - 1].at()), "chronological");
        // Lượt 100 nhận giường 2 sau một ngày và rời giường sau ba ngày tính từ mốc ban đầu.
        int idx100 = -1, idx101 = -1, idx102 = -1;
        for (int i = 0; i < d.length; i++) {
            if (d[i].visitId() == 100) idx100 = i;
            if (d[i].visitId() == 101) idx101 = i;
            if (d[i].visitId() == 102) idx102 = i;
        }
        check(d[idx100].bed() == 2 && d[idx100].at().equals(T0.plusDays(3)), "cascade 100");
        check(d[idx101].bed() == 4 && d[idx101].at().equals(T0.plusDays(4)), "cascade 101");
        check(d[idx102].bed() == 6 && d[idx102].at().equals(T0.plusDays(2)), "cascade 102");
        check(s.freeBeds(2) == 30 && s.waitingCount(2) == 0, "ward empty");
        check(s.advanceTo(T0.plusDays(10)).length == 0, "repeat is idempotent");
        // Đổi ngày phải loại thuốc hết hạn.
        s.receive(2, 3, 9, T0.toLocalDate().plusDays(11));
        s.advanceTo(T0.plusDays(12));
        check(s.stock(2, 3, T0.toLocalDate().plusDays(12)) == 0 && s.discarded(2, 3) == 9, "expired on jump");
    }

    static void removeWaitingAndDuplicates() {
        ResourceService s = new ResourceService();
        for (int v = 1; v <= 30; v++) s.admit(4, v, 3, 5, T0);
        check(s.admit(4, 5, 3, 5, T0) == 5, "re-admit returns same bed");
        check(s.freeBeds(4) == 0, "no duplicate");
        check(s.admit(4, 50, 2, 2, T0) == 0 && s.admit(4, 51, 2, 2, T0) == 0, "queued");
        check(s.admit(4, 50, 2, 2, T0) == 0 && s.waitingCount(4) == 2, "no duplicate queue entry");
        throwsIae(() -> s.admit(3, 50, 2, 2, T0), "already queued elsewhere");
        check(s.removeWaiting(4, 50), "remove for transfer");
        check(!s.removeWaiting(4, 50), "already removed");
        check(s.waitingCount(4) == 1 && s.waiting(4)[0].visitId() == 51, "remaining");
        check(s.admit(3, 50, 2, 2, T0) == 1, "admitted at destination");
    }

    static void roundTrip() throws IOException {
        ResourceService s = new ResourceService();
        s.receive(1, 1, 12, D0.plusDays(30));
        s.receive(1, 1, 3, D0.plusDays(2));
        s.receive(5, 30, 7, D0.minusDays(1));
        for (int v = 1; v <= 30; v++) s.admit(1, v, 4, 1 + v % 3, T0);
        s.admit(1, 41, 2, 2, T0.plusHours(1));
        s.admit(1, 42, 2, 2, T0.plusHours(1));
        s.admit(1, 43, 5, 1, T0.plusHours(1));
        s.advanceTo(T0.plusHours(2));
        s.dispense(5, new Item[0], D0);

        ResourceService r = reload(s);
        check(r.stock(1, 1, D0) == 15 && r.batches(1, 1).length == 2, "inventory restored");
        check(r.discarded(5, 30) == 7, "discard counter restored");
        for (int b = 1; b <= 30; b++) {
            check(r.occupant(1, b) == s.occupant(1, b), "bed occupant");
            check(r.dueAt(1, b).equals(s.dueAt(1, b)), "due restored");
        }
        Waiting[] a = s.waiting(1), b = r.waiting(1);
        check(a.length == b.length, "waiting size");
        for (int i = 0; i < a.length; i++) check(a[i].equals(b[i]), "waiting order");
        // Sau khi dựng lại heap sự kiện, hai bản phải tiếp tục cho kết quả giống nhau.
        Discharge[] x = s.advanceTo(T0.plusDays(8)), y = r.advanceTo(T0.plusDays(8));
        check(x.length == y.length && x.length == 33, "same future: " + x.length);
        for (int i = 0; i < x.length; i++) check(x[i].equals(y[i]), "same discharge " + i);
        throwsIae(() -> r.advanceTo(T0), "processed time restored");
        // Bản lưu lỗi không được làm đổi trạng thái hiện tại.
        try {
            r.readFrom(new DataInputStream(new ByteArrayInputStream(new byte[] {0, 0, 0, 1})));
            throw new AssertionError("corrupt accepted");
        } catch (IOException expected) {
            // Sau khi nhảy tám ngày, nhóm hết hạn ngày thứ hai đã bị loại, còn 12 đơn vị.
            check(r.stock(1, 1, D0) == 12 && r.discarded(1, 1) == 3, "state unchanged after failed load");
        }
    }

    static ResourceService reload(ResourceService s) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        s.writeTo(new DataOutputStream(bytes));
        ResourceService r = new ResourceService();
        r.receive(2, 2, 99, D0); // Dữ liệu này sẽ bị thay thế khi tải bản lưu.
        r.readFrom(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
        check(r.stock(2, 2, D0) == 0, "load replaces state");
        return r;
    }
}
