package medicare.network;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Random;
import medicare.network.NetworkService.Assignment;
import medicare.network.NetworkService.Route;

/** Boundaries between shifts, loans, retries, restarts and destination masks. */
public final class EdgeCaseTest {
    private static final LocalDateTime MORNING = LocalDateTime.of(2026, 12, 20, 8, 0);
    private static final LocalDateTime SHIFT_END = LocalDateTime.of(2026, 12, 20, 14, 0);

    /** Hand-calculated shortest distances, independent of the production graph. */
    private static final int[][] KM = {
        {0, 0, 0, 0, 0, 0},
        {0, 0, 4, 7, 10, 11},
        {0, 4, 0, 3, 6, 7},
        {0, 7, 3, 0, 6, 4},
        {0, 10, 6, 6, 0, 2},
        {0, 11, 7, 4, 2, 0}
    };

    public static void main(String[] args) throws IOException {
        lastInstantOfShiftUsesOldTeam();
        loanCrossingShiftEndReturnsOffDuty();
        shiftChangeRenewsDonors();
        noShowOnLoanReturnsDoctorWithoutCase();
        noShowOnLoanIsNotACase();
        noShowOnLoanAfterShiftEnd();
        donorsRunOutThenRetrySucceeds();
        restoredLoanCanFinishInTheNextShift();
        inconsistentCheckpointsAreRejected();
        anyDamagedByteFailsCleanly();
        everyMaskMatchesHandDistances();
        maskAndResultAreIndependent();
        randomOperationsMatchModelAfterEveryRestart();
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

    private static void lastInstantOfShiftUsesOldTeam() {
        NetworkService s = new NetworkService();
        Check.equal(31, s.borrow(1, 1, SHIFT_END.minusNanos(1)).doctorId(), "Last morning instant");
        Check.equal(33, s.borrow(1, 1, SHIFT_END).doctorId(), "First afternoon instant");
    }

    private static void loanCrossingShiftEndReturnsOffDuty() {
        NetworkService s = new NetworkService();
        s.borrow(1, 1, SHIFT_END.minusMinutes(5));
        Check.equal(new Assignment(31, 2, 1, 1), s.assignmentOf(31), "Exam continues in overtime");
        Check.equal(2, s.idleDoctors(2, 1, SHIFT_END), "Afternoon team is complete");
        s.release(31, true, SHIFT_END.plusMinutes(20));
        Check.equal(2, s.idleDoctors(2, 1, SHIFT_END.plusMinutes(20)), "Returned doctor is off duty");
        Check.equal(33, s.assignLocal(2, 1, SHIFT_END.plusMinutes(20)).doctorId(), "Not doctor 31");
        LocalDateTime tomorrow = MORNING.plusDays(1);
        Check.equal(31, s.assignLocal(2, 1, tomorrow).doctorId(), "Overtime case stays in yesterday");
    }

    private static void shiftChangeRenewsDonors() {
        NetworkService s = new NetworkService();
        for (int h = 2; h <= 5; h++) s.assignLocal(h, 1, MORNING);
        Check.equal(null, s.borrow(1, 1, SHIFT_END.minusNanos(1)), "Morning donors exhausted");
        Check.equal(new Assignment(33, 2, 1, 1), s.borrow(1, 1, SHIFT_END), "New team can lend");
    }

    private static void noShowOnLoanReturnsDoctorWithoutCase() {
        NetworkService s = new NetworkService();
        s.borrow(1, 1, MORNING);
        Check.that(!s.doctorDonors(1, 1, MORNING)[2], "H02 keeps its last doctor");
        LocalDateTime back = MORNING.plusMinutes(10);
        s.release(31, false, back);
        Check.equal(null, s.assignmentOf(31), "Loan ended");
        Check.that(s.doctorDonors(1, 1, back)[2], "H02 can lend again");
        Check.equal(2, s.idleDoctors(1, 1, back), "Doctor does not join the requester");
        Check.rejects(() -> s.release(31, false, back), "Second release of the same loan");
        Check.equal(32, s.borrow(1, 1, back).doctorId(), "Equal cases, doctor 32 idle longer");
    }

    private static void noShowOnLoanIsNotACase() {
        NetworkService s = new NetworkService();
        s.borrow(1, 1, MORNING);
        s.release(31, true, MORNING.plusMinutes(5));
        Check.equal(32, s.borrow(1, 1, MORNING.plusMinutes(6)).doctorId(), "Zero cases first");
        s.release(32, false, MORNING.plusMinutes(10));
        // Doctor 31 has waited longer, so only the case count can select doctor 32 again.
        Check.equal(32, s.borrow(1, 1, MORNING.plusMinutes(11)).doctorId(), "Still zero cases");
    }

    private static void noShowOnLoanAfterShiftEnd() {
        NetworkService s = new NetworkService();
        s.borrow(1, 1, SHIFT_END.minusMinutes(5));
        s.release(31, false, SHIFT_END.plusMinutes(5));
        Check.equal(2, s.idleDoctors(2, 1, SHIFT_END.plusMinutes(5)), "No extra afternoon doctor");
        Check.equal(31, s.assignLocal(2, 1, MORNING.plusDays(1)).doctorId(), "Ready next morning");
    }

    private static void donorsRunOutThenRetrySucceeds() throws IOException {
        NetworkService s = new NetworkService();
        int[] donors = {2, 3, 4, 5};
        for (int donor : donors) {
            Check.equal(donor, s.borrow(1, 1, MORNING).homeHospital(), "Donors by distance");
        }
        byte[] before = save(s);
        Check.equal(null, s.borrow(1, 1, MORNING), "Every donor has one idle doctor");
        Check.equal(null, s.borrow(1, 1, MORNING.plusMinutes(1)), "Repeated request");
        same(before, save(s), "Failed requests");
        Check.equal(new Assignment(37, 2, 2, 1), s.borrow(1, 2, MORNING), "Other department");
        s.release(91, false, MORNING.plusMinutes(5));
        Check.equal(new Assignment(92, 4, 1, 1), s.borrow(1, 1, MORNING.plusMinutes(5)),
            "Retry after H04 has two idle doctors");
    }

    private static void restoredLoanCanFinishInTheNextShift() throws IOException {
        NetworkService original = new NetworkService();
        original.assignLocal(2, 1, MORNING);
        original.release(31, true, MORNING.plusMinutes(5));
        original.borrow(1, 1, SHIFT_END.minusMinutes(5));
        NetworkService s = load(save(original));
        Check.equal(new Assignment(32, 2, 1, 1), s.assignmentOf(32), "Loan restored mid-shift");
        Check.equal(1, s.idleDoctors(2, 1, SHIFT_END.minusMinutes(1)), "Donor count restored");
        s.release(32, true, SHIFT_END.plusMinutes(5));
        Check.equal(null, s.assignmentOf(32), "Loan closed after restart");
        Check.equal(31, s.assignLocal(2, 1, MORNING.plusDays(1)).doctorId(), "New day, equal counts");
    }

    private static void inconsistentCheckpointsAreRejected() throws IOException {
        Check.equal(1, load(row(1, 0, "2026-12-20", "", "2026-12-20T08:00")).assignmentOf(1)
            .servingHospital(), "Consistent row loads");
        rejected(row(0, 1, "", "2026-12-20T08:30", ""), "Case count without a shift date");
        rejected(row(0, 1, "2026-12-20", "", ""), "Completed case without a release");
        rejected(row(1, 0, "", "", "2026-12-20T08:00"), "Assignment without a shift date");
        rejected(row(1, 0, "2026-12-20", "", "2026-12-20T15:00"), "Assignment outside the shift");
        rejected(row(1, 0, "2026-12-19", "", "2026-12-20T08:00"), "Assignment on another date");
    }

    /** A damaged byte may still describe a valid state. Otherwise it must give IOException only. */
    private static void anyDamagedByteFailsCleanly() throws IOException {
        NetworkService s = new NetworkService();
        s.borrow(1, 1, MORNING);
        s.release(31, true, MORNING.plusMinutes(5));
        s.borrow(1, 1, MORNING.plusMinutes(6));
        byte[] good = save(s);
        int failures = 0;
        for (int i = 0; i < good.length; i++) {
            byte[] damaged = good.clone();
            damaged[i] ^= 0x41;
            NetworkService target = load(good);
            try {
                target.readFrom(new DataInputStream(new ByteArrayInputStream(damaged)));
            } catch (IOException expected) {
                failures++;
                same(good, save(target), "State after damaged byte " + i);
            }
        }
        Check.that(failures > good.length / 2, "Most damage is detected: " + failures);
    }

    /** Doctor 1, who works mornings, has the given fields. All other doctors are idle. */
    private static byte[] row(int serving, int completed, String countDate, String lastRelease,
            String assignedAt) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeInt(1);
        for (int id = 1; id <= 150; id++) {
            out.writeInt(id == 1 ? serving : 0);
            out.writeInt(id == 1 ? completed : 0);
            out.writeUTF(id == 1 ? countDate : "");
            out.writeUTF(id == 1 ? lastRelease : "");
            out.writeUTF(id == 1 ? assignedAt : "");
        }
        return bytes.toByteArray();
    }

