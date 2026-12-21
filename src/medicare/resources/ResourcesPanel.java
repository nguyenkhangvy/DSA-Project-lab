package medicare.resources;

import java.awt.BorderLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import javax.swing.BorderFactory;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.table.DefaultTableModel;

import medicare.dsa.DynamicArray;
import medicare.dsa.MergeSort;
import medicare.resources.ResourceService.Batch;
import medicare.resources.ResourceService.Waiting;

/** Màn hình chỉ đọc của một bệnh viện, gồm giường đang dùng, hàng chờ giường và kho thuốc. */
public final class ResourcesPanel extends JPanel {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final ResourceService service;
    private final JLabel summary = new JLabel("No hospital selected");
    private final DefaultTableModel beds = model("Bed", "Visit", "Admitted", "Discharge due");
    private final DefaultTableModel waiting = model("#", "Visit", "Priority", "Requested", "Stay (days)");
    private final DefaultTableModel pharmacy = model("ID", "Medicine", "Usable", "Expired on shelf",
                                                     "Discarded", "Next expiry", "Lots (FEFO)");

    private final JComboBox<String> sort = new JComboBox<>(new String[] {
        "Sort by medicine ID", "Sort by lowest stock", "Sort by nearest expiry"
    });
    private int hospital;
    private LocalDateTime now;

    /** Một dòng của bảng thuốc trước khi hiển thị. next là null khi không còn lô nào dùng được. */
    private record Stock(int usable, LocalDate next, Object[] cells) {}

    public ResourcesPanel(ResourceService service) {
        super(new BorderLayout(8, 8));
        if (service == null) throw new IllegalArgumentException("Missing service");
        this.service = service;
        summary.setFont(summary.getFont().deriveFont(Font.BOLD));
        summary.setBorder(BorderFactory.createEmptyBorder(4, 6, 0, 6));
        add(summary, BorderLayout.NORTH);

        JPanel wardSide = new JPanel(new GridLayout(2, 1, 6, 6));
        wardSide.add(section("Beds", beds));
        wardSide.add(section("Bed waiting list (priority, request time, sequence)", waiting));
        JPanel center = new JPanel(new GridLayout(1, 2, 8, 8));
        center.add(wardSide);
        JPanel stock = section("Pharmacy inventory", pharmacy);
        sort.setName("sortStock");
        sort.addActionListener(e -> { if (now != null) refresh(hospital, now); });
        stock.add(sort, BorderLayout.NORTH);
        center.add(stock);
        add(center, BorderLayout.CENTER);
    }

    private static DefaultTableModel model(String... columns) {
        return new DefaultTableModel(columns, 0) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };
    }

    private static JPanel section(String title, DefaultTableModel model) {
        JPanel p = new JPanel(new BorderLayout());
        p.setBorder(BorderFactory.createTitledBorder(title));
        JTable table = new JTable(model);
        table.setFillsViewportHeight(true);
        table.getTableHeader().setReorderingAllowed(false);
        p.add(new JScrollPane(table), BorderLayout.CENTER);
        return p;
    }

    private static String fmt(LocalDateTime t) {
        return t == null ? "" : TIME.format(t);
    }

    /** Lấy lại số giường trống, danh sách chờ và lượng thuốc của đúng viện đang chọn tại giờ mô phỏng. */
    public void refresh(int hospital, LocalDateTime now) {
        if (now == null) throw new IllegalArgumentException("Missing time");
        this.hospital = hospital;
        this.now = now;
        LocalDate day = now.toLocalDate();
        int free = service.freeBeds(hospital);

        beds.setRowCount(0);
        for (int b = 1; b <= ResourceService.BEDS; b++) {
            int visit = service.occupant(hospital, b);
            beds.addRow(new Object[] {
                b, visit == 0 ? "free" : "V" + visit,
                fmt(service.admittedAt(hospital, b)), fmt(service.dueAt(hospital, b))
            });
        }

        Waiting[] queue = service.waiting(hospital);
        waiting.setRowCount(0);
        for (int i = 0; i < queue.length; i++) {
            Waiting w = queue[i];
            waiting.addRow(new Object[] {i + 1, "V" + w.visitId(), w.priority(), fmt(w.requestedAt()), w.days()});
        }

        DynamicArray<Stock> rows = new DynamicArray<>();
        for (int m = 1; m <= ResourceService.MEDICINES; m++) {
            Batch[] lots = service.batches(hospital, m);
            int expired = 0;
            LocalDate next = null;
            StringBuilder text = new StringBuilder();
            for (int i = 0; i < lots.length; i++) {
                if (lots[i].expiry().isBefore(day)) expired += lots[i].quantity();
                else if (next == null) next = lots[i].expiry();
                if (text.length() > 0) text.append("; ");
                text.append(lots[i].quantity()).append(" @ ").append(lots[i].expiry());
            }
            int usable = service.stock(hospital, m, day);
            rows.add(new Stock(usable, next, new Object[] {
                m, service.medicineName(m), usable, expired,
                service.discarded(hospital, m), next == null ? "" : next.toString(), text.toString()
            }));
        }
        // Dữ liệu ban đầu theo mã thuốc. Merge sort ổn định nên các thuốc bằng nhau vẫn theo mã tăng dần.
        if (sort.getSelectedIndex() == 1) MergeSort.sort(rows, (a, b) -> a.usable() < b.usable());
        if (sort.getSelectedIndex() == 2) MergeSort.sort(rows, (a, b) ->
            a.next() != null && (b.next() == null || a.next().isBefore(b.next())));
        pharmacy.setRowCount(0);
        for (int i = 0; i < rows.size(); i++) pharmacy.addRow(rows.get(i).cells());

        summary.setText("Hospital H0" + hospital + " · " + fmt(now) + " · Free beds " + free + "/"
                        + ResourceService.BEDS + " · Waiting for bed " + queue.length);
    }

    void sortBy(int choice) { sort.setSelectedIndex(choice); }
    int bedRows() { return beds.getRowCount(); }
    int waitingRows() { return waiting.getRowCount(); }
    Object pharmacyCell(int row, int column) { return pharmacy.getValueAt(row, column); }
    String summaryText() { return summary.getText(); }
}
