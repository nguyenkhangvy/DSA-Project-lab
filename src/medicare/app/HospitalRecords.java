package medicare.app;

import medicare.reception.Reception;
import medicare.reception.Reception.Event;

/** Scope a desktop to the events of one hospital, including new events since opening. */
final class HospitalRecords {
    private final int hospital;
    private final boolean[] saved;

    HospitalRecords(int hospital, boolean[] saved) {
        this.hospital=hospital;
        this.saved=saved;
    }

    boolean includes(Reception r,int index) {
        return r.event(index).hospital()==hospital && (index>=saved.length || saved[index]);
    }

    // Older checkpoints linked donor-side supply and staffing events to remote patients.
    int visitId(Event e) {
        String text=e.detail();
        if (e.hospital()!=hospital || text.startsWith("Doctor #")
                || (text.startsWith("Medicine aid   ") && text.contains("   from H0"+hospital+" to ")))
            return 0;
        return e.visitId();
    }

    boolean[] patients(Reception r) {
        boolean[] local=new boolean[r.lastPatientId()+1];
        for (int i=0;i<r.eventCount();i++) {
            if (!includes(r,i)) continue;
            int id=visitId(r.event(i));
            if (id>0) local[r.visit(id).patientId()]=true;
        }
        return local;
    }
}
