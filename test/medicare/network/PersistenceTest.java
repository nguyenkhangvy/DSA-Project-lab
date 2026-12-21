package medicare.network;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.time.LocalDateTime;

/** Kiểm tra trạng thái bác sĩ sau khi mở lại và bảo đảm bản lưu hỏng không thay thế một phần dữ liệu. */
public final class PersistenceTest {
    private static final LocalDateTime NIGHT = LocalDateTime.of(2026, 12, 20, 23, 0, 0, 123_456_789);

    public static void main(String[] args) throws IOException {
        freshServiceRoundTrips();
        activeAssignmentsAndCountsSurviveMidnight();
        loadReplacesEarlierState();
        brokenCheckpointLeavesStateUntouched();
        readerStopsAtEndOfOwnSection();
    }

    private static byte[] save(NetworkService s) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        s.writeTo(new DataOutputStream(bytes));
        return bytes.toByteArray();
    }

    private static NetworkService load(byte[] data) throws IOException {
        NetworkService s = new NetworkService();
        s.readFrom(new DataInputStream(new ByteArrayInputStream(data)));
        return s;
    }

    private static void same(byte[] a, byte[] b, String message) {
        Check.equal(a.length, b.length, message + " length");
        for (int i = 0; i < a.length; i++) Check.equal(a[i], b[i], message + " byte " + i);
    }

    private static NetworkService busyNetwork() {
        NetworkService s = new NetworkService();
        s.assignLocal(1, 1, NIGHT);                     // Bác sĩ 5.
        s.release(5, true, NIGHT.plusMinutes(10));
        s.assignLocal(1, 1, NIGHT.plusMinutes(11));     // Bác sĩ 6 vẫn bận.
        s.borrow(1, 1, NIGHT.plusMinutes(12));          // Bác sĩ 35 của H02 vẫn đang viện trợ.
        return s;
    }

    private static void freshServiceRoundTrips() throws IOException {
        byte[] data = save(new NetworkService());
        same(data, save(load(data)), "Fresh state");
    }

    private static void activeAssignmentsAndCountsSurviveMidnight() throws IOException {
        NetworkService original = busyNetwork();
        byte[] data = save(original);
        NetworkService s = load(data);
        same(data, save(s), "Busy state");
        for (int id = 1; id <= 150; id++) {
            Check.equal(original.assignmentOf(id), s.assignmentOf(id), "Assignment of " + id);
        }
        Check.equal(new NetworkService.Assignment(35, 2, 1, 1), s.assignmentOf(35), "Borrowed");
        LocalDateTime later = NIGHT.plusHours(2);
        s.release(6, false, later);
        Check.equal(6, s.assignLocal(1, 1, later.plusMinutes(1)).doctorId(),
            "Doctor 5 still has one completed case");
        s.release(35, true, later);
        Check.equal(2, s.idleDoctors(2, 1, later), "Borrowed doctor returned after loading");
    }

    private static void loadReplacesEarlierState() throws IOException {
        NetworkService s = busyNetwork();
        s.readFrom(new DataInputStream(new ByteArrayInputStream(save(new NetworkService()))));
        Check.equal(null, s.assignmentOf(6), "Old assignment is gone");
        Check.equal(2, s.idleDoctors(1, 1, NIGHT), "Both night doctors idle");
    }

    private static void brokenCheckpointLeavesStateUntouched() throws IOException {
        NetworkService s = busyNetwork();
        byte[] before = save(s);
        byte[] cut = new byte[before.length - 3];
        for (int i = 0; i < cut.length; i++) cut[i] = before[i];
        fails(s, cut, "Truncated data");
        byte[] wrongVersion = before.clone();
        wrongVersion[3]++;
        fails(s, wrongVersion, "Unknown version");
        fails(s, badServingHospital(), "Hospital out of range");
        same(before, save(s), "State after failed loads");
    }

    /** Phiên bản định dạng 1 kèm một dòng trạng thái bác sĩ không hợp lệ. */
    private static byte[] badServingHospital() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeInt(1);
        for (int i = 0; i < 150; i++) {
            out.writeInt(9);
            out.writeInt(0);
            out.writeUTF("2026-12-20");
            out.writeUTF("2026-12-20T10:00");
            out.writeUTF("");
        }
        return bytes.toByteArray();
    }

    private static void fails(NetworkService s, byte[] data, String message) {
        try {
            s.readFrom(new DataInputStream(new ByteArrayInputStream(data)));
        } catch (IOException expected) {
            return;
        }
        throw new AssertionError(message + ": expected IOException");
    }

    private static void readerStopsAtEndOfOwnSection() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        busyNetwork().writeTo(out);
        out.writeInt(424242);
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()));
        new NetworkService().readFrom(in);
        Check.equal(424242, in.readInt(), "Next module's data");
    }
}