    private static void rejected(byte[] data, String message) {
        try {
            load(data);
        } catch (IOException expected) {
            return;
        }
        throw new AssertionError(message + ": expected IOException");
    }

    private static void everyMaskMatchesHandDistances() {
        NetworkService s = new NetworkService();
        for (int source = 1; source <= 5; source++) {
            for (int bits = 0; bits < 64; bits++) {
                boolean[] mask = new boolean[6];
                for (int h = 0; h <= 5; h++) mask[h] = (bits & 1 << h) != 0;
                int expected = closest(source, mask);
                Route route = s.nearest(source, mask);
                String name = "Source " + source + " mask " + bits;
                if (expected == 0) {
                    Check.equal(null, route, name);
                    continue;
                }
                Check.equal(expected, route.hospital(), name);
                Check.equal(KM[source][expected], route.km(), name + " km");
                Check.equal(source, route.path()[0], name + " start");
                Check.equal(expected, route.path()[route.path().length - 1], name + " end");
                int sum = 0;
                for (int i = 1; i < route.path().length; i++) {
                    sum += road(route.path()[i - 1], route.path()[i]);
                }
                Check.equal(route.km(), sum, name + " uses real roads");
            }
        }
    }

    private static int closest(int source, boolean[] mask) {
        int best = 0;
        for (int h = 1; h <= 5; h++) {
            if (h != source && mask[h] && (best == 0 || KM[source][h] < KM[source][best])) best = h;
        }
        return best;
    }

