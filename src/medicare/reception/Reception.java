package medicare.reception;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import medicare.dsa.DynamicArray;
import medicare.dsa.LongMap;
import medicare.reception.WaitingRoom.Ticket;

/**
 * Quản lý hồ sơ và lượt khám. Một bệnh nhân có thể khám nhiều lần, mỗi lượt chỉ thuộc một viện tại một thời điểm.
 */
public final class Reception {
    /** Hồ sơ P lưu thông tin dùng lại sau mỗi lần đến viện. Ngày sinh null dành cho hồ sơ tạm. */
    public record Patient(int id, String name, String cccd, LocalDate birth, String gender,
                          String phone, String address) {
        public boolean temporary() { return birth == null; }
        public String birthText() { return temporary() ? "Unknown" : birth.toString(); }
    }
    /**
     * Một dòng lịch sử thuộc đúng một viện. visitId bằng 0 khi sự kiện không gắn với bệnh nhân, ví dụ nhập kho.
     */
    public record Event(LocalDateTime at, int hospital, int visitId, String detail) {}
    // Luồng thường gặp là WAITING → EXAM → CARE → CLOSED. ABSENT cho phép quay lại, CANCELLED kết thúc lượt.
    public enum Stage { WAITING, EXAM, ABSENT, CARE, CLOSED, CANCELLED }

    /**
     * Lượt V lưu thông tin của một lần đến khám. P4 có thể từng khám ở V4 và quay lại ở V7 với triệu chứng khác.
     */
    public static final class Visit {
        public final int id;
        private int patientId;
        public int patientId() { return patientId; }
        private String symptoms;
        public String symptoms() { return symptoms; }
        // Giờ đăng ký gốc giữ nguyên qua các lần chuyển. Giờ bắt đầu chờ ở khoa nằm trong WaitingRoom.Ticket.
        public final LocalDateTime arrival;
        private int hospital, department, priority, doctor, disease;
        private Stage stage = Stage.WAITING;
        private boolean medicinePending, needsBed;

        private Visit(int id, int patient, int h, int d, int level, String symptoms, LocalDateTime now) {
            this.id = id;
            patientId = patient;
            hospital = h;
            department = d;
            priority = level;
            this.symptoms = symptoms;
            arrival = now;
        }
        public int hospital() { return hospital; }
        public int department() { return department; }
        public int priority() { return priority; }
        public int doctor() { return doctor; }
        public int disease() { return disease; }
        public Stage stage() { return stage; }
        public boolean pending() { return medicinePending; }
        public boolean needsBed() { return needsBed; }
    }

    // Hai chỉ số lần lượt là viện và khoa. Ví dụ rooms[2][1] là hàng Nội tổng quát của Riverside.
    private final WaitingRoom[][] rooms = new WaitingRoom[6][6];
    private final DynamicArray<Patient> people = new DynamicArray<>();
    private final DynamicArray<Visit> visits = new DynamicArray<>();
    private final DynamicArray<Event> history = new DynamicArray<>();
    // Khóa là mã bệnh nhân. Tra nhanh để chặn việc mở hai lượt cùng lúc, kể cả ở hai viện khác nhau.
    private final LongMap<Visit> active = new LongMap<>();
    // Khóa là CCCD đã chuyển sang số để tra cứu. Hồ sơ vẫn giữ chuỗi gốc để hiển thị các số 0 ở đầu.
    private final LongMap<Patient> citizens = new LongMap<>();
    private long sequence;
    private int retired;

