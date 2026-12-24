package org.telegram.ui;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.TimeZone;

import org.junit.Test;

public class ChatDatePresetsTest {
    private static void assertDates(String zone, String date) {
        ZoneId id = ZoneId.of(zone);
        LocalDate local = LocalDate.parse(date);
        for (int hour : new int[]{0, 12, 23}) {
            ZonedDateTime now = local.atTime(hour, 10).atZone(id);
            int[] expected = new int[3];
            int i = 0;
            for (int days : new int[]{1, 7, 30}) {
                expected[i++] = (int) local.minusDays(days).atStartOfDay(id).toEpochSecond();
            }
            assertArrayEquals(zone + " " + now, expected,
                    ChatDatePresets.dates(now.toInstant().toEpochMilli(), TimeZone.getTimeZone(id)));
        }
    }

    @Test
    public void relativeDaysAreNotFixedDurationSubtractions() {
        assertDates("Europe/Berlin", "2026-03-30");
        assertDates("Europe/Berlin", "2026-10-26");
        assertDates("America/New_York", "2026-11-02");
        assertDates("America/Sao_Paulo", "2018-11-05");
        assertDates("Asia/Kathmandu", "2026-12-17");
    }

    @Test
    public void aRepeatedMidnightUsesItsFirstOccurrence() {
        assertDates("America/Havana", "2024-11-04");
        assertDates("Asia/Chita", "2014-10-27");
        assertDates("Atlantic/Azores", "2026-10-26");
    }

    @Test
    public void monthYearAndLeapDayBoundaries() {
        assertDates("Europe/Moscow", "2024-03-01");
        assertDates("Europe/Moscow", "2027-01-01");
        assertDates("Pacific/Kiritimati", "2026-06-01");
    }

    @Test
    public void badDeviceClockDoesNotOverflowTheHistoryApi() {
        for (long value : new long[]{0L, ChatDatePresets.FIRST_DATE_MILLIS,
                ((long) Integer.MAX_VALUE + 1) * 1000, Long.MAX_VALUE, Long.MIN_VALUE}) {
            assertEquals(0, ChatDatePresets.dates(value, TimeZone.getTimeZone("UTC")).length);
        }
    }

    private static int typed(String input, String zone, String day) {
        ZoneId timezone = ZoneId.of(zone);
        long time = LocalDate.parse(day).atTime(12, 0).atZone(timezone).toInstant().toEpochMilli();
        return ChatDatePresets.enteredDate(input, time, TimeZone.getTimeZone(timezone));
    }

    @Test
    public void explicitDaysUseTheLocalStartAndDoNotAssumeMonthFirst() {
        for (String id : new String[]{"America/Havana", "Atlantic/Azores", "Asia/Chita",
                "Pacific/Kiritimati", "America/Sao_Paulo", "Asia/Kathmandu"}) {
            ZoneId zone = ZoneId.of(id);
            for (String date : new String[]{"2014-10-26", "2018-11-04", "2024-02-29", "2024-11-03", "2026-03-01"}) {
                LocalDate local = LocalDate.parse(date);
                int start = (int) local.atStartOfDay(zone).toEpochSecond();
                String dmy = date.substring(8) + "." + date.substring(5, 7) + "." + date.substring(0, 4);
                assertEquals(start, typed(date, id, date));
                assertEquals(start, typed("  " + dmy + " ", id, date));
                assertEquals(start, typed(dmy.replace(".", ""), id, date));
            }
        }
        assertEquals(typed("2024-02-29", "UTC", "2024-03-01"), typed("٢٩.٠٢.٢٠٢٤", "UTC", "2024-03-01"));
    }

    @Test
    public void rejectsImpossibleUnsupportedOrFutureDates() {
        for (String bad : new String[]{null, "", " ", "2024-02-30", "29.02.2025", "31.04.2025", "00.01.2015",
                "2024/01/01", "06/05/2021", "1.02.2024", "123", "29.02.24", "21.00.2023", "31.07.2013",
                "25.11.2026", "2027-01-02", "2039-01-01", "2x.02.2024", "29.02.2024!", "123456789",
                "29022024 " + " ".repeat(64), "29.02.20\u200D24"}) {
            assertEquals(bad, 0, typed(bad, "UTC", "2026-11-24"));
        }
    }

