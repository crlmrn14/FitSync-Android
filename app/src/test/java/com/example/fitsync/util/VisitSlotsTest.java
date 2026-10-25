package com.example.fitsync.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Slot rules and time helpers (plain Java, no phone needed). 2026-10-21 is a Wednesday. */
public class VisitSlotsTest {

    private static final String WED = "2026-10-21";
    private static final String THU = "2026-10-22";
    private static final String SAT = "2026-10-24";

    private static long at(String date, String time) {
        return VisitTime.toMillis(date, time);
    }

    @Test
    public void labelsAndCounter() {
        assertEquals("10:00 – 10:59 AM", VisitSlots.slotLabel(10));
        assertEquals("6:00 – 6:59 PM", VisitSlots.slotLabel(18));
        assertEquals("12:00 – 12:59 PM", VisitSlots.slotLabel(12));
        assertEquals("12:00 – 12:59 AM", VisitSlots.slotLabel(0));
        assertEquals("06/40", VisitSlots.counter(6));
        assertEquals("40/40", VisitSlots.counter(40));
        assertEquals("--/40", VisitSlots.counterUnknown());
        assertEquals("2026-10-22_09", VisitSlots.slotKey(THU, 9));
    }

    @Test
    public void anyMinuteBelongsToItsHour() {
        // 10:00, 10:20, 10:50 and 10:59 all land in the 10 o'clock slot
        for (String time : new String[]{"10:00", "10:20", "10:50", "10:59"}) {
            assertEquals(10, VisitTime.hourOf(time));
            assertEquals("2026-10-22_10", VisitSlots.slotKey(THU, VisitTime.hourOf(time)));
        }
        assertEquals(11, VisitTime.hourOf("11:00"));
        assertEquals(10, VisitTime.hourOf("10:30"));
    }

    @Test
    public void bookingWindowIncludesTodayAndNextThirteenDays() {
        assertEquals(14, VisitSlots.BOOKING_DAYS);
        assertEquals(VisitTime.isoPlusDays(13), VisitTime.isoPlusDays(VisitSlots.BOOKING_DAYS - 1));
    }

    @Test
    public void openingHours() {
        assertFalse(VisitSlots.isWeekend(WED));
        assertTrue(VisitSlots.isWeekend(SAT));
        assertTrue(VisitSlots.isOpenHour(WED, 6));
        assertTrue(VisitSlots.isOpenHour(WED, 21));
        assertFalse(VisitSlots.isOpenHour(WED, 5));
        assertFalse(VisitSlots.isOpenHour(WED, 22));
        assertTrue(VisitSlots.isOpenHour(SAT, 8));
        assertFalse(VisitSlots.isOpenHour(SAT, 18));
        assertEquals(16, VisitSlots.bookableHours(WED).size());
        assertEquals(10, VisitSlots.bookableHours(SAT).size());
        assertEquals("6:00 AM – 10:00 PM", VisitSlots.hoursText(WED));
    }

    @Test
    public void statusOfPickedTime() {
        long now = at(THU, "09:00");
        assertEquals(VisitSlots.Status.OPEN, VisitSlots.statusOf(THU, "10:20", 3, now));
        assertEquals(VisitSlots.Status.NEARLY_FULL, VisitSlots.statusOf(THU, "10:20", 32, now));
        assertEquals(VisitSlots.Status.NEARLY_FULL, VisitSlots.statusOf(THU, "10:20", 39, now));
        assertEquals(VisitSlots.Status.FULL, VisitSlots.statusOf(THU, "10:20", 40, now));
        assertEquals(VisitSlots.Status.CLOSED, VisitSlots.statusOf(THU, "05:30", 0, now));
        assertEquals(VisitSlots.Status.CLOSED, VisitSlots.statusOf(THU, "22:00", 0, now));
        assertEquals(VisitSlots.Status.PASSED, VisitSlots.statusOf(THU, "08:15", 0, now));
        // later minute of the current hour is still bookable, an earlier one is not
        assertEquals(VisitSlots.Status.OPEN, VisitSlots.statusOf(THU, "09:30", 5, now));
        assertEquals(VisitSlots.Status.PASSED, VisitSlots.statusOf(THU, "09:00", 5, now));
        // closed wins over everything else
        assertEquals(VisitSlots.Status.CLOSED, VisitSlots.statusOf(SAT, "06:30", 40, at(SAT, "05:00")));
    }

    @Test
    public void statusOfWholeHour() {
        long now = at(THU, "10:30");
        assertEquals(VisitSlots.Status.PASSED, VisitSlots.hourStatus(THU, 9, 0, now));
        assertEquals(VisitSlots.Status.OPEN, VisitSlots.hourStatus(THU, 10, 0, now));   // 10:31-10:59 still ahead
        assertEquals(VisitSlots.Status.FULL, VisitSlots.hourStatus(THU, 11, 40, now));
        assertEquals(VisitSlots.Status.PASSED, VisitSlots.hourStatus(THU, 10, 0, at(THU, "10:59")));
    }

    @Test
    public void suggestedTimeIsNextFiveMinutesInsideOpeningHours() {
        String today = VisitTime.todayIso();
        int open = VisitSlots.openHour(today);
        int last = VisitSlots.closeHour(today) - 1;
        assertEquals(VisitTime.timeKey(open, 0), VisitSlots.suggestedTime(today, at(today, "00:10")));
        assertEquals(VisitTime.timeKey(last, 59), VisitSlots.suggestedTime(today, at(today, "23:50")));
        if (open <= 9 && last >= 9) {
            assertEquals("09:05", VisitSlots.suggestedTime(today, at(today, "09:02")));
            assertEquals("09:05", VisitSlots.suggestedTime(today, at(today, "09:00")));
            assertEquals("09:10", VisitSlots.suggestedTime(today, at(today, "09:05")));
        }
        // any other day starts at opening time
        String tomorrow = VisitTime.isoPlusDays(1);
        assertEquals(VisitTime.timeKey(VisitSlots.openHour(tomorrow), 0),
                VisitSlots.suggestedTime(tomorrow, at(today, "09:02")));
    }

    @Test
    public void firstDayIsTomorrowOnceTheGymHasClosed() {
        String today = VisitTime.todayIso();
        int last = VisitSlots.closeHour(today) - 1;
        assertEquals(today, VisitSlots.firstDay(at(today, "00:30")));
        assertEquals(VisitTime.isoPlusDays(1), VisitSlots.firstDay(at(today, VisitTime.timeKey(last, 59))));
        assertEquals(VisitTime.isoPlusDays(1), VisitSlots.firstDay(at(today, "23:59")));
    }

    @Test
    public void clockWheelToTime() {
        assertEquals("00:00", VisitTime.from12h(12, 0, false));
        assertEquals("12:30", VisitTime.from12h(12, 30, true));
        assertEquals("22:20", VisitTime.from12h(10, 20, true));
        assertEquals("01:05", VisitTime.from12h(1, 5, false));
        assertEquals("10:20", VisitTime.from12h(10, 20, false));
    }

    @Test
    public void dateTexts() {
        assertEquals("WED", VisitTime.weekdayShort(WED));
        assertEquals("SAT", VisitTime.weekdayShort(SAT));
        assertEquals("5", VisitTime.dayOfMonth("2026-10-05"));
        assertEquals("Thu, 22 Oct 2026", VisitTime.reviewDate(THU));
        assertEquals(30, VisitTime.minuteOf("10:30"));
    }
}