    public Reception() {
        for (int h = 1; h <= 5; h++)
            for (int d = 1; d <= 5; d++) rooms[h][d] = new WaitingRoom();
    }
    public int eventCount() { return history.size(); }
    public Event event(int index) { return history.get(index); }
    public int visitCount() { return visits.size(); }
    // Số hồ sơ còn dùng có thể nhỏ hơn mã lớn nhất vì có những mã đã được hợp nhất.
    public int patientCount() { return people.size()-retired; }
    public int lastPatientId() { return people.size(); }
    public boolean hasPatient(int id) {
        return id > 0 && id <= people.size() && people.get(id-1)!=null;
    }
    public Patient patient(int id) {
        require(hasPatient(id), "Unknown or merged patient ID.");
        return people.get(id - 1);
    }
    public Visit visit(int id) {
        require(id > 0 && id <= visits.size(), "Unknown visit.");
        return visits.get(id - 1);
    }
    public WaitingRoom room(int h, int d) {
        require(h >= 1 && h <= 5 && d >= 1 && d <= 5, "Invalid hospital or department.");
        return rooms[h][d];
    }
    private WaitingRoom room(Visit v) { return room(v.hospital, v.department); }
    // Sau khi hoàn tác, một biến cũ có thể vẫn trỏ tới lượt trước lúc khôi phục. Không cho sửa nhầm bản cũ.
    private void requireLive(Visit v) {
        require(v != null && visit(v.id) == v, "Visit changed. Please select it again.");
    }
    private static void require(boolean ok, String message) {
        if (!ok) throw new IllegalArgumentException(message);
    }

    /** Kiểm tra thông tin trước khi cấp mã và đưa hồ sơ vào mảng cùng bảng tra CCCD. */
    public int create(String name, String cccd, LocalDate birth, String gender, String phone,
                      String address, LocalDate today) {
        Patient p = validated(people.size()+1,name,cccd,birth,gender,phone,address,today);
        addPatient(p);
        return p.id();
    }

    /** Chỉ dùng lại mã bệnh nhân nếu CCCD, họ tên và ngày sinh cùng khớp. */
    public int identifyOrCreate(String name,String cccd,LocalDate birth,String gender,
                                String phone,String address,LocalDate today) {
        Patient match=byCccd(cccd);
        if (match==null) return create(name,cccd,birth,gender,phone,address,today);
        require(match.birth.equals(birth) && match.name.equalsIgnoreCase(name.strip()),
                "Check the CCCD, full name and birth date.");
        return match.id;
    }

    /**
     * Tiếp nhận khẩn cấp khi chưa biết tên hoặc ngày sinh. Dùng mã riêng để phân biệt nhiều bệnh nhân vô danh.
     */
    public int createTemporary() {
        int id = people.size()+1;
        addPatient(new Patient(id,"Unknown Patient #"+id,"",null,"Unknown","",""));
        return id;
    }

    public boolean hasActiveVisit(int patientId) { return active.get(patientId)!=null; }

    public Patient byCccd(String text) {
        String value = text.strip();
        return value.matches("[0-9]{12}") ? citizens.get(Long.parseLong(value)) : null;
    }

    /**
     * Chuyển các lượt của hồ sơ tạm sang hồ sơ đã xác định. Giữ mã lượt nên không cần đổi mã trong
     * hàng đợi, giường hay lịch sử.
     */
    public void merge(int source, int target, int hospital, LocalDateTime now) {
        Patient from = patient(source), to = patient(target);
        // Có thể đã biết tên và ngày sinh trước khi tìm thấy CCCD. Chỉ cho gộp hồ sơ
        // chưa có số khi cả hai thông tin đã lưu đều khớp với người có CCCD.
        boolean lateId=!from.temporary() && from.cccd.isEmpty() && !to.cccd.isEmpty()
                && from.name.equalsIgnoreCase(to.name) && from.birth.equals(to.birth);
        require(!to.temporary() && (from.temporary() || lateId),"Check the CCCD, full name and birth date.");
        // Nếu cả hai bên đều đang có lượt chưa kết thúc, gộp ngay sẽ phá quy tắc một người chỉ có một lượt đang mở.
        Visit current = active.get(source);
        require(current == null || active.get(target)==null,
                "Both records have active visits. Resolve the duplicate visit before merging.");
        int last = 0;
        for (int i=0;i<visits.size();i++) {
            Visit v = visits.get(i);
            if (v.patientId==source) {
                // Chỉ đổi liên kết đến hồ sơ. Lần khám, chẩn đoán, đơn thuốc và thời gian ban đầu vẫn giữ nguyên.
                v.patientId=target;
                last=v.id;
            }
        }
        if (current!=null) {
            active.remove(source);
            active.put(target,current);
        }
        // Để trống ô của hồ sơ tạm. Xóa hẳn phần tử sẽ làm lệch chỉ số của các bệnh nhân phía sau.
        people.set(source-1,null);
        retired++;
        log(now,hospital,last,"Merged "+(from.temporary() ? "temporary " : "")+"P"+source+" into P"+target);
    }

