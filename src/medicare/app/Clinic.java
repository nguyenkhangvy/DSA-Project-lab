package medicare.app;

import java.io.*;
import java.time.LocalDateTime;
import medicare.network.NetworkService;
import medicare.network.NetworkService.Route;
import medicare.reception.Reception;
import medicare.reception.Reception.Stage;
import medicare.reception.Reception.Visit;
import medicare.resources.ResourceService;
import medicare.resources.ResourceService.Disease;

/** Shared network coordinator. All operation timestamps come from the simulated clock. */
public final class Clinic {
    public static final String[] HOSPITALS = {"Central", "Riverside", "Green Valley", "Sunrise", "City"};
    public static final String[] DEPARTMENTS = {"General Medicine", "Cardiology", "Neurology", "Pediatrics", "Orthopedics"};
    public static final String[] LEVELS = {"Critical", "Emergency", "Urgent", "Less Urgent", "Normal"};
    public final NetworkService network = new NetworkService();
    public final ResourceService resources = new ResourceService();
    public ClinicClock clock = new ClinicClock();
    public Reception reception = new Reception();
    private LocalDateTime now = clock.now();
    public LocalDateTime time() { return now; }

    public void seed() {
        var expiry = now.toLocalDate().plusYears(1);
        for (int h = 1; h <= 5; h++) {
            for (int m = 1; m <= 30; m++) {
                if (h == 1 && m == 1) { resources.receive(h,m,12,expiry); continue; }
                resources.receive(h,m,10,expiry);
                resources.receive(h,m,40,expiry.plusMonths(6));
            }
        }
        String[] names = {"An Pham", "Binh Vo", "Chi Nguyen", "Dung Tran", "Hanh Le"};
        int[] levels = {5,5,2,3,2};
        for (int i = 0; i < names.length; i++) {
            int p = reception.create(names[i],"",now.toLocalDate().minusYears(22+i),
                    "Unknown","","",now.toLocalDate());
            reception.register(p,1,1,levels[i],"Demo visit",now.minusMinutes(30-i*5L));
        }
        advance(now);
    }

    public void advance(LocalDateTime t) {
        require(!t.isBefore(now),"Cannot go before " + now);
        var exits = resources.advanceTo(t);
        var entries = resources.takeAllocations();
        int j = 0;
        for (var exit : exits) {
            while (j < entries.length && entries[j].at().isBefore(exit.at())) logBed(entries[j++]);
            reception.discharged(reception.visit(exit.visitId()),exit.at());
        }
        while (j < entries.length) logBed(entries[j++]);
        now = t;
    }
    private void logBed(ResourceService.Allocation a) {
        reception.log(a.at(),a.hospital(),a.visitId(),"Admitted from waitlist to bed " + a.bed());
    }
    public void adjust(LocalDateTime t, boolean pause) {
        clock.set(t,pause,now);
        advance(t);
    }
    private static void require(boolean ok, String message) {
        if (!ok) throw new IllegalArgumentException(message);
    }
    public Visit owned(int h, int id) {
        Visit v = reception.visit(id);
        require(v.hospital() == h,"Visit belongs to another hospital.");
        return v;
    }

    // Rollback reconstructs Reception. A retained UI selection must refer to the live visit.
    private Visit current(Visit selected) {
        Visit live = owned(selected.hospital(),selected.id);
        require(live.patientId() == selected.patientId() && live.arrival.equals(selected.arrival)
                && live.department() == selected.department() && live.stage() == selected.stage()
                && live.doctor() == selected.doctor(), "Visit changed. Please select it again.");
        return live;
    }

