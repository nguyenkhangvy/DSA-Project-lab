package medicare.network;

import java.time.LocalDateTime;
import medicare.network.NetworkService.Assignment;

/** Kiểm tra ca trực, phân công công bằng, mượn và trả bác sĩ. */
public final class DoctorTest {
    /** Mã bác sĩ xếp theo viện, khoa, ca rồi vị trí. Hai bác sĩ ca sáng khoa D01 tại H01 có mã 1 và 2. */
    private static final LocalDateTime MORNING = LocalDateTime.of(2026, 12, 20, 8, 0);

    public static void main(String[] args) {
        shiftBoundariesSelectTheRightDoctors();
        everyTeamHasTwoDoctors();
        sameDoctorIsNeverAssignedTwice();
        fewestCompletedCasesComesFirst();
        longestIdleBreaksCompletedTie();
        noShowFreesDoctorWithoutCountingCase();
        nightShiftCountSurvivesMidnight();
        countsRestartInANewShift();
        busyDoctorFinishesAfterShiftEnd();
        examLongerThanADayBlocksNextDuty();
        borrowUsesNearestDonorAndReturnsHome();
        donorWithOneIdleDoctorIsSkipped();
        noDonorChangesNothing();
        borrowedCaseCountsForTheDoctor();
        badInputsAreRejected();
    }

    private static LocalDateTime at(int day, int hour, int minute) {
        return LocalDateTime.of(2026, 12, day, hour, minute);
    }

    private static int local(NetworkService s, int hospital, int department, LocalDateTime now) {
        Assignment a = s.assignLocal(hospital, department, now);
        return a == null ? 0 : a.doctorId();
    }

    private static void shiftBoundariesSelectTheRightDoctors() {
        int[][] cases = {
            {5, 59, 5}, {6, 0, 1}, {13, 59, 1}, {14, 0, 3}, {21, 59, 3}, {22, 0, 5}, {0, 0, 5}
        };
        for (int[] c : cases) {
            Check.equal(c[2], local(new NetworkService(), 1, 1, at(20, c[0], c[1])),
                "First doctor at " + c[0] + ":" + c[1]);
        }
    }

    private static void everyTeamHasTwoDoctors() {
        NetworkService s = new NetworkService();
        boolean[] seen = new boolean[151];
        int total = 0;
        for (int hour = 7; hour < 24; hour += 8) {
            for (int h = 1; h <= 5; h++) {
                for (int d = 1; d <= 5; d++) {
                    Check.equal(2, s.idleDoctors(h, d, at(20, hour, 0)), "Team size");
                    for (int i = 0; i < 2; i++) {
                        Assignment a = s.assignLocal(h, d, at(20, hour, 0));
                        Check.equal(new Assignment(a.doctorId(), h, d, h), a, "Assignment");
                        Check.that(!seen[a.doctorId()], "Doctor repeated");
                        Check.that(!s.doctorName(a.doctorId()).isBlank(), "Doctor name");
                        seen[a.doctorId()] = true;
                        total++;
                    }
                }
            }
        }
        Check.equal(150, total, "Doctors in the network");
    }

    private static void sameDoctorIsNeverAssignedTwice() {
        NetworkService s = new NetworkService();
        Check.equal(1, local(s, 1, 1, MORNING), "First call");
        Check.equal(2, local(s, 1, 1, MORNING), "Second call");
        Check.equal(null, s.assignLocal(1, 1, MORNING), "Third call waits");
        Check.equal(0, s.idleDoctors(1, 1, MORNING), "Nobody idle");
    }

    private static void fewestCompletedCasesComesFirst() {
        NetworkService s = new NetworkService();
        Check.equal(1, local(s, 1, 1, MORNING), "First");
        s.release(1, true, MORNING.plusMinutes(5));
        // Bác sĩ 2 đã khám ít lượt hơn nhưng sẽ rảnh muộn hơn bác sĩ 1.
        Check.equal(2, local(s, 1, 1, MORNING.plusMinutes(6)), "Zero cases wins");
        s.release(2, false, MORNING.plusMinutes(30));
        Check.equal(2, local(s, 1, 1, MORNING.plusMinutes(31)), "Count beats idle time");
    }

    private static void longestIdleBreaksCompletedTie() {
        NetworkService s = new NetworkService();
        local(s, 1, 1, MORNING);
        local(s, 1, 1, MORNING);
        s.release(2, true, MORNING.plusMinutes(10));
        s.release(1, true, MORNING.plusMinutes(20));
        Check.equal(2, local(s, 1, 1, MORNING.plusMinutes(25)), "Idle longer");
    }

    private static void noShowFreesDoctorWithoutCountingCase() {
        NetworkService s = new NetworkService();
        local(s, 1, 1, MORNING);
        local(s, 1, 1, MORNING);
        s.release(1, true, MORNING.plusMinutes(5));
        s.release(2, false, MORNING.plusMinutes(10));
        Check.equal(null, s.assignmentOf(2), "Doctor is free again");
        Check.equal(2, local(s, 1, 1, MORNING.plusMinutes(11)), "No-show is not a case");
    }

    private static void nightShiftCountSurvivesMidnight() {
        NetworkService s = new NetworkService();
        Check.equal(5, local(s, 1, 1, at(20, 22, 30)), "Night doctor");
        s.release(5, true, at(20, 23, 0));
        Check.equal(6, local(s, 1, 1, at(21, 1, 0)), "Same night keeps the count");
        s.release(6, true, at(21, 1, 5));
        Check.equal(5, local(s, 1, 1, at(21, 5, 0)), "Both have one, doctor 5 idle longer");
    }

