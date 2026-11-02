package com.example.fitsync.ui.gym;

import android.content.Context;

import androidx.annotation.Nullable;

import com.example.fitsync.R;

import java.util.Calendar;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the weekday / weekend hours typed on the admin website (settings/gymInfo hoursWeekdays / hoursWeekend,
 * e.g. "6:00 AM - 10:00 PM") for the Home gym carousel: is it open now, and when does it close / open next.
 * Same reading rules as the header's OPEN / CLOSED (GymOpenStatus), so the two never disagree.
 */
public final class GymHours {

    private static final Pattern TIME = Pattern.compile(
            "(?i)(\\d{1,2})(?::(\\d{2}))?\\s*(a\\.?m\\.?|p\\.?m\\.?)?");
    private static final int ALL_DAY = -2;

    private GymHours() { }

    public static boolean isWeekend(Calendar now) {
        int d = now.get(Calendar.DAY_OF_WEEK);
        return d == Calendar.SATURDAY || d == Calendar.SUNDAY;
    }

    /** Today's hours text (the weekend line on Saturday and Sunday). */
    public static String today(String weekdays, String weekend, Calendar now) {
        String s = isWeekend(now) ? weekend : weekdays;
        return s == null ? "" : s.trim();
    }

    /** {start, end} in minutes after midnight, {ALL_DAY, ALL_DAY} for "24 hours", null when closed / unreadable. */
    @Nullable
    private static int[] span(@Nullable String schedule) {
        if (schedule == null) return null;
        String n = schedule.trim().toLowerCase(Locale.ROOT);
        if (n.isEmpty() || n.contains("closed")) return null;
        if (n.contains("24 hour") || n.contains("24-hour") || n.contains("24/7") || n.contains("always open")) {
            return new int[]{ALL_DAY, ALL_DAY};
        }
        Matcher m = TIME.matcher(schedule);
        if (!m.find()) return null;
        int start = minutes(m);
        if (!m.find()) return null;
        int end = minutes(m);
        if (start < 0 || end < 0) return null;
        return new int[]{start, end};
    }

    private static int minutes(Matcher m) {
        int hour = Integer.parseInt(m.group(1));
        int minute = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
        String mer = m.group(3);
        if (mer != null) {
            boolean pm = mer.toLowerCase(Locale.ROOT).startsWith("p");
            hour %= 12;
            if (pm) hour += 12;
        }
        if (hour > 23 || minute > 59) return -1;
        return hour * 60 + minute;
    }

    public static boolean isOpen(String weekdays, String weekend, Calendar now) {
        int[] s = span(today(weekdays, weekend, now));
        if (s == null) return false;
        if (s[0] == ALL_DAY) return true;
        int cur = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        return s[0] <= s[1] ? cur >= s[0] && cur < s[1] : cur >= s[0] || cur < s[1];
    }

    /**
     * "Open now \u00B7 closes 10:00 PM", "Open 24 hours", "Closed \u00B7 opens 6:00 AM" (the next opening, today or on the
     * following days), or "Closed" when no hours can be read.
     */
    public static String statusLine(Context c, String weekdays, String weekend, Calendar now) {
        int[] s = span(today(weekdays, weekend, now));
        if (isOpen(weekdays, weekend, now) && s != null) {
            if (s[0] == ALL_DAY) return c.getString(R.string.home_open_24);
            return c.getString(R.string.home_open_closes, clock(s[1]));
        }
        int cur = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        if (s != null && s[0] != ALL_DAY && cur < s[0]) {
            return c.getString(R.string.home_closed_opens, clock(s[0]));     // opens later today
        }
        Calendar day = (Calendar) now.clone();
        for (int i = 1; i <= 7; i++) {                                         // next day the gym opens
            day.add(Calendar.DAY_OF_YEAR, 1);
            int[] n = span(today(weekdays, weekend, day));
            if (n == null) continue;
            if (n[0] == ALL_DAY) return c.getString(R.string.home_closed_opens, clock(0));
            return c.getString(R.string.home_closed_opens, clock(n[0]));
        }
        return c.getString(R.string.home_closed);
    }

    /** 1320 -> "10:00 PM". */
    static String clock(int minutes) {
        int h = (minutes / 60) % 24;
        int m = minutes % 60;
        int h12 = h % 12 == 0 ? 12 : h % 12;
        return String.format(Locale.US, "%d:%02d %s", h12, m, h < 12 ? "AM" : "PM");
    }
}
