package medicare.network;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Fixed identity plus the mutable duty state of one doctor. */
final class Doctor {
    final int id;
    final int hospital;
    final int department;
    final int shift;

    /** 0 while idle, otherwise the hospital where the current exam takes place. */
    int serving;
    /** Cases completed in the shift that began on countDate. */
    int completed;
    LocalDate countDate;
    LocalDateTime lastRelease;
    LocalDateTime assignedAt;

    Doctor(int id, int hospital, int department, int shift) {
        this.id = id;
        this.hospital = hospital;
        this.department = department;
        this.shift = shift;
    }

    boolean onDuty(Shift now) { return now.index() == shift; }

    boolean available(Shift now) { return onDuty(now) && serving == 0; }

    int completedIn(Shift now) {
        return onDuty(now) && now.date().equals(countDate) ? completed : 0;
    }

    /** Waiting begins at the shift start or at the latest release, whichever is later. */
    LocalDateTime idleSince(Shift now) {
        LocalDateTime start = now.start();
        return lastRelease == null || lastRelease.isBefore(start) ? start : lastRelease;
    }

    /** Fewer completed cases, then longer idle time, then lower ID. */
    boolean before(Doctor other, Shift now) {
        int mine = completedIn(now);
        int theirs = other.completedIn(now);
        if (mine != theirs) return mine < theirs;
        int idle = idleSince(now).compareTo(other.idleSince(now));
        return idle != 0 ? idle < 0 : id < other.id;
    }

    /** The case belongs to the shift in which it starts, even if it ends in overtime. */
    void start(int servingHospital, Shift shiftNow, LocalDateTime now) {
        completed = completedIn(shiftNow);
        countDate = shiftNow.date();
        serving = servingHospital;
        assignedAt = now;
    }

    void finish(boolean examCompleted, LocalDateTime now) {
        if (examCompleted) completed++;
        serving = 0;
        assignedAt = null;
        lastRelease = now;
    }

    /** Detects loaded fields that start and finish could never have produced together. */
    boolean consistent() {
        if (completed < 0) return false;
        if (completed > 0 && (countDate == null || lastRelease == null)) return false;
        if (serving == 0) return assignedAt == null;
        return assignedAt != null && Shift.at(assignedAt).equals(new Shift(countDate, shift));
    }
}
