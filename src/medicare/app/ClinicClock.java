package medicare.app;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.time.Duration;
import java.time.LocalDateTime;

/** An adjustable simulation clock anchored to real time. No system clock changes. */
public final class ClinicClock {
    private LocalDateTime anchor, real;
    private boolean paused;

    public ClinicClock() {
        anchor = real = realTime();
    }
    public static LocalDateTime realTime() { return LocalDateTime.now().withNano(0); }
    public LocalDateTime now() {
        return paused ? anchor : anchor.plusSeconds(Math.max(0, Duration.between(real, realTime()).toSeconds()));
    }
    public boolean paused() { return paused; }

    public void set(LocalDateTime value, boolean pause, LocalDateTime floor) {
        if (value.isBefore(floor)) throw new IllegalArgumentException("Cannot go before the latest saved event: " + floor);
        if (value.getYear() > 9900) throw new IllegalArgumentException("Date out of range.");
        anchor = value;
        real = realTime();
        paused = pause;
    }
    public void writeTo(DataOutput out) throws IOException {
        out.writeUTF(anchor.toString()); out.writeUTF(real.toString()); out.writeBoolean(paused);
    }
    public void readFrom(DataInput in) throws IOException {
        anchor = LocalDateTime.parse(in.readUTF());
        real = LocalDateTime.parse(in.readUTF());
        paused = in.readBoolean();
    }
}
