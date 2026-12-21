package medicare.app;

import java.io.*;
import java.time.LocalDateTime;
import medicare.network.NetworkService;
import medicare.network.NetworkService.Route;
import medicare.reception.Reception;
import medicare.reception.Reception.Stage;
import medicare.reception.Reception.Visit;
import medicare.resources.ResourceService;
import medicare.resources.ResourceService.Disease;

/** Điều phối một lượt khám giữa tiếp nhận, bác sĩ, kho và giường. Mọi thao tác đều dùng giờ mô phỏng. */
public final class Clinic {
    public static final String[] HOSPITALS = {"Central", "Riverside", "Green Valley", "Sunrise", "City"};
    public static final String[] DEPARTMENTS = {"General Medicine", "Cardiology", "Neurology", "Pediatrics", "Orthopedics"};
    public static final String[] LEVELS = {"Critical", "Emergency", "Urgent", "Less Urgent", "Normal"};
    public final NetworkService network = new NetworkService();
    public final ResourceService resources = new ResourceService();
    public ClinicClock clock = new ClinicClock();
    public Reception reception = new Reception();
    private LocalDateTime now = clock.now();
    public LocalDateTime time() { return now; }

    /** Chuẩn bị năm lượt chờ ở Central và tồn kho ban đầu cho bài demo. */
    public void seed() {
        var expiry = now.toLocalDate().plusYears(1);
        for (int h = 1; h <= 5; h++) {
            for (int m = 1; m <= 30; m++) {
                // Cố ý để Central có 12 đơn vị thuốc số 1. Đơn cần 20 sẽ phải xin đúng 8 đơn vị.
                if (h == 1 && m == 1) { resources.receive(h,m,12,expiry); continue; }
                resources.receive(h,m,10,expiry);
                resources.receive(h,m,40,expiry.plusMonths(6));
            }
        }
        String[] names = {"An Pham", "Binh Vo", "Chi Nguyen", "Dung Tran", "Hanh Le"};
        int[] levels = {5,5,2,3,2};
        for (int i = 0; i < names.length; i++) {
            int p = reception.create(names[i],"",now.toLocalDate().minusYears(22+i),
                    "Unknown","","",now.toLocalDate());
            reception.register(p,1,1,levels[i],"Demo visit",now.minusMinutes(30-i*5L));
        }
        advance(now);
    }

    /** Xử lý thời gian đã trôi qua kể cả khi người dùng nhảy nhiều ngày bằng Edit time. */
    public void advance(LocalDateTime t) {
        require(!t.isBefore(now),"The clock cannot go before " + now.toLocalDate() + " " + now.toLocalTime().withNano(0) + ".");
        var exits = resources.advanceTo(t);
        var entries = resources.takeAllocations();
        int j = 0;
        // Trộn hai dãy sự kiện theo thời gian. Nếu cùng thời điểm thì phải trả giường trước khi cấp lại.
        for (var exit : exits) {
            while (j < entries.length && entries[j].at().isBefore(exit.at())) logBed(entries[j++]);
            reception.discharged(reception.visit(exit.visitId()),exit.at());
        }
        while (j < entries.length) logBed(entries[j++]);
        now = t;
    }
    private void logBed(ResourceService.Allocation a) {
        reception.log(a.at(),a.hospital(),a.visitId(),"Admitted from waitlist to bed " + a.bed());
    }
    public void adjust(LocalDateTime t, boolean pause) {
        clock.set(t,pause,now);
        advance(t);
    }
    private static void require(boolean ok, String message) {
        if (!ok) throw new IllegalArgumentException(message);
    }
    /** Kiểm tra viện đang chọn có thật sự phụ trách lượt này trước khi cho phép thao tác. */
    public Visit owned(int h, int id) {
        Visit v = reception.visit(id);
        require(v.hospital() == h,"Visit belongs to another hospital.");
        return v;
    }

    // Khi hoàn tác, Reception được tạo lại. Phải tìm lượt hiện tại theo mã trước khi sửa để tránh ghi
    // vào đối tượng cũ.
    private Visit current(Visit selected) {
        Visit live = owned(selected.hospital(),selected.id);
        require(live.patientId() == selected.patientId() && live.arrival.equals(selected.arrival)
                && live.department() == selected.department() && live.stage() == selected.stage()
                && live.doctor() == selected.doctor(), "Visit changed. Please select it again.");
        return live;
    }

