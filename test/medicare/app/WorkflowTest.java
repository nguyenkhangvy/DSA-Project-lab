package medicare.app;

import java.time.LocalDateTime;
import medicare.reception.Reception.Stage;
import medicare.reception.Reception.Visit;
import medicare.network.NetworkService;

/** Các kịch bản liên phân hệ. Mỗi kịch bản chạy độc lập để dễ tìm luồng gây sai dữ liệu. */
public final class WorkflowTest {
    static final LocalDateTime BASE = LocalDateTime.of(2040,2,28,21,59,59);
    interface Scenario { void run() throws Exception; }
    static int failures;

    static void check(String title, Scenario scenario) {
        try { scenario.run(); System.out.println("PASS " + title); }
        catch (Exception | AssertionError ex) {
            failures++;
            System.err.println("FAIL " + title + " " + ex);
            ex.printStackTrace();
        }
    }
    static void reject(Scenario s) throws Exception {
        try { s.run(); throw new AssertionError("Unexpected success"); }
        catch (IllegalArgumentException expected) { }
    }
    static Clinic empty() {
        var c = new Clinic();
        c.adjust(BASE,true);
        return c;
    }
    static Visit add(Clinic c,int h,int d,int p) {
        var r = c.reception;
        int patient = r.create("Case " + r.patientCount(),"",BASE.toLocalDate().minusYears(30),
                "Unknown","","",c.time().toLocalDate());
        return r.register(patient,h,d,p,"",c.time());
    }
    static void retryAfterRollback() throws Exception {
        var session = new Session(null);
        var c = session.clinic;
        c.adjust(BASE,true);
        c.call(1,1,false);
        Visit v = c.owned(1,3);
        c.finish(v,0);
        assert v.pending();
        reject(() -> session.apply(() -> c.retry(v)));
        c.resources.receive(2,1,40,BASE.toLocalDate());
        session.apply(() -> c.retry(v));
        assert !c.owned(1,3).pending() : "stock fell but patient still has an open prescription";
        reject(() -> session.apply(() -> c.retry(c.owned(1,3))));
        assert c.resources.stock(2,1,BASE.toLocalDate())==20;
    }
    static void invalidReferral() throws Exception {
        Clinic c=empty();
        Visit v=add(c,1,1,4);
        c.call(1,1,false);
        reject(() -> c.moveDepartment(v,6));
        assert c.network.assignmentOf(v.doctor())!=null : "lost the assigned doctor after invalid department";
        assert v.stage()==Stage.EXAM;
    }
    static void damagedSnapshot() throws Exception {
        Clinic live=empty(), other=empty();
        add(live,1,1,5);
        add(other,2,2,3); other.call(2,2,false);
        byte[] full=other.snapshot(), part=new byte[full.length-1];
        for (int i=0;i<part.length;i++) part[i]=full[i];
        try { live.restore(part); throw new AssertionError("truncated save accepted"); }
        catch (java.io.IOException expected) { }
        assert live.reception.room(1,1).size()==1 : "partial load replaced live queue";
        assert live.network.idleDoctors(2,2,BASE)==2;
    }
    static void cumulativeExpiry() throws Exception {
        Clinic c=empty();
        var day=BASE.toLocalDate();
        c.resources.receive(1,1,Integer.MAX_VALUE,day);
        c.adjust(BASE.plusDays(1),true);
        c.resources.receive(1,1,1,day.plusDays(1));
        c.adjust(BASE.plusDays(2),true);
        assert c.resources.discarded(1,1)==2147483648L : "discard counter overflow";
        var copy=empty(); copy.restore(c.snapshot());
        assert copy.resources.discarded(1,1)==2147483648L;
    }
    // Thử 5 viện × 5 khoa × 5 bệnh, cấp vừa đủ thuốc rồi kiểm tra tình trạng giường khi mở lại.
    static void allDiagnoses() throws Exception {
        for (int h=1;h<=5;h++) for (int d=1;d<=5;d++) for (int dx=0;dx<5;dx++) {
            Clinic c=empty();
            Visit v=add(c,h,d,dx+1);
            var spec=c.resources.diseases(d)[dx];
            for (var item:spec.items()) c.resources.receive(h,item.medicineId(),item.quantity(),BASE.toLocalDate());
            c.call(h,d,false);
            c.advance(BASE.plusSeconds(1)); // Qua mốc đổi ca lúc 22 giờ trong khi bác sĩ vẫn đang khám.
            c.finish(v,dx);
            for (var item:spec.items()) assert c.resources.stock(h,item.medicineId(),BASE.toLocalDate())==0;
            assert !v.pending() && v.disease()==spec.id();
            assert c.resources.freeBeds(h)==(spec.stayDays()==0 ? 30 : 29);
            var fresh=empty(); fresh.restore(c.snapshot());
            fresh.adjust(BASE.plusSeconds(1).plusDays(spec.stayDays()),true);
            assert fresh.owned(h,v.id).stage()==Stage.CLOSED;
            assert fresh.resources.freeBeds(h)==30;
            fresh.reception.register(v.patientId(),h,d,5,"",fresh.time());
        }
    }
    static void deniedAid() throws Exception {
        Clinic c=empty();
        for (int h=1;h<=5;h++) for(int j=0;j<2;j++) {
            add(c,h,1,1);
            c.call(h,1,false);
        }
        Visit v=add(c,1,1,1);
        reject(() -> c.call(1,1,false));
        reject(() -> c.call(1,1,true));
        reject(() -> c.transfer(v));
        assert c.reception.room(1,1).next().id()==v.id;
        c.absent(c.owned(2,3));
        reject(() -> c.call(1,1,true));
        c.transfer(v);
        assert c.owned(2,v.id).stage()==Stage.WAITING;
        c.call(2,1,false);
        assert v.stage()==Stage.EXAM;
    }
    static void multiItem() throws Exception {
        Clinic c=empty();
        Visit v=add(c,1,1,1);
        c.call(1,1,false);
        c.finish(v,1);
        var day=BASE.toLocalDate();
        c.resources.receive(2,3,6,day);
        c.resources.receive(3,28,2,day);
        c.resources.receive(4,28,2,day);
        reject(() -> c.retry(v));
        assert c.resources.stock(2,3,day)==6 && c.resources.stock(1,3,day)==0;
        c.resources.receive(4,28,2,day);
        c.retry(v);
        assert c.resources.stock(3,28,day)==2 && c.resources.stock(4,28,day)==0;
        assert v.stage()==Stage.CLOSED;
    }
    static void staleQueueAction() throws Exception {
        Session s=new Session(null);
        Clinic c=s.clinic;
        Visit old=c.owned(1,1);
        reject(() -> s.apply(() -> c.retry(old)));
        reject(() -> c.reception.cancel(old,c.time()));
        assert c.owned(1,1).stage()==Stage.WAITING;
        assert c.reception.room(1,1).find(1)!=null;
    }
    static void allBedsFull() throws Exception {
        Clinic c=empty();
        for (int h=1;h<=5;h++) for (int i=0;i<30;i++) {
            int d=h==5 && i==0 ? 3 : 1; // Chỉ một giường sẽ trống sau một ngày.
            Visit v=add(c,h,d,3);
            c.call(h,d,false);
            c.finish(v,2);
        }
        Visit v=add(c,1,1,1);
        c.call(1,1,false);
        c.finish(v,2);
        reject(() -> c.transfer(v));
        assert c.resources.waitingCount(1)==1 && v.pending();
        consistent(c);
        c.adjust(BASE.plusDays(1),true);
        c.transfer(v);
        assert v.hospital()==5 && c.resources.waitingCount(1)==0;
        assert c.resources.bedOf(5,v.id)==1;
        reject(() -> c.transfer(v));
        for (var item:c.disease(v).items())
            c.resources.receive(2,item.medicineId(),item.quantity(),c.time().toLocalDate());
        c.retry(v);
        assert v.needsBed() && !v.pending() && v.stage()==Stage.CARE;
        consistent(c);
        c.restore(c.snapshot());
        c.adjust(BASE.plusDays(3),true);
        assert c.owned(5,v.id).stage()==Stage.CLOSED;
        for (int h=1;h<=5;h++) assert c.resources.freeBeds(h)==30;
        consistent(c);
    }

