package medicare.app;

import java.nio.file.Path;
import javax.swing.*;
import medicare.store.Database;
import static medicare.app.Style.*;

/** Điểm bắt đầu của MediCare. Khi đọc lần đầu, theo thứ tự main → chooseHospital → Desktop. */
public final class Main {
    // Hủy xác nhận đưa người dùng về màn hình đầu. Đổi viện trong phiên không đi qua bước này.
    static int startMode() {
        String[] modes={"Continue","Reset demo"};
        while (true) {
            var panel=box(new java.awt.GridLayout(0,1,0,6));
            panel.add(label("MediCare",24,NAVY,true));
            panel.add(label("Continue with your saved hospitals and clock.",14,INK,false));
            panel.add(label("Reset demo starts with 5 patients at Central and the current time.",14,MUTED,false));
            int mode=JOptionPane.showOptionDialog(null,panel,"MediCare   /   Start",
                    JOptionPane.DEFAULT_OPTION,JOptionPane.PLAIN_MESSAGE,null,modes,modes[0]);
            if (mode!=1) return mode;
            String[] actions={"Cancel","Reset demo"};
            int confirm=JOptionPane.showOptionDialog(null,
                    "Replace the saved session for all 5 hospitals?\n"
                    +"All visits, records, history, beds, doctor assignments and stock will reset.\n"
                    +"The clock will use Windows time. This cannot be undone.",
                    "Confirm reset",JOptionPane.DEFAULT_OPTION,JOptionPane.WARNING_MESSAGE,null,actions,actions[0]);
            if (confirm==1) return 1;
        }
    }
    /** Chọn viện để xem. Khi bấm Switch hospital, dùng lại cùng phiên để giữ các lượt đang khám. */
    private static void chooseHospital(Database db, Session session, int current) {
        var hospitals = new JComboBox<>(Clinic.HOSPITALS);
        if (current>0) hospitals.setSelectedIndex(current-1);
        if (form(null,"MediCare   /   Select hospital","Hospital",hospitals)) {
            // Ô đầu trong danh sách có chỉ số 0 nhưng mã bệnh viện bắt đầu từ 1.
            open(db,session,hospitals.getSelectedIndex()+1);
        } else if (current>0) {
            // Bấm Cancel khi đang đổi viện thì trở lại viện cũ. Chỉ lần chọn đầu tiên mới thoát chương trình.
            open(db,session,current);
        } else {
            try { db.close(); } catch (Exception e) { error(null,e); }
        }
    }

    private static void open(Database db, Session session, int hospital) {
        new Desktop(session,hospital,() -> chooseHospital(db,session,hospital)).setVisible(true);
    }

    public static void main(String[] args) {
        // Khởi tạo giao diện trên luồng xử lý sự kiện của Swing.
        SwingUtilities.invokeLater(() -> {
            try {
                // Start.bat đã khởi động MySQL. Session sẽ đọc bản lưu hoặc tạo dữ liệu mẫu cho lần đầu.
                int mode=startMode();
                if (mode<0) return;
                var db = new Database(Path.of(".mysql-demo/client.local.properties"));
                try { chooseHospital(db,new Session(db,mode==1),0); }
                catch (Exception e) { db.close(); throw e; }
            } catch (Exception e) {
                error(null,e);
            }
        });
    }
}