    /**
     * Nút Call next và Doctor aid đi chung luồng. h là viện, d là khoa, borrow cho biết có xin bác sĩ
     * nơi khác không.
     */
    public String call(int h, int d, boolean borrow) {
        // Bước 1. Xem gốc heap của khoa. Việc tìm kiếm trên màn hình không làm thay đổi người đứng đầu.
        var head = reception.room(h,d).next();
        require(head != null,"No patients waiting in this department.");
        Visit v = owned(h,head.id());
        if (borrow) require(network.idleDoctors(h,d,now) == 0,"Local doctor available. Use Call next.");
        // Bước 2. Thử giữ một bác sĩ. Nếu không ai rảnh, dừng tại đây để bệnh nhân vẫn giữ chỗ.
        var doctor = borrow ? network.borrow(h,d,now) : network.assignLocal(h,d,now);
        require(doctor != null,(v.priority() <= 2 ? "Urgent alert! " : "") +
                (borrow ? "No donor with two idle doctors." : "No doctor is free. Request a doctor or wait.") +
                " Queue unchanged.");
        // Bước 3. Chỉ sau khi có bác sĩ mới lấy phiếu ra khỏi hàng và chuyển sang EXAM.
        reception.call(v,doctor.doctorId(),now);
        String text = reception.patient(v.patientId()).name() + "   →   Dr. " + network.doctorName(v.doctor());
        if (borrow) {
            boolean[] mask = new boolean[6];
            mask[doctor.homeHospital()] = true;
            text += "   •   Doctor aid via " + route(network.nearest(h,mask));
            reception.log(now,h,v.id,text);
            reception.log(now,doctor.homeHospital(),0,"Doctor #" + v.doctor() + " sent to H0" + h);
        }
        return text;
    }
    // Trả bác sĩ về viện gốc. completed phân biệt đã khám xong với trường hợp bệnh nhân không đến.
    private void release(Visit v, boolean completed) {
        var doctor = network.assignmentOf(v.doctor());
        network.release(v.doctor(),completed,now);
        if (doctor.homeHospital() != v.hospital())
            reception.log(now,doctor.homeHospital(),0,"Doctor #" + v.doctor() + " returned");
    }
    /** Khi bấm Mark absent, giải phóng bác sĩ nếu đã gọi khám rồi chuyển bệnh nhân sang No-shows. */
    public void absent(Visit v) {
        v = current(v);
        if (v.stage() == Stage.EXAM) release(v,false);
        reception.absent(v,now);
    }
    /**
     * Kiểm tra khoa đích trước khi trả bác sĩ. Reception.move dùng trạng thái hiện tại để quyết định
     * có đặt lại giờ chờ.
     */
    public void moveDepartment(Visit v, int d) {
        v = current(v);
        require(d >= 1 && d <= DEPARTMENTS.length,"Unknown department.");
        require(d != v.department(),"Choose a different department.");
        if (v.stage() == Stage.EXAM) release(v,true);
        reception.move(v,v.hospital(),d,now);
    }
    private static String route(Route r) {
        var text = new StringBuilder();
        for (int id : r.path()) {
            if (text.length() > 0) text.append(" → ");
            text.append("H0").append(id);
        }
        return text + " (" + r.km() + " km)";
    }
    /**
     * Chuyển viện cho hai trường hợp. Người chờ khám cần đúng khoa có bác sĩ rảnh, người chờ giường cần chỗ trống.
     */
    public String transfer(Visit v) {
        v = current(v);
        int source = v.hospital();
        boolean bed = v.needsBed() && resources.bedOf(source,v.id) == 0;
        require(bed || v.stage() == Stage.WAITING,"Select a visit waiting for a doctor or a bed.");
        boolean[] eligible = new boolean[6];
        for (int h = 1; h <= 5; h++)
            eligible[h] = bed ? resources.freeBeds(h) > 0 : network.idleDoctors(h,v.department(),now) > 0;
        // Sau khi lọc điều kiện, dùng Dijkstra chọn nơi gần nhất. Chưa tìm ra đích thì chưa xóa bệnh nhân ở viện cũ.
        Route r = network.nearest(source,eligible);
        require(r != null,"No hospital can receive this patient.");
        if (bed) {
            // Chỉ xóa khỏi hàng chờ giường cũ khi đã có nơi nhận.
            require(resources.removeWaiting(source,v.id),"Visit no longer waiting for a bed.");
            reception.moveForBed(v,r.hospital(),now);
            admit(v,disease(v).stayDays());
        } else reception.move(v,r.hospital(),v.department(),now);
        String text = (bed ? "Bed transfer   " : "Patient transfer   ") + route(r);
        reception.log(now,source,v.id,text);
        reception.log(now,r.hospital(),v.id,text);
        return text;
    }
    public String prescription(Disease disease) {
        var text = new StringBuilder(disease.name());
        for (var item : disease.items())
            text.append("   •   ").append(resources.medicineName(item.medicineId())).append(" × ").append(item.quantity());
        return text.toString();
    }
    // Mỗi khoa có năm bệnh. Ví dụ mã bệnh 6 là lựa chọn đầu tiên của khoa 2, tức chỉ số 0.
    public Disease disease(Visit v) {
        return resources.diseases(v.department())[(v.disease()-1)%5];
    }
    private String admit(Visit v, int days) {
        int bed = resources.admit(v.hospital(),v.id,v.priority(),days,now);
        String text = bed == 0 ? "Waiting for bed" : "Bed " + bed + " for " + days + " day(s)";
        reception.log(now,v.hospital(),v.id,text);
        return text;
    }
    /**
     * Complete exam nhận chỉ số bệnh do nhân viên chọn. Triệu chứng được lưu để đọc, không dùng để tự chẩn đoán.
     */
    public String finish(Visit v, int index) {
        v = current(v);
        require(v.stage() == Stage.EXAM,"Select an active exam.");
        var choices = resources.diseases(v.department());
        require(index >= 0 && index < choices.length,"Unknown diagnosis.");
        var diagnosis = choices[index];
        release(v,true);
        // Ghi chẩn đoán trước, sau đó xử lý hai nhu cầu độc lập là giường và thuốc.
        reception.finish(v,diagnosis.id(),prescription(diagnosis),diagnosis.stayDays()>0,now);
        String result = diagnosis.stayDays() == 0 ? "Outpatient" : admit(v,diagnosis.stayDays());
        // Nếu đủ thuốc thì đánh dấu đã cấp. Nếu thiếu, giữ nguyên đơn để nhân viên thử lại ở Care.
        if (resources.dispense(v.hospital(),diagnosis.items(),now.toLocalDate())) {
            reception.dispensed(v,now);
            return result + "   •   Prescription dispensed";
        }
        reception.log(now,v.hospital(),v.id,"Pending medicine");
        return result + "   •   Medicine shortage. Request aid in Care.";
    }