    private static int road(int a, int b) {
        int[][] roads = {{1, 2, 4}, {1, 3, 9}, {2, 3, 3}, {2, 4, 6}, {2, 5, 8}, {3, 5, 4}, {4, 5, 2}};
        for (int[] r : roads) {
            if (r[0] == a && r[1] == b || r[0] == b && r[1] == a) return r[2];
        }
        throw new AssertionError("No road between " + a + " and " + b);
    }

    private static void maskAndResultAreIndependent() {
        NetworkService s = new NetworkService();
        boolean[] mask = {true, true, false, true, false, false};
        Route first = s.nearest(1, mask);
        Check.that(mask[0] && mask[1] && !mask[2] && mask[3] && !mask[4] && !mask[5], "Mask kept");
        first.path()[1] = 99;
        Check.equal(2, s.nearest(1, mask).path()[1], "Changing a result cannot alter the map");
    }

    /**
     * Small independent model. It scans all doctors with rules written from the specification.
     * The service is saved and loaded after every step, so any lost field changes a later choice.
     */
    private static void randomOperationsMatchModelAfterEveryRestart() throws IOException {
        Random random = new Random(20261220L);
        Model model = new Model();
        NetworkService s = new NetworkService();
        LocalDateTime now = LocalDateTime.of(2026, 12, 20, 5, 30);
        int noDoctor = 0;
        int noDonor = 0;
        int loanNoShows = 0;
        int overtime = 0;
        for (int step = 0; step < 4000; step++) {
            now = now.plusMinutes(random.nextInt(step % 50 == 0 ? 700 : 25));
            int hospital = 1 + random.nextInt(5);
            int department = 1 + random.nextInt(2);
            int action = random.nextInt(10);
            if (action < 7) {
                boolean loan = action >= 4;
                int home = loan ? model.donor(hospital, department, now) : hospital;
                int expected = home == 0 ? 0 : model.choose(home, department, now);
                Assignment a = loan ? s.borrow(hospital, department, now)
                    : s.assignLocal(hospital, department, now);
                Check.equal(expected == 0 ? null : new Assignment(expected, home, department, hospital),
                    a, "Step " + step + " at " + now);
                if (expected != 0) model.start(expected, hospital, now);
                else if (loan) noDonor++;
                else noDoctor++;
            } else {
                int id = model.randomBusy(random);
                if (id == 0) continue;
                boolean completed = random.nextInt(3) != 0;
                if (!completed && model.serving[id] != Model.hospital(id)) loanNoShows++;
                if (Model.shift(id) != Model.shiftAt(now)) overtime++;
                s.release(id, completed, now);
                model.finish(id, completed, now);
            }
            s = load(save(s));
            for (int id = 1; id <= 150; id++) {
                Assignment a = s.assignmentOf(id);
                Check.equal(model.serving[id], a == null ? 0 : a.servingHospital(),
                    "Doctor " + id + " after step " + step);
            }
        }
        Check.that(noDoctor > 20 && noDonor > 20 && loanNoShows > 20 && overtime > 20,
            "Random run must reach every edge: " + noDoctor + ", " + noDonor + ", "
            + loanNoShows + ", " + overtime);
    }

