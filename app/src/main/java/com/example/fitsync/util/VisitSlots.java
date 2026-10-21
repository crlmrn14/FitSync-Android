package com.example.fitsync.util;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Visit slots: every clock hour of the gym day is ONE slot with a fixed number of places.
 * A member may pick any minute (10:20, 10:50 ...); the visit is counted in the slot of its hour
 * (10:00 - 10:59). All the slot rules live here, in plain Java, so the screen, the view model and the
 * repository never repeat them (and they can be unit tested without a phone).
 *
 * Firestore (written by VisitRepository in one transaction with the visit):
 *   slots/{yyyy-MM-dd}_{HH}  ->  { date, hour, count, updatedAt }
 *   visits/{uid}_{yyyy-MM-dd}_{HH}  ->  the usual visit fields + slotKey + slotHour
 */
public final class VisitSlots {

    /** Places in one hourly slot (the "/40" in 06/40). The only place this number lives. */
    public static final int CAPACITY = 40;
    /** From this many booked the slot is shown as "filling up" (80%). */
    public static final int NEARLY_FULL_AT = 32;
    /** How many days (starting today) the member can book ahead. */
    public static final int BOOKING_DAYS = 5;

    // Opening hours, same as the Gym Details defaults (gym_default_weekdays / gym_default_weekend).
    // The first bookable hour is OPEN, the last one is CLOSE - 1 (CLOSE itself is closing time).
    private static final int WEEKDAY_OPEN = 6, WEEKDAY_CLOSE = 22;    // 6:00 AM - 10:00 PM
    private static final int WEEKEND_OPEN = 8, WEEKEND_CLOSE = 18;    // 8:00 AM - 6:00 PM

    public enum Status {
        /** Places left. */
        OPEN,
        /** Places left, but fewer than 20%. */
        NEARLY_FULL,
        /** No places left. */
        FULL,
        /** The gym is closed in that hour. */
        CLOSED,
        /** That hour (or that exact minute) is already behind us. */
        PASSED
    }

    private VisitSlots() { }

    /* ---------- opening hours ---------- */

    public static boolean isWeekend(String isoDate) {
        int day = VisitTime.dayOfWeek(isoDate);
        return day == Calendar.SATURDAY || day == Calendar.SUNDAY;
    }

    public static int openHour(String isoDate) {
        return isWeekend(isoDate) ? WEEKEND_OPEN : WEEKDAY_OPEN;
    }

    /** Closing hour (exclusive): the last bookable hour is closeHour - 1. */
    public static int closeHour(String isoDate) {
        return isWeekend(isoDate) ? WEEKEND_CLOSE : WEEKDAY_CLOSE;
    }

    public static boolean isOpenHour(String isoDate, int hour) {
        return hour >= openHour(isoDate) && hour < closeHour(isoDate);
    }

    /** All bookable hours of that day, in order. */
    public static List<Integer> bookableHours(String isoDate) {
        List<Integer> hours = new ArrayList<>();
        for (int h = openHour(isoDate); h < closeHour(isoDate); h++) hours.add(h);
        return hours;
    }

    /** "6:00 AM - 10:00 PM" */
    public static String hoursText(String isoDate) {
        return VisitTime.readableTime(VisitTime.timeKey(openHour(isoDate), 0))
                + " – " + VisitTime.readableTime(VisitTime.timeKey(closeHour(isoDate), 0));
    }

    /* ---------- slot identity and labels ---------- */

    /** "2026-10-22" + 10 -> "2026-10-22_10" (id of the slot document, tail of the visit id). */
    public static String slotKey(String isoDate, int hour) {
        return String.format(Locale.US, "%s_%02d", isoDate, hour);
    }

    /** 10 -> "10:00 - 10:59 AM", 18 -> "6:00 - 6:59 PM". */
    public static String slotLabel(int hour) {
        int hour12 = hour % 12 == 0 ? 12 : hour % 12;
        return String.format(Locale.US, "%d:00 – %d:59 %s", hour12, hour12, hour < 12 ? "AM" : "PM");
    }

    /** 3 -> "03/40" */
    public static String counter(int count) {
        return String.format(Locale.US, "%02d/%d", count, CAPACITY);
    }

    /** Shown while the booked counts are still loading: "--/40" */
    public static String counterUnknown() {
        return "--/" + CAPACITY;
    }

    public static int spotsLeft(int count) {
        return Math.max(0, CAPACITY - count);
    }

    /* ---------- status ---------- */

    /** Status of a whole hour (used for the list of hours). */
    public static Status hourStatus(String isoDate, int hour, int count, long nowMillis) {
        if (!isOpenHour(isoDate, hour)) return Status.CLOSED;
        if (VisitTime.toMillis(isoDate, VisitTime.timeKey(hour, 59)) <= nowMillis) return Status.PASSED;
        if (count >= CAPACITY) return Status.FULL;
        if (count >= NEARLY_FULL_AT) return Status.NEARLY_FULL;
        return Status.OPEN;
    }

    /** Status of the exact time the member picked (closed, then passed, then full). */
    public static Status statusOf(String isoDate, String time, int count, long nowMillis) {
        Status hour = hourStatus(isoDate, VisitTime.hourOf(time), count, nowMillis);
        if (hour == Status.CLOSED || hour == Status.PASSED) return hour;
        if (VisitTime.toMillis(isoDate, time) <= nowMillis) return Status.PASSED;
        return hour;
    }

    /* ---------- defaults for a fresh screen ---------- */

    /** First day offered: today, or tomorrow when the gym has already closed for today. */
    public static String firstDay(long nowMillis) {
        String today = VisitTime.todayIso();
        String lastMinute = VisitTime.timeKey(closeHour(today) - 1, 59);
        return VisitTime.toMillis(today, lastMinute) <= nowMillis ? VisitTime.isoPlusDays(1) : today;
    }

    /**
     * Time the wheels start on. Today: the next 5-minute mark, kept inside opening hours.
     * Any other day: the opening time.
     */
    public static String suggestedTime(String isoDate, long nowMillis) {
        int open = openHour(isoDate) * 60;
        int last = closeHour(isoDate) * 60 - 1;
        if (!isoDate.equals(VisitTime.todayIso())) return minutesToTime(open);

        Calendar now = Calendar.getInstance();
        now.setTimeInMillis(nowMillis);
        int minutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        int next = (minutes / 5 + 1) * 5;
        return minutesToTime(Math.max(open, Math.min(last, next)));
    }

    private static String minutesToTime(int minutes) {
        return VisitTime.timeKey(minutes / 60, minutes % 60);
    }
}