    private static void countsRestartInANewShift() {
        NetworkService s = new NetworkService();
        local(s, 1, 1, at(20, 23, 0));
        s.release(5, true, at(20, 23, 30));
        Check.equal(5, local(s, 1, 1, at(21, 22, 0)), "Next night starts equal");
    }

    private static void busyDoctorFinishesAfterShiftEnd() {
        NetworkService s = new NetworkService();
        Check.equal(1, local(s, 1, 1, at(20, 13, 55)), "Late morning exam");
        Check.equal(3, local(s, 1, 1, at(20, 14, 5)), "Afternoon team takes over");
        Check.equal(1, s.assignmentOf(1).doctorId(), "Doctor 1 is still busy");
        s.release(1, true, at(20, 14, 20));
        Check.equal(4, local(s, 1, 1, at(20, 14, 25)), "Off-duty doctor is not used");
        Check.equal(null, s.assignLocal(1, 1, at(20, 14, 26)), "Doctor 1 stays off duty");
        Check.equal(1, local(s, 1, 1, at(21, 6, 0)), "Overtime belongs to yesterday");
    }

    private static void examLongerThanADayBlocksNextDuty() {
        NetworkService s = new NetworkService();
        local(s, 1, 1, at(20, 13, 55));
        Check.equal(1, s.idleDoctors(1, 1, at(21, 6, 0)), "Doctor 1 is still with a patient");
        s.release(1, true, at(21, 6, 10));
        Check.equal(2, local(s, 1, 1, at(21, 6, 20)), "Doctor 2 idle since 06:00");
        s.release(2, true, at(21, 6, 25));
        Check.equal(1, local(s, 1, 1, at(21, 6, 30)), "Yesterday's case is not counted today");
    }

    private static void borrowUsesNearestDonorAndReturnsHome() {
        NetworkService s = new NetworkService();
        // H02 gần H01 nhất. Bác sĩ đầu tiên của khoa D01 ca sáng ở H02 có mã 31.
        Assignment a = s.borrow(1, 1, MORNING);
        Check.equal(new Assignment(31, 2, 1, 1), a, "Borrowed doctor");
        Check.equal(a, s.assignmentOf(31), "Active assignment");
        Check.equal(1, s.idleDoctors(2, 1, MORNING), "Donor has one left");
        Check.equal(2, s.idleDoctors(1, 1, MORNING), "Local count is unaffected");
        s.release(31, false, MORNING.plusMinutes(10));
        Check.equal(2, s.idleDoctors(2, 1, MORNING.plusMinutes(10)), "Doctor is home");
        Check.equal(32, local(s, 2, 1, MORNING.plusMinutes(11)), "Doctor 32 idle longer");
    }

    private static void donorWithOneIdleDoctorIsSkipped() {
        NetworkService s = new NetworkService();
        local(s, 2, 1, MORNING);
        Check.equal(new Assignment(61, 3, 1, 1), s.borrow(1, 1, MORNING), "Next nearest is H03");
        Check.equal(2, s.idleDoctors(2, 2, MORNING), "Other department is unaffected");
    }

    private static void noDonorChangesNothing() {
        NetworkService s = new NetworkService();
        for (int h = 2; h <= 5; h++) local(s, h, 1, MORNING);
        Check.equal(null, s.borrow(1, 1, MORNING), "All donors have one idle doctor");
        for (int h = 2; h <= 5; h++) Check.equal(1, s.idleDoctors(h, 1, MORNING), "No movement");
        Check.equal(2, s.idleDoctors(1, 1, MORNING), "Requester is never its own donor");
    }

    private static void borrowedCaseCountsForTheDoctor() {
        NetworkService s = new NetworkService();
        s.borrow(1, 1, MORNING);
        s.release(31, true, MORNING.plusMinutes(5));
        Check.equal(32, local(s, 2, 1, MORNING.plusMinutes(6)), "Aid counts toward workload");
    }

    private static void badInputsAreRejected() {
        NetworkService s = new NetworkService();
        Check.rejects(() -> s.assignLocal(0, 1, MORNING), "Hospital 0");
        Check.rejects(() -> s.assignLocal(1, 6, MORNING), "Department 6");
        Check.rejects(() -> s.assignLocal(1, 1, null), "Missing time");
        Check.rejects(() -> s.borrow(6, 1, MORNING), "Hospital 6");
        Check.rejects(() -> s.borrow(1, 0, MORNING), "Department 0");
        Check.rejects(() -> s.release(0, true, MORNING), "Doctor 0");
        Check.rejects(() -> s.release(151, true, MORNING), "Doctor 151");
        Check.rejects(() -> s.release(1, true, MORNING), "Idle doctor");
        local(s, 1, 1, MORNING);
        Check.rejects(() -> s.release(1, true, MORNING.minusMinutes(1)), "Release before start");
        Check.rejects(() -> s.release(1, true, null), "Missing release time");
        Check.equal(1, s.assignmentOf(1).doctorId(), "Rejected release keeps the doctor busy");
        s.release(1, true, MORNING);
        Check.rejects(() -> s.release(1, true, MORNING), "Second release");
    }
}
