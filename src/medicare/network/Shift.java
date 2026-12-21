package medicare.network;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Mỗi ca trực được nhận diện bằng khung giờ và ngày bắt đầu. Sau nửa đêm vẫn tính theo ngày bắt đầu ca lúc 22 giờ.
 */
record Shift(LocalDate date, int index) {
    private static final String[] NAMES = {"06:00-14:00", "14:00-22:00", "22:00-06:00"};

    static Shift at(LocalDateTime now) {
        int hour = now.getHour();
        // Ví dụ 2 giờ sáng thứ Ba vẫn thuộc ca đêm thứ Hai.
        if (hour < 6) return new Shift(now.toLocalDate().minusDays(1), 2);
        // Trừ mốc 6 giờ rồi chia nguyên cho 8 để được chỉ số ca sáng, chiều hoặc đêm.
        return new Shift(now.toLocalDate(), (hour - 6) / 8);
    }

    static String name(int index) { return NAMES[index]; }

    LocalDateTime start() { return date.atTime(6 + 8 * index, 0); }
}
