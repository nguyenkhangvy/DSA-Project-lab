package medicare.app;

import java.awt.*;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import medicare.dsa.DynamicArray;
import medicare.dsa.MergeSort;
import medicare.network.NetworkPanel;
import medicare.resources.ResourcesPanel;
import medicare.reception.Reception.Stage;
import medicare.reception.Reception.Visit;
import static medicare.app.Clinic.*;
import static medicare.app.Style.*;

/**
 * Cửa sổ làm việc của một bệnh viện. Tìm tên nút trong actions, theo hàm được gắn với nút,
 * rồi xem execute để biết dữ liệu được lưu khi nào. refresh chỉ dựng lại nội dung hiển thị.
 */
final class Desktop extends JFrame {
    // Chỉ số trong mảng này cũng là giá trị tab. Ví dụ 0 là hàng đợi, 1 là đang khám, 2 là chăm sóc.
    private static final String[] PAGES = {"Patient queue","Examinations","Care","No-shows",
            "Patient records","Doctor network","Beds & pharmacy","Activity history"};
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");
    private final Session session;
    private final Clinic c;
    private final int hospital;
    private final Runnable switchHospital;
    private final Timer tick;
    private final JPanel page = box(new BorderLayout(0,16));
    private final JButton[] links = new JButton[PAGES.length];
    private final JLabel title = label("",27,INK,true), hint = label("",14,MUTED,false);
    private final JButton clock = secondary("",this::editClock);
    private final JPanel toolbar = box(new FlowLayout(FlowLayout.RIGHT,6,0));
    private final JComboBox<String> department = new JComboBox<>(DEPARTMENTS);
    private final JComboBox<String> level = new JComboBox<>();
    private final JComboBox<String> historyOrder =
            new JComboBox<>(new String[]{"Newest first","Oldest first","Patient ID"});
    private final VisitTable table = new VisitTable();
    private final HospitalRecords records;
    private final JTextField search = new JTextField(16);
    private final NetworkPanel network;
    private final ResourcesPanel resources;
    private final JLabel[] counts = new JLabel[3];
    private int tab;
    private boolean busy;
    private LocalDateTime earliestDischarge;
    private LocalDateTime nextWaitRefresh;

