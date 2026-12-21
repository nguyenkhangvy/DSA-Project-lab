package medicare.app;

import java.awt.*;
import javax.swing.*;
import javax.swing.table.*;
import medicare.dsa.DynamicArray;
import static medicare.app.Clinic.LEVELS;
import static medicare.app.Style.*;

/**
 * Bảng Swing dùng chung cho các lượt khám, hồ sơ và lịch sử. Mỗi dòng có mã thật riêng, độc lập với vị trí hiển thị.
 */
final class VisitTable extends JTable {
    private record Row(int id, String[] columns) {}
    private static final class Rows extends AbstractTableModel {
        String[] headers = {};
        DynamicArray<Row> rows = new DynamicArray<>();
        public int getRowCount() { return rows.size(); }
        public int getColumnCount() { return headers.length; }
        public String getColumnName(int column) { return headers[column]; }
        public Object getValueAt(int row, int col) { return rows.get(row).columns()[col]; }
    }
    private final Rows model = new Rows();
    private int selected;
    private int waitColumn = -1;
    private boolean hasAlerts;
    private int frame;
    // Vẽ riêng dấu chấm than để khi lắc biểu tượng, số phút chờ vẫn đứng yên.
    private final Icon warning = new Icon() {
        public int getIconWidth() { return 26; }
        public int getIconHeight() { return 24; }
        public void paintIcon(Component owner, Graphics graphics, int x, int y) {
            Graphics2D g = (Graphics2D)graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            double swing = frame < 24 ? Math.sin(frame * Math.PI / 6) : 0;
            g.translate(x + 13 + 3 * swing, y + 12);
            g.rotate(0.38 * swing);
            g.setColor(RED);
            g.fillOval(-10,-10,20,20);
            g.setColor(WHITE);
            g.fillRoundRect(-2,-7,4,9,3,3);
            g.fillOval(-2,3,4,4);
            g.dispose();
        }
    };
    // Chỉ vẽ lại cột thời gian chờ trong vùng đang thấy. Không chạy lại việc sắp xếp heap cho mỗi khung hình.
    private final Timer shake = new Timer(40, e -> {
        if (!isShowing() || !hasAlerts || waitColumn < 0) return;
        frame = (frame + 1) % 48;
        if (frame > 24) return;
        Rectangle area = getVisibleRect();
        Rectangle column = getCellRect(0,waitColumn,true);
        repaint(column.x,area.y,column.width,area.height);
    });
    // Dừng bộ hẹn giờ khi ẩn bảng hoặc không có ai chờ quá ngưỡng.
    private void syncAlerts() {
        if (hasAlerts && isShowing()) shake.start();
        else { shake.stop(); frame = 0; }
    }
    VisitTable() {
        addHierarchyListener(e -> syncAlerts());
        setModel(model);
        setRowHeight(43); setShowGrid(false);
        setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        setFillsViewportHeight(true); setBackground(WHITE);
        getTableHeader().setPreferredSize(new Dimension(0,37));
        getTableHeader().setReorderingAllowed(false);
        getTableHeader().setDefaultRenderer(new DefaultTableCellRenderer() {
            public Component getTableCellRendererComponent(JTable t,Object o,boolean s,boolean f,int r,int c) {
                JLabel l = (JLabel)super.getTableCellRendererComponent(t,o,s,f,r,c);
                l.setFont(font(13,true)); l.setForeground(MUTED); l.setBackground(BG);
                l.setBorder(BorderFactory.createEmptyBorder(0,9,0,0));
                return l;
            }
        });
        setDefaultRenderer(Object.class,new DefaultTableCellRenderer() {
            // Luôn vẽ đúng chữ đã nhập, kể cả hồ sơ cũ có tên bắt đầu bằng <html>.
            { putClientProperty("html.disable",Boolean.TRUE); }
            public Component getTableCellRendererComponent(JTable t,Object o,boolean s,boolean f,int r,int c) {
                JLabel l = (JLabel)super.getTableCellRendererComponent(t,o,s,false,r,c);
                String text = String.valueOf(o);
                l.setToolTipText(text);
                l.setFont(font(14,c==1)); l.setForeground(INK);
                l.setBackground(s ? new Color(0xDBEAFF) : WHITE);
                l.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0,0,1,0,BG),
                        BorderFactory.createEmptyBorder(0,9,0,0)));
                if (model.headers[c].equals("Priority")) {
                    for (int i = 0; i < 5; i++) if (text.equals(LEVELS[i])) {
                        l.setForeground(FLAGS[i]);
                        l.setFont(font(13,true)); l.setText("●  " + text);
                    }
                }
                // Swing dùng lại cùng một nhãn cho nhiều ô. Xóa hình cũ để dấu cảnh báo không xuất
                // hiện nhầm ở dòng tiếp theo.
                l.setIcon(null);
                if (c == waitColumn && text.startsWith("! ")) {
                    l.setIcon(warning);
                    l.setText(text.substring(1).stripLeading());
                    l.setForeground(RED);
                }
                return l;
            }
        });
    }
    int selectedId() {
        int i = getSelectedRow();
        return i < 0 || i >= model.rows.size() ? -1 : model.rows.get(i).id();
    }
    // Chọn và cuộn tới đúng mã sau khi chuyển khoa, kể cả khi bệnh nhân nằm ngoài vùng đang nhìn thấy.
    void reveal(int id) {
        clearSelection();
        for (int i=0; i<model.rows.size(); i++) {
            if (model.rows.get(i).id()!=id) continue;
            setRowSelectionInterval(i,i);
            scrollRectToVisible(getCellRect(i,0,true));
            return;
        }
    }
    // Ghi nhớ mã đã chọn trước khi xóa các dòng hiển thị. finish sẽ tìm lại mã đó nếu còn trong bảng.
    void begin(String... headers) {
        selected = selectedId();
        model.headers = headers;
        waitColumn = -1;
        hasAlerts = false;
        for (int i=0;i<headers.length;i++) if ("Wait".equals(headers[i])) waitColumn=i;
        model.rows = new DynamicArray<>();
    }
    void append(int id, String... columns) {
        if (waitColumn >= 0 && columns[waitColumn].startsWith("! ")) hasAlerts = true;
        model.rows.add(new Row(id,columns));
    }
    void finish(int... widths) {
        syncAlerts();
        model.fireTableStructureChanged();
        for (int c = 0; c < widths.length; c++) getColumnModel().getColumn(c).setPreferredWidth(widths[c]);
        if (selected > 0) for (int i = 0; i < model.rows.size(); i++) {
            if (model.rows.get(i).id() == selected) { setRowSelectionInterval(i,i); break; }
        }
    }
}