    /** Kiểm tra dữ liệu mới trước khi gỡ CCCD cũ. Nếu nhập sai, hồ sơ cũ vẫn tra cứu được. */
    public void updatePatient(int id, String name, String cccd, LocalDate birth, String gender,
                              String phone, String address, LocalDate today) {
        Patient old = patient(id);
        Patient next = validated(id,name,cccd,birth,gender,phone,address,today);
        if (!old.cccd.isEmpty()) citizens.remove(Long.parseLong(old.cccd));
        people.set(id-1,next);
        if (!next.cccd.isEmpty()) citizens.put(Long.parseLong(next.cccd),next);
    }

    private Patient validated(int id, String name, String cccd, LocalDate birth, String gender,
                              String phone, String address, LocalDate today) {
        name = name.strip();
        cccd = cccd.strip();
        phone = phone.strip();
        address = address.strip();
        require(!name.isEmpty() && name.length() <= 120, "Enter a name (up to 120 characters).");
        // Swing hiểu chữ bắt đầu bằng <html> là mã trang web, vì vậy không nhận dấu < và > trong tên.
        require(name.indexOf('<') < 0 && name.indexOf('>') < 0, "Remove < and > from the name.");
        require(birth != null && !birth.isAfter(today) && birth.isAfter(today.minusYears(130)),
                "Check the date of birth.");
        require(phone.matches("[0-9+() .-]{0,20}"), "Use digits, spaces and + ( ) . - for the phone (up to 20 characters).");
        require(address.length() <= 255, "Use at most 255 characters for the address.");
        require(cccd.isEmpty() || cccd.matches("[0-9]{12}"), "CCCD must be blank or 12 digits.");
        if (!cccd.isEmpty()) {
            Patient existing = citizens.get(Long.parseLong(cccd));
            if (existing != null && existing.id()!=id)
                throw new IllegalArgumentException("CCCD already in use.");
        }
        require("Male".equals(gender) || "Female".equals(gender) || "Unknown".equals(gender),
                "Choose Male, Female or Unknown.");
        return new Patient(id,name,cccd,birth,gender,phone,address);
    }
    private void addPatient(Patient p) {
        people.add(p);
        if (!p.cccd.isEmpty()) citizens.put(Long.parseLong(p.cccd), p);
    }

    public void log(LocalDateTime now, int hospital, int visit, String detail) {
        history.add(new Event(now, hospital, visit, detail));
    }
    private void note(Visit v, LocalDateTime now, String detail) {
        log(now, v.hospital, v.id, "D0" + v.department + "   " + detail);
    }

    /**
     * Tạo lượt từ mã hồ sơ có sẵn, thêm phiếu vào hàng của khoa và ghi lịch sử. Một người quay lại
     * dùng cùng mã hồ sơ nhưng nhận mã lượt mới.
     */
    public Visit register(int patientId, int hospital, int department, int priority,
                          String symptoms, LocalDateTime now) {
        require(!patient(patientId).temporary() || priority==1 || priority==2,
                "Unidentified patients require Critical or Emergency priority.");
        require(active.get(patientId) == null, "Patient already has an active visit.");
        require(symptoms.length() <= 500, "Use at most 500 characters for symptoms.");
        Visit v = new Visit(visits.size() + 1, patientId, hospital, department, priority, symptoms, now);
        // Tăng số thứ tự trước khi thêm để hai bệnh nhân cùng mức, đăng ký cùng giây vẫn có thứ tự rõ ràng.
        room(v).enter(v.id, priority, now, ++sequence);
        visits.add(v);
        active.put(patientId, v);
        note(v, now, "Registered at level " + priority + "   " + symptoms);
        return v;
    }

