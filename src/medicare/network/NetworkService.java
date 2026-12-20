package medicare.network;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Road network and doctor roster shared by the five hospitals.
 * The caller supplies every timestamp and must never move time backwards.
 */
public final class NetworkService {
    public static final int HOSPITALS = 5;
    public static final int DEPARTMENTS = 5;
    public static final int DOCTORS = 150;

    /** A donor must keep one idle doctor after lending one. */
    static final int MIN_IDLE_AT_DONOR = 2;
    /** Package access lets the panel draw the same roads that Dijkstra uses. */
    static final int[][] ROADS = {
        {1, 2, 4}, {1, 3, 9}, {2, 3, 3}, {2, 4, 6}, {2, 5, 8}, {3, 5, 4}, {4, 5, 2}
    };

    private static final int SHIFTS = 3;
    private static final int TEAM = 2;
    private static final int FORMAT = 1;
    private static final String[] GIVEN_NAMES = {
        "An", "Binh", "Chi", "Dung", "Giang", "Hanh", "Khoa", "Lan", "Minh", "Nam",
        "Phuc", "Quynh", "Son", "Thao", "Vinh"
    };
    private static final String[] FAMILY_NAMES = {
        "Nguyen", "Tran", "Le", "Pham", "Hoang", "Vo", "Dang", "Bui", "Do", "Ngo"
    };

    public record Route(int hospital, int km, int[] path) {}
    public record Assignment(int doctorId, int homeHospital, int department, int servingHospital) {}

    private final RoadGraph roads = new RoadGraph(HOSPITALS);
    private Doctor[] doctors = createDoctors();

    public NetworkService() {
        for (int[] road : ROADS) roads.addRoad(road[0], road[1], road[2]);
    }

    /** IDs 1..150 run by hospital, department, shift and then position in the team. */
    private static Doctor[] createDoctors() {
        Doctor[] all = new Doctor[DOCTORS + 1];
        int id = 1;
        for (int h = 1; h <= HOSPITALS; h++) {
            for (int d = 1; d <= DEPARTMENTS; d++) {
                for (int s = 0; s < SHIFTS; s++) {
                    for (int i = 0; i < TEAM; i++) {
                        all[id] = new Doctor(id, h, d, s);
                        id++;
                    }
                }
            }
        }
        return all;
    }

    /** Closest eligible hospital other than the source, then lowest ID. Null if none. */
    public Route nearest(int source, boolean[] eligible) {
        checkHospital(source);
        if (eligible == null || eligible.length != HOSPITALS + 1) {
            throw new IllegalArgumentException("Eligibility mask needs indexes 0.." + HOSPITALS);
        }
        RoadGraph.Paths paths = roads.shortestPaths(source);
        int best = 0;
        for (int h = 1; h <= HOSPITALS; h++) {
            if (h == source || !eligible[h] || !paths.reachable(h)) continue;
            if (best == 0 || paths.distanceTo(h) < paths.distanceTo(best)) best = h;
        }
        return best == 0 ? null : new Route(best, paths.distanceTo(best), paths.pathTo(best));
    }

    /** Reserves the fairest idle doctor on duty, or returns null without any change. */
    public Assignment assignLocal(int hospital, int department, LocalDateTime now) {
        checkTeam(hospital, department, now);
        return reserve(hospital, department, hospital, now);
    }

    /** Reserves one doctor from the nearest hospital that has at least two idle, or null. */
    public Assignment borrow(int hospital, int department, LocalDateTime now) {
        checkTeam(hospital, department, now);
        Route route = nearest(hospital, doctorDonors(hospital, department, now));
        return route == null ? null : reserve(route.hospital(), department, hospital, now);
    }

    /** Ends an exam or a no-show. The doctor is idle at the home hospital immediately. */
    public void release(int doctorId, boolean completed, LocalDateTime now) {
        Doctor doctor = doctor(doctorId);
        checkTime(now);
        if (doctor.serving == 0) {
            throw new IllegalArgumentException("Doctor " + doctorId + " has no active assignment");
        }
        if (now.isBefore(doctor.assignedAt)) {
            throw new IllegalArgumentException("Release is earlier than the assignment");
        }
        doctor.finish(completed, now);
    }

    /** Current reservation of this doctor, or null when idle. */
    public Assignment assignmentOf(int doctorId) {
        Doctor d = doctor(doctorId);
        return d.serving == 0 ? null : new Assignment(d.id, d.hospital, d.department, d.serving);
    }

