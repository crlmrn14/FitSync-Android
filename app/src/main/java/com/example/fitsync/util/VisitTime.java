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

    private static SimpleDateFormat utcFormat(String pattern) {
        SimpleDateFormat format = new SimpleDateFormat(pattern, Locale.US);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        format.setLenient(false);
        return format;
    }

    /** Today's local calendar day as UTC midnight (the earliest day the picker allows). */
    public static long todayUtcMillis() {
        Calendar local = Calendar.getInstance();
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
        Calendar calendar = Calendar.getInstance();
        calendar.clear();
        calendar.set(Integer.parseInt(d[0]), Integer.parseInt(d[1]) - 1, Integer.parseInt(d[2]),
                Integer.parseInt(t[0]), Integer.parseInt(t[1]), 0);
        return calendar.getTimeInMillis();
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