    /**
     * Tìm đủ nơi cấp cho từng thuốc còn thiếu rồi mới chuyển. Nếu thiếu một món, các kho vẫn nguyên vẹn.
     */
    public String retry(Visit v) {
        v = current(v);
        require(v.pending(),"No pending prescription.");
        int h = v.hospital();
        var day = now.toLocalDate();
        var items = disease(v).items();
        int[] required = new int[31];
        for (var item : items) required[item.medicineId()] += item.quantity();
        // Mỗi thuốc có thể lấy từ một viện khác nhau. Một viện phải cấp đủ phần thiếu của loại thuốc đó.
        Route[] donors = new Route[31];
        for (int m = 1; m <= 30; m++) {
            // Số phải xin bằng số cần cho đơn trừ số còn sử dụng được ở viện đang khám.
            required[m] -= resources.stock(h,m,day);
            if (required[m] <= 0) continue;
            boolean[] eligible = new boolean[6];
            for (int from = 1; from <= 5; from++) eligible[from] = resources.stock(from,m,day) >= required[m];
            donors[m] = network.nearest(h,eligible);
            require(donors[m] != null,"No single donor can supply " + required[m] + " × " + resources.medicineName(m));
        }
        for (int m = 1; m <= 30; m++) {
            // Bắt đầu chuyển sau khi đã kiểm tra mọi loại. Bỏ qua thuốc mà viện mình có đủ.
            if (donors[m] == null) continue;
            int from = donors[m].hospital();
            require(resources.transfer(from,h,m,required[m],day),"Transfer failed.");
            String note = "Medicine aid   " + resources.medicineName(m) + " × " + required[m] +
                    "   from H0" + from + " to H0" + h + "   search route " + route(donors[m]);
            reception.log(now,h,v.id,note);
            reception.log(now,from,0,note);
        }
        require(resources.dispense(h,items,day),"Unable to fill prescription.");
        reception.dispensed(v,now);
        return "Prescription dispensed. See history for transfers.";
    }

    /**
     * Ghi đồng hồ, tiếp nhận, bác sĩ và tài nguyên thành một dãy byte. restore phải đọc đúng thứ tự này.
     */
    public byte[] snapshot() throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            out.writeInt(1); out.writeUTF(now.toString()); clock.writeTo(out);
            reception.writeTo(out); network.writeTo(out); resources.writeTo(out);
        }
        return bytes.toByteArray();
    }
    /**
     * Dùng khi mở lại ứng dụng và khi hoàn tác. Đọc vào biến tạm trước khi thay đổi trạng thái đang dùng.
     */
    public void restore(byte[] data) throws IOException {
        try (var in = new DataInputStream(new ByteArrayInputStream(data))) {
            if (in.readInt() != 1) throw new IOException("Unsupported checkpoint format");
            var restoredTime = LocalDateTime.parse(in.readUTF());
            var restoredClock = new ClinicClock();
            restoredClock.readFrom(in);
            var restoredReception = Reception.readFrom(in);
            Runnable installNetwork = network.prepareRestore(in);
            Runnable installResources = resources.prepareRestore(in);
            // Còn byte thừa nghĩa là dữ liệu và cách đọc không khớp. Dừng trước khi thay bất kỳ phân hệ nào.
            if (in.available() != 0) throw new IOException("Incomplete checkpoint read");
            now = restoredTime;
            clock = restoredClock;
            reception = restoredReception;
            installNetwork.run();
            installResources.run();
        } catch (java.time.DateTimeException | IllegalArgumentException | IndexOutOfBoundsException ex) {
            throw new IOException("Invalid checkpoint data",ex);
        }
    }
}