    /** Chỉ sửa triệu chứng của lượt đang chờ. Ghi thêm sự kiện để giữ cả nội dung tiếp nhận và lần sửa. */
    public void correctSymptoms(Visit v, String symptoms, LocalDateTime now) {
        requireLive(v);
        require(v.stage==Stage.WAITING,"Select a waiting visit.");
        require(symptoms.length()<=500,"Use at most 500 characters for symptoms.");
        if (!v.symptoms.equals(symptoms)) {
            v.symptoms=symptoms;
            note(v,now,"Symptoms corrected: "+symptoms);
        }
    }
    /** Đồng bộ mức ưu tiên trên phiếu trong heap với mức được lưu trong lượt khám. */
    public void change(Visit v, int priority, LocalDateTime now) {
        requireLive(v);
        // Chặn trước khi sửa phiếu để giữ nguyên thứ tự chờ nếu chưa xác định danh tính.
        require(!patient(v.patientId).temporary() || priority==1 || priority==2,
                "Unidentified patients require Critical or Emergency priority.");
        room(v).changeLevel(v.id, priority, now, ++sequence);
        if (v.priority != priority) {
            note(v, now, "Priority " + v.priority + " → " + priority);
            v.priority = priority;
        }
    }
    /**
     * Kiểm tra có bác sĩ và đúng người đầu hàng trước khi bỏ phiếu và chuyển trạng thái sang đang khám.
     */
    public void call(Visit v, int doctor, LocalDateTime now) {
        requireLive(v);
        require(doctor > 0 && v.stage == Stage.WAITING && room(v).next().id() == v.id,
                "Only the next waiting patient can be called with a doctor.");
        room(v).remove(v.id);
        v.stage = Stage.EXAM;
        v.doctor = doctor;
        note(v, now, "Exam started with doctor #" + doctor);
    }
    /** Giữ lượt ở trạng thái vắng mặt để có thể gọi lại, nhưng không tiếp tục chiếm chỗ trong hàng. */
    public void absent(Visit v, LocalDateTime now) {
        requireLive(v);
        require(v.stage == Stage.EXAM || v.stage == Stage.WAITING, "Patient is not waiting or called.");
        room(v).remove(v.id);
        v.doctor = 0;
        v.stage = Stage.ABSENT;
        note(v, now, "No-show");
    }
    /** Quay lại sau khi vắng mặt. Giữ mức ưu tiên, cấp số thứ tự và thời gian chờ mới từ lúc trở lại. */
    public void rejoin(Visit v, LocalDateTime now) {
        requireLive(v);
        require(v.stage == Stage.ABSENT, "Only an absent patient can rejoin.");
        room(v).enter(v.id, v.priority, now, ++sequence);
        v.stage = Stage.WAITING;
        note(v, now, "Returned to queue");
    }
    /** Kết thúc lượt chờ hoặc vắng mặt. Xóa khỏi bảng lượt đang mở để bệnh nhân đăng ký lại được. */
    public void cancel(Visit v, LocalDateTime now) {
        requireLive(v);
        require(v.stage == Stage.WAITING || v.stage == Stage.ABSENT, "Cannot cancel this visit.");
        room(v).remove(v.id);
        v.stage = Stage.CANCELLED;
        active.remove(v.patientId);
        note(v, now, "Cancelled");
    }
    /** Sửa nhầm khoa trước khám và chuyển khoa sau khám có quy tắc tính thời gian chờ khác nhau. */
    public void move(Visit v, int hospital, int department, LocalDateTime now) {
        requireLive(v);
        require(v.hospital != hospital || v.department != department, "Choose another destination.");
        WaitingRoom target = room(hospital, department);
        boolean referral = v.stage == Stage.EXAM;
        if (referral) {
            require(v.hospital == hospital, "Referral must be within the hospital.");
            // Đã được khám ở khoa cũ nên xếp lại từ giờ chuyển đến khoa mới.
            target.enter(v.id, v.priority, now, ++sequence);
        } else {
            require(v.stage == Stage.WAITING, "Visit is not waiting.");
            // Chưa được khám nên chuyển nguyên phiếu, giữ cả giờ vào hàng lẫn thứ tự trong mức ưu tiên.
            room(v).transferTo(target, v.id);
        }
        note(v, now, (referral ? "Exam ended, referral" : v.hospital == hospital ? "Corrected department" :
                "Hospital transfer") + " → H0" + hospital + " D0" + department);
        v.hospital = hospital;
        v.department = department;
        v.stage = Stage.WAITING;
        v.doctor = 0;
    }

