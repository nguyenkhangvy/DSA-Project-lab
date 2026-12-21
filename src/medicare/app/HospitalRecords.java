package medicare.app;

import medicare.reception.Reception;
import medicare.reception.Reception.Event;

/**
 * Giới hạn danh sách bệnh nhân và lịch sử theo bệnh viện đang mở, kể cả sự kiện phát sinh sau khi mở màn hình.
 */
final class HospitalRecords {
    private final int hospital;
    private final boolean[] saved;

    HospitalRecords(int hospital, boolean[] saved) {
        this.hospital=hospital;
        this.saved=saved;
    }

    // Sự kiện cũ phải có trong kết quả SQL. Sự kiện mới chưa nằm trong mảng đó nên kiểm tra trực tiếp mã viện.
    boolean includes(Reception r,int index) {
        return r.event(index).hospital()==hospital && (index>=saved.length || saved[index]);
    }

    // Bản lưu cũ gắn mã lượt khám vào nhật ký bên cho mượn. Ẩn liên kết đó để bên viện trợ chỉ thấy
    // tài nguyên đã gửi.
    int visitId(Event e) {
        String text=e.detail();
        if (e.hospital()!=hospital || text.startsWith("Doctor #")
                || (text.startsWith("Medicine aid   ") && text.contains("   from H0"+hospital+" to ")))
            return 0;
        return e.visitId();
    }

    /**
     * Đánh dấu người đã được viện tiếp nhận bằng cách duyệt lịch sử cục bộ.
     * Dùng mã lượt để tra mã bệnh nhân hiện tại nên các lượt của hồ sơ tạm vẫn hiện sau hợp nhất.
     */
    boolean[] patients(Reception r) {
        boolean[] local=new boolean[r.lastPatientId()+1];
        for (int i=0;i<r.eventCount();i++) {
            if (!includes(r,i)) continue;
            int id=visitId(r.event(i));
            if (id>0) local[r.visit(id).patientId()]=true;
        }
        return local;
    }
}