    // Đóng rồi mở cửa sổ khác khi đổi viện. Mỗi cửa sổ chỉ giữ bộ lọc và lựa chọn của viện đang xem.
    Desktop(Session session, int hospital, Runnable switchHospital) {
        super("MediCare    /    " + HOSPITALS[hospital-1] + " Hospital");
        this.session = session;
        this.c = session.clinic;
        this.hospital = hospital;
        records = session.records(hospital);
        this.switchHospital = switchHospital;
        network = new NetworkPanel(c.network);
        resources = new ResourcesPanel(c.resources);
        Style.inventory(resources);
        tick = new Timer(1000,e -> updateTime());
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setMinimumSize(new Dimension(1040,620));
        Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        setSize(Math.min(1290,screen.width),Math.min(815,screen.height));
        setLocationRelativeTo(null);
        add(sidebar(),BorderLayout.WEST);
        JPanel body = new JPanel(new BorderLayout(0,16));
        body.setBackground(BG); body.setBorder(new EmptyBorder(18,22,16,22));
        JPanel upper = box(new BorderLayout(0,14));
        JPanel strip = box(new BorderLayout());
        strip.add(label("H0"+hospital+"   /   "+HOSPITALS[hospital-1]+" Hospital",16,MUTED,true));
        strip.add(clock,BorderLayout.EAST); upper.add(strip,BorderLayout.NORTH);
        JPanel heading = box(new BorderLayout()); heading.add(title); heading.add(toolbar,BorderLayout.EAST);
        upper.add(heading); body.add(upper,BorderLayout.NORTH);
        body.add(page); body.add(hint,BorderLayout.SOUTH); add(body);
        level.addItem("All priorities");
        for (String item : LEVELS) level.addItem(item);
        for (JComboBox<?> combo : new JComboBox<?>[]{department,level,historyOrder}) {
            combo.setFont(font(14,false)); combo.setBackground(WHITE);
            combo.addActionListener(e -> refresh());
        }
        search.setFont(font(15,false));
        // Gõ hoặc xóa ký tự sẽ lọc lại bảng. Không lấy bệnh nhân ra khỏi heap khi tìm kiếm.
        search.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { refresh(); }
            public void removeUpdate(DocumentEvent e) { refresh(); }
            public void changedUpdate(DocumentEvent e) { refresh(); }
        });
        updateSchedule();
        showPage(0);
        updateTime();
        tick.start();
    }

    @Override public void dispose() { tick.stop(); super.dispose(); }

    // Thanh bên chỉ đổi màn hình, ngoại trừ Switch hospital sẽ trở về bước chọn viện.
    private JPanel sidebar() {
        var side = new JPanel(new BorderLayout());
        side.setPreferredSize(new Dimension(198,0)); side.setBackground(NAVY);
        side.setBorder(new EmptyBorder(20,13,18,13));
        var nav = box(new GridLayout(0,1,0,7));
        nav.add(label("  +  MediCare",23,WHITE,true));
        nav.add(label("    RECEPTION",12,new Color(0xA5C1EC),true));
        for (int i = 0; i < links.length; i++) {
            final int id = i;
            var b = button(PAGES[i],NAVY,WHITE,() -> showPage(id));
            b.setHorizontalAlignment(SwingConstants.LEFT); links[i] = b; nav.add(b);
        }
        side.add(nav,BorderLayout.NORTH);
        side.add(button("Switch hospital",new Color(0x1D4477),WHITE,() -> {
            dispose(); SwingUtilities.invokeLater(switchHospital);
        }),BorderLayout.SOUTH);
        return side;
    }

    private int dept() { return department.getSelectedIndex()+1; }
    /**
     * Đồng hồ trên màn hình chạy theo giây. Chỉ làm mới dữ liệu khi đổi mốc thời gian cần hiển thị
     * hoặc có người đến hạn xuất viện.
     */
    private void updateTime() {
        if (busy) return;
        var t = c.clock.now();
        clock.setText((c.clock.paused() ? "Paused   " : "") + STAMP.format(t) + "    /    Edit time");
        if (t.isAfter(c.time()) && (t.getMinute()!=c.time().getMinute()
                || !t.toLocalDate().equals(c.time().toLocalDate()) || t.getHour()!=c.time().getHour()
                || due(t) || (tab==0 && nextWaitRefresh!=null && !t.isBefore(nextWaitRefresh)))) {
            try {
                boolean newDay = !t.toLocalDate().equals(c.time().toLocalDate());
                if (newDay || due(t)) session.apply(() -> { c.advance(t); return ""; });
                else c.advance(t);
                updateSchedule();
                refresh();
            } catch (Exception e) { tick.stop(); error(this,e); }
        }
    }
    private boolean due(LocalDateTime time) {
        return earliestDischarge != null && !earliestDischarge.isAfter(time);
    }
    // Tìm lần xuất viện gần nhất để bộ hẹn giờ biết khi nào cần xử lý giường.
    private void updateSchedule() {
        earliestDischarge = null;
        for (int h = 1; h <= 5; h++) for (int b = 1; b <= 30; b++) {
            var time = c.resources.dueAt(h,b);
            if (time != null && (earliestDischarge == null || time.isBefore(earliestDischarge)))
                earliestDischarge = time;
        }
    }

    private boolean execute(Session.Command task) {
        return execute(task, () -> {});
    }
    /**
     * Chạy thao tác của nút bấm qua Session. Chỉ cập nhật lựa chọn trên bảng sau khi lưu thành công.
     * Trả false khi bị từ chối để biểu mẫu mở lại với đúng những gì đã nhập.
     */
    private boolean execute(Session.Command task, Runnable afterRefresh) {
        busy = true;
        try {
            String message = session.apply(() -> {
                // Giải quyết thuốc quá hạn và lượt xuất viện đến thời điểm nhấn nút trước khi xử lý yêu cầu mới.
                c.advance(c.clock.now());
                return task.run();
            });
            updateSchedule();
            refresh();
            afterRefresh.run();
            if (!message.isEmpty()) JOptionPane.showMessageDialog(this,message,"MediCare",JOptionPane.PLAIN_MESSAGE);
            return true;
        } catch (Exception e) { refresh(); error(this,e); return false; }
        finally { busy = false; }
    }
    // Đổi lỗi đọc ngày, giờ và số của Java thành hướng dẫn nhập cụ thể.
    private static LocalDate readDate(JTextField field) {
        try { return LocalDate.parse(field.getText().strip()); }
        catch (java.time.format.DateTimeParseException e) {
            throw new IllegalArgumentException("Enter a real date as YYYY-MM-DD, for example 2027-12-31.");
        }
    }
    private static LocalDateTime readTime(JTextField field) {
        try { return LocalDateTime.parse(field.getText().strip(),STAMP); }
        catch (java.time.format.DateTimeParseException e) {
            throw new IllegalArgumentException("Enter the time as YYYY-MM-DD HH:mm:ss, for example 2026-12-31 08:30:00.");
        }
    }
    private static int readQuantity(JTextField field) {
        try { return Integer.parseInt(field.getText().strip()); }
        catch (NumberFormatException e) {
            throw new IllegalArgumentException("Enter the quantity as a whole number, for example 20.");
        }
    }
    // Cho phép nhập mốc mới hoặc tạm dừng để kiểm tra ca trực, hạn thuốc và ngày xuất viện.
    private void editClock() {
        busy = true;
        try {
            var date = new JTextField(STAMP.format(c.clock.now()));
            var pause = new JCheckBox("Pause simulated time",c.clock.paused());
            var reset = new JCheckBox("Use current Windows time");
            while (form(this,"System clock","YYYY-MM-DD HH:mm:ss",date,"",pause,"",reset)) {
                try {
                    var t = reset.isSelected() ? ClinicClock.realTime() : readTime(date);
                    session.apply(() -> { c.adjust(t,pause.isSelected()); return ""; });
                    updateSchedule();
                    refresh();
                    break;
                } catch (Exception e) { error(this,e); }
            }
        } finally { busy = false; updateTime(); }
    }

    /**
     * Đổi trang bằng cách gắn lại bảng, thanh công cụ và các nút của trang mới. Không mang dòng đã
     * chọn sang trang khác.
     */
    void showPage(int id) {
        tab = id;
        for (int i = 0; i < links.length; i++) links[i].setBackground(i == tab ? BLUE : NAVY);
        table.clearSelection();
        title.setText(PAGES[tab]); toolbar.removeAll(); page.removeAll();
        if (id == 5 || id == 6) {
            if (id == 6) toolbar.add(Style.action("+  Import medicine",this::stock));
            page.add(id == 5 ? network : resources);
        } else {
            var top = box(new BorderLayout(0,14));
            var tools = box(new BorderLayout());
            search.setPreferredSize(new Dimension(170,31));
            tools.add(row(label(id == 7 ? "Search history" : "ID or name",14,MUTED,false),search),BorderLayout.WEST);
            if (id == 0) {
                var stats = box(new GridLayout(1,3,14,0));
                String[] labels = {"Waiting","Critical & emergency","Doctors available"};
                Color[] colors = {BLUE,RED,TEAL};
                for (int i = 0; i < 3; i++) {
                    var card = card(new BorderLayout());
                    card.add(label(labels[i],14,MUTED,true),BorderLayout.NORTH);
                    counts[i] = label("",27,colors[i],true);
                    card.add(counts[i]); stats.add(card);
                }
                top.add(stats,BorderLayout.NORTH);
                tools.add(row(department,level),BorderLayout.EAST);
            }
            if (id == 7) tools.add(row(historyOrder),BorderLayout.EAST);
            top.add(tools,BorderLayout.SOUTH);
            page.add(top,BorderLayout.NORTH);
            JPanel list = card(new BorderLayout());
            var scroll = new JScrollPane(table);
            scroll.setBorder(null); list.add(scroll);
            page.add(list);
            page.add(actions(),BorderLayout.SOUTH);
        }
        if (id == 0 || id == 4) toolbar.add(Style.action("+  Register patient",() -> register(0)));
        if (id == 1) toolbar.add(Style.action("Complete exam",this::finish));
        if (id == 2) toolbar.add(Style.action("Retry & request medicine",() -> selected(v -> c.retry(v))));
        search.setText("");
        refresh();
        getContentPane().revalidate(); getContentPane().repaint();
    }

    /** Tra ở đây để biết từng nút gọi hàm nào. Ví dụ Call next gọi Clinic.call với borrow bằng false. */
    private JPanel actions() {
        var bar = box(new BorderLayout(0,6));
        if (tab > 0 && tab <= 3) bar.add(secondary("Details",this::details),BorderLayout.WEST);
        switch (tab) {
            // Edit Patient dùng chung biểu mẫu đăng ký để sửa hồ sơ, triệu chứng, khoa và mức ưu tiên.
            case 0 -> {
                bar.add(row(secondary("Edit Patient",() -> {
                    Visit v=selected();
                    if (v!=null) patientForm(v.patientId(),true,v);
                }),secondary("Transfer Hospital",this::transfer),
                        secondary("Cancel visit",this::cancel)),BorderLayout.WEST);
                bar.add(row(secondary("Doctor aid",() -> execute(() -> c.call(hospital,dept(),true))),
                        Style.action("Call next  →",() -> execute(() -> c.call(hospital,dept(),false)))),BorderLayout.EAST);
            }
            case 1 -> bar.add(row(secondary("Refer to department",this::refer),
                    secondary("Mark absent",() -> selected(v -> { c.absent(v); return ""; }))));
            case 2 -> bar.add(row(secondary("Transfer for bed",this::transfer)));
            case 3 -> bar.add(row(secondary("Cancel visit",this::cancel),
                    Style.action("Return to queue",() -> {
                        Visit v=selected();
                        if (v!=null) execute(() -> { c.reception.rejoin(v,c.time()); return ""; },() -> revealQueue(v));
                    })));
            case 4 -> bar.add(row(secondary("Edit patient",() -> {
                int id = table.selectedId();
                if (id > 0) patientForm(id,true,null); else choose();
            }),secondary("Merge records",this::selectMerge),secondary("View history",() -> {
                int pid = table.selectedId();
                if (pid > 0) { showPage(7); search.setText("P"+pid); }
                else choose();
            }),Style.action("Register returning patient",() -> {
                if (table.selectedId() > 0) register(table.selectedId()); else choose();
            })));
            case 7 -> bar.add(secondary("Read full event",() -> {
                int index=table.selectedId()-1;
                if (index<0 || !records.includes(c.reception,index)) choose();
                else {
                    var detail=new JTextArea(c.reception.event(index).detail(),7,38);
                    detail.setFont(font(15,false));
                    detail.setEditable(false);
                    detail.setLineWrap(true);
                    detail.setWrapStyleWord(true);
                    detail.setCaretPosition(0);
                    JOptionPane.showMessageDialog(this,new JScrollPane(detail),"Event details",JOptionPane.PLAIN_MESSAGE);
                }
            }),BorderLayout.WEST);
        }
        return bar;
    }

    /** Một dòng lịch sử đã qua bộ lọc. index là vị trí sự kiện, cũng là thứ tự xảy ra. */
    private record HistoryRow(int index, int patientId, String visit, String patient) {}

    /**
     * Đọc trạng thái hiện tại và dựng bảng phù hợp với trang. Dữ liệu trên bảng chỉ là một phần của dữ
     * liệu trong hệ thống.
     */
    private void refresh() {
        var r = c.reception;
        var now = c.time();
        String q = search.getText().strip().toLowerCase();
        if (tab == 5) {
            network.refresh(hospital,now);
            hint.setText("Request a doctor from Patient queue when your local team is busy.");
            return;
        }
        if (tab == 6) {
            resources.refresh(hospital,now);
            hint.setText("Inventory is local to this hospital. Use Care to request missing medicine.");
            return;
        }
        if (tab == 0) {
            var room = r.room(hospital,dept());
            // Lấy bản sao đã sắp xếp để vẽ bảng. Gốc của heap thật vẫn quyết định lượt tiếp theo.
            var tickets = room.ordered();
            nextWaitRefresh=null;
            int urgent = 0, alerts = 0;
            table.begin("Visit","Patient","Priority","Arrival","Wait","Patient ID");
            for (var t : tickets) {
                var v = r.visit(t.id());
                var name = r.patient(v.patientId()).name();
                if (t.priority() <= 2) urgent++;
                boolean warning = t.warning(now);
                // Phút chờ bắt đầu từ giây vào hàng. Mốc cảnh báo có thể khác nếu vừa đổi ưu tiên.
                long minutes=Duration.between(t.joined(),now).toMinutes();
                var next=t.joined().plusMinutes(minutes+1);
                if (!warning && t.warningAt().isBefore(next)) next=t.warningAt();
                if (nextWaitRefresh==null || next.isBefore(nextWaitRefresh)) nextWaitRefresh=next;
                if (warning) alerts++;
                // Tính số ca khẩn và số cảnh báo trước khi lọc để thẻ thống kê phản ánh cả khoa.
                if (level.getSelectedIndex() != 0 && level.getSelectedIndex() != t.priority()) continue;
                if (!matches(q,v,name)) continue;
                String wait = (warning ? "!  " : "") + minutes+" min";
                table.append(v.id,"V"+v.id,name,LEVELS[t.priority()-1],v.arrival.format(HM),wait,"P"+v.patientId());
            }
            table.finish(80,186,150,90,104,96);
            counts[0].setText(""+tickets.length);
            counts[1].setText(""+urgent);
            counts[2].setText(""+c.network.idleDoctors(hospital,dept(),now));
            hint.setText("Showing " + table.getRowCount() + " of " + tickets.length + "     •     " + alerts +
                    " wait alerts     •     Next: " + (room.next()==null ? "—" :
                    r.patient(r.visit(room.next().id()).patientId()).name()));
        } else if (tab == 4) {
            table.begin("ID","Patient","Birth date","Gender","Phone","CCCD");
            boolean[] local=records.patients(r);
            for (int i = r.lastPatientId(); i > 0; i--) {
                if (!local[i] || !r.hasPatient(i)) continue;
                var p = r.patient(i);
                if (("P"+i+" "+p.name()+" "+p.cccd()+" "+p.phone()).toLowerCase().contains(q))
                    table.append(i,"P"+i,p.name(),p.birthText(),p.gender(),p.phone(),p.cccd());
            }
            table.finish(65,162,99,104,111,135);
            hint.setText(HOSPITALS[hospital-1]+" patients only    •    Select an unidentified patient to merge records.");
        } else if (tab == 7) {
            table.begin("Time","Site","Visit","Patient","Event");
            // Nhập P1 phải khớp đúng mã bệnh nhân. Nếu tìm trong cả ghi chú, có thể lẫn sự kiện của người khác.
            String patientKey = q.strip().matches("p[0-9]+") ? q.strip() : null;
            var rows = new DynamicArray<HistoryRow>();
            for (int i = r.eventCount()-1; i >= 0; i--) {
                if (!records.includes(r,i)) continue;
                var e = r.event(i);
                int visitId=records.visitId(e), patientId=0;
                String patient = "";
                if (visitId > 0) {
                    int p = patientId = r.visit(visitId).patientId();
                    if (patientKey != null && !patientKey.equals("p"+p)) continue;
                    patient = "P"+p+"  "+r.patient(p).name();
                } else if (patientKey != null) continue;
                String visitLabel=visitId==0?"—":"V"+visitId;
                if (patientKey == null && !(patient+" "+visitLabel+" "+e.detail()).toLowerCase().contains(q)) continue;
                rows.add(new HistoryRow(i,patientId,visitLabel,patient));
            }
            // Đã gom từ mới đến cũ. Merge sort ổn định nên khi xếp theo bệnh nhân, mỗi người vẫn có sự kiện
            // mới ở trên. Sự kiện không gắn với bệnh nhân nằm cuối.
            int order = historyOrder.getSelectedIndex();
            if (order == 1) MergeSort.sort(rows,(a,b) -> a.index() < b.index());
            if (order == 2) MergeSort.sort(rows,(a,b) -> a.patientId() > 0
                    && (b.patientId() == 0 || a.patientId() < b.patientId()));
            for (int i = 0; i < rows.size(); i++) {
                var h = rows.get(i);
                var e = r.event(h.index());
                table.append(h.index()+1,e.at().format(STAMP),"H0"+hospital,h.visit(),h.patient(),e.detail());
            }
            table.finish(163,54,59,146,364);
            hint.setText(HOSPITALS[hospital-1]+" activity only   •   Select an event for its full text");
        } else {
            // Dùng chung một bảng cho đang khám, đang chăm sóc và vắng mặt. Chỉ lấy lượt thuộc viện đang mở.
            Stage stage = tab == 1 ? Stage.EXAM : tab == 2 ? Stage.CARE : Stage.ABSENT;
            table.begin("Visit","Patient","Department","Priority",tab==1 ? "Doctor" : "Status");
            for (int i = r.visitCount(); i >= 1; i--) {
                Visit v = r.visit(i);
                if (v.hospital()!=hospital || v.stage()!=stage) continue;
                String name = r.patient(v.patientId()).name();
                if (!matches(q,v,name)) continue;
                String status = "Absent";
                if (tab == 1) status = "Dr. " + c.network.doctorName(v.doctor());
                if (tab == 2) {
                    int bed = c.resources.bedOf(hospital,v.id);
                    status = v.needsBed() ? (bed>0 ? "Bed "+bed : "Waiting for bed") : "No active bed";
                    if (v.pending()) status += " / Rx pending";
                }
                table.append(i,"V"+i,name,DEPARTMENTS[v.department()-1],LEVELS[v.priority()-1],status);
            }
            table.finish(65,140,159,119,220);
            hint.setText(table.getRowCount()+" visits   •   Select a row to continue");
        }
    }
    private boolean matches(String q, Visit v, String name) {
        return ("V"+v.id+" P"+v.patientId()+" "+name).toLowerCase().contains(q);
    }
    private void choose() { JOptionPane.showMessageDialog(this,"Select a row first."); }
    // Tra theo mã lượt đã lưu trong dòng. Không dùng số thứ tự trên màn hình vì bảng có thể đã lọc hoặc sắp xếp lại.
    private Visit selected() {
        int id = table.selectedId();
        if (id < 1) { choose(); return null; }
        return c.owned(hospital,id);
    }
    private interface Operation { String apply(Visit visit); }
    private void selected(Operation op) {
        Visit v = selected();
        if (v!=null) execute(() -> op.apply(v));
    }
    private boolean confirm(String text) {
        return JOptionPane.showConfirmDialog(this,text,"Confirm",JOptionPane.YES_NO_OPTION)==JOptionPane.YES_OPTION;
    }
    private void transfer() {
        Visit v = selected();
        if (v!=null && confirm("Transfer V"+v.id+" to the nearest eligible hospital?"))
            execute(() -> c.transfer(v));
    }
    private void cancel() {
        Visit v = selected();
        if (v!=null && confirm("Cancel visit V"+v.id+"?"))
            execute(() -> { c.reception.cancel(v,c.time()); return ""; });
    }
    private void details() {
        Visit v = selected();
        if (v==null) return;
        var p = c.reception.patient(v.patientId());
        int bed = c.resources.bedOf(hospital,v.id);
        String text = "P"+p.id()+"    "+p.name()+"    "+p.birthText()+"\n"+p.phone()+"    "+p.address()+
                "\nArrival: "+STAMP.format(v.arrival)+"\nSymptoms: "+v.symptoms();
        if (v.disease()>0) text += "\n"+c.prescription(c.disease(v));
        if (bed>0) text += "\nDue: "+STAMP.format(c.resources.dueAt(hospital,bed));
        JTextArea view = new JTextArea(text,7,38);
        view.setFont(font(15,false)); view.setEditable(false); view.setLineWrap(true); view.setWrapStyleWord(true);
        JOptionPane.showMessageDialog(this,new JScrollPane(view),"Visit V"+v.id,JOptionPane.PLAIN_MESSAGE);
    }
    /**
     * Sau đăng ký, sửa khoa, chuyển khám hoặc quay lại từ No-shows, mở đúng khoa và chọn đúng lượt.
     * Xóa bộ lọc cũ để tránh tình huống đã chuyển thành công nhưng người dùng không thấy bệnh nhân.
     */
    private void revealQueue(Visit v) {
        department.setSelectedIndex(v.department()-1);
        level.setSelectedIndex(0);
        if (tab!=0) showPage(0);
        else search.setText("");
        validate();
        table.reveal(v.id);
    }
    // Bác sĩ kết thúc phần khám ở khoa cũ. Khoa mới tính giờ chờ từ lúc chuyển.
    private void refer() {
        Visit v = selected();
        if (v==null) return;
        var combo = new JComboBox<>(DEPARTMENTS); combo.setSelectedIndex(v.department()-1);
        while (form(this,"Finish exam and refer","Department",combo))
            // Sau một lần bị từ chối, các lượt được đọc lại từ bản chụp. Tra theo mã để lấy đúng đối tượng mới.
            if (execute(() -> {
                c.moveDepartment(v,combo.getSelectedIndex()+1);
                return "";
            }, () -> revealQueue(c.reception.visit(v.id)))) return;
    }
    // Hộp thoại chỉ thu thập lựa chọn. Bấm No ở bước xác nhận thì không gọi lệnh kết thúc khám.
    private void finish() {
        Visit v = selected();
        if (v==null) return;
        var choices = new JComboBox<String>();
        var diagnoses = c.resources.diseases(v.department());
        for (var d : diagnoses) choices.addItem(d.name()+(d.stayDays()==0?"   •   Outpatient":"   •   "+d.stayDays()+" days"));
        if (!form(this,"Complete exam   /   V"+v.id,"Diagnosis",choices)) return;
        int i = choices.getSelectedIndex();
        if (confirm(c.prescription(diagnoses[i])+"\nConfirm this simulated exam and prescription?"))
            execute(() -> c.finish(v,i));
    }
    // Chọn hồ sơ đã xác định danh tính trong cùng viện để nhận toàn bộ lượt của hồ sơ tạm.
    private void selectMerge() {
        int source = table.selectedId();
        if (source<1) { choose(); return; }
        var r = c.reception;
        if (!r.patient(source).temporary()) {
            JOptionPane.showMessageDialog(this,r.patient(source).cccd().isEmpty()
                    ? "Use Edit patient and enter the matching CCCD to merge this record."
                    : "Select the Unknown Patient record first.");
            return;
        }
        var choices = new JComboBox<String>();
        int[] ids = new int[r.patientCount()];
        boolean[] local=records.patients(r);
        for (int i=1;i<=r.lastPatientId();i++) {
            if (!local[i] || !r.hasPatient(i) || r.patient(i).temporary()) continue;
            var p = r.patient(i);
            ids[choices.getItemCount()] = i;
            choices.addItem("P"+i+"   "+p.name()+"   "+p.birthText());
        }
        if (choices.getItemCount()==0) {
            JOptionPane.showMessageDialog(this,"No existing profile found. Use Edit patient.");
            return;
        }
        choices.setSelectedIndex(-1);
        if (form(this,"Merge records   /   P"+source,"Keep existing patient",choices)) {
            if (choices.getSelectedIndex()<0) { JOptionPane.showMessageDialog(this,"Choose a patient."); return; }
            int target=ids[choices.getSelectedIndex()];
            if (confirmMerge(source,target,false)) execute(() -> {
                c.reception.merge(source,target,hospital,c.time());
                return "Merged into P"+target+"   "+c.reception.patient(target).name();
            });
        }
    }
    private boolean confirmMerge(int source,int target,boolean verified) {
        var local=records.patients(c.reception);
        if (!local[source] || (!local[target] && !verified)) {
            JOptionPane.showMessageDialog(this,"Check the CCCD, full name and birth date.");
            return false;
        }
        var p=c.reception.patient(target);
        String message="Move all visits from "+c.reception.patient(source).name()+" to:\n"
                +"P"+target+"   "+p.name()+"   DOB "+p.birthText()+"\nCCCD: "
                +(p.cccd().isEmpty() ? "Not provided" : p.cccd())
                +"\n\nKeep the existing profile and retire P"+source+"? This cannot be undone.";
        return JOptionPane.showOptionDialog(this,message,"Confirm merge",JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE,null,new String[]{"Merge","Cancel"},"Cancel")==0;
    }
    private void register(int existing) {
        patientForm(existing,false,null);
    }
    // Dùng lại chính các ô vừa nhập sau khi báo lỗi để nhân viên chỉ cần sửa ngày sinh.
    private boolean identityForm(String title, JCheckBox unknown, JTextField birth, JTextField cccd,
                                 boolean temporary, Object... fields) {
        while (form(this,title,fields)) {
            if (unknown.isSelected()) return true;
            var target=temporary ? c.reception.byCccd(cccd.getText()) : null;
            if (birth.getText().isBlank() && target!=null && records.patients(c.reception)[target.id()]) return true;
            try {
                if (!LocalDate.parse(birth.getText().strip()).isAfter(c.clock.now().toLocalDate())) return true;
            } catch (java.time.format.DateTimeParseException invalid) {
                // Ngày không tồn tại và ngày trong tương lai đều quay về cùng biểu mẫu.
            }
            JOptionPane.showMessageDialog(this,"Enter a valid birth date (YYYY-MM-DD) on or before today.",
                    "Check birth date",JOptionPane.WARNING_MESSAGE);
            birth.selectAll();
        }
        return false;
    }
    /**
     * Biểu mẫu dùng chung. existing bằng 0 khi thêm mới, editing để sửa hồ sơ, queued có giá trị khi
     * sửa từ hàng đợi.
     */
    private void patientForm(int existing, boolean editing,Visit queued) {
        var name = new JTextField();
        var cccd = new JTextField();
        var birth = new JTextField();
        var gender = new JComboBox<>(new String[]{"Male","Female","Unknown"});
        gender.setSelectedItem("Unknown");
        var phone = new JTextField();
        var address = new JTextField();
        var symptoms = new JTextField();
        var unit = new JComboBox<>(DEPARTMENTS);
        unit.setSelectedIndex(queued==null ? dept()-1 : queued.department()-1);
        var priority = new JComboBox<>(LEVELS);
        priority.setSelectedIndex(queued==null ? 4 : queued.priority()-1);
        var unknown = new JCheckBox("Unidentified patient");
        // Dùng chung quy tắc nhận diện cho cả đăng ký và chỉnh sửa. Hồ sơ đã biết danh tính
        // không được chuyển ngược thành hồ sơ tạm vì có thể đã có nhiều lượt khám.
        boolean temporary = existing>0 && c.reception.patient(existing).temporary();
        unknown.setEnabled(existing==0 || temporary);
        unknown.addActionListener(e -> {
            boolean temp = unknown.isSelected();
            for (var field : new JComponent[]{name,birth,cccd,gender,phone,address}) field.setEnabled(!temp);
            int previous = priority.getSelectedIndex();
            priority.setModel(new DefaultComboBoxModel<>(temp ? new String[]{LEVELS[0],LEVELS[1]} : LEVELS));
            // Với dữ liệu cũ ở mức 3–5, để trống lựa chọn thay vì tự nâng mức khi mở biểu mẫu.
            if (queued==null) priority.setSelectedIndex(temp ? 1 : 4);
            else {
                int index = previous>=0 && previous<priority.getItemCount() ? previous : queued.priority()-1;
                priority.setSelectedIndex(index<priority.getItemCount() ? index : -1);
            }
        });
        if (temporary) unknown.doClick(0);
        if (editing) {
            var p = c.reception.patient(existing);
            if (!p.temporary()) { name.setText(p.name()); birth.setText(p.birthText()); }
            cccd.setText(p.cccd()); gender.setSelectedItem(p.gender());
            phone.setText(p.phone()); address.setText(p.address());
            if (queued!=null) symptoms.setText(queued.symptoms());
            String title="Edit patient   /   P"+existing;
            while (true) {
                // Nếu lần lưu trước bị từ chối, dữ liệu đã được khôi phục nên phải tra lại lượt theo mã.
                Visit live=queued==null ? null : c.reception.visit(queued.id);
                boolean ok=queued==null
                        ? identityForm(title,unknown,birth,cccd,temporary,"Identity",unknown,"Full name",name,"Birth (YYYY-MM-DD)",birth,
                                "CCCD (optional)",cccd,"Gender",gender,"Phone",phone,"Address",address)
                        : identityForm(title+"   /   V"+queued.id,unknown,birth,cccd,temporary,"Arrival",new JLabel(STAMP.format(queued.arrival)),
                                "Identity",unknown,"Full name",name,"Birth (YYYY-MM-DD)",birth,"CCCD (optional)",cccd,
                                "Gender",gender,"Phone",phone,"Address",address,
                                "Symptoms",symptoms,"Department",unit,"Priority",priority);
                if (!ok) return;
                // Nếu nhân viên đánh dấu lại ô này, bỏ qua mọi dữ liệu đã gõ ở các ô vừa bị khóa.
                boolean keepUnknown=unknown.isSelected();
                var match=p.cccd().isEmpty() && !keepUnknown ? c.reception.byCccd(cccd.getText()) : null;
                if (match!=null) {
                    // Khi hồ sơ đích thuộc viện khác, không tiết lộ thông tin trước khi khớp cả ba trường.
                    boolean verified=match.name().equalsIgnoreCase(name.getText().strip())
                            && match.birthText().equals(birth.getText().strip());
                    if ((!temporary || !name.getText().isBlank() || !birth.getText().isBlank()) && !verified) {
                        JOptionPane.showMessageDialog(this,"Check the CCCD, full name and birth date.");
                        continue;
                    }
                    if (!confirmMerge(existing,match.id(),verified)) return;
                }
                // Cho phép sửa triệu chứng bệnh nhân cấp cứu mà chưa cần biết tên và ngày sinh.
                if (temporary && !keepUnknown && match==null && (name.getText().isBlank() || birth.getText().isBlank())) {
                    JOptionPane.showMessageDialog(this,"Enter full name and birth date or keep Unidentified patient checked.");
                    continue;
                }
                boolean sameProfile=keepUnknown || (!p.temporary() && p.name().equals(name.getText())
                        && p.birthText().equals(birth.getText()) && p.cccd().equals(cccd.getText())
                        && p.gender().equals(gender.getSelectedItem()) && p.phone().equals(phone.getText())
                        && p.address().equals(address.getText()));
                int destination=unit.getSelectedIndex()+1;
                int urgency=queued!=null && priority.getSelectedIndex()<0 ? queued.priority() : priority.getSelectedIndex()+1;
                // Mở biểu mẫu chỉ để xem rồi bấm OK thì giữ nguyên bộ lọc, thứ tự chờ và lịch sử.
                if (sameProfile && (queued==null || (queued.department()==destination
                        && queued.priority()==urgency && queued.symptoms().equals(symptoms.getText())))) return;
                if (execute(() -> {
                    if (match!=null) c.reception.merge(existing,match.id(),hospital,c.time());
                    else if (!sameProfile)
                        c.reception.updatePatient(existing,name.getText(),cccd.getText(),
                                readDate(birth),gender.getSelectedItem().toString(),
                                phone.getText(),address.getText(),c.time().toLocalDate());
                    if (queued!=null) {
                        c.reception.correctSymptoms(live,symptoms.getText(),c.time());
                        // Sửa nhầm khoa giữ nguyên phiếu. Chỉ khi đổi cả mức ưu tiên mới đặt lại mốc xét
                        // thứ tự trong mức mới.
                        if (live.department()!=destination) c.moveDepartment(live,destination);
                        if (live.priority()!=urgency) c.reception.change(live,urgency,c.time());
                    }
                    if (match!=null) return "Merged into P"+match.id()+"   "+match.name();
                    return queued==null ? "Updated patient P"+existing : "";
                }, () -> {
                    if (live!=null) revealQueue(live);
                })) return;
            }
        }
        // Báo trước khi mở biểu mẫu để nhân viên không phải nhập rồi mới biết là bị từ chối.
        if (existing>0 && c.reception.hasActiveVisit(existing)) {
            JOptionPane.showMessageDialog(this,"Patient already has an active visit.");
            return;
        }
        while (existing == 0 ? identityForm("New patient",unknown,birth,cccd,false,"Identity",unknown,"Full name",name,"Birth (YYYY-MM-DD)",birth,
                "CCCD (optional)",cccd,"Gender",gender,"Phone",phone,"Address",address,
                "Symptoms",symptoms,"Department",unit,"Priority",priority)
                : form(this,"Returning patient   /   "+c.reception.patient(existing).name(),
                "Symptoms",symptoms,"Department",unit,"Priority",priority)) if (execute(() -> {
            int pid = existing > 0 ? existing : unknown.isSelected() ? c.reception.createTemporary()
                    : c.reception.identifyOrCreate(name.getText(),cccd.getText(),
                    readDate(birth),gender.getSelectedItem().toString(),
                    phone.getText(),address.getText(),c.time().toLocalDate());
            var visit = c.reception.register(pid,hospital,unit.getSelectedIndex()+1,
                    priority.getSelectedIndex()+1,symptoms.getText(),c.time());
            return "Registered P"+pid+"   /   V"+visit.id+" in "+unit.getSelectedItem();
        }, () -> {
            // Đăng ký thành công mới có thêm một lượt. Chỉ chọn dòng vừa thêm sau khi lưu để tránh mở
            // nhầm bệnh nhân cũ.
            Visit registered = c.reception.visit(c.reception.visitCount());
            if (tab == 0) revealQueue(registered);
            else {
                search.setText("");
                table.reveal(registered.patientId());
            }
        })) return;
    }
    // Nhập số lượng và hạn dùng vào kho của viện đang mở, đồng thời ghi lịch sử nhập thuốc.
    private void stock() {
        var drug = new JComboBox<String>();
        for (int i = 1; i <= 30; i++) drug.addItem(c.resources.medicineName(i));
        var qty = new JTextField();
        var expiry = new JTextField(c.time().toLocalDate().plusYears(1).toString());
        while (form(this,"Import medicine","Medicine",drug,"Quantity",qty,"Expiry (YYYY-MM-DD)",expiry))
            if (execute(() -> {
                int units = readQuantity(qty);
                LocalDate date = readDate(expiry);
                if (date.isBefore(c.time().toLocalDate())) throw new IllegalArgumentException("Expired medicine.");
                c.resources.receive(hospital,drug.getSelectedIndex()+1,units,date);
                c.reception.log(c.time(),hospital,0,"Imported "+drug.getSelectedItem()+" × "+units+" until "+date);
                return "Inventory updated";
            })) return;
    }
}