    /** Lưu một chẩn đoán đúng khoa. Clinic sẽ cấp thuốc và xếp giường theo bệnh vừa chọn. */
    public void finish(Visit v, int disease, String description, boolean needsBed, LocalDateTime now) {
        requireLive(v);
        require(v.stage == Stage.EXAM && disease > 0 && (disease - 1) / 5 + 1 == v.department,
                "Choose one diagnosis from the current department.");
        v.stage = Stage.CARE;
        v.disease = disease;
        v.doctor = 0;
        v.medicinePending = true;
        v.needsBed = needsBed;
        note(v, now, "Exam completed   " + description);
    }
    // Chuyển nơi điều trị sau chẩn đoán. Không đưa bệnh nhân trở lại hàng chờ bác sĩ.
    public void moveForBed(Visit v, int hospital, LocalDateTime now) {
        requireLive(v);
        require(v.needsBed && hospital != v.hospital, "Invalid admission transfer.");
        room(hospital, v.department);
        note(v, now, "Bed transfer to H0" + hospital);
        v.hospital = hospital;
    }
    public void dispensed(Visit v, LocalDateTime now) {
        requireLive(v);
        require(v.medicinePending, "Prescription already dispensed.");
        v.medicinePending = false;
        note(v, now, "Prescription dispensed");
        closeIfDone(v);
    }
    public void discharged(Visit v, LocalDateTime now) {
        requireLive(v);
        require(v.needsBed, "No admission to discharge.");
        v.needsBed = false;
        note(v, now, "Discharged");
        closeIfDone(v);
    }
    // Xuất viện và nhận thuốc có thể đến theo hai thứ tự. Chỉ đóng lượt khi cả hai việc đều xong.
    private void closeIfDone(Visit v) {
        if (!v.medicinePending && !v.needsBed) {
            v.stage = Stage.CLOSED;
            active.remove(v.patientId);
        }
    }