    @Test
    public void wheelUsesTheEarliestMidnightAndPositiveSignedSeconds() {
        ZoneId havana = ZoneId.of("America/Havana");
        assertEquals(typed("2024-11-03", "America/Havana", "2024-11-04"),
                HistoryDateWheel.startSeconds(LocalDate.of(2024, 11, 3), havana));
        assertEquals(0, HistoryDateWheel.startSeconds(LocalDate.of(2040, 1, 1), ZoneId.of("UTC")));
        assertEquals(0, HistoryDateWheel.startSeconds(LocalDate.of(2011, 12, 30), ZoneId.of("Pacific/Apia")));
        assertEquals(Integer.MAX_VALUE * 1000L, HistoryDateWheel.latestInstant(ChatDatePresets.FIRST_DATE_MILLIS, Long.MAX_VALUE));
        assertEquals(ChatDatePresets.FIRST_DATE_MILLIS, HistoryDateWheel.latestInstant(ChatDatePresets.FIRST_DATE_MILLIS, 0));
    }

    @Test
    public void firstLocalWheelDayCanAlsoBeTyped() {
        for (String id : new String[]{"Asia/Tokyo", "America/New_York", "Pacific/Kiritimati"}) {
            ZoneId zone = ZoneId.of(id);
            LocalDate first = java.time.Instant.ofEpochMilli(ChatDatePresets.FIRST_DATE_MILLIS).atZone(zone).toLocalDate();
            assertEquals((int) first.atStartOfDay(zone).toEpochSecond(), typed(first.toString(), id, "2026-03-31"));
            assertEquals(0, typed(first.minusDays(1).toString(), id, "2026-03-31"));
        }
    }

    @Test
    public void respectsTheSignedHistoryRange() {
        TimeZone utc = TimeZone.getTimeZone("UTC");
        assertEquals((int) (ChatDatePresets.FIRST_DATE_MILLIS / 1000),
                ChatDatePresets.enteredDate("01.08.2013", ChatDatePresets.FIRST_DATE_MILLIS, utc));
        long last = Integer.MAX_VALUE * 1000L;
        assertEquals(2147472000, ChatDatePresets.enteredDate("2038-01-19", last, utc));
        assertEquals(0, ChatDatePresets.enteredDate("2038-01-20", last, utc));
        assertEquals(0, ChatDatePresets.enteredDate("2038-01-19", last + 1000, utc));
        assertEquals(0, ChatDatePresets.enteredDate("2038-01-19", Long.MAX_VALUE, utc));
    }

    @Test
    public void nullZoneNonAsciiWhitespaceAndFormatBoundariesAreHandledSafely() {
        long now = LocalDate.of(2026, 5, 10).atTime(12, 0).atZone(ZoneId.of("UTC")).toInstant().toEpochMilli();
        assertEquals(0, ChatDatePresets.dates(now, null).length);
        assertEquals(0, ChatDatePresets.enteredDate("2026-05-09", now, null));

        TimeZone utc = TimeZone.getTimeZone("UTC");
        assertEquals(ChatDatePresets.enteredDate("2024-02-29", now, utc),
                ChatDatePresets.enteredDate("\u00a029.02.2024\u00a0", now, utc));
        assertEquals(0, ChatDatePresets.enteredDate("2024.02.29", now, utc));
        assertEquals(0, ChatDatePresets.enteredDate("20240229", now, utc));
        assertEquals(0, ChatDatePresets.enteredDate("20130801", now, utc));

        long twentyNineDaysAfterFirst = ChatDatePresets.FIRST_DATE_MILLIS + 29L * 86_400_000L;
        assertEquals(0, ChatDatePresets.dates(twentyNineDaysAfterFirst, utc).length);
        assertEquals(3, ChatDatePresets.dates(twentyNineDaysAfterFirst + 86_400_000L, utc).length);
        assertEquals(3, ChatDatePresets.dates(Integer.MAX_VALUE * 1000L, utc).length);
    }
}
