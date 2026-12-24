package org.telegram.ui;

import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.Locale;
import java.util.TimeZone;

/** Local calendar days, using the same signed-second range and lower bound as the history picker. */
final class ChatDatePresets {
    static final long FIRST_DATE_MILLIS = 1375315200000L;

    private ChatDatePresets() {}

    static int[] dates(long nowMillis, TimeZone zone) {
        if (zone == null || nowMillis < FIRST_DATE_MILLIS || nowMillis / 1000 > Integer.MAX_VALUE) return new int[0];
        Calendar day = new GregorianCalendar(zone, Locale.ROOT);
        int[] daysAgo = {1, 7, 30};
        int[] result = new int[daysAgo.length];
        for (int i = 0; i < daysAgo.length; i++) {
            // Subtracting a fixed 86,400 seconds can land on the wrong side of a DST transition.
            day.setTimeInMillis(nowMillis);
            day.add(Calendar.DAY_OF_MONTH, -daysAgo[i]);
            day.set(Calendar.HOUR_OF_DAY, 0);
            day.set(Calendar.MINUTE, 0);
            day.set(Calendar.SECOND, 0);
            day.set(Calendar.MILLISECOND, 0);
            long start = localStart(day, zone);
            if (start < FIRST_DATE_MILLIS || start >= nowMillis) return new int[0];
            result[i] = (int) (start / 1000);
        }
        return result;
    }

    /** Accept explicit DMY, compact DMY for number pads, or unambiguous ISO; never infer US-style dates. */
    static int enteredDate(CharSequence text, long nowMillis, TimeZone zone) {
        if (text == null || zone == null || text.length() > 48 || nowMillis < FIRST_DATE_MILLIS
                || nowMillis / 1000 > Integer.MAX_VALUE) return 0;
        int from = 0, to = text.length();
        while (from < to && isTrimSpace(text.charAt(from))) from++;
        while (to > from && isTrimSpace(text.charAt(to - 1))) to--;
        int size = to - from;
        int d, m, y;
        if (size == 10 && text.charAt(from + 4) == '-' && text.charAt(from + 7) == '-') {
            y = number(text, from, 4);
            m = number(text, from + 5, 2);
            d = number(text, from + 8, 2);
        } else if (size == 8 || (size == 10 && text.charAt(from + 2) == '.' && text.charAt(from + 5) == '.')) {
            d = number(text, from, 2);
            m = number(text, from + (size == 8 ? 2 : 3), 2);
            y = number(text, to - 4, 4);
        } else {
            return 0;
        }
        if (d < 1 || d > 31 || m < 1 || m > 12 || y < 2013 || y > 2038) return 0;

        Calendar local = new GregorianCalendar(zone, Locale.ROOT);
        local.clear();
        // Lenient midnight adjustment is necessary where a calendar day starts at 01:00.
        // Never allow the adjustment to silently turn 31 February into a date in March.
        local.set(y, m - 1, d, 0, 0, 0);
        long start = localStart(local, zone);
        if (local.get(Calendar.DAY_OF_MONTH) != d || local.get(Calendar.MONTH) != m - 1
                || local.get(Calendar.YEAR) != y || start > nowMillis) return 0;
        if (start < FIRST_DATE_MILLIS) {
            // The wheel's minimum is a local calendar day, not the UTC instant within it.
            Calendar first = new GregorianCalendar(zone, Locale.ROOT);
            first.setTimeInMillis(FIRST_DATE_MILLIS);
            if (first.get(Calendar.YEAR) != y || first.get(Calendar.MONTH) != m - 1
                    || first.get(Calendar.DAY_OF_MONTH) != d) return 0;
        }
        return (int) (start / 1000);
    }

    private static boolean isTrimSpace(char c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c);
    }

    private static int number(CharSequence text, int start, int count) {
        int result = 0;
        for (int i = start; i < start + count; i++) {
            int digit = Character.digit(text.charAt(i), 10);
            if (digit < 0) return -1;
            result = result * 10 + digit;
        }
        return result;
    }

    private static long localStart(Calendar day, TimeZone zone) {
        long start = day.getTimeInMillis();
        // GregorianCalendar picks the later of two midnights. Prefer the earlier
        // occurrence only if both offsets map to the very same local clock time.
        int offset = zone.getOffset(start);
        int overlap = zone.getOffset(start - 86400000L) - offset;
        if (overlap > 0 && zone.getOffset(start - overlap) == offset + overlap) start -= overlap;
        return start;
    }
}