    public String call(int h, int d, boolean borrow) {
        var head = reception.room(h,d).next();
        require(head != null,"No patients waiting in this department.");
        Visit v = owned(h,head.id());
        if (borrow) require(network.idleDoctors(h,d,now) == 0,"Local doctor available. Use Call next.");
        var doctor = borrow ? network.borrow(h,d,now) : network.assignLocal(h,d,now);
        require(doctor != null,(v.priority() <= 2 ? "Urgent alert! " : "") +
                (borrow ? "No donor with two idle doctors." : "No doctor is free. Request a doctor or wait.") +
                " Queue unchanged.");
        reception.call(v,doctor.doctorId(),now);
        String text = reception.patient(v.patientId()).name() + "   →   Dr. " + network.doctorName(v.doctor());
        if (borrow) {
            boolean[] mask = new boolean[6];
            mask[doctor.homeHospital()] = true;
            text += "   •   Doctor aid via " + route(network.nearest(h,mask));
            reception.log(now,h,v.id,text);
            reception.log(now,doctor.homeHospital(),v.id,"Doctor #" + v.doctor() + " sent to H0" + h);
        }
        return text;
    }
    private void release(Visit v, boolean completed) {
        var doctor = network.assignmentOf(v.doctor());
        network.release(v.doctor(),completed,now);
        if (doctor.homeHospital() != v.hospital())
            reception.log(now,doctor.homeHospital(),v.id,"Doctor #" + v.doctor() + " returned");
    }
    public void absent(Visit v) {
        v = current(v);
        if (v.stage() == Stage.EXAM) release(v,false);
        reception.absent(v,now);
    }
    public void moveDepartment(Visit v, int d) {
        v = current(v);
        require(d >= 1 && d <= DEPARTMENTS.length,"Unknown department.");
        require(d != v.department(),"Choose a different department.");
        if (v.stage() == Stage.EXAM) release(v,true);
        reception.move(v,v.hospital(),d,now);
    }
    private static String route(Route r) {
        var text = new StringBuilder();
        for (int id : r.path()) {
            if (text.length() > 0) text.append(" → ");
            text.append("H0").append(id);
        }
        return text + " (" + r.km() + " km)";
    }
    public String transfer(Visit v) {
        v = current(v);
        int source = v.hospital();
        boolean bed = v.needsBed() && resources.bedOf(source,v.id) == 0;
        require(bed || v.stage() == Stage.WAITING,"Select a visit waiting for a doctor or a bed.");
        boolean[] eligible = new boolean[6];
        for (int h = 1; h <= 5; h++)
            eligible[h] = bed ? resources.freeBeds(h) > 0 : network.idleDoctors(h,v.department(),now) > 0;
        Route r = network.nearest(source,eligible);
        require(r != null,"No hospital can receive this patient.");
        if (bed) {
            require(resources.removeWaiting(source,v.id),"Visit no longer waiting for a bed.");
            reception.moveForBed(v,r.hospital(),now);
            admit(v,disease(v).stayDays());
        } else reception.move(v,r.hospital(),v.department(),now);
        String text = (bed ? "Bed transfer   " : "Patient transfer   ") + route(r);
        reception.log(now,source,v.id,text);
        reception.log(now,r.hospital(),v.id,text);
        return text;
    }
    public String prescription(Disease disease) {
        var text = new StringBuilder(disease.name());
        for (var item : disease.items())
            text.append("   •   ").append(resources.medicineName(item.medicineId())).append(" × ").append(item.quantity());
        return text.toString();
    }
    public Disease disease(Visit v) {
        return resources.diseases(v.department())[(v.disease()-1)%5];
    }
    private String admit(Visit v, int days) {
        int bed = resources.admit(v.hospital(),v.id,v.priority(),days,now);
        String text = bed == 0 ? "Waiting for bed" : "Bed " + bed + " for " + days + " day(s)";
        reception.log(now,v.hospital(),v.id,text);
        return text;
    }
    public String finish(Visit v, int index) {
        v = current(v);
        require(v.stage() == Stage.EXAM,"Select an active exam.");
        var choices = resources.diseases(v.department());
        require(index >= 0 && index < choices.length,"Unknown diagnosis.");
        var diagnosis = choices[index];
        release(v,true);
        reception.finish(v,diagnosis.id(),prescription(diagnosis),diagnosis.stayDays()>0,now);
        String result = diagnosis.stayDays() == 0 ? "Outpatient" : admit(v,diagnosis.stayDays());
        if (resources.dispense(v.hospital(),diagnosis.items(),now.toLocalDate())) {
            reception.dispensed(v,now);
            return result + "   •   Prescription dispensed";
        }
        reception.log(now,v.hospital(),v.id,"Pending medicine");
        return result + "   •   Medicine shortage. Request aid in Care.";
    }

    /** Plan every deficit first so one missing donor cannot cause a partial transfer. */
    public String retry(Visit v) {
        v = current(v);
        require(v.pending(),"No pending prescription.");
        int h = v.hospital();
        var day = now.toLocalDate();
        var items = disease(v).items();
        int[] required = new int[31];
        for (var item : items) required[item.medicineId()] += item.quantity();
        Route[] donors = new Route[31];
        for (int m = 1; m <= 30; m++) {
            required[m] -= resources.stock(h,m,day);
            if (required[m] <= 0) continue;
            boolean[] eligible = new boolean[6];
            for (int from = 1; from <= 5; from++) eligible[from] = resources.stock(from,m,day) >= required[m];
            donors[m] = network.nearest(h,eligible);
            require(donors[m] != null,"No single donor can supply " + required[m] + " × " + resources.medicineName(m));
        }
        for (int m = 1; m <= 30; m++) {
            if (donors[m] == null) continue;
            int from = donors[m].hospital();
            require(resources.transfer(from,h,m,required[m],day),"Transfer failed.");
            String note = "Medicine aid   " + resources.medicineName(m) + " × " + required[m] +
                    "   from H0" + from + " to H0" + h + "   search route " + route(donors[m]);
            reception.log(now,h,v.id,note);
            reception.log(now,from,v.id,note);
        }
        require(resources.dispense(h,items,day),"Unable to fill prescription.");
        reception.dispensed(v,now);
        return "Prescription dispensed. See history for transfers.";
    }

    public byte[] snapshot() throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            out.writeInt(1); out.writeUTF(now.toString()); clock.writeTo(out);
            reception.writeTo(out); network.writeTo(out); resources.writeTo(out);
        }
        return bytes.toByteArray();
    }
    public void restore(byte[] data) throws IOException {
        try (var in = new DataInputStream(new ByteArrayInputStream(data))) {
            if (in.readInt() != 1) throw new IOException("Unsupported checkpoint format");
            var restoredTime = LocalDateTime.parse(in.readUTF());
            var restoredClock = new ClinicClock();
            restoredClock.readFrom(in);
            var restoredReception = Reception.readFrom(in);
            Runnable installNetwork = network.prepareRestore(in);
            Runnable installResources = resources.prepareRestore(in);
            if (in.available() != 0) throw new IOException("Incomplete checkpoint read");
            now = restoredTime;
            clock = restoredClock;
            reception = restoredReception;
            installNetwork.run();
            installResources.run();
        } catch (java.time.DateTimeException | IllegalArgumentException | IndexOutOfBoundsException ex) {
            throw new IOException("Invalid checkpoint data",ex);
        }
    }
}
