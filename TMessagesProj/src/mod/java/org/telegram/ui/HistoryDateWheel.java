package org.telegram.ui;

import java.time.LocalDate;
import java.time.ZoneId;

/** Calendar wheel bounds and conversion for Telegram's positive signed-second history API. */
public final class HistoryDateWheel {
    private HistoryDateWheel() {}

    public static long latestInstant(long minimum, long now) {
        return Math.max(minimum, Math.min(now, 1000L * Integer.MAX_VALUE));
    }

    public static int startSeconds(LocalDate date, ZoneId zone) {
        var start = date.atStartOfDay(zone);
        long seconds = start.toEpochSecond();
        // An entire local day can be skipped (e.g. a Pacific date-line change).
        return start.toLocalDate().equals(date) && seconds > 0 && seconds <= Integer.MAX_VALUE ? (int) seconds : 0;
    }
}
