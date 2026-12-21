package medicare.network;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.LayoutManager;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import javax.swing.BorderFactory;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import medicare.dsa.DynamicArray;

/**
 * Hiển thị lịch trực, đường đi và nơi có thể viện trợ. Xem trước tuyến đường không làm bác sĩ chuyển sang bận.
 */
public final class NetworkPanel extends JPanel {
    private static final long serialVersionUID = 1L;

    static final Color NAVY = new Color(0x123368);
    static final Color BLUE = new Color(0x1961df);
    static final Color INK = new Color(0x162c4b);
    static final Color MUTED = new Color(0x60738d);
    static final Color GREEN = new Color(0x087553);
    static final Color GRAY = new Color(0x8494a9);
    static final Color LINE = new Color(0xcbd6e5);
    private static final Color BACKGROUND = new Color(0xf3f7fd);

    private static final String ARROW = " \u2192 ";
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DATE_TIME =
        DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm", Locale.ENGLISH);
    private static final String[] HOSPITAL_NAMES = {
        "", "Central", "Riverside", "Green Valley", "Sunrise", "City"
    };
    private static final String[] DEPARTMENT_NAMES = {
        "All departments", "General Medicine", "Cardiology", "Neurology", "Pediatrics", "Orthopedics"
    };

    private final NetworkService service;
    private final JLabel heading = label("Doctors & network", 24, Font.BOLD, INK);
    private final JLabel moment = label("", 14, Font.PLAIN, MUTED);
    private final JLabel path = label("", 17, Font.BOLD, INK);
    private final JLabel distance = label("", 17, Font.BOLD, BLUE);
    private final JLabel stops = label(" ", 13, Font.PLAIN, MUTED);
    private final JLabel rosterCount = label("", 13, Font.PLAIN, MUTED);
    private final JComboBox<String> department = new JComboBox<>(DEPARTMENT_NAMES);
    private final JComboBox<String> aidDepartment = new JComboBox<>();
    private final JComboBox<String> destination = new JComboBox<>();
    private final JCheckBox duty = new JCheckBox("On duty only", true);
    private final RoadMapView map = new RoadMapView();
    private final Rows roster = new Rows("ID", "Doctor", "Department", "Shift", "Status", "Cases", "Idle since");
    private final Rows donors = new Rows("Hospital", "Shortest", "Idle", "Can lend");

    private int hospital;
    private LocalDateTime now;

    public NetworkPanel(NetworkService service) {
        super(new BorderLayout(0, 14));
        if (service == null) throw new IllegalArgumentException("Missing network service");
        this.service = service;
        setBackground(BACKGROUND);
        for (int d = 1; d < DEPARTMENT_NAMES.length; d++) aidDepartment.addItem(DEPARTMENT_NAMES[d]);
        destination.addItem("Nearest doctor donor");
        for (int h = 1; h < HOSPITAL_NAMES.length; h++) destination.addItem(fullName(h));

        path.setName("path");
        distance.setName("distance");
        stops.setName("stops");
        department.setName("department");
        aidDepartment.setName("aidDepartment");
        destination.setName("destination");
        duty.setName("duty");
        duty.setOpaque(false);
        duty.setFont(font(13, Font.PLAIN));
        department.setFont(font(13, Font.PLAIN));
        aidDepartment.setFont(font(13, Font.PLAIN));
        destination.setFont(font(13, Font.PLAIN));
        department.addActionListener(e -> render());
        aidDepartment.addActionListener(e -> render());
        destination.addActionListener(e -> render());
        duty.addActionListener(e -> render());

        JPanel title = clear(new BorderLayout());
        title.add(heading, BorderLayout.WEST);
        title.add(moment, BorderLayout.EAST);
        JPanel top = clear(new GridLayout(1, 2, 14, 0));
        top.add(mapCard());
        top.add(routeCard());
        JPanel upper = clear(new BorderLayout(0, 14));
        upper.add(title, BorderLayout.NORTH);
        upper.add(top, BorderLayout.CENTER);
        add(upper, BorderLayout.NORTH);
        add(rosterCard(), BorderLayout.CENTER);
    }

    /** Cập nhật theo bệnh viện và giờ mô phỏng, giữ nguyên các bộ lọc người dùng đang chọn. */
    public void refresh(int hospital, LocalDateTime now) {
        if (hospital < 1 || hospital > NetworkService.HOSPITALS) {
            throw new IllegalArgumentException("Unknown hospital " + hospital);
        }
        if (now == null) throw new IllegalArgumentException("Missing time");
        this.hospital = hospital;
        this.now = now;
        render();
    }

