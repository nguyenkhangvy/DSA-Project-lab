package medicare.reception;

import java.time.LocalDate;

/** Dữ liệu nhân viên hay nhập sai phải bị từ chối bằng câu dễ hiểu và không tạo hồ sơ dở dang. */
public final class PatientInputTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 22);

    private static void rejected(Reception r, String name, String cccd, LocalDate birth, String phone, String address) {
        int before = r.lastPatientId();
        try {
            r.create(name, cccd, birth, "Unknown", phone, address, TODAY);
        } catch (IllegalArgumentException e) {
            if (r.lastPatientId() != before) throw new AssertionError("partial record saved");
            if (e.getMessage() == null || e.getMessage().contains("Exception")) throw new AssertionError("unclear message");
            return;
        }
        throw new AssertionError("accepted: " + name + " / " + phone);
    }

    public static void main(String[] args) {
        Reception r = new Reception();
        LocalDate birth = LocalDate.of(2000, 1, 1);
        rejected(r, "", "", birth, "", "");
        rejected(r, "<html><h1>Big", "", birth, "", "");
        rejected(r, "Lan", "", LocalDate.of(1, 1, 1), "", "");
        rejected(r, "Lan", "", TODAY.plusDays(1), "", "");
        rejected(r, "Lan", "0792", birth, "", "");
        rejected(r, "Lan", "", birth, "abc", "");
        rejected(r, "Lan", "", birth, "0".repeat(21), "");
        rejected(r, "Lan", "", birth, "", "x".repeat(256));

        int id = r.create("  Nguyễn Thị Ánh ", "", birth, "Female", " +84 (90) 123-4567 ", " 1 Võ Văn Ngân ", TODAY);
        Reception.Patient p = r.patient(id);
        if (!p.name().equals("Nguyễn Thị Ánh") || !p.phone().equals("+84 (90) 123-4567") || !p.address().equals("1 Võ Văn Ngân"))
            throw new AssertionError("valid input is trimmed and kept");
        if (r.hasActiveVisit(id)) throw new AssertionError("no visit yet");
        var visit = r.register(id, 1, 1, 3, "", TODAY.atTime(8, 0));
        if (!r.hasActiveVisit(id)) throw new AssertionError("waiting visit is active");
        r.cancel(visit, TODAY.atTime(8, 5));
        if (r.hasActiveVisit(id)) throw new AssertionError("cancelled visit no longer blocks registration");
    }
}
