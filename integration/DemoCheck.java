package medicare.app;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import javax.swing.JButton;
import medicare.store.Database;
import medicare.reception.Reception.Stage;

/**
 * Chạy thử hệ thống theo hai cách. Preview thao tác trên Swing với dữ liệu tạm, Verify kiểm tra lưu và mở lại MySQL.
 */
public final class DemoCheck {
    private static JButton button(java.awt.Container parent, String text) {
        for (var child : parent.getComponents()) {
            if (child instanceof JButton b && b.getText()!=null && b.getText().startsWith(text)) return b;
            if (child instanceof java.awt.Container nested) {
                JButton match = button(nested,text);
                if (match!=null) return match;
            }
        }
        return null;
    }
    private static void click(Desktop frame, String name) {
        JButton target = button(frame.getContentPane(),name);
        if (target==null) throw new AssertionError("Missing button " + name);
        target.doClick();
    }
    private static <T> T find(java.awt.Container root, Class<T> type, int index) {
        return find(root,type,new int[]{index});
    }
    private static <T> T find(java.awt.Container root, Class<T> type, int[] index) {
        if (type.isInstance(root) && index[0]-- == 0) return type.cast(root);
        for (var item : root.getComponents()) if (item instanceof java.awt.Container child) {
            T result=find(child,type,index);
            if (result!=null) return result;
        }
        return null;
    }
    private static void select(Desktop frame,int id) {
        selectRow(frame,"V"+id);
    }
    private static void selectRow(Desktop frame,String key) {
        var table=find(frame,VisitTable.class,0);
        for (int i=0;i<table.getRowCount();i++) if (table.getValueAt(i,0).equals(key)) {
            table.setRowSelectionInterval(i,i);
            return;
        }
        throw new AssertionError("Missing "+key);
    }
    private static int diagnosis,shiftDays;
    private static String birth="2000-06-02", quantity="7";
    private static boolean cancelForm, unidentified;
    private static Throwable modalFailure;
    private static String editMode="", sentForm="";
    private static boolean rejected;
    private static void capture(java.awt.Container view,String file) throws java.io.IOException {
        view.validate();
        var img=new BufferedImage(view.getWidth(),view.getHeight(),BufferedImage.TYPE_INT_RGB);
        var g=img.createGraphics();
        try { view.paint(g); } finally { g.dispose(); }
        ImageIO.write(img,"png",new File("build/"+file+".png"));
    }
    // Tự điền hộp thoại theo tên cửa sổ để kiểm tra cùng một luồng nhiều lần mà không cần bấm tay.
    private static void respond(javax.swing.JDialog d, Clinic c) throws java.io.IOException {
        var pane=find(d,javax.swing.JOptionPane.class,0);
        if (pane==null) return;
        String name=d.getTitle();
        // Biểu mẫu bị từ chối phải mở lại với dữ liệu cũ. Người dùng thử nghiệm bấm Cancel ở lần mở lại.
        if (name.equals("MediCare")) rejected=pane.getMessageType()==javax.swing.JOptionPane.WARNING_MESSAGE;
        else {
            boolean again=rejected && name.equals(sentForm);
            rejected=false;
            sentForm=name;
            if (again) {
                if (name.equals("Import medicine")) assert find(d,javax.swing.JTextField.class,0).getText().equals(quantity);
                if (editMode.equals("invalid")) assert find(d,javax.swing.JTextField.class,0).getText().equals("Invalid edit");
                sentForm="";
                pane.setValue(javax.swing.JOptionPane.CANCEL_OPTION); d.dispose(); return;
            }
        }
        if (name.startsWith("Edit patient") && name.contains("V")) {
            var fullName=find(d,javax.swing.JTextField.class,0);
            var symptoms=find(d,javax.swing.JTextField.class,5);
            var department=find(d,javax.swing.JComboBox.class,1);
            var priority=find(d,javax.swing.JComboBox.class,2);
            switch (editMode) {
                case "profile" -> {
                    assert !find(d,javax.swing.JCheckBox.class,0).isEnabled();
                    assert name.endsWith("V6") && symptoms.getText().equals("Đau đầu, chóng mặt");
                    capture(d.getContentPane(),"queue-patient");
                    fullName.setText("Corrected name");
                    symptoms.setText("Corrected symptoms");
                }
                case "priority" -> {
                    assert fullName.getText().equals("Corrected name") && symptoms.getText().equals("Corrected symptoms");
                    priority.setSelectedIndex(0);
                }
                case "view" -> {
                    assert name.endsWith("V6") && symptoms.getText().equals("Corrected symptoms");
                    assert department.getSelectedIndex()==1 && priority.getSelectedIndex()==0;
                }
                case "temporary" -> {
                    assert name.endsWith("V8") && fullName.getText().isEmpty();
                    var identity=find(d,javax.swing.JCheckBox.class,0);
                    assert identity.isSelected() && !fullName.isEnabled() && symptoms.isEnabled();
                    assert priority.getItemCount()==2 && priority.getSelectedIndex()==1;
                    capture(d.getContentPane(),"edit-unidentified");
                    identity.doClick(0);
                    assert fullName.isEnabled() && priority.getItemCount()==5;
                    find(d,javax.swing.JTextField.class,2).setText("000000000004");
                    priority.setSelectedIndex(0);
                    identity.doClick(0);
                    assert priority.getItemCount()==2 && priority.getSelectedIndex()==0;
                    symptoms.setText("Temporary note");
                }
                case "move","invalid" -> {
                    assert name.endsWith("V1") && department.getSelectedIndex()==0;
                    department.setSelectedIndex(1);
                    if (editMode.equals("invalid")) {
                        fullName.setText("Invalid edit");
                        symptoms.setText("X".repeat(501));
                        priority.setSelectedIndex(0);
                    }
                }
                case "combined" -> {
                    assert name.endsWith("V1") && department.getSelectedIndex()==1;
                    priority.setSelectedIndex(1);
                    department.setSelectedIndex(2);
                    symptoms.setText("New note");
                }
                default -> throw new AssertionError("Unexpected queue edit");
            }
            if (cancelForm) { pane.setValue(javax.swing.JOptionPane.CANCEL_OPTION); d.dispose(); return; }
        } else if (name.equals("Confirm merge")) {
            capture(d.getContentPane(),"confirm-merge");
            pane.setValue(cancelForm ? "Cancel" : "Merge"); d.dispose(); return;
        } else if (name.startsWith("Merge records")) {
            find(d,javax.swing.JComboBox.class,0).setSelectedIndex(1);
        } else if (unidentified && name.equals("New patient")) {
            find(d,javax.swing.JCheckBox.class,0).doClick();
            assert !find(d,javax.swing.JTextField.class,0).isEnabled();
            assert find(d,javax.swing.JComboBox.class,2).getItemCount()==2;
            capture(d.getContentPane(),"unidentified");
        } else if (unidentified && name.startsWith("Edit patient")) {
            var identity=find(d,javax.swing.JCheckBox.class,0);
            assert identity.isSelected() && !find(d,javax.swing.JTextField.class,2).isEnabled();
            identity.doClick(0);
            assert find(d,javax.swing.JTextField.class,2).isEnabled();
            find(d,javax.swing.JTextField.class,2).setText("000000000004");
        } else if (name.equals("New patient")) {
            // Sau khi nhập sai ngày, biểu mẫu phải mở lại đủ dữ liệu để sửa hoặc hủy.
            if (birth.equals("2001-02-29") && !find(d,javax.swing.JTextField.class,0).getText().isEmpty()) {
                assert find(d,javax.swing.JTextField.class,1).getText().equals(birth);
                assert find(d,javax.swing.JTextField.class,5).getText().equals("Đau đầu, chóng mặt");
                pane.setValue(javax.swing.JOptionPane.CANCEL_OPTION); d.dispose(); return;
            }
            var gender=find(d,javax.swing.JComboBox.class,0);
            assert gender.getItemCount()==3 && "Unknown".equals(gender.getSelectedItem());
            find(d,javax.swing.JTextField.class,0).setText("Demo check");
            find(d,javax.swing.JTextField.class,1).setText(birth);
            find(d,javax.swing.JTextField.class,5).setText("Đau đầu, chóng mặt");
            if (cancelForm) { pane.setValue(javax.swing.JOptionPane.CANCEL_OPTION); d.dispose(); return; }
        } else if (name.startsWith("Edit patient")) {
            var gender=find(d,javax.swing.JComboBox.class,0);
            assert "Unknown".equals(gender.getSelectedItem());
            assert "Dung Tran".equals(find(d,javax.swing.JTextField.class,0).getText());
            gender.setSelectedIndex(1);
            find(d,javax.swing.JTextField.class,0).setText("Demo Four");
            find(d,javax.swing.JTextField.class,2).setText("000000000004");
            if (cancelForm) { pane.setValue(javax.swing.JOptionPane.CANCEL_OPTION); d.dispose(); return; }
        } else if (name.startsWith("Returning patient")) {
            find(d,javax.swing.JTextField.class,0).setText("Follow up P1 note");
        } else if (name.equals("Import medicine")) {
            find(d,javax.swing.JTextField.class,0).setText(quantity);
        } else if (name.startsWith("Complete exam")) {
            find(d,javax.swing.JComboBox.class,0).setSelectedIndex(diagnosis);
        } else if (name.endsWith("refer")) {
            if (cancelForm) { pane.setValue(javax.swing.JOptionPane.CANCEL_OPTION); d.dispose(); return; }
            find(d,javax.swing.JComboBox.class,0).setSelectedIndex(1);
        } else if (name.equals("System clock")) {
            find(d,javax.swing.JTextField.class,0).setText(c.time().plusDays(shiftDays)
                    .format(java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")));
            find(d,javax.swing.JCheckBox.class,0).setSelected(true);
        }
        pane.setValue(javax.swing.JOptionPane.OK_OPTION);
        d.dispose();
    }
    // Đi qua các nút giống nhân viên sử dụng ứng dụng. Mỗi assert kiểm tra kết quả ngay sau hành động.
    private static void exercise(Desktop frame, Clinic c) throws java.io.IOException {
        // Chỉ đóng hộp thoại do cửa sổ thử nghiệm này tạo ra, không tác động đến cửa sổ khác của hệ điều hành.
        var dismiss = new javax.swing.Timer(120,e -> {
            for (var w : frame.getOwnedWindows())
                if (w instanceof javax.swing.JDialog d && d.isVisible()) {
                    try { respond(d,c); }
                    catch(Throwable failure) { modalFailure=failure; d.dispose(); }
                }
        });
        dismiss.start();
        try {
            click(frame,"Patient queue");
            var search=find(frame,javax.swing.JTextField.class,0);
            var queue=find(frame,VisitTable.class,0);
            var alert=(javax.swing.JLabel)queue.prepareRenderer(queue.getCellRenderer(0,4),0,4);
            assert alert.getIcon()!=null && alert.getText().endsWith("min");
            search.setText("P1");
            var normal=(javax.swing.JLabel)queue.prepareRenderer(queue.getCellRenderer(0,4),0,4);
            assert normal.getIcon()==null;
            assert find(frame,VisitTable.class,0).getRowCount()==1;
            click(frame,"Call next");
            assert c.owned(1,3).stage()==Stage.EXAM : "Filter changed call order";
            search.setText("");
            click(frame,"Call next");
            assert c.network.idleDoctors(1,1,c.time())==0;
            click(frame,"Call next");
            assert c.reception.room(1,1).next().id()==4;
            click(frame,"Doctor aid");
            assert c.owned(1,4).stage()==Stage.EXAM;
            click(frame,"Examinations");
            select(frame,4); click(frame,"Complete exam");
            assert c.owned(1,4).pending();
            click(frame,"Care"); select(frame,4); click(frame,"Retry & request");
            assert c.owned(1,4).stage()==Stage.CLOSED;
            assert c.resources.stock(2,1,c.time().toLocalDate())==42;
            click(frame,"Examinations"); select(frame,5); click(frame,"Mark absent");
            click(frame,"No-shows"); select(frame,5); click(frame,"Return to queue");
            assert c.owned(1,5).stage()==Stage.WAITING;
            assert queue.selectedId()==5 && button(frame.getContentPane(),"Call next")!=null;
            click(frame,"Examinations"); select(frame,3);
            diagnosis=2; click(frame,"Complete exam");
            assert c.resources.freeBeds(1)==29;
            click(frame,"Patient queue"); search.setText("P1"); select(frame,1); click(frame,"+  Register");
            assert c.reception.visitCount()==6;
            assert c.owned(1,6).symptoms().equals("Đau đầu, chóng mặt");
            assert queue.selectedId()==6;
            editMode="profile";
            var before=c.reception.room(1,1).find(6);
            cancelForm=true; click(frame,"Edit Patient"); cancelForm=false;
            assert c.reception.patient(6).name().equals("Demo check");
            click(frame,"Edit Patient");
            assert before.equals(c.reception.room(1,1).find(6));
            editMode="priority"; click(frame,"Edit Patient");
            assert c.reception.room(1,1).next().id()==6;
            click(frame,"Call next"); click(frame,"Examinations");
            select(frame,6);
            cancelForm=true; click(frame,"Refer to department"); cancelForm=false;
            assert c.owned(1,6).stage()==Stage.EXAM;
            click(frame,"Refer to department");
            assert c.reception.room(1,2).next().id()==6;
            assert find(frame,VisitTable.class,0).selectedId()==6;
            assert button(frame.getContentPane(),"Call next")!=null;
            search.setText("V6");
            int events=c.reception.eventCount();
            editMode="view"; click(frame,"Edit Patient");
            assert search.getText().equals("V6") && events==c.reception.eventCount();
            search.setText("");
            System.out.println("PASS Queue edits, cancellation and automatic referral navigation");
            find(frame,javax.swing.JComboBox.class,0).setSelectedIndex(0);
            search.setText("An Pham");
            find(frame,javax.swing.JComboBox.class,1).setSelectedIndex(5);
            select(frame,1);
            var original=c.reception.room(1,1).find(1);
            editMode="invalid"; click(frame,"Edit Patient");
            assert c.reception.patient(1).name().equals("An Pham");
            assert original.equals(c.reception.room(1,1).find(1)) && queue.selectedId()==1;
            editMode="move"; click(frame,"Edit Patient");
            assert c.owned(1,1).department()==2;
            assert queue.selectedId()==1 : "Moved V1 to department 2 but the queue still shows "
                    +find(frame,javax.swing.JComboBox.class,0).getSelectedItem();
            assert original.equals(c.reception.room(1,2).find(1)) && c.reception.room(1,1).find(1)==null;
            assert search.getText().isEmpty() && queue.getRowCount()==2;
            capture(frame.getContentPane(),"queue-moved");
            editMode="combined"; click(frame,"Edit Patient");
            assert c.owned(1,1).department()==3 && queue.selectedId()==1;
            assert c.owned(1,1).priority()==2 && c.owned(1,1).symptoms().equals("New note");
            assert original.joined().equals(c.reception.room(1,3).find(1).joined());
            assert modalFailure==null : modalFailure;
            System.out.println("PASS unified form, invalid edit rollback, filtered department change and combined edit");
            find(frame,javax.swing.JComboBox.class,0).setSelectedIndex(0);
            select(frame,2); click(frame,"Cancel");
            assert c.owned(1,2).stage()==Stage.CANCELLED;
            select(frame,5); click(frame,"Transfer Hospital");
            assert c.owned(2,5).stage()==Stage.WAITING;
            click(frame,"Doctor network");
            click(frame,"Beds & pharmacy");
            click(frame,"+  Import");
            assert c.resources.stock(1,1,c.time().toLocalDate())==7;
            shiftDays=3;
            click(frame,String.valueOf(c.time().getYear()));
            assert c.clock.paused() && c.resources.freeBeds(1)==30;
            quantity="0";
            click(frame,"+  Import");
            assert c.resources.stock(1,1,c.time().toLocalDate())==7;
            click(frame,"Patient queue");
            cancelForm=true;
            click(frame,"+  Register");
            cancelForm=false;
            birth="2001-02-29";
            click(frame,"+  Register");
            assert c.reception.patientCount()==6 && c.reception.visitCount()==6;
            click(frame,"Patient records");
            selectRow(frame,"P4"); click(frame,"Register returning patient");
            assert c.owned(1,7).patientId()==4;
            assert find(frame,VisitTable.class,0).selectedId()==4;
            cancelForm=true;
            selectRow(frame,"P4"); click(frame,"Edit patient");
            assert c.reception.patient(4).name().equals("Dung Tran");
            cancelForm=false;
            selectRow(frame,"P4"); click(frame,"Edit patient");
            var edited=c.reception.patient(4);
            assert edited.name().equals("Demo Four") && edited.gender().equals("Female");
            assert edited.cccd().equals("000000000004") && c.owned(1,7).stage()==Stage.WAITING;
            System.out.println("PASS Swing patient edit, default gender and cancel");
            selectRow(frame,"P4"); click(frame,"Register returning patient");
            assert c.reception.patientCount()==6 && c.reception.visitCount()==7;
            selectRow(frame,"P1"); click(frame,"View history");
            var history=find(frame,VisitTable.class,0);
            assert history.getRowCount()>0;
            for (int i=0;i<history.getRowCount();i++)
                assert history.getValueAt(i,3).toString().startsWith("P1 ") : "Unrelated entry in P1 history";
            search.setText("follow up");
            assert history.getRowCount()==1 && history.getValueAt(0,3).toString().startsWith("P4 ");
            unidentified=true;
            click(frame,"Patient records"); click(frame,"+  Register");
            assert c.reception.patient(7).temporary() && c.owned(1,8).priority()==2;
            assert find(frame,VisitTable.class,0).selectedId()==7;
            click(frame,"Patient queue"); select(frame,8);
            editMode="temporary"; click(frame,"Edit Patient");
            assert c.owned(1,8).priority()==1;
            assert c.owned(1,8).symptoms().equals("Temporary note") && c.reception.patient(7).temporary();
            click(frame,"Patient records");
            selectRow(frame,"P7");
            capture(frame.getContentPane(),"patient-merge");
            cancelForm=true;
            selectRow(frame,"P7"); click(frame,"Merge records");
            assert c.owned(1,8).patientId()==7;
            cancelForm=false;
            selectRow(frame,"P7"); click(frame,"Merge records");
            assert c.owned(1,8).patientId()==2 && !c.reception.hasPatient(7);
            click(frame,"Patient queue"); select(frame,7); click(frame,"Cancel");
            click(frame,"Patient records"); click(frame,"+  Register");
            selectRow(frame,"P8"); click(frame,"Edit patient");
            assert c.owned(1,9).patientId()==4 && !c.reception.hasPatient(8);
            assert c.reception.patientCount()==6;
            System.out.println("PASS Swing unidentified intake, cancel, manual merge and CCCD match");
            assert modalFailure==null : modalFailure;
            System.out.println("PASS Swing filters, rejected input, cancelled form, returning patient, duplicate visit and patient history");
            System.out.println("PASS Swing registration, priority, calls, borrowing, exam, medicine aid, no-show, referral, move, cancellation, transfer, import, clock and discharge");
        } finally { dismiss.stop(); }
    }
    public static void main(String[] args) throws Exception {
        if (args[0].equals("preview")) {
            Session demo = new Session(null);
            SwingUtilities.invokeAndWait(() -> {
                var frame = new Desktop(demo,1,() -> {});
                try {
                    frame.setSize(1260,795);
                    frame.setVisible(true);
                    for (int id = 0; id < 8; id++) {
                        frame.showPage(id);
                        frame.validate();
                        var pane = frame.getContentPane();
                        BufferedImage image = new BufferedImage(pane.getWidth(),pane.getHeight(),1);
                        var g = image.createGraphics();
                        g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING,
                                java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                        pane.paint(g);
                        g.dispose();
                        ImageIO.write(image,"png",new File("build/page"+id+".png"));
                    }
                    frame.setSize(1040,620);
                    frame.showPage(0);
                    frame.validate();
                    for (String label : new String[]{"Details","Change Priority","Change Department"})
                        assert button(frame.getContentPane(),label)==null;
                    for (String label : new String[]{"Edit Patient","Transfer Hospital","Cancel","Doctor aid","Call next"}) {
                        JButton b=button(frame.getContentPane(),label);
                        assert b.getVisibleRect().equals(new java.awt.Rectangle(b.getSize())) : label;
                    }
                    exercise(frame,demo.clinic);
                    for (int site=2;site<=5;site++) {
                        var other=new Desktop(demo,site,()->{});
                        try {
                            other.showPage(4);
                            var rows=find(other,VisitTable.class,0);
                            assert rows.getRowCount()==(site==2 ? 1 : 0);
                            if (site==2) assert rows.getValueAt(0,0).equals("P5");
                            other.showPage(7);
                            boolean transfer=false;
                            for (int i=0;i<rows.getRowCount();i++) {
                                assert rows.getValueAt(i,1).equals("H0"+site);
                                String patient=rows.getValueAt(i,3).toString();
                                assert patient.isEmpty() || (site==2 && patient.startsWith("P5 "));
                                if (!patient.isEmpty()) transfer=true;
                            }
                            assert transfer==(site==2);
                            find(other,javax.swing.JTextField.class,0).setText("P4");
                            assert rows.getRowCount()==0;
                        } finally { other.dispose(); }
                    }
                    System.out.println("PASS Swing hospital directories, transfers, donor privacy and history search");
                } catch (Exception e) { throw new RuntimeException(e); }
                finally { frame.dispose(); }
            });
            return;
        }
        // Chỉ dùng cấu hình kiểm thử riêng, không ghi dữ liệu giả vào phiên demo của người dùng.
        Path config = Path.of(".mysql-demo/check.local.properties");
        try (var db = new Database(config)) {
            Session s = new Session(db);
            Clinic c = s.clinic;
            if (c.reception.visit(3).stage()==Stage.WAITING) {
                s.apply(() -> { c.adjust(c.time(),true); return c.call(1,1,false); });
            }
        }
        try (var db = new Database(config)) {
            Session fresh = new Session(db);
            var c = fresh.clinic;
            assert c.owned(1,3).stage()==Stage.EXAM;
            assert c.network.idleDoctors(1,1,c.time())==1;
            assert c.clock.paused();
            assert c.resources.stock(1,1,c.time().toLocalDate())==12;
            assert c.reception.eventCount()==6;
            boolean[] central=db.localEvents(1,6), riverside=db.localEvents(2,6);
            for (int i=0;i<6;i++) assert central[i] && !riverside[i];
            assert fresh.records(1).patients(c.reception)[3];
            assert !fresh.records(2).patients(c.reception)[3];
            System.out.println("PASS MySQL hospital filters after reload");
            try (var other = new Database(config)) {
                Session stale = new Session(other);
                fresh.apply(() -> "");
                try {
                    stale.apply(() -> stale.clinic.call(1,1,false));
                    throw new AssertionError("Lost update");
                } catch (java.sql.SQLException expected) {
                    assert stale.clinic.reception.visit(5).stage()==Stage.WAITING;
                }
            }
        }
        System.out.println("PASS MySQL checkpoint, reopen and stale writer rollback");
    }
}