    private static final class Model {
        final int[] serving = new int[151];
        final int[] cases = new int[151];
        final LocalDate[] caseDate = new LocalDate[151];
        final LocalDateTime[] released = new LocalDateTime[151];

        static int hospital(int id) { return (id - 1) / 30 + 1; }
        static int department(int id) { return (id - 1) % 30 / 6 + 1; }
        static int shift(int id) { return (id - 1) % 6 / 2; }
        /** Moving the clock back six hours puts every shift inside one calendar date. */
        static int shiftAt(LocalDateTime t) { return t.minusHours(6).getHour() / 8; }
        static LocalDate dateAt(LocalDateTime t) { return t.minusHours(6).toLocalDate(); }

        boolean idle(int id, int hospital, int department, LocalDateTime now) {
            return hospital(id) == hospital && department(id) == department
                && shift(id) == shiftAt(now) && serving[id] == 0;
        }

        int donor(int requester, int department, LocalDateTime now) {
            boolean[] mask = new boolean[6];
            for (int h = 1; h <= 5; h++) {
                int count = 0;
                for (int id = 1; id <= 150; id++) if (idle(id, h, department, now)) count++;
                mask[h] = count >= 2;
            }
            return closest(requester, mask);
        }

        int choose(int hospital, int department, LocalDateTime now) {
            int best = 0;
            for (int id = 1; id <= 150; id++) {
                if (!idle(id, hospital, department, now)) continue;
                if (best == 0 || count(id, now) < count(best, now)
                        || count(id, now) == count(best, now)
                        && waiting(id, now).isBefore(waiting(best, now))) best = id;
            }
            return best;
        }

        int count(int id, LocalDateTime now) {
            return dateAt(now).equals(caseDate[id]) ? cases[id] : 0;
        }

        LocalDateTime waiting(int id, LocalDateTime now) {
            LocalDateTime start = dateAt(now).atStartOfDay().plusHours(6 + 8L * shiftAt(now));
            return released[id] != null && released[id].isAfter(start) ? released[id] : start;
        }

        void start(int id, int hospital, LocalDateTime now) {
            cases[id] = count(id, now);
            caseDate[id] = dateAt(now);
            serving[id] = hospital;
        }

        void finish(int id, boolean completed, LocalDateTime now) {
            if (completed) cases[id]++;
            serving[id] = 0;
            released[id] = now;
        }

        int randomBusy(Random random) {
            int start = random.nextInt(150);
            for (int i = 0; i < 150; i++) {
                int id = (start + i) % 150 + 1;
                if (serving[id] != 0) return id;
            }
            return 0;
        }
    }
}
