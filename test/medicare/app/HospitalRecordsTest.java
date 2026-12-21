package medicare.app;

/**
 * Viện chỉ cấp viện trợ không được thấy hồ sơ người nhận. Sau chuyển viện, mỗi nơi vẫn chỉ thấy hoạt động của mình.
 */
public class HospitalRecordsTest {
    public static void main(String[] args) throws Exception {
        Session s=new Session(null);
        Clinic c=s.clinic;
        var a=s.records(1);
        var b=s.records(2);
        var r=c.reception;
        var t=c.time();
        assert a.patients(r)[3] && !b.patients(r)[3];
        r.log(t,2,3,"Doctor #31 sent to H01");
        r.log(t,2,3,"Medicine aid   Test × 1   from H02 to H01   search route H01 → H02");
        assert !b.patients(r)[3];
        assert b.visitId(r.event(r.eventCount()-1))==0;
        c.transfer(c.owned(1,3));
        assert b.patients(r)[3] && a.patients(r)[3];
        assert !b.includes(r,2) && b.includes(r,r.eventCount()-1);
        c.call(2,1,false);
        c.finish(c.owned(2,3),2);
        assert !a.includes(r,r.eventCount()-1);
        assert c.resources.freeBeds(2)==29 && c.resources.freeBeds(1)==30;
        assert c.resources.occupant(2,1)==3 && c.resources.occupant(1,1)==0;
        c.restore(c.snapshot());
        assert a.patients(c.reception)[3] && b.patients(c.reception)[3];
        assert !s.records(3).patients(c.reception)[3];
        var live=c.reception;
        var dob=t.toLocalDate().minusYears(20);
        int id=live.create("Test","000000000001",dob,"Unknown","","",t.toLocalDate());
        var v=live.register(id,1,1,3,"private note",t);
        live.cancel(v,t);
        try {
            live.identifyOrCreate("Wrong","000000000001",dob,"Unknown","","",t.toLocalDate());
            throw new AssertionError();
        } catch (IllegalArgumentException expected) { }
        assert !b.patients(live)[id];
        int linked=live.identifyOrCreate("Test","000000000001",dob,"Unknown","","",t.toLocalDate());
        assert linked==id && !b.patients(live)[id];
        live.register(linked,2,1,4,"second hospital",t);
        assert b.patients(live)[id];
        assert !b.includes(live,live.eventCount()-3);
        assert !a.includes(live,live.eventCount()-1);
    }
}
