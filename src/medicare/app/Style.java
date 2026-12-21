package medicare.app;

import java.awt.*;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

/** Các hàm tạo thành phần Swing dùng chung để mọi màn hình có cùng màu sắc, phông chữ và khoảng cách. */
final class Style {
    static final Color INK = new Color(0x122748), BLUE = new Color(0x1B60D9),
            NAVY = new Color(0x102F5A), BG = new Color(0xF1F5FB), WHITE = Color.WHITE,
            MUTED = new Color(0x566D8C), TEAL = new Color(0x08766D), RED = new Color(0xC33249);
    static final Color[] FLAGS = {new Color(0x89143A),RED,new Color(0xA75506),new Color(0x946600),TEAL};
    static Font font(int size, boolean bold) {
        return new Font("Segoe UI",bold ? Font.BOLD : Font.PLAIN,size);
    }
    static JLabel label(String text, int size, Color color, boolean bold) {
        var l = new JLabel(text);
        l.setFont(font(size,bold));
        l.setForeground(color);
        return l;
    }
    static JPanel box(LayoutManager layout) {
        var p = new JPanel(layout);
        p.setOpaque(false);
        return p;
    }
    static JPanel row(Component... children) {
        var p = box(new FlowLayout(FlowLayout.LEFT,7,0));
        for (Component child : children) p.add(child);
        return p;
    }
    static void round(Graphics g, Component c, Color color) {
        Graphics2D a = (Graphics2D) g.create();
        a.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        a.setColor(color);
        a.fillRoundRect(0,0,c.getWidth(),c.getHeight(),16,16);
        a.dispose();
    }
    static JPanel card(LayoutManager layout) {
        JPanel p = new JPanel(layout) {
            @Override protected void paintComponent(Graphics g) { round(g,this,WHITE); }
        };
        p.setOpaque(false);
        p.setBorder(new EmptyBorder(12,16,12,16));
        return p;
    }
    // Gắn phần xử lý vào nút qua Runnable để cùng một kiểu nút có thể thực hiện nhiều việc.
    static JButton button(String text, Color bg, Color fg, Runnable handler) {
        var b = new JButton(text) {
            @Override protected void paintComponent(Graphics g) {
                round(g,this,getModel().isRollover() ? getBackground().darker() : getBackground());
                super.paintComponent(g);
            }
        };
        b.setBorder(new EmptyBorder(9,14,10,14));
        b.setBackground(bg); b.setForeground(fg); b.setContentAreaFilled(false);
        b.setFont(font(14,true)); b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.addActionListener(e -> handler.run());
        return b;
    }
    static JButton action(String text, Runnable handler) { return button(text,BLUE,WHITE,handler); }
    static JButton secondary(String text, Runnable handler) { return button(text,WHITE,INK,handler); }
    /** Các đối số đi thành cặp nhãn và ô nhập. Trả true khi bấm OK, false khi hủy hoặc đóng cửa sổ. */
    static boolean form(Component owner, String title, Object... pairs) {
        JPanel p = box(new BorderLayout(15,0));
        var names = box(new GridLayout(0,1,0,7));
        var values = box(new GridLayout(0,1,0,7));
        for (int i = 0; i < pairs.length; i+=2) {
            names.add(label((String)pairs[i],14,INK,true));
            Component c = (Component)pairs[i+1];
            c.setFont(font(14,false));
            // Giữ hộp thoại trong màn hình. Ô nhập dài tự cuộn theo con trỏ.
            c.setPreferredSize(new Dimension(Math.min(460,Math.max(250,c.getPreferredSize().width)),31));
            values.add(c);
        }
        p.add(names,BorderLayout.WEST); p.add(values);
        return JOptionPane.showConfirmDialog(owner,p,title,JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION;
    }
    /** Đồng bộ phông chữ và khoảng cách trên màn hình kho mà vẫn giữ nguyên dữ liệu bảng. */
    static void inventory(Container parent) {
        if (parent instanceof JTable table) {
            table.setRowHeight(27); table.setFont(font(13,false));
            table.setForeground(INK); table.setGridColor(BG);
            table.getTableHeader().setFont(font(13,true));
            table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
            int[] widths = switch (table.getColumnCount()) {
                case 4 -> new int[]{51,62,151,155};
                case 5 -> new int[]{38,60,78,151,90};
                default -> new int[]{40,111,64,123,87,102,350};
            };
            for (int i = 0; i < widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
            return;
        }
        if (parent instanceof JPanel p) {
            p.setBackground(WHITE);
            if (p.getBorder() instanceof javax.swing.border.TitledBorder title) {
                title.setTitleFont(font(14,true)); title.setTitleColor(INK);
                title.setBorder(new EmptyBorder(8,10,10,10));
            }
        }
        if (parent instanceof JScrollPane scroll) scroll.setBorder(BorderFactory.createEmptyBorder());
        if (parent instanceof JLabel label) {
            label.setForeground(TEAL); label.setFont(font(14,true));
            label.setBorder(new EmptyBorder(8,12,8,12));
        }
        for (Component child : parent.getComponents())
            if (child instanceof Container nested) inventory(nested);
    }
    /** Chỉ hiện câu do chương trình viết. Lỗi của MySQL và Java được đổi thành lời mà nhân viên hiểu được. */
    static void error(Component owner, Exception e) {
        String text = e.getMessage();
        if (e instanceof java.sql.SQLException sql && sql.getSQLState()!=null)
            text = "The database is not responding. Nothing was changed.\nClose the app, run Start.bat and try again.";
        else if (text==null || e instanceof java.io.IOException || !(e instanceof IllegalArgumentException
                || e instanceof IllegalStateException || e instanceof java.sql.SQLException))
            text = "This action could not be completed. Nothing was changed.";
        JOptionPane.showMessageDialog(owner,text,"MediCare",JOptionPane.WARNING_MESSAGE);
    }
}
