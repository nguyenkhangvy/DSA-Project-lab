package medicare.app;

import java.nio.file.Path;
import javax.swing.*;
import medicare.store.Database;
import static medicare.app.Style.*;

public final class Main {
    private static void chooseHospital(Database db, Session session) {
        var hospitals = new JComboBox<>(Clinic.HOSPITALS);
        if (form(null,"MediCare   /   Select hospital","Hospital",hospitals)) {
            int hospital = hospitals.getSelectedIndex()+1;
            new Desktop(session,hospital,() -> chooseHospital(db,session)).setVisible(true);
        } else {
            try { db.close(); } catch (Exception e) { error(null,e); }
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                var db = new Database(Path.of(".mysql-demo/client.local.properties"));
                chooseHospital(db,new Session(db));
            } catch (Exception e) {
                error(null,e);
            }
        });
    }
}
