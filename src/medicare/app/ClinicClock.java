package medicare.app;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.time.Duration;
import java.time.LocalDateTime;

/** Đồng hồ mô phỏng lấy mốc từ giờ máy. Chỉnh giờ ở đây không làm đổi đồng hồ Windows. */
public final class ClinicClock {
    private LocalDateTime anchor, real;
    private boolean paused;

    public ClinicClock() {
        anchor = real = realTime();
    }
    public static LocalDateTime realTime() { return LocalDateTime.now().withNano(0); }
    /** Khi tạm dừng, trả mốc đã chọn. Khi chạy, cộng số giây thực đã trôi qua kể từ lúc đặt mốc. */
    public LocalDateTime now() {
        return paused ? anchor : anchor.plusSeconds(Math.max(0, Duration.between(real, realTime()).toSeconds()));
    }
    public boolean paused() { return paused; }

    // Không cho quay ngược qua sự kiện đã xử lý vì giường và thuốc có thể đã được cấp lại.
    public void set(LocalDateTime value, boolean pause, LocalDateTime floor) {
        if (value.isBefore(floor)) throw new IllegalArgumentException("The clock cannot go before "
                + floor.toLocalDate() + " " + floor.toLocalTime().withNano(0) + ", the latest processed time.");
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
