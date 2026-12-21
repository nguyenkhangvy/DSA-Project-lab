package medicare.app;

/** Kiểm tra trạng thái mẫu và trường hợp xác nhận CCCD sau khi đã điền họ tên. */
public final class DemoSessionTest {
    public static void main(String[] args) throws Exception {
        Clinic c=new Session(null,true).clinic;
        assert !c.clock.paused() && c.reception.patientCount()==5 && c.reception.eventCount()==5;
        for (int h=1;h<=5;h++) assert c.resources.freeBeds(h)==30;
        var r=c.reception;
        var now=c.time();
        var dob=now.toLocalDate().minusYears(20);
        int known=r.create("Demo A","000000000088",dob,"Unknown","","",now.toLocalDate());
        var old=r.register(known,1,1,5,"Original visit",now);
        r.cancel(old,now);
        int source=r.createTemporary();
        var v=r.register(source,2,1,2,"New visit",now);
        var ticket=r.room(2,1).find(v.id);
        r.updatePatient(source,"Demo B","",dob,"Unknown","","",now.toLocalDate());
        try {
            r.merge(source,known,2,now);
            throw new AssertionError("Mismatched identity");
        } catch (IllegalArgumentException expected) {
            assert v.patientId()==source;
        }
        r.updatePatient(source,"Demo A","",dob,"Unknown","","",now.toLocalDate());
        r.merge(source,known,2,now);
        c.restore(c.snapshot());
        assert !c.reception.hasPatient(source);
        assert c.owned(2,v.id).patientId()==known;
        assert c.owned(2,v.id).symptoms().equals("New visit");
        assert c.reception.room(2,1).find(v.id).equals(ticket);
        assert c.owned(1,old.id).patientId()==known;
    }
}
