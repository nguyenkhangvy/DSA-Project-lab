package medicare.app;

import medicare.reception.Reception.Stage;

/**
 * Thử hợp nhất bệnh nhân vô danh khi đang nằm viện. Kiểm tra giường và đơn thuốc vẫn gắn đúng lượt sau khi tải lại.
 */
public class IdentityTest {
    static void reject(Runnable action) {
        try { action.run(); throw new AssertionError("Expected rejection"); }
        catch (IllegalArgumentException expected) { }
    }
    public static void main(String[] args) throws Exception {
        Clinic c=new Clinic();
        var t=c.time();
        c.adjust(t,true);
        var r=c.reception;
        int temp=r.createTemporary();
        reject(() -> r.register(temp,1,1,5,"",t));
        var v=r.register(temp,1,1,1,"",t);
        var ticket=r.room(1,1).find(v.id);
        for (int level=3;level<=5;level++) {
            int invalid=level;
            reject(() -> r.change(v,invalid,t));
            assert v.priority()==1 && ticket.equals(r.room(1,1).find(v.id));
        }
        r.change(v,2,t);
        assert v.priority()==2;
        int known=r.create("Demo","000000000001",t.toLocalDate(),"Female","","",t.toLocalDate());
        var old=r.register(known,2,3,2,"",t);
        reject(() -> r.merge(temp,known,1,t));
        assert v.patientId()==temp && r.patientCount()==2;
        r.cancel(old,t);
        c.call(1,1,false);
        c.finish(v,2);
        assert v.pending() && v.needsBed();
        c.restore(c.snapshot());
        var live=c.reception;
        assert live.patient(temp).birth()==null && live.byCccd("000000000001").id()==known;
        live.merge(temp,known,1,t);
        assert live.patientCount()==1 && !live.hasPatient(temp);
        reject(() -> live.register(known,2,2,1,"",t));
        reject(() -> live.register(temp,2,2,1,"",t));
        c.restore(c.snapshot());
        assert c.reception.visit(old.id).patientId()==known;
        assert c.resources.bedOf(1,v.id)==1;
        var updated=c.owned(1,v.id);
        assert updated.patientId()==known && updated.pending();
        for (var item:c.disease(updated).items())
            c.resources.receive(1,item.medicineId(),item.quantity(),t.toLocalDate());
        c.retry(updated);
        c.adjust(t.plusDays(2),true);
        assert updated.stage()==Stage.CLOSED;
        c.reception.register(known,3,2,5,"",c.time());
        int next=c.reception.createTemporary();
        assert next>known;
        c.reception.updatePatient(next,"Test","",t.toLocalDate(),"Male","","",t.toLocalDate());
        assert !c.reception.patient(next).temporary();
    }
}
