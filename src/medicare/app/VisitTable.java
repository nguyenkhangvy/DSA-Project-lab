package medicare.app;

import java.awt.*;
import javax.swing.*;
import javax.swing.table.*;
import medicare.dsa.DynamicArray;
import static medicare.app.Clinic.LEVELS;
import static medicare.app.Style.*;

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
    VisitTable() {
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
                if (text.startsWith("! ")) l.setForeground(RED);
                return l;
            }
        });
    }
    int selectedId() {
        int i = getSelectedRow();
        return i < 0 || i >= model.rows.size() ? -1 : model.rows.get(i).id();
    }
    void begin(String... headers) {
        selected = selectedId();
        model.headers = headers;
        model.rows = new DynamicArray<>();
    }
    void append(int id, String... columns) { model.rows.add(new Row(id,columns)); }
    void finish(int... widths) {
        model.fireTableStructureChanged();
        for (int c = 0; c < widths.length; c++) getColumnModel().getColumn(c).setPreferredWidth(widths[c]);
        if (selected > 0) for (int i = 0; i < model.rows.size(); i++) {
            if (model.rows.get(i).id() == selected) { setRowSelectionInterval(i,i); break; }
        }
    }
}
