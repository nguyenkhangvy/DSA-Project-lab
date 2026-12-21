package medicare.app;

import medicare.store.Database;

/** All commands execute on one writer. Roll back every module on failure. */
public final class Session {
    public final Clinic clinic = new Clinic();
    private final Database db;
    public Session(Database db) throws Exception {
        this.db = db;
        byte[] state = db == null ? null : db.load();
        if (state == null) {
            clinic.seed();
            save();
        } else clinic.restore(state);
    }
    public interface Command { String run(); }
    HospitalRecords records(int hospital) {
        try {
            return new HospitalRecords(hospital, db==null ? new boolean[0] :
                    db.localEvents(hospital,clinic.reception.eventCount()));
        } catch (java.sql.SQLException ex) {
            throw new IllegalStateException("Could not load hospital records.",ex);
        }
    }
    private void save() throws Exception {
        if (db != null) db.commit(clinic.snapshot(),clinic.reception);
    }
    public String apply(Command command) throws Exception {
        byte[] before = clinic.snapshot();
        try {
            String result = command.run();
            save();
            return result;
        } catch (Exception failure) {
            clinic.restore(before);
            throw failure;
        }
    }
}
