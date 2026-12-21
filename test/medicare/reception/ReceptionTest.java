package medicare.reception;

import java.io.*;
import java.time.LocalDateTime;

/** Kiểm tra CCCD, sửa triệu chứng, chuyển khoa, quay lại và tính nhất quán sau khi đọc bản lưu. */
public class ReceptionTest {
    private static void rejected(Runnable operation) {
        try { operation.run(); throw new AssertionError("Should have been rejected"); }
        catch (IllegalArgumentException expected) { }
    }
    public static void main(String[] args) throws Exception {
        var r = new Reception();
        var t = LocalDateTime.of(2026, 12, 20, 9, 0);
        var birth = t.toLocalDate().minusYears(18);
        for (int field=0; field<3; field++) {
            var invalid = new ByteArrayOutputStream();
            var out = new DataOutputStream(invalid);
            out.writeLong(0);
            for (int i=0;i<3;i++) out.writeInt(i==field ? -1 : 0);
            try {
                Reception.readFrom(new DataInputStream(new ByteArrayInputStream(invalid.toByteArray())));
                throw new AssertionError("Negative checkpoint count accepted: " + field);
            } catch (IOException expected) { }
        }
        int p = r.create("Nguyễn An", "000000000012", birth, "Female", "", "", t.toLocalDate());
        rejected(() -> r.create("B", "000000000012", birth, "Female", "", "", t.toLocalDate()));
        var v = r.register(p, 1, 1, 3, "Example", t);
        rejected(() -> r.correctSymptoms(v,"x".repeat(501),t));
        assert v.symptoms().equals("Example");
        r.correctSymptoms(v,"Corrected",t);
        rejected(() -> r.register(p, 2, 1, 1, "", t));
        r.move(v, 1, 2, t.plusMinutes(1));
        assert r.room(1, 2).next().joined().equals(t);
        r.call(v, 12, t.plusMinutes(2));
        rejected(() -> r.correctSymptoms(v,"Too late",t.plusMinutes(2)));
        r.absent(v, t.plusMinutes(3));
        r.rejoin(v, t.plusMinutes(4));
        assert r.room(1, 2).next().joined().equals(t.plusMinutes(4));
        r.call(v, 12, t.plusMinutes(5));
        r.move(v, 1, 3, t.plusMinutes(9));
        var bytes = new ByteArrayOutputStream();
        r.writeTo(new DataOutputStream(bytes));
        var restored = Reception.readFrom(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
        assert restored.patient(p).name().equals("Nguyễn An");
        assert restored.room(1, 3).next().joined().equals(t.plusMinutes(9));
        assert restored.visit(1).arrival.equals(t);
        assert restored.visit(1).symptoms().equals("Corrected");
        assert r.eventCount() == restored.eventCount();
        r.call(v, 15, t.plusMinutes(10));
        r.finish(v, 11, "Synthetic", true, t.plusMinutes(12));
        r.discharged(v, t.plusDays(1));
        assert v.pending() && v.stage() == Reception.Stage.CARE;
        r.dispensed(v, t.plusDays(2));
        assert v.stage() == Reception.Stage.CLOSED;
        r.cancel(r.register(p, 2, 1, 5, "", t.plusDays(3)), t.plusDays(4));
        var today=t.toLocalDate();
        int second=r.create("Second","000000000022",birth,"Unknown","","",today);
        var ticket=r.register(second,2,1,2,"",t.plusDays(5));
        int events=r.eventCount();
        rejected(() -> r.updatePatient(second,"Changed","000000000012",birth,"Male","","",today));
        rejected(() -> r.updatePatient(second,"Changed","",today.plusDays(1),"Male","","",today));
        rejected(() -> r.updatePatient(second,"Changed","",birth,"Other","","",today));
        assert r.patient(second).name().equals("Second");
        rejected(() -> r.create("Third","000000000022",birth,"Unknown","","",today));
        r.updatePatient(second,"Changed","000000000022",birth,"Male","0123","Test",today);
        r.updatePatient(second,"Changed","000000000033",birth,"Male","0123","Test",today);
        assert r.eventCount()==events && r.room(2,1).next().id()==ticket.id;
        r.create("Third","000000000022",birth,"Unknown","","",today);
        bytes.reset();
        r.writeTo(new DataOutputStream(bytes));
        var copy=Reception.readFrom(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
        assert copy.patient(second).equals(r.patient(second));
        assert copy.visit(ticket.id).patientId()==second;
        rejected(() -> copy.create("Duplicate","000000000033",birth,"Unknown","","",today));
        copy.updatePatient(second,"Changed","",birth,"Male","0123","Test",today);
        copy.create("New","000000000033",birth,"Female","","",today);
    }
}
