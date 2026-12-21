package medicare.app;

import medicare.reception.Reception.Stage;

/**
 * Lấp kín 30 giường, thử chuyển viện và kiểm tra thứ tự cấp giường khi nhiều bệnh nhân xuất viện cùng lúc.
 */
public final class CascadeTest {
    public static void main(String[] args) throws Exception {
        var c = new Clinic();
        var t = c.time();
        c.adjust(t,true);
        for (int i = 1; i <= 33; i++) {
            var r = c.reception;
            int p = r.create("Demo "+i,"",t.toLocalDate().minusYears(20),"Unknown","","",t.toLocalDate());
            var v = r.register(p,1,1,i==32 ? 1 : 5,"",t);
            c.call(1,1,false);
            c.finish(v,2);
            assert v.pending() && v.needsBed();
        }
        assert c.resources.freeBeds(1)==0 && c.resources.waitingCount(1)==3;
        c.transfer(c.owned(1,33));
        assert c.owned(2,33).needsBed() && c.resources.freeBeds(2)==29;
        assert c.resources.waitingCount(1)==2;
        var restarted = new Clinic();
        restarted.restore(c.snapshot());
        restarted.adjust(t.plusDays(2),true);
        assert restarted.resources.bedOf(1,32)==1;
        assert restarted.resources.bedOf(1,31)==2;
        assert restarted.resources.freeBeds(2)==30;
        assert restarted.owned(1,1).stage()==Stage.CARE;
        assert !restarted.owned(1,1).needsBed() && restarted.owned(1,1).pending();
        int events = restarted.reception.eventCount();
        restarted.advance(t.plusDays(2));
        assert restarted.reception.eventCount()==events;
        c.adjust(t.plusDays(5),true);
        assert c.resources.freeBeds(1)==30;
        assert !c.owned(1,31).needsBed();
        try {
            c.adjust(t,true);
            throw new AssertionError("Unexpected rewind");
        } catch (IllegalArgumentException expected) { assert c.time().equals(t.plusDays(5)); }
    }
}
