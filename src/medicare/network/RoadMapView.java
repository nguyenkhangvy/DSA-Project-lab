package medicare.network;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import javax.swing.JComponent;

/** Vẽ các tuyến đường, khả năng viện trợ và lộ trình đang chọn. */
final class RoadMapView extends JComponent {
    private static final long serialVersionUID = 1L;
    private static final int RADIUS = 21;
    /** Tọa độ tương đối giúp các tuyến không cắt nhau khi thay đổi kích thước cửa sổ. Bỏ qua ô 0. */
    private static final double[][] POSITION = {
        {0, 0}, {0.0, 0.5}, {0.42, 0.0}, {0.42, 1.0}, {1.0, 0.0}, {1.0, 1.0}
    };

    private int source;
    private int[] path = {};
    private boolean[] eligible = new boolean[NetworkService.HOSPITALS + 1];
    private String[] captions = new String[NetworkService.HOSPITALS + 1];

    RoadMapView() {
        setPreferredSize(new Dimension(380, 210));
    }

    void show(int source, int[] path, boolean[] eligible, String[] captions) {
        this.source = source;
        this.path = path;
        this.eligible = eligible;
        this.captions = captions;
        repaint();
    }

    private int x(int hospital) {
        return 46 + (int) ((getWidth() - 92) * POSITION[hospital][0]);
    }

    private int y(int hospital) {
        return 28 + (int) ((getHeight() - 74) * POSITION[hospital][1]);
    }

    // Chỉ tô sáng cạnh nối hai viện liên tiếp trên đường đã chọn. Đường hai chiều nên xét cả hai hướng.
    private boolean onPath(int a, int b) {
        for (int i = 1; i < path.length; i++) {
            if (path[i - 1] == a && path[i] == b || path[i - 1] == b && path[i] == a) return true;
        }
        return false;
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
            RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        for (int[] road : NetworkService.ROADS) drawRoad(g, road[0], road[1], road[2]);
        for (int h = 1; h <= NetworkService.HOSPITALS; h++) drawHospital(g, h);
        g.dispose();
    }

    // Tính vị trí nhãn số km dựa vào hai đầu đoạn đường.
    private void drawRoad(Graphics2D g, int a, int b, int km) {
        boolean used = onPath(a, b);
        g.setColor(used ? NetworkPanel.BLUE : NetworkPanel.LINE);
        g.setStroke(new BasicStroke(used ? 5 : 2, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.drawLine(x(a), y(a), x(b), y(b));
        String text = km + " km";
        g.setFont(new Font("Segoe UI", used ? Font.BOLD : Font.PLAIN, 12));
        FontMetrics m = g.getFontMetrics();
        int width = m.stringWidth(text) + 10;
        int cx = (x(a) + x(b)) / 2;
        int cy = (y(a) + y(b)) / 2;
        g.setColor(Color.WHITE);
        g.fillRoundRect(cx - width / 2, cy - 10, width, 20, 10, 10);
        g.setColor(used ? NetworkPanel.BLUE : NetworkPanel.MUTED);
        g.drawString(text, cx - width / 2 + 5, cy + 4);
    }

    private void drawHospital(Graphics2D g, int hospital) {
        boolean destination = path.length > 0 && path[path.length - 1] == hospital;
        Color fill = hospital == source ? NetworkPanel.NAVY
            : destination ? NetworkPanel.BLUE
            : eligible[hospital] ? NetworkPanel.GREEN : NetworkPanel.GRAY;
        int cx = x(hospital);
        int cy = y(hospital);
        g.setColor(Color.WHITE);
        g.fillOval(cx - RADIUS - 4, cy - RADIUS - 4, 2 * RADIUS + 8, 2 * RADIUS + 8);
        g.setColor(fill);
        g.fillOval(cx - RADIUS, cy - RADIUS, 2 * RADIUS, 2 * RADIUS);
        g.setColor(Color.WHITE);
        g.setFont(new Font("Segoe UI", Font.BOLD, 13));
        center(g, NetworkPanel.code(hospital), cx, cy + 5, false);
        if (captions[hospital] != null) {
            g.setFont(new Font("Segoe UI", Font.PLAIN, 12));
            g.setColor(NetworkPanel.INK);
            center(g, captions[hospital], cx, cy + RADIUS + 16, true);
        }
    }

    private static void center(Graphics2D g, String text, int cx, int baseline, boolean patch) {
        FontMetrics m = g.getFontMetrics();
        int left = cx - m.stringWidth(text) / 2;
        if (patch) {
            Color ink = g.getColor();
            g.setColor(Color.WHITE);
            g.fillRect(left - 3, baseline - m.getAscent(), m.stringWidth(text) + 6, m.getHeight());
            g.setColor(ink);
        }
        g.drawString(text, left, baseline);
    }
}
