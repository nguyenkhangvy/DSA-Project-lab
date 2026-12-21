package medicare.store;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;
import java.util.Properties;
import medicare.reception.Reception;

/** Một tiến trình ghi trạng thái toàn hệ thống kèm các dòng lịch sử mới trong cùng giao dịch MySQL. */
public final class Database implements AutoCloseable {
    private final Connection db;
    private long revision;
    private int savedEvents;

    // Mở kết nối bằng cấu hình trên máy. Tạo bảng còn thiếu khi ứng dụng chạy lần đầu.
    public Database(Path config) throws IOException, SQLException {
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(config)) { p.load(in); }
        db = DriverManager.getConnection(p.getProperty("url"), p.getProperty("user"), p.getProperty("password"));
        try (Statement st = db.createStatement()) {
            for (String query : Files.readString(Path.of("sql/schema.sql")).split(";"))
                if (!query.isBlank()) st.execute(query);
        } catch (SQLException e) {
            db.close();
            throw e;
        }
    }

    /**
     * Đọc bản lưu gần nhất kèm số phiên bản và số sự kiện đã ghi. Không có bản lưu thì Session tạo dữ liệu mẫu.
     */
    public byte[] load() throws SQLException {
        try (Statement s = db.createStatement();
             ResultSet r = s.executeQuery("SELECT revision,payload,(SELECT COUNT(*) FROM activity) FROM app_checkpoint WHERE id=1")) {
            if (!r.next()) return null;
            revision = r.getLong(1);
            savedEvents = r.getInt(3);
            return r.getBytes(2);
        }
    }

    /** Mã sự kiện SQL bắt đầu từ 1. Vị trí tương ứng trong mảng lịch sử Java bắt đầu từ 0. */
    public boolean[] localEvents(int hospital, int size) throws SQLException {
        boolean[] local = new boolean[size];
        try (var q = db.prepareStatement("SELECT event_id FROM activity WHERE hospital_id = ? AND event_id <= ?")) {
            q.setInt(1,hospital);
            q.setInt(2,size);
            try (var rows = q.executeQuery()) {
                while (rows.next()) local[rows.getInt(1)-1] = true;
            }
        }
        return local;
    }

    /**
     * Cập nhật bản lưu và thêm nhật ký trong cùng giao dịch. Nếu một bước lỗi thì hủy toàn bộ thay đổi trong MySQL.
     */
    public void commit(byte[] snapshot, Reception reception) throws SQLException {
        commit(snapshot,reception,false);
    }

    // Chỉ phiên khởi động đã xác nhận Reset demo mới thay toàn bộ nhật ký.
    public void commit(byte[] snapshot, Reception reception, boolean reset) throws SQLException {
        // Lần đầu dùng INSERT. Các lần sau chỉ ghi nếu phiên bản trong MySQL vẫn trùng với phiên bản đã đọc.
        String query = revision == 0 ? "INSERT INTO app_checkpoint(payload,id,revision) VALUES (?,1,1)"
                : "UPDATE app_checkpoint SET payload=?, revision=revision+1 WHERE id=1 AND revision=?";
        db.setAutoCommit(false);
        try (var state = db.prepareStatement(query);
             var log = db.prepareStatement("INSERT INTO activity VALUES (?,?,?,?,?)")) {
            state.setBytes(1, snapshot);
            if (revision > 0) state.setLong(2, revision);
            if (state.executeUpdate() != 1) throw new SQLException("Another session saved changes. Reopen the application.");
            // Xóa sau khi kiểm tra phiên bản. DELETE nằm cùng giao dịch nên có thể hoàn tác nếu ghi mẫu lỗi.
            if (reset && savedEvents>0) {
                try (var clear=db.createStatement()) { clear.executeUpdate("DELETE FROM activity"); }
            }
            for (int i = reset ? 0 : savedEvents; i < reception.eventCount(); i++) {
                var e = reception.event(i);
                log.setInt(1, i + 1); log.setInt(2, e.hospital());
                if (e.visitId() == 0) log.setNull(3, Types.INTEGER);
                else log.setInt(3, e.visitId());
                log.setObject(4, e.at()); log.setString(5, e.detail()); log.addBatch();
            }
            log.executeBatch();
            // Chỉ tăng bộ đếm của phiên Java khi MySQL đã xác nhận cả bản lưu và nhật ký.
            db.commit();
            revision++;
            savedEvents = reception.eventCount();
        } catch (SQLException e) { db.rollback(); throw e; }
        finally { db.setAutoCommit(true); }
    }

    @Override public void close() throws SQLException { db.close(); }
}