    /**
     * Lưu hồ sơ, lượt khám và sự kiện. Với lượt đang chờ, lưu thêm các mốc trên phiếu để mở lại không mất thứ tự.
     */
    public void writeTo(DataOutput out) throws IOException {
        out.writeLong(sequence);
        out.writeInt(people.size());
        for (int i = 0; i < people.size(); i++) {
            Patient p = people.get(i);
            // Tên rỗng đánh dấu ô đã hợp nhất. Ngày sinh rỗng đánh dấu bệnh nhân chưa xác định danh tính.
            if (p==null) { out.writeUTF(""); continue; }
            out.writeUTF(p.name); out.writeUTF(p.cccd); out.writeUTF(p.temporary() ? "" : p.birth.toString());
            out.writeUTF(p.gender); out.writeUTF(p.phone); out.writeUTF(p.address);
        }
        out.writeInt(visits.size());
        for (int i = 0; i < visits.size(); i++) {
            Visit v = visits.get(i);
            out.writeInt(v.patientId); out.writeInt(v.hospital); out.writeInt(v.department);
            out.writeInt(v.priority); out.writeUTF(v.symptoms); out.writeUTF(v.arrival.toString());
            out.writeUTF(v.stage.name()); out.writeInt(v.doctor); out.writeInt(v.disease);
            out.writeBoolean(v.medicinePending); out.writeBoolean(v.needsBed);
            if (v.stage == Stage.WAITING) {
                Ticket t = room(v).find(v.id);
                out.writeUTF(t.joined().toString()); out.writeUTF(t.levelSince().toString());
                out.writeLong(t.sequence());
            }
        }
        out.writeInt(history.size());
        for (int i = 0; i < history.size(); i++) {
            Event e = history.get(i);
            out.writeUTF(e.at.toString()); out.writeInt(e.hospital);
            out.writeInt(e.visitId); out.writeUTF(e.detail);
        }
    }
    private static int readCount(DataInput in) throws IOException {
        int n = in.readInt();
        if (n < 0) throw new IOException("Invalid reception record count");
        return n;
    }
    /**
     * Đọc lần lượt theo thứ tự ghi. Dựng lại bảng băm và heap từ dữ liệu gốc để không phải lưu vị trí trong mảng.
     */
    public static Reception readFrom(DataInput in) throws IOException {
        Reception r = new Reception();
        r.sequence = in.readLong();
        if (r.sequence < 0) throw new IOException("Invalid queue sequence");
        int count = readCount(in);
        for (int i = 1; i <= count; i++) {
            String name = in.readUTF();
            if (name.isEmpty()) { r.people.add(null); r.retired++; continue; }
            String cccd = in.readUTF(), dob = in.readUTF();
            LocalDate birth = dob.isEmpty() ? null : LocalDate.parse(dob);
            if (birth==null && !cccd.isEmpty()) throw new IOException("Temporary patient with CCCD");
            // Đổi các nhãn giới tính ở bản lưu cũ về ba lựa chọn hiện tại.
            String gender = switch (in.readUTF()) {
                case "Male", "M" -> "Male";
                case "Female", "F" -> "Female";
                default -> "Unknown";
            };
            var p = new Patient(i,name,cccd,birth,gender,in.readUTF(),in.readUTF());
            if (!p.cccd.isEmpty() && (!p.cccd.matches("[0-9]{12}") || r.citizens.get(Long.parseLong(p.cccd))!=null))
                throw new IOException("Invalid or duplicate patient identifier");
            r.addPatient(p);
        }
        count = readCount(in);
        for (int i = 1; i <= count; i++) {
            Visit v = new Visit(i, in.readInt(), in.readInt(), in.readInt(), in.readInt(), in.readUTF(),
                    LocalDateTime.parse(in.readUTF()));
            v.stage = Stage.valueOf(in.readUTF()); v.doctor = in.readInt(); v.disease = in.readInt();
            v.medicinePending = in.readBoolean(); v.needsBed = in.readBoolean();
            if (!r.hasPatient(v.patientId) || v.hospital < 1 || v.hospital > 5
                    || v.department < 1 || v.department > 5 || v.priority < 1 || v.priority > 5
                    || (v.stage == Stage.EXAM ? v.doctor <= 0 : v.doctor != 0)
                    || (v.stage == Stage.CARE) != (v.medicinePending || v.needsBed))
                throw new IOException("Invalid visit record");
            r.visits.add(v);
            if (v.stage != Stage.CANCELLED && v.stage != Stage.CLOSED) {
                if (r.active.get(v.patientId)!=null) throw new IOException("Duplicate active visit");
                // Khôi phục khóa đang hoạt động để sau khi mở lại vẫn chặn đăng ký trùng.
                r.active.put(v.patientId, v);
            }
            if (v.stage == Stage.WAITING) {
                r.room(v).add(new Ticket(i, v.priority, LocalDateTime.parse(in.readUTF()),
                        LocalDateTime.parse(in.readUTF()), in.readLong()));
            }
        }
        count = readCount(in);
        for (int i = 0; i < count; i++) {
            var at = LocalDateTime.parse(in.readUTF());
            int hospital = in.readInt(), visit = in.readInt();
            if (hospital < 1 || hospital > 5 || visit < 0 || visit > r.visitCount())
                throw new IOException("Invalid activity record");
            r.log(at,hospital,visit,in.readUTF());
        }
        return r;
    }
}
