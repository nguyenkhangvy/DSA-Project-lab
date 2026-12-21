package medicare.resources;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;

import medicare.resources.ResourceService.Allocation;
import medicare.resources.ResourceService.Batch;
import medicare.resources.ResourceService.Discharge;
import medicare.resources.ResourceService.Item;
import medicare.resources.ResourceService.Waiting;

/** Kiểm tra cấp lại thuốc, mốc hết hạn, nhảy thời gian dài và khôi phục giường sau khi mở lại. */
public final class ResourceRound2Test {
    private static final LocalDate D0 = LocalDate.of(2026, 12, 20);
    private static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 20, 8, 0);

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    public static void main(String[] args) throws IOException {
        retryAfterShortage();
        retryMultiItemOnlyDeficit();
        expiryBoundaries();
        bedsAfterMultiDayJump();
        admitBeforeAdvanceKeepsDischarges();
        crossHospitalChronology();
        checkpointRestore();
        checkpointCorruption();
        System.out.println("ResourceRound2Test OK");
    }

    private static long total(ResourceService s, int m, LocalDate day) {
        long sum = 0;
        for (int h = 1; h <= 5; h++) sum += s.stock(h, m, day);
        return sum;
    }

    /** Trong kịch bản 3, H01 có 12 đơn vị và cần 20, nên chỉ xin thêm 8 từ một nơi. */
    static void retryAfterShortage() {
        ResourceService s = new ResourceService();
        LocalDate expiry = D0.plusYears(1);
        for (int h = 1; h <= 5; h++) {
            if (h == 1) { s.receive(1, 1, 12, expiry); continue; }
            s.receive(h, 1, 10, expiry);
            s.receive(h, 1, 40, expiry.plusMonths(6));
        }
        Item[] rx = s.disease(1).items();
        long before = total(s, 1, D0);
        for (int i = 0; i < 3; i++) check(!s.dispense(1, rx, D0), "repeated failure " + i);
        check(s.stock(1, 1, D0) == 12 && total(s, 1, D0) == before, "failed retries never debit");
        int missing = rx[0].quantity() - s.stock(1, 1, D0);
        check(missing == 8, "deficit only");
        check(s.transfer(2, 1, 1, missing, D0), "aid");
        Batch[] donor = s.batches(2, 1);
        check(donor.length == 2 && donor[0].quantity() == 2 && donor[0].expiry().equals(expiry)
              && donor[1].quantity() == 40, "donor consumed earliest expiry first");
        Batch[] local = s.batches(1, 1);
        check(local.length == 1 && local[0].quantity() == 20 && local[0].expiry().equals(expiry),
              "received units keep expiry and merge with equal date");
        check(total(s, 1, D0) == before, "transfer conserves units");
        check(s.dispense(1, rx, D0), "retry succeeds");
        check(s.stock(1, 1, D0) == 0 && total(s, 1, D0) == before - 20, "exactly one debit");
        check(!s.dispense(1, rx, D0), "second dispense would need new stock");
        check(total(s, 1, D0) == before - 20, "no double debit");
    }

    /**
     * Thiếu một loại thì chưa được trừ các loại khác. Viện chỉ có thuốc hết hạn không đủ điều kiện cấp.
     */
    static void retryMultiItemOnlyDeficit() {
        ResourceService s = new ResourceService();
        Item[] rx = s.disease(5).items(); // Đơn gồm 12 Febrinol, 6 Immunel và 4 Salinex.
        s.receive(3, 1, 12, D0.plusDays(40));
        s.receive(3, 29, 2, D0.plusDays(40));
        s.receive(3, 26, 4, D0.plusDays(40));
        check(!s.dispense(3, rx, D0), "one line short");
        check(s.stock(3, 1, D0) == 12 && s.stock(3, 26, D0) == 4 && s.stock(3, 29, D0) == 2, "nothing debited");
        s.receive(4, 29, 30, D0.minusDays(1)); // Thuốc viện trợ đã hết hạn.
        s.receive(4, 29, 3, D0.plusDays(1));
        check(s.stock(4, 29, D0) == 3, "donor usable count excludes expired");
        check(!s.transfer(4, 3, 29, 4, D0), "donor short of usable units");
        check(s.batches(4, 29).length == 2 && s.discarded(4, 29) == 0, "failed transfer leaves even expired lots");
        s.receive(5, 29, 4, D0.plusDays(2));
        check(s.transfer(5, 3, 29, 4, D0), "single donor with full deficit");
        check(s.dispense(3, rx, D0), "retry");
        check(s.stock(3, 29, D0) == 0 && s.stock(3, 1, D0) == 0 && s.stock(3, 26, D0) == 0, "all lines consumed");
    }

    static void expiryBoundaries() {
        ResourceService s = new ResourceService();
        s.receive(1, 10, 5, D0);              // Hôm nay là ngày dùng cuối cùng.
        s.receive(1, 10, 7, D0.plusDays(1));
        check(s.stock(1, 10, D0) == 12, "printed date is usable");
        check(s.stock(1, 10, D0.plusDays(1)) == 7, "unusable the day after");
        check(s.stock(1, 10, D0.plusDays(2)) == 0, "both expired");
        // Thay đổi giờ trong cùng ngày hết hạn vẫn giữ thuốc.
        s.advanceTo(D0.atTime(23, 59, 59));
        check(s.stock(1, 10, D0) == 12 && s.discarded(1, 10) == 0, "no purge before midnight");
        // FEFO chọn nhóm hết hạn hôm nay trước.
        check(s.dispense(1, new Item[] {new Item(10, 6)}, D0), "dispense on expiry day");
        Batch[] b = s.batches(1, 10);
        check(b.length == 1 && b[0].quantity() == 6 && b[0].expiry().equals(D0.plusDays(1)), "today's lot used first");
        s.receive(1, 10, 4, D0);
        s.advanceTo(D0.plusDays(1).atStartOfDay());
        check(s.discarded(1, 10) == 4 && s.stock(1, 10, D0.plusDays(1)) == 6, "purged exactly at midnight");
        // Cho phép nhập ngày đã qua nhưng số thuốc đó không được cấp.
        s.receive(1, 10, 9, D0);
        check(s.stock(1, 10, D0.plusDays(1)) == 6, "expired receipt not usable");
        check(!s.dispense(1, new Item[] {new Item(10, 7)}, D0.plusDays(1)), "expired receipt cannot fill");
        check(s.dispense(1, new Item[] {new Item(10, 6)}, D0.plusDays(1)), "usable units still fill");
        check(s.discarded(1, 10) == 13, "expired receipt discarded on mutation");
        // Thử ngày nhuận và thời điểm đổi năm.
        LocalDate leap = LocalDate.of(2028, 2, 29);
        s.receive(2, 11, 3, leap);
        check(s.stock(2, 11, leap) == 3 && s.stock(2, 11, LocalDate.of(2028, 3, 1)) == 0, "leap day");
    }

    static void bedsAfterMultiDayJump() {
        ResourceService s = new ResourceService();
        // Lấp 30 giường. Lượt v nằm 1 + v % 5 ngày.
        for (int v = 1; v <= 30; v++) check(s.admit(1, v, 4, 1 + v % 5, T0) == v, "fill");
        // Nhiều mức ưu tiên vào hàng chờ trong ngày đầu.
        int[] visits = {101, 102, 103, 104, 105, 106, 107, 108};
        int[] prio = {5, 2, 5, 1, 3, 2, 4, 1};
        int[] days = {3, 2, 6, 1, 4, 2, 1, 5};
        for (int i = 0; i < visits.length; i++)
            check(s.admit(1, visits[i], prio[i], days[i], T0.plusMinutes(10 + i)) == 0, "queued " + visits[i]);
        Waiting[] q = s.waiting(1);
        int[] expectedOrder = {104, 108, 102, 106, 105, 107, 101, 103};
        for (int i = 0; i < q.length; i++) check(q[i].visitId() == expectedOrder[i], "queue order " + i);

        // Chưa có ai rời giường trước mốc xuất viện đầu tiên.
        check(s.advanceTo(T0.plusDays(1).minusMinutes(1)).length == 0, "no early discharge");
        // Nhảy thẳng 20 ngày.
        Discharge[] d = s.advanceTo(T0.plusDays(20));
        Allocation[] a = s.takeAllocations();
        check(d.length == 38 && a.length == 8, "all 38 discharged, 8 allocations: " + d.length + "/" + a.length);
        for (int i = 1; i < d.length; i++) check(!d[i].at().isBefore(d[i - 1].at()), "chronological discharges");
        for (int i = 1; i < a.length; i++) check(!a[i].at().isBefore(a[i - 1].at()), "chronological allocations");
        // Các lượt chia hết cho 5 nằm một ngày nên giường 5, 10, 15, 20, 25, 30 trống trước.
        // Sáu người đầu hàng nhận các giường đó theo số giường tăng dần.
        for (int i = 0; i < 6; i++) {
            check(a[i].visitId() == expectedOrder[i], "allocation order " + i);
            check(a[i].bed() == 5 * (i + 1) && a[i].at().equals(T0.plusDays(1)), "bed reuse at discharge time " + i);
        }
        // Tính ngày xuất viện từ lúc nhận giường, không tính từ lúc bắt đầu chờ.
        for (int i = 0; i < a.length; i++) {
            int stay = 0;
            for (int j = 0; j < visits.length; j++) if (visits[j] == a[i].visitId()) stay = days[j];
            boolean found = false;
            for (int j = 0; j < d.length; j++) {
                if (d[j].visitId() != a[i].visitId()) continue;
                found = true;
                check(d[j].at().equals(a[i].at().plusDays(stay)) && d[j].bed() == a[i].bed(), "due from allocation");
            }
            check(found, "queued visit discharged within jump " + a[i].visitId());
        }
        // Trong một lần nhảy giờ, bệnh nhân tiếp theo có thể nhận giường ngay lúc người trước xuất viện.
        check(a[6].at().equals(T0.plusDays(2)) && a[7].at().equals(T0.plusDays(2)), "second wave at T0+2d");
        check(s.freeBeds(1) == 30 && s.waitingCount(1) == 0, "ward empty after jump");
        check(s.advanceTo(T0.plusDays(20)).length == 0 && s.takeAllocations().length == 0, "repeat is safe");
    }

    /** Khi gọi admit ở mốc mới hơn, phải tận dụng giường vừa trống và vẫn báo lượt xuất viện. */
    static void admitBeforeAdvanceKeepsDischarges() {
        ResourceService s = new ResourceService();
        try {
            s.admit(2, 99, 3, Integer.MAX_VALUE, T0);
            throw new AssertionError("overflowing stay accepted");
        } catch (IllegalArgumentException expected) {
            check(s.freeBeds(2) == 30, "rejected stay leaves beds");
        }
        check(s.admit(2, 99, 3, ResourceService.MAX_STAY_DAYS, T0) == 1, "longest stay accepted");
        s = new ResourceService();
        for (int v = 1; v <= 30; v++) s.admit(2, v, 3, v == 7 ? 1 : 9, T0);
        check(s.admit(2, 50, 3, 2, T0.plusDays(1).plusHours(1)) == 7, "freed bed reused without explicit advance");
        Discharge[] d = s.advanceTo(T0.plusDays(1).plusHours(1));
        check(d.length == 1 && d[0].visitId() == 7 && d[0].at().equals(T0.plusDays(1)), "buffered discharge reported");
        check(s.advanceTo(T0.plusDays(1).plusHours(1)).length == 0, "reported once");
    }

    static void crossHospitalChronology() {
        ResourceService s = new ResourceService();
        s.admit(3, 1, 3, 2, T0);
        s.admit(5, 3, 3, 1, T0.plusHours(1));
        s.admit(1, 2, 3, 1, T0.plusHours(5));
        Discharge[] d = s.advanceTo(T0.plusDays(3));
        check(d.length == 3 && d[0].visitId() == 3 && d[1].visitId() == 2 && d[2].visitId() == 1,
              "chronological across hospitals");
    }

    private static byte[] save(ResourceService s) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        s.writeTo(new DataOutputStream(bytes));
        return bytes.toByteArray();
    }

    private static ResourceService load(byte[] data) throws IOException {
        ResourceService r = new ResourceService();
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(data));
        r.readFrom(in);
        check(in.available() == 0, "reader consumes exactly what writer wrote");
        return r;
    }

    private static boolean same(byte[] a, byte[] b) {
        if (a.length != b.length) return false;
        for (int i = 0; i < a.length; i++) if (a[i] != b[i]) return false;
        return true;
    }

    static void checkpointRestore() throws IOException {
        ResourceService s = new ResourceService();
        s.receive(1, 1, 12, D0.plusDays(3));
        s.receive(1, 1, 8, D0.plusDays(1));
        s.receive(4, 9, 5, D0.minusDays(1));
        for (int v = 1; v <= 30; v++) s.admit(1, v, 3, v <= 2 ? 1 : 6, T0);
        s.admit(1, 61, 3, 2, T0.plusHours(1));
        s.admit(1, 62, 3, 2, T0.plusHours(1));
        s.admit(1, 63, 3, 2, T0.plusHours(1));
        // Sau một ngày một giờ, admit xử lý giường 1 và 2, xếp lượt 61 và 62 rồi giữ thông tin xuất
        // viện trong bộ đệm.
        check(s.admit(1, 64, 3, 2, T0.plusDays(1).plusHours(1)) == 0, "still full");
        byte[] first = save(s);
        ResourceService r = load(first);
        check(same(first, save(r)), "second checkpoint is byte-identical");

        Discharge[] x = s.advanceTo(T0.plusDays(1).plusHours(1)), y = r.advanceTo(T0.plusDays(1).plusHours(1));
        check(x.length == 2 && y.length == 2 && x[0].equals(y[0]) && x[1].equals(y[1]), "buffered discharges restored");
        Allocation[] ax = s.takeAllocations(), ay = r.takeAllocations();
        check(ax.length == 2 && ay.length == 2 && ax[0].equals(ay[0]) && ax[1].equals(ay[1]), "allocation log restored");
        // Sau khi tải lại, yêu cầu cùng mức và cùng giờ vẫn xếp sau các yêu cầu đã có.
        LocalDateTime t = T0.plusDays(1).plusHours(1);
        s.admit(1, 65, 3, 2, t);
        r.admit(1, 65, 3, 2, t);
        Waiting[] ws = s.waiting(1), wr = r.waiting(1);
        check(ws.length == 3 && wr.length == 3, "waiting sizes");
        for (int i = 0; i < 3; i++) check(ws[i].equals(wr[i]), "waiting order " + i);
        check(wr[0].visitId() == 63 && wr[1].visitId() == 64 && wr[2].visitId() == 65, "sequence continues");
        check(r.admit(1, 64, 3, 2, t) == 0 && r.waitingCount(1) == 3, "idempotent after restore");
        check(r.discarded(4, 9) == 5 && r.stock(1, 1, D0) == 20, "inventory restored");
        // Hai bản phải tiếp tục cho kết quả giống nhau.
        Discharge[] fx = s.advanceTo(T0.plusDays(30)), fy = r.advanceTo(T0.plusDays(30));
        check(fx.length == fy.length && fx.length == 33, "future discharges " + fx.length);
        for (int i = 0; i < fx.length; i++) check(fx[i].equals(fy[i]), "same future " + i);
        check(same(save(s), save(r)), "states converge");

        // Khôi phục thay thế hoàn toàn trạng thái cũ, kể cả các sự kiện chưa xử lý.
        ResourceService busy = new ResourceService();
        for (int v = 1; v <= 30; v++) busy.admit(5, 900 + v, 1, 1, T0);
        busy.readFrom(new DataInputStream(new ByteArrayInputStream(first)));
        check(busy.freeBeds(5) == 30, "old beds gone");
        Discharge[] after = busy.advanceTo(T0.plusDays(2));
        check(after.length == 2, "only restored discharges, no stale events: " + after.length);
        for (Discharge x2 : after) check(x2.hospital() == 1, "restored hospital only");
    }

    static void checkpointCorruption() throws IOException {
        ResourceService s = new ResourceService();
        s.receive(2, 3, 11, D0.plusDays(4));
        s.admit(2, 7, 2, 3, T0);
        byte[] good = save(s);
        // Mọi bản lưu bị cắt ngắn phải báo IOException và giữ nguyên đối tượng đích.
        for (int cut = 0; cut < good.length; cut++) {
            byte[] part = new byte[cut];
            for (int i = 0; i < cut; i++) part[i] = good[i];
            ResourceService target = new ResourceService();
            target.receive(1, 1, 5, D0.plusDays(9));
            try {
                target.readFrom(new DataInputStream(new ByteArrayInputStream(part)));
                throw new AssertionError("truncated checkpoint accepted at " + cut);
            } catch (IOException expected) {
                check(target.stock(1, 1, D0) == 5 && target.stock(2, 3, D0) == 0 && target.freeBeds(2) == 30,
                      "unchanged after truncation at " + cut);
            }
        }
        // Hạn dùng ngoài phạm vi phải báo IOException thay vì lỗi lúc chạy.
        byte[] bad = good.clone();
        // Đầu bản lưu có mã nhận dạng 4 byte. Mỗi kệ ở đây có hai số 4 byte và mỗi nhóm thuốc chiếm 12 byte.
        // Nhóm đầu tiên ở kệ số 32 của viện 2, thuốc 3. Có 32 kệ trống trước đó, mỗi kệ chiếm 8 byte.
        int lotAt = 4 + 32 * 8 + 4 + 4;
        for (int i = 0; i < 8; i++) bad[lotAt + i] = (byte) 0x7f;
        ResourceService target = new ResourceService();
        try {
            target.readFrom(new DataInputStream(new ByteArrayInputStream(bad)));
            throw new AssertionError("bad expiry accepted");
        } catch (IOException expected) {
            check(target.freeBeds(2) == 30, "unchanged after bad expiry");
        }
        byte[] magic = good.clone();
        magic[0] ^= 1;
        try {
            target.readFrom(new DataInputStream(new ByteArrayInputStream(magic)));
            throw new AssertionError("wrong format accepted");
        } catch (IOException expected) {
            // Đã bắt đúng loại lỗi mong đợi.
        }
    }
}
