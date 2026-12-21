package medicare.network;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Quản lý đường đi và bác sĩ của năm bệnh viện.
 * Mọi mốc thời gian do lớp gọi truyền vào và phải đi theo chiều tiến.
 */
public final class NetworkService {
    public static final int HOSPITALS = 5;
    public static final int DEPARTMENTS = 5;
    public static final int DOCTORS = 150;

    /** Viện cho mượn phải còn ít nhất một bác sĩ rảnh sau khi cử người đi. */
    static final int MIN_IDLE_AT_DONOR = 2;
    /** Màn hình bản đồ dùng chính đồ thị mà thuật toán Dijkstra dùng để tính đường đi. */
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

    /** Mã 1 đến 150 được đánh theo bệnh viện, khoa, ca trực rồi vị trí trong kíp. */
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

    /**
     * Chọn viện đủ điều kiện gần nhất, loại nơi yêu cầu. Nếu bằng nhau chọn mã nhỏ hơn. Trả null nếu
     * không có nơi phù hợp.
     */
    public Route nearest(int source, boolean[] eligible) {
        checkHospital(source);
        if (eligible == null || eligible.length != HOSPITALS + 1) {
            throw new IllegalArgumentException("Eligibility mask needs indexes 0.." + HOSPITALS);
        }
        // Tính đường qua mọi viện trước. Một viện không đủ điều kiện nhận bệnh nhân vẫn có thể nằm trên đường đi.
        RoadGraph.Paths paths = roads.shortestPaths(source);
        int best = 0;
        for (int h = 1; h <= HOSPITALS; h++) {
            if (h == source || !eligible[h] || !paths.reachable(h)) continue;
            if (best == 0 || paths.distanceTo(h) < paths.distanceTo(best)) best = h;
        }
        return best == 0 ? null : new Route(best, paths.distanceTo(best), paths.pathTo(best));
    }

    /** Tuyến qua ít con đường nhất theo BFS, chỉ để so sánh trên bản đồ. Có thể dài hơn tuyến Dijkstra. */
    public Route fewestRoads(int source, int target) {
        checkHospital(source);
        checkHospital(target);
        RoadGraph.Paths paths = roads.fewestRoads(source);
        return source == target || !paths.reachable(target) ? null
            : new Route(target, paths.distanceTo(target), paths.pathTo(target));
    }

    /** Chọn và đánh dấu bận cho một bác sĩ tại chỗ theo quy tắc phân công. Trả null nếu không ai rảnh. */
    public Assignment assignLocal(int hospital, int department, LocalDateTime now) {
        checkTeam(hospital, department, now);
        return reserve(hospital, department, hospital, now);
    }

    /** Mượn bác sĩ từ viện gần nhất có ít nhất hai người rảnh cùng khoa. Trả null nếu không thể mượn. */
    public Assignment borrow(int hospital, int department, LocalDateTime now) {
        checkTeam(hospital, department, now);
        Route route = nearest(hospital, doctorDonors(hospital, department, now));
        return route == null ? null : reserve(route.hospital(), department, hospital, now);
    }

    /** Kết thúc khám hoặc ghi nhận vắng mặt. Bác sĩ ngừng phục vụ và trở về viện gốc. */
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

    /** Tra nhiệm vụ hiện tại của bác sĩ. Kết quả null nghĩa là không có lượt khám đang phụ trách. */
    public Assignment assignmentOf(int doctorId) {
        Doctor d = doctor(doctorId);
        return d.serving == 0 ? null : new Assignment(d.id, d.hospital, d.department, d.serving);
    }

    /** Đếm bác sĩ thuộc viện này, đang trong ca và chưa nhận lượt khám. */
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

    /** Mảng đánh dấu viện có thể cho mượn người. Bỏ qua ô 0 và luôn loại chính viện yêu cầu. */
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

    /** Ghi phiên bản định dạng rồi ghi năm trường trạng thái của từng bác sĩ theo thứ tự mã. */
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

    /** Chỉ thay dữ liệu đang dùng sau khi đã đọc và kiểm tra xong toàn bộ phần bác sĩ. */
    public void readFrom(DataInput in) throws IOException {
        prepareRestore(in).run();
    }

    /** Trì hoãn việc thay mảng bác sĩ cho tới khi các phần khác của bản lưu cũng được kiểm tra xong. */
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

    /**
     * Duyệt tuyến tính từng bác sĩ trong một kíp. Chỉ đổi trạng thái sau khi tìm được người phù hợp nhất.
     */
    private Assignment reserve(int home, int department, int serving, LocalDateTime now) {
        Shift shift = Shift.at(now);
        int first = firstId(home, department, shift.index());
        // Chưa chọn ai. Duyệt từng người trong kíp và giữ người tốt nhất trong số đã xét.
        Doctor best = null;
        for (int id = first; id < first + TEAM; id++) {
            Doctor d = doctors[id];
            if (d.available(shift) && (best == null || d.before(best, shift))) best = d;
        }
        if (best == null) return null;
        // Chỉ đến đây mới đánh dấu bận, tránh giữ chỗ cho những người đã bị loại khi so sánh.
        best.start(serving, shift, now);
        return assignmentOf(best.id);
    }

    // Mỗi kíp chiếm một đoạn liên tiếp trong mảng. Tính ô đầu để chỉ duyệt đúng khoa và đúng ca.
    private static int firstId(int hospital, int department, int shift) {
        return (((hospital - 1) * DEPARTMENTS + department - 1) * SHIFTS + shift) * TEAM + 1;
    }

    /** Cho bảng danh sách trong cùng gói đọc thông tin bác sĩ theo mã. */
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
