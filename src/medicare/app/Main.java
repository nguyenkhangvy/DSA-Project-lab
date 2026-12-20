package medicare.app;

import java.nio.file.Path;
import javax.swing.*;
import medicare.store.Database;
import static medicare.app.Style.*;

public final class Main {
    private static void clear(char[] chars) {
        if (chars != null) for (int i = 0; i < chars.length; i++) chars[i] = 0;
    }
    private static boolean setup(Database database) throws Exception {
        while (database.setupRequired()) {
            Object[] fields = new Object[10];
            for (int h = 0; h < 5; h++) {
                fields[h*2] = "H0" + (h+1) + "   " + Clinic.HOSPITALS[h];
                fields[h*2+1] = new JPasswordField();
            }
            if (!form(null,"First launch  /  Set five demo passwords (6+ characters)",fields)) return false;
            char[][] passwords = new char[5][];
            try {
                for (int i = 0; i < 5; i++) passwords[i] = ((JPasswordField) fields[i*2+1]).getPassword();
                database.setup(passwords);
            } catch (IllegalArgumentException e) { error(null,e); }
            finally { for (char[] password : passwords) clear(password); }
        }
        return true;
    }
    private static void login(Database db, Session session) {
        try {
            var hospitals = new JComboBox<>(Clinic.HOSPITALS);
            while (true) {
                var field = new JPasswordField();
                if (!form(null,"MediCare   /   Staff sign in","Hospital",hospitals,"Password",field)) {
                    db.close();
                    return;
                }
                int h = hospitals.getSelectedIndex()+1;
                char[] pass = field.getPassword();
                boolean ok;
                try { ok = db.authenticate(h,pass); } finally { clear(pass); }
                if (ok) {
                    new Desktop(session,h,() -> login(db,session)).setVisible(true);
                    return;
                }
                error(null,new IllegalArgumentException("Invalid hospital or password."));
            }
        } catch (Exception ex) { error(null,ex); }
    }
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                var db = new Database(Path.of(".mysql-demo/client.local.properties"));
                if (!setup(db)) { db.close(); return; }
                login(db,new Session(db));
            } catch (Exception e) {
                error(null,e);
                e.printStackTrace();
            }
        });
    }
}