    /** Idle doctors of the home roster who are on duty at this time. */
    public int idleDoctors(int hospital, int department, LocalDateTime now) {
        checkTeam(hospital, department, now);
        Shift shift = Shift.at(now);
        int first = firstId(hospital, department, shift.index());
        int count = 0;
        for (int i = 0; i < TEAM; i++) {
            if (doctors[first + i].available(shift)) count++;
        }
        return count;
    }

    /** Hospitals able to lend a doctor. Index 0 is unused and the requester is always false. */
    public boolean[] doctorDonors(int requester, int department, LocalDateTime now) {
        checkTeam(requester, department, now);
        boolean[] eligible = new boolean[HOSPITALS + 1];
        for (int h = 1; h <= HOSPITALS; h++) {
            eligible[h] = h != requester && idleDoctors(h, department, now) >= MIN_IDLE_AT_DONOR;
        }
        return eligible;
    }

    public String doctorName(int doctorId) {
        int index = doctor(doctorId).id - 1;
        return GIVEN_NAMES[index % GIVEN_NAMES.length] + " "
            + FAMILY_NAMES[index / GIVEN_NAMES.length];
    }

    /** Writes the format number, then five fields for each doctor in ID order. */
    public void writeTo(DataOutput out) throws IOException {
        out.writeInt(FORMAT);
        for (int id = 1; id <= DOCTORS; id++) {
            Doctor d = doctors[id];
            out.writeInt(d.serving);
            out.writeInt(d.completed);
            writeTime(out, d.countDate);
            writeTime(out, d.lastRelease);
            writeTime(out, d.assignedAt);
        }
    }

    /** Replaces the state only after the complete section has been read and validated. */
    public void readFrom(DataInput in) throws IOException {
        prepareRestore(in).run();
    }

    /** Defer the swap until the other checkpoint sections are also validated. */
    public Runnable prepareRestore(DataInput in) throws IOException {
        int format = in.readInt();
        if (format != FORMAT) throw new IOException("Unsupported network format " + format);
        Doctor[] loaded = createDoctors();
        try {
            for (int id = 1; id <= DOCTORS; id++) {
                Doctor d = loaded[id];
                d.serving = in.readInt();
                d.completed = in.readInt();
                String text = in.readUTF();
                d.countDate = text.isEmpty() ? null : LocalDate.parse(text);
                text = in.readUTF();
                d.lastRelease = text.isEmpty() ? null : LocalDateTime.parse(text);
                text = in.readUTF();
                d.assignedAt = text.isEmpty() ? null : LocalDateTime.parse(text);
                if (d.serving < 0 || d.serving > HOSPITALS || !d.consistent()) {
                    throw new IOException("Invalid state for doctor " + id);
                }
            }
        } catch (DateTimeException e) {
            throw new IOException("Invalid date in network data", e);
        }
        return () -> doctors = loaded;
    }

    private static void writeTime(DataOutput out, Object time) throws IOException {
        out.writeUTF(time == null ? "" : time.toString());
    }

    /** Linear scan of one team. Nothing changes until a doctor has been found. */
    private Assignment reserve(int home, int department, int serving, LocalDateTime now) {
        Shift shift = Shift.at(now);
        int first = firstId(home, department, shift.index());
        Doctor best = null;
        for (int id = first; id < first + TEAM; id++) {
            Doctor d = doctors[id];
            if (d.available(shift) && (best == null || d.before(best, shift))) best = d;
        }
        if (best == null) return null;
        best.start(serving, shift, now);
        return assignmentOf(best.id);
    }

    private static int firstId(int hospital, int department, int shift) {
        return (((hospital - 1) * DEPARTMENTS + department - 1) * SHIFTS + shift) * TEAM + 1;
    }

    /** Package access gives the read-only panel its roster rows. */
    Doctor doctor(int id) {
        if (id < 1 || id > DOCTORS) throw new IllegalArgumentException("Unknown doctor " + id);
        return doctors[id];
    }

    private static void checkTeam(int hospital, int department, LocalDateTime now) {
        checkHospital(hospital);
        if (department < 1 || department > DEPARTMENTS) {
            throw new IllegalArgumentException("Unknown department " + department);
        }
        checkTime(now);
    }

    private static void checkHospital(int hospital) {
        if (hospital < 1 || hospital > HOSPITALS) {
            throw new IllegalArgumentException("Unknown hospital " + hospital);
        }
    }

    private static void checkTime(LocalDateTime now) {
        if (now == null) throw new IllegalArgumentException("Missing time");
    }
}