    // Đối chiếu dữ liệu giữa các phân hệ sau từng bước, kể cả sau khi tải lại bản lưu.
    static void consistent(Clinic c) {
        var r=c.reception;
        boolean[] queued=new boolean[r.visitCount()+1], admitted=new boolean[queued.length];
        boolean[] assigned=new boolean[NetworkService.DOCTORS+1];
        for (int h=1;h<=5;h++) {
            for (int d=1;d<=5;d++) {
                var room=r.room(h,d);
                var tickets=room.ordered();
                for (int i=0;i<tickets.length;i++) {
                    var t=tickets[i];
                    Visit v=c.owned(h,t.id());
                    assert v.department()==d && v.priority()==t.priority() && !queued[v.id];
                    assert i==0 ? room.next().id()==v.id : tickets[i-1].compareTo(t)<0;
                    queued[v.id]=true;
                }
            }
            int free=0;
            for (int b=1;b<=30;b++) {
                int id=c.resources.occupant(h,b);
                if (id==0) { free++; continue; }
                assert c.owned(h,id).needsBed() && !admitted[id];
                assert c.resources.dueAt(h,b).isAfter(c.time());
                admitted[id]=true;
            }
            assert free==c.resources.freeBeds(h);
            for (var request:c.resources.waiting(h)) {
                int id=request.visitId();
                assert free==0 && c.owned(h,id).needsBed() && !admitted[id];
                admitted[id]=true;
            }
            for (int m=1;m<=30;m++) assert c.resources.stock(h,m,c.time().toLocalDate())>=0;
        }
        for (int i=1;i<queued.length;i++) {
            var v=r.visit(i);
            assert (v.stage()==Stage.WAITING)==queued[i];
            assert v.needsBed()==admitted[i];
            assert (v.stage()==Stage.CARE)==(v.pending()||v.needsBed());
            assert (v.stage()==Stage.EXAM)==(v.doctor()!=0);
            if (v.doctor()!=0) {
                var doctor=c.network.assignmentOf(v.doctor());
                assert !assigned[v.doctor()] && doctor!=null && doctor.department()==v.department();
                assert doctor.servingHospital()==v.hospital();
                assigned[v.doctor()]=true;
            }
        }
        for (int i=1;i<assigned.length;i++) assert (c.network.assignmentOf(i)!=null)==assigned[i];
    }
    // Giữ hạt giống cố định để lặp lại đúng chuỗi thao tác nếu phát hiện lỗi.
    static void mixed(long seed) throws Exception {
        var random=new java.util.Random(seed);
        Clinic c=empty();
        for (int h=1;h<=5;h++) for (int d=1;d<=5;d++) add(c,h,d,d);
        for (int step=1;step<=2000;step++) {
            var r=c.reception;
            int patient=1+random.nextInt(r.patientCount());
            int index=r.visitCount();
            while (r.visit(index).patientId()!=patient) index--;
            var v=r.visit(index);
            int h=v.hospital(), d=v.department(), k=random.nextInt(10);
            if (step%40==0) {
                Clinic fresh=empty();
                fresh.restore(c.snapshot());
                c=fresh;
            } else if (step%17==0) c.adjust(c.time().plusHours(7),true);
            else switch (v.stage()) {
                case WAITING -> {
                    if (k<2) r.change(v,1+random.nextInt(5),c.time());
                    else if (k==2) c.absent(v);
                    else if (k==3) r.cancel(v,c.time());
                    else if (k==4) c.moveDepartment(v,d%5+1);
                    else if (k==5) {
                        boolean eligible=false;
                        for (int other=1;other<=5;other++)
                            if (other!=h && c.network.idleDoctors(other,d,c.time())>0) eligible=true;
                        if (eligible) c.transfer(v); else c.absent(v);
                    } else if (c.network.idleDoctors(h,d,c.time())>0) c.call(h,d,false);
                    else {
                        boolean donor=false;
                        for (int other=1;other<=5;other++)
                            if (other!=h && c.network.idleDoctors(other,d,c.time())>=2) donor=true;
                        if (donor) c.call(h,d,true); else r.change(v,1,c.time());
                    }
                }
                case ABSENT -> { if (k<8) r.rejoin(v,c.time()); else r.cancel(v,c.time()); }
                case EXAM -> {
                    if (k==0) c.absent(v);
                    else if (k<3) c.moveDepartment(v,d%5+1);
                    else c.finish(v,random.nextInt(5));
                }
                case CARE -> {
                    if (v.pending()) {
                        for (var item:c.disease(v).items())
                            c.resources.receive(h,item.medicineId(),item.quantity(),c.time().toLocalDate());
                        c.retry(v);
                    } else c.adjust(c.time().plusDays(1),true);
                }
                case CLOSED, CANCELLED -> r.register(v.patientId(),h,d,k%5+1,"Return",c.time());
            }
            consistent(c);
        }
    }
    public static void main(String[] args) {
        check("150 beds full, one distant vacancy, transfer, medicine aid and discharge",WorkflowTest::allBedsFull);
        check("stale queue selection after rollback",WorkflowTest::staleQueueAction);
        for (long seed : new long[]{20261220L, 917L, 81L, 2027L, 3456L})
            check("2000 mixed steps with 50 reloads, seed "+seed,() -> mixed(seed));
        check("retry on same visit after failed aid", WorkflowTest::retryAfterRollback);
        check("invalid referral preserves doctor", WorkflowTest::invalidReferral);
        check("broken save leaves running state untouched", WorkflowTest::damagedSnapshot);
        check("expiry count across repeated imports", WorkflowTest::cumulativeExpiry);
        check("125 hospital/department/diagnosis cases", WorkflowTest::allDiagnoses);
        check("all hospitals busy and donor recovery", WorkflowTest::deniedAid);
        check("multi-item shortage without partial debit", WorkflowTest::multiItem);
        if (failures>0) throw new AssertionError(failures+" scenarios failed");
    }
}