    private JPanel mapCard() {
        JPanel card = card();
        card.add(label("Road network", 15, Font.BOLD, INK), BorderLayout.NORTH);
        card.add(map, BorderLayout.CENTER);
        card.add(label("Blue: route    Green: can lend    Gray: cannot lend", 12, Font.PLAIN, MUTED),
            BorderLayout.SOUTH);
        return card;
    }

    private JPanel routeCard() {
        JPanel fields = clear(new GridLayout(2, 2, 10, 2));
        fields.add(label("Department", 13, Font.PLAIN, MUTED));
        fields.add(label("Route to", 13, Font.PLAIN, MUTED));
        fields.add(aidDepartment);
        fields.add(destination);
        JPanel result = clear(new BorderLayout(10, 0));
        result.add(path, BorderLayout.CENTER);
        result.add(distance, BorderLayout.EAST);
        result.add(stops, BorderLayout.SOUTH);
        JPanel lookup = clear(new BorderLayout(0, 8));
        lookup.add(label("Route lookup", 15, Font.BOLD, INK), BorderLayout.NORTH);
        lookup.add(fields, BorderLayout.CENTER);
        lookup.add(result, BorderLayout.SOUTH);
        JPanel card = card();
        card.add(lookup, BorderLayout.NORTH);
        card.add(scroll(donors, "donors", 142, 150, 70, 50, 70), BorderLayout.CENTER);
        return card;
    }

