package medicare.network;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** One duty period. A night shift keeps the date on which it began at 22:00. */
record Shift(LocalDate date, int index) {
    private static final String[] NAMES = {"06:00-14:00", "14:00-22:00", "22:00-06:00"};

    static Shift at(LocalDateTime now) {
        int hour = now.getHour();
        if (hour < 6) return new Shift(now.toLocalDate().minusDays(1), 2);
        return new Shift(now.toLocalDate(), (hour - 6) / 8);
    }

    static String name(int index) { return NAMES[index]; }

    LocalDateTime start() { return date.atTime(6 + 8 * index, 0); }
}
