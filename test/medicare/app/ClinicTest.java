package medicare.app;

import medicare.reception.Reception.Stage;
/** Kiểm tra luồng từ gọi khám đến mượn bác sĩ, xin thuốc, chuyển viện và mở lại trạng thái. */
public final class ClinicTest {
    public static void main(String[] args) throws Exception {
        Session s = new Session(null);
        Clinic c = s.clinic;
        c.adjust(c.time(),true);
        var t = c.time();
        c.call(1,1,false);
        c.call(1,1,false);
        assert c.reception.room(1,1).next().id()==4;
        try {
            s.apply(() -> c.call(1,1,false));
            throw new AssertionError("No doctors left");
        } catch (IllegalArgumentException ok) { assert ok.getMessage().contains("Queue unchanged"); }
        assert c.reception.room(1,1).next().id()==4;
        c.call(1,1,true);
        var v = c.owned(1,4);
        assert c.network.idleDoctors(2,1,t)==1;
        c.finish(v,0);
        assert v.pending() && c.resources.stock(1,1,t.toLocalDate())==12;
        assert c.network.idleDoctors(2,1,t)==2;
        c.retry(v);
        assert !v.pending() && v.stage()==Stage.CLOSED;
        assert c.resources.stock(2,1,t.toLocalDate())==42;
        c.finish(c.owned(1,3),2);
        assert c.resources.freeBeds(1)==29;
        c.absent(c.owned(1,5));
        assert c.network.idleDoctors(1,1,t)==2;
        c.transfer(c.owned(1,1));
        assert c.owned(2,1).stage()==Stage.WAITING;
        Clinic copy = new Clinic();
        copy.restore(c.snapshot());
        assert copy.clock.paused();
        copy.adjust(t.plusDays(4),true);
        assert copy.reception.visit(3).stage()==Stage.CLOSED;
        assert copy.resources.freeBeds(1)==30;
        assert copy.owned(1,5).stage()==Stage.ABSENT;
        assert copy.owned(2,1).hospital()==2;
        try {
            s.apply(() -> { c.resources.receive(1,1,7,t.toLocalDate()); throw new IllegalArgumentException(); });
        } catch (IllegalArgumentException expected) { assert c.resources.stock(1,1,t.toLocalDate())==0; }
    }
}
