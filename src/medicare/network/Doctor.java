package medicare.network;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Mỗi bác sĩ có thông tin phân công cố định và trạng thái thay đổi theo từng lượt khám. */
final class Doctor {
    final int id;
    final int hospital;
    final int department;
    final int shift;

    /** Bằng 0 khi không khám. Khi bận, đây là mã bệnh viện đang được phục vụ, có thể khác nơi công tác. */
    int serving;
    /** Số ca đã hoàn thành trong ca trực bắt đầu vào ngày countDate. */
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

    // Bác sĩ phải vừa đúng ca vừa không khám cho ai, kể cả tại viện khác.
    boolean available(Shift now) { return onDuty(now) && serving == 0; }

    int completedIn(Shift now) {
        return onDuty(now) && now.date().equals(countDate) ? completed : 0;
    }

    /** Tính thời gian rảnh từ đầu ca hoặc từ lần kết thúc khám gần nhất, lấy mốc muộn hơn. */
    LocalDateTime idleSince(Shift now) {
        LocalDateTime start = now.start();
        return lastRelease == null || lastRelease.isBefore(start) ? start : lastRelease;
    }

    /** Ưu tiên người hoàn thành ít lượt hơn. Nếu hòa, chọn người rảnh lâu hơn, sau đó chọn mã nhỏ hơn. */
    boolean before(Doctor other, Shift now) {
        int mine = completedIn(now);
        int theirs = other.completedIn(now);
        if (mine != theirs) return mine < theirs;
        int idle = idleSince(now).compareTo(other.idleSince(now));
        return idle != 0 ? idle < 0 : id < other.id;
    }

    /** Tính lượt khám vào ca trực lúc bắt đầu, kể cả khi bác sĩ phải làm quá giờ. */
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

    /** Loại các tổ hợp dữ liệu mà quá trình bắt đầu và kết thúc khám không thể tạo ra. */
    boolean consistent() {
        if (completed < 0) return false;
        if (completed > 0 && (countDate == null || lastRelease == null)) return false;
        if (serving == 0) return assignedAt == null;
        return assignedAt != null && Shift.at(assignedAt).equals(new Shift(countDate, shift));
    }
}