    private JPanel rosterCard() {
        JPanel filters = clear(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        filters.add(rosterCount);
        filters.add(duty);
        filters.add(department);
        JPanel header = clear(new BorderLayout());
        header.add(label("Doctor roster", 15, Font.BOLD, INK), BorderLayout.WEST);
        header.add(filters, BorderLayout.EAST);
        JPanel card = card();
        card.add(header, BorderLayout.NORTH);
        card.add(scroll(roster, "roster", 200, 60, 130, 130, 100, 140, 60, 80), BorderLayout.CENTER);
        return card;
    }

    private void render() {
        if (now == null) return;
        heading.setText(fullName(hospital));
        moment.setText(DATE_TIME.format(now) + "  |  Shift " + Shift.name(Shift.at(now).index()));
        renderRoute();
        renderRoster();
    }

    // Tính lại tuyến và số bác sĩ rảnh khi đổi khoa yêu cầu hoặc viện đích.
    private void renderRoute() {
        int aid = aidDepartment.getSelectedIndex() + 1;
        boolean[] eligible = service.doctorDonors(hospital, aid, now);
        int target = destination.getSelectedIndex();
        NetworkService.Route route = service.nearest(hospital, target == 0 ? eligible : only(target));
        if (route != null) {
            path.setText(describe(route.path()));
            distance.setText(route.km() + " km");
            // Dijkstra tối ưu số km, BFS tối ưu số con đường. Hiện cả hai để thấy khi nào chúng khác nhau.
            NetworkService.Route few = service.fewestRoads(hospital, route.hospital());
            stops.setText("Fewest roads (BFS): " + describe(few.path()) + "   " + few.km() + " km");
        } else {
            path.setText(target == 0 ? "No eligible donor" : "Already at this hospital");
            distance.setText("");
            stops.setText(" ");
        }

        String[][] rows = new String[NetworkService.HOSPITALS - 1][];
        String[] captions = new String[NetworkService.HOSPITALS + 1];
        int row = 0;
        for (int h = 1; h <= NetworkService.HOSPITALS; h++) {
            int idle = service.idleDoctors(h, aid, now);
            captions[h] = idle + " idle";
            if (h == hospital) continue;
            rows[row++] = new String[] {
                code(h) + " " + HOSPITAL_NAMES[h],
                service.nearest(hospital, only(h)).km() + " km",
                String.valueOf(idle),
                eligible[h] ? "Yes" : "No"
            };
        }
        donors.replace(rows);
        map.show(hospital, route == null ? new int[0] : route.path(), eligible, captions);
    }

    // Danh sách này hiển thị từng người. Bảng viện trợ bên cạnh chỉ cần tổng số người rảnh theo viện.
    private void renderRoster() {
        Shift shift = Shift.at(now);
        int wanted = department.getSelectedIndex();
        DynamicArray<String[]> rows = new DynamicArray<>();
        // Hiện bác sĩ đến viện trợ trước, sau đó đến bác sĩ của viện theo thứ tự mã.
        for (int id = 1; id <= NetworkService.DOCTORS; id++) {
            Doctor d = service.doctor(id);
            if (d.hospital != hospital && d.serving == hospital
                    && (wanted == 0 || d.department == wanted)) rows.add(rosterRow(d, shift));
        }
        for (int id = 1; id <= NetworkService.DOCTORS; id++) {
            Doctor d = service.doctor(id);
            if (d.hospital != hospital || wanted != 0 && d.department != wanted) continue;
            // Bác sĩ hết ca nhưng đang khám vẫn phải xuất hiện để nhân viên theo dõi.
            if (duty.isSelected() && !d.onDuty(shift) && d.serving == 0) continue;
            rows.add(rosterRow(d, shift));
        }
        String[][] data = new String[rows.size()][];
        for (int i = 0; i < data.length; i++) data[i] = rows.get(i);
        roster.replace(data);
        rosterCount.setText("Showing " + data.length);
    }

    private String[] rosterRow(Doctor d, Shift shift) {
        return new String[] {
            String.format("DR%03d", d.id),
            service.doctorName(d.id),
            DEPARTMENT_NAMES[d.department],
            Shift.name(d.shift),
            status(d, shift),
            String.valueOf(d.completedIn(shift)),
            d.available(shift) ? TIME.format(d.idleSince(shift)) : "-"
        };
    }

    // Bác sĩ viện khác đang làm ở đây và bác sĩ của viện này đang đi hỗ trợ là hai trạng thái ngược nhau.
    private String status(Doctor d, Shift shift) {
        if (d.hospital != hospital) return "Visiting from " + code(d.hospital);
        if (d.serving != 0 && d.serving != d.hospital) return "On loan to " + code(d.serving);
        if (d.serving != 0) return d.onDuty(shift) ? "Busy" : "Busy (overtime)";
        return d.onDuty(shift) ? "Idle" : "Off duty";
    }

    private static boolean[] only(int hospital) {
        boolean[] mask = new boolean[NetworkService.HOSPITALS + 1];
        mask[hospital] = true;
        return mask;
    }

    private static String describe(int[] hospitals) {
        StringBuilder text = new StringBuilder(code(hospitals[0]));
        for (int i = 1; i < hospitals.length; i++) text.append(ARROW).append(code(hospitals[i]));
        return text.toString();
    }

    static String code(int hospital) { return "H0" + hospital; }

    private static String fullName(int hospital) {
        return code(hospital) + " " + HOSPITAL_NAMES[hospital] + " Hospital";
    }

    private static Font font(int size, int style) { return new Font("Segoe UI", style, size); }

    private static JLabel label(String text, int size, int style, Color color) {
        JLabel label = new JLabel(text);
        label.setFont(font(size, style));
        label.setForeground(color);
        return label;
    }

    private static JPanel clear(LayoutManager layout) {
        JPanel panel = new JPanel(layout);
        panel.setOpaque(false);
        return panel;
    }

    private static JPanel card() {
        JPanel card = new JPanel(new BorderLayout(0, 10));
        card.setBackground(Color.WHITE);
        card.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));
        return card;
    }

    private static JScrollPane scroll(Rows rows, String name, int height, int... widths) {
        JTable table = new JTable(rows);
        table.setName(name);
        table.setFont(font(13, Font.PLAIN));
        table.setForeground(INK);
        table.setRowHeight(26);
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        table.setShowVerticalLines(false);
        table.setGridColor(BACKGROUND);
        table.setFillsViewportHeight(true);
        table.setDefaultRenderer(Object.class, new StatusRenderer());
        table.getTableHeader().setFont(font(12, Font.BOLD));
        table.getTableHeader().setForeground(MUTED);
        table.getTableHeader().setBackground(BACKGROUND);
        table.getTableHeader().setReorderingAllowed(false);
        JScrollPane pane = new JScrollPane(table);
        pane.setBorder(BorderFactory.createLineBorder(BACKGROUND));
        pane.setPreferredSize(new Dimension(380, height));
        return pane;
    }

    /** Màu giúp đọc nhanh, chữ cho biết chính xác trạng thái. */
    private static final class StatusRenderer extends DefaultTableCellRenderer {
        private static final long serialVersionUID = 1L;

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value,
                boolean selected, boolean focused, int row, int column) {
            super.getTableCellRendererComponent(table, value, selected, false, row, column);
            if (selected) return this;
            String text = String.valueOf(value);
            boolean good = text.equals("Idle") || text.equals("Yes");
            boolean active = text.startsWith("Busy") || text.startsWith("Visiting")
                || text.startsWith("On loan");
            setForeground(good ? GREEN : active ? BLUE : INK);
            return this;
        }
    }

    private static final class Rows extends AbstractTableModel {
        private static final long serialVersionUID = 1L;
        private final String[] columns;
        private String[][] data = {};

        Rows(String... columns) { this.columns = columns; }

        void replace(String[][] rows) {
            data = rows;
            fireTableDataChanged();
        }

        @Override public int getRowCount() { return data.length; }
        @Override public int getColumnCount() { return columns.length; }
        @Override public String getColumnName(int column) { return columns[column]; }
        @Override public Object getValueAt(int row, int column) { return data[row][column]; }
    }
}
