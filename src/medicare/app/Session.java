package medicare.app;

import medicare.store.Database;

/** Mỗi lần nhấn nút tạo một lệnh. Nếu xử lý hoặc lưu thất bại, khôi phục tất cả phân hệ về trước lệnh. */
public final class Session {
    public final Clinic clinic = new Clinic();
    private final Database db;
    /** Chỉ tạo dữ liệu mẫu khi chưa có bản lưu. Test có thể truyền db bằng null để chạy trong bộ nhớ. */
    public Session(Database db) throws Exception {
        this(db,false);
    }
    // Khởi tạo lại cả năm viện cùng lúc để giường, bác sĩ và thuốc không còn liên kết tới lượt cũ.
    Session(Database db, boolean reset) throws Exception {
        this.db = db;
        byte[] state = db == null ? null : db.load();
        if (state == null || reset) {
            clinic.seed();
            if (db!=null) db.commit(clinic.snapshot(),clinic.reception,reset);
        } else clinic.restore(state);
    }
    // Mỗi lệnh trả về thông báo cho nhân viên. Chuỗi rỗng nghĩa là không cần bật hộp thoại.
    public interface Command { String run(); }
    // Lấy các mã sự kiện được phép hiển thị tại viện vừa chọn.
    HospitalRecords records(int hospital) {
        try {
            return new HospitalRecords(hospital, db==null ? new boolean[0] :
                    db.localEvents(hospital,clinic.reception.eventCount()));
        } catch (java.sql.SQLException ex) {
            throw new IllegalStateException("Could not load hospital records.",ex);
        }
    }
    private void save() throws Exception {
        if (db != null) db.commit(clinic.snapshot(),clinic.reception);
    }
    /**
     * Đây là nơi mọi thao tác thay đổi dữ liệu đi qua. Ví dụ cấp thuốc phải lưu cả tồn kho và trạng thái đơn.
     * Chụp toàn bộ dữ liệu trước mỗi lần sửa giúp hoàn tác dễ hiểu nhưng chi phí tăng theo kích thước bản lưu.
     */
    public String apply(Command command) throws Exception {
        byte[] before = clinic.snapshot();
        try {
            String result = command.run();
            save();
            return result;
        } catch (Exception failure) {
            // Khôi phục cả các thay đổi đã làm trước khi gặp lỗi, ví dụ bác sĩ vừa được phân công.
            clinic.restore(before);
            throw failure;
        }
    }
}
