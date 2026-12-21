package medicare.app;

import java.nio.file.Path;
import javax.swing.*;
import medicare.store.Database;
import static medicare.app.Style.*;

/** Điểm bắt đầu của MediCare. Khi đọc lần đầu, theo thứ tự main → chooseHospital → Desktop. */
public final class Main {
    /** Chọn viện để xem. Khi bấm Switch hospital, dùng lại cùng phiên để giữ các lượt đang khám. */
    private static void chooseHospital(Database db, Session session) {
        var hospitals = new JComboBox<>(Clinic.HOSPITALS);
        if (form(null,"MediCare   /   Select hospital","Hospital",hospitals)) {
            // Ô đầu trong danh sách có chỉ số 0 nhưng mã bệnh viện bắt đầu từ 1.
            int hospital = hospitals.getSelectedIndex()+1;
            new Desktop(session,hospital,() -> chooseHospital(db,session)).setVisible(true);
        } else {
            try { db.close(); } catch (Exception e) { error(null,e); }
        }
    }

    public static void main(String[] args) {
        // Khởi tạo giao diện trên luồng xử lý sự kiện của Swing.
        SwingUtilities.invokeLater(() -> {
            try {
                // Start.bat đã khởi động MySQL. Session sẽ đọc bản lưu hoặc tạo dữ liệu mẫu cho lần đầu.
                var db = new Database(Path.of(".mysql-demo/client.local.properties"));
                chooseHospital(db,new Session(db));
            } catch (Exception e) {
                error(null,e);
            }
        });
    }
}
