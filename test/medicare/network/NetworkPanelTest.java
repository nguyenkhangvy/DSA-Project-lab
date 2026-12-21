package medicare.network;

import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.time.LocalDateTime;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JTable;

/** Dựng bảng không cần mở cửa sổ và kiểm tra đúng nội dung mà nhân viên sẽ thấy. */
public final class NetworkPanelTest {
    private static final LocalDateTime MORNING = LocalDateTime.of(2026, 12, 20, 8, 0);

    public static void main(String[] args) {
        panelWorksBeforeFirstRefresh();
        rosterShowsDutyTeamAndStatus();
        rosterFiltersByDepartmentAndDuty();
        visitingDoctorAppearsAtServingHospital();
        donorLookupShowsPathAndDistance();
        fixedDestinationLookup();
        missingDonorIsExplained();
        refreshNeverChangesTheService();
    }

    @SuppressWarnings("unchecked")
    private static <T extends Component> T find(Container root, String name) {
        for (Component c : root.getComponents()) {
            if (name.equals(c.getName())) return (T) c;
            if (c instanceof Container) {
                Component inner = find((Container) c, name);
                if (inner != null) return (T) inner;
            }
        }
        return null;
    }

    private static String text(NetworkPanel p, String name) {
        JLabel label = find(p, name);
        return label.getText();
    }

    private static String rowOf(JTable table, String doctorId) {
        for (int r = 0; r < table.getRowCount(); r++) {
            if (!table.getValueAt(r, 0).equals(doctorId)) continue;
            StringBuilder row = new StringBuilder();
            for (int c = 0; c < table.getColumnCount(); c++) row.append(table.getValueAt(r, c)).append('|');
            return row.toString();
        }
        return "";
    }

    private static void paint(NetworkPanel panel) {
        panel.setSize(900, 680);
        BufferedImage image = new BufferedImage(900, 680, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        panel.paint(g);
        g.dispose();
    }

    private static void panelWorksBeforeFirstRefresh() {
        NetworkPanel p = new NetworkPanel(new NetworkService());
        paint(p);
        JTable roster = find(p, "roster");
        Check.equal(0, roster.getRowCount(), "Empty before refresh");
        JComboBox<String> department = find(p, "department");
        department.setSelectedIndex(1);
    }

    private static void rosterShowsDutyTeamAndStatus() {
        NetworkService s = new NetworkService();
        s.assignLocal(1, 1, MORNING);
        NetworkPanel p = new NetworkPanel(s);
        p.refresh(1, MORNING.plusMinutes(5));
        JTable roster = find(p, "roster");
        Check.equal(10, roster.getRowCount(), "Morning doctors of H01");
        Check.that(rowOf(roster, "DR001").contains("Busy"), "Doctor 1 busy");
        Check.that(rowOf(roster, "DR002").contains("Idle"), "Doctor 2 idle");
        s.release(1, true, MORNING.plusMinutes(10));
        p.refresh(1, MORNING.plusMinutes(10));
        Check.that(rowOf(roster, "DR001").contains("Idle|1|08:10"), "One case, idle since 08:10");
    }

    private static void rosterFiltersByDepartmentAndDuty() {
        NetworkPanel p = new NetworkPanel(new NetworkService());
        p.refresh(1, MORNING);
        JTable roster = find(p, "roster");
        JCheckBox duty = find(p, "duty");
        duty.doClick();
        Check.equal(30, roster.getRowCount(), "Full hospital roster");
        Check.that(rowOf(roster, "DR003").contains("Off duty"), "Afternoon doctor");
        JComboBox<String> department = find(p, "department");
        department.setSelectedIndex(2);
        Check.equal(6, roster.getRowCount(), "D02 roster");
        Check.that(rowOf(roster, "DR007").contains("Cardiology"), "First D02 doctor");
        p.refresh(1, MORNING.plusMinutes(1));
        Check.equal(6, roster.getRowCount(), "Refresh keeps the filter");
    }

    private static void visitingDoctorAppearsAtServingHospital() {
        NetworkService s = new NetworkService();
        s.borrow(1, 1, MORNING);
        NetworkPanel p = new NetworkPanel(s);
        p.refresh(1, MORNING);
        JTable roster = find(p, "roster");
        Check.equal(11, roster.getRowCount(), "Team plus visitor");
        Check.that(rowOf(roster, "DR031").contains("Visiting from H02"), "Visitor status");
        Check.equal("DR031", roster.getValueAt(0, 0), "Visitor is listed first");
        p.refresh(2, MORNING);
        Check.that(rowOf(roster, "DR031").contains("On loan to H01"), "Status at home");
    }

    private static void donorLookupShowsPathAndDistance() {
        NetworkService s = new NetworkService();
        s.assignLocal(2, 1, MORNING);
        NetworkPanel p = new NetworkPanel(s);
        p.refresh(1, MORNING);
        Check.equal("H01 \u2192 H02 \u2192 H03", text(p, "path"), "Transit through ineligible H02");
        Check.equal("7 km", text(p, "distance"), "Route distance");
        JTable donors = find(p, "donors");
        Check.equal(4, donors.getRowCount(), "Other hospitals");
        Check.equal("H02 Riverside", donors.getValueAt(0, 0), "First candidate");
        Check.equal("1", donors.getValueAt(0, 2), "Idle doctors at H02");
        Check.equal("No", donors.getValueAt(0, 3), "H02 must keep its last doctor");
        Check.equal("Yes", donors.getValueAt(1, 3), "H03 can lend");
        paint(p);
    }

    private static void fixedDestinationLookup() {
        NetworkPanel p = new NetworkPanel(new NetworkService());
        p.refresh(1, MORNING);
        JComboBox<String> destination = find(p, "destination");
        destination.setSelectedIndex(5);
        Check.equal("H01 \u2192 H02 \u2192 H03 \u2192 H05", text(p, "path"), "Route to H05");
        Check.equal("11 km", text(p, "distance"), "Distance to H05");
        p.refresh(5, MORNING);
        Check.equal("Already at this hospital", text(p, "path"), "Own hospital selected");
        Check.equal("", text(p, "distance"), "No distance to itself");
    }

    private static void missingDonorIsExplained() {
        NetworkService s = new NetworkService();
        for (int h = 2; h <= 5; h++) s.assignLocal(h, 1, MORNING);
        NetworkPanel p = new NetworkPanel(s);
        p.refresh(1, MORNING);
        Check.equal("No eligible donor", text(p, "path"), "Empty result");
        paint(p);
    }

    private static void refreshNeverChangesTheService() {
        NetworkService s = new NetworkService();
        NetworkPanel p = new NetworkPanel(s);
        for (int h = 1; h <= 5; h++) p.refresh(h, MORNING);
        for (int h = 1; h <= 5; h++) {
            for (int d = 1; d <= 5; d++) Check.equal(2, s.idleDoctors(h, d, MORNING), "Read only");
        }
    }
}
