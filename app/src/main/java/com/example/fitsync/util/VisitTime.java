package com.example.fitsync.util;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Date/time helpers for visits.
 * Stored as date "yyyy-MM-dd" + time "HH:mm" (device local time) and scheduledAt in milliseconds.
 * The Material date picker works in UTC, so picker values are converted here.
 */
public class VisitTime {
    private static final TimeZone MANILA = TimeZone.getTimeZone("Asia/Manila");

    private static SimpleDateFormat utcFormat(String pattern) {
        SimpleDateFormat format = new SimpleDateFormat(pattern, Locale.US);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        format.setLenient(false);
        return format;
    }

    /** Today's Manila calendar day encoded as UTC midnight (the earliest day the picker allows). */
    public static long todayUtcMillis() {
        Calendar local = Calendar.getInstance(MANILA);
        Calendar utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        utc.clear();
        utc.set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH));
        return utc.getTimeInMillis();
    }

    /** Picker value (UTC millis) -> "yyyy-MM-dd". */
    public static String utcMillisToIso(long utcMillis) {
        return utcFormat("yyyy-MM-dd").format(new Date(utcMillis));
    }

    /** "yyyy-MM-dd" -> UTC millis for the picker, or null if unreadable. */
    public static Long isoToUtcMillis(String iso) {
        try {
            Date date = utcFormat("yyyy-MM-dd").parse(iso);
            return date == null ? null : date.getTime();
        } catch (ParseException e) {
            return null;
        }
    }

    /** 15, 30 -> "15:30". */
    public static String timeKey(int hour, int minute) {
        return String.format(Locale.US, "%02d:%02d", hour, minute);
    }

    /** "2026-10-15" + "15:30" -> local milliseconds. */
    public static long toMillis(String isoDate, String time) {
        String[] d = isoDate.split("-");
        String[] t = time.split(":");
        Calendar calendar = Calendar.getInstance(MANILA);
        calendar.clear();
        calendar.set(Integer.parseInt(d[0]), Integer.parseInt(d[1]) - 1, Integer.parseInt(d[2]),
                Integer.parseInt(t[0]), Integer.parseInt(t[1]), 0);
        return calendar.getTimeInMillis();
    }

    private static final String[] WEEKDAYS = {"SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT"};
    private static final String[] MONTHS = {"Jan", "Feb", "Mar", "Apr", "May", "Jun",
            "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"};

    /** Today as "yyyy-MM-dd" in Asia/Manila. */
    public static String todayIso() {
        return isoPlusDays(0);
    }

    /** Today + days as "yyyy-MM-dd" in Asia/Manila. */
    public static String isoPlusDays(int days) {
        Calendar c = Calendar.getInstance(MANILA);
        c.add(Calendar.DAY_OF_MONTH, days);
        return String.format(Locale.US, "%04d-%02d-%02d",
                c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    /** "2026-10-22" -> Calendar.DAY_OF_WEEK (1 = Sunday ... 7 = Saturday). */
    public static int dayOfWeek(String isoDate) {
        Calendar c = Calendar.getInstance(MANILA);
        c.setTimeInMillis(toMillis(isoDate, "12:00"));
        return c.get(Calendar.DAY_OF_WEEK);
    }

    /** Current wall clock hour/minute in Manila, used for slot availability checks. */
    public static int currentMinutesOfDay(long nowMillis) {
        Calendar c = Calendar.getInstance(MANILA);
        c.setTimeInMillis(nowMillis);
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
    }

    /** "2026-10-22" -> "THU". */
    public static String weekdayShort(String isoDate) {
        return WEEKDAYS[dayOfWeek(isoDate) - 1];
    }

    /** "2026-10-05" -> "5". */
    public static String dayOfMonth(String isoDate) {
        return String.valueOf(Integer.parseInt(isoDate.substring(8, 10)));
    }

    /** "2026-10-22" -> "Thu, 22 Oct 2026". */
    public static String reviewDate(String isoDate) {
        String weekday = weekdayShort(isoDate);
        return weekday.charAt(0) + weekday.substring(1).toLowerCase(Locale.US)
                + ", " + Integer.parseInt(isoDate.substring(8, 10))
                + " " + MONTHS[Integer.parseInt(isoDate.substring(5, 7)) - 1]
                + " " + isoDate.substring(0, 4);
    }

    /** "15:30" -> 15. */
    public static int hourOf(String time) {
        return Integer.parseInt(time.substring(0, 2));
    }

    /** "15:30" -> 30. */
    public static int minuteOf(String time) {
        return Integer.parseInt(time.substring(3, 5));
    }

    /** Clock-wheel values (hour 1..12, minute, AM/PM) -> "HH:mm" (24-hour). */
    public static String from12h(int hour12, int minute, boolean pm) {
        return timeKey((hour12 % 12) + (pm ? 12 : 0), minute);
    }

    /** "2026-10-15" -> "October 15, 2026". */
    public static String readableDate(String iso) {
        return DateHelper.isoToReadable(iso);
    }

    /** "15:30" -> "3:30 PM". */
    public static String readableTime(String time) {
        if (time == null || !time.contains(":")) return time == null ? "" : time;
        String[] t = time.split(":");
        int hour = Integer.parseInt(t[0]);
        int minute = Integer.parseInt(t[1]);
        int hour12 = hour % 12 == 0 ? 12 : hour % 12;
        return String.format(Locale.US, "%d:%02d %s", hour12, minute, hour < 12 ? "AM" : "PM");
    }

    /** "scheduled" -> "Scheduled". */
    public static String readableStatus(String status) {
        if (status == null || status.isEmpty()) return "";
        return status.substring(0, 1).toUpperCase(Locale.ROOT) + status.substring(1);
    }
}
