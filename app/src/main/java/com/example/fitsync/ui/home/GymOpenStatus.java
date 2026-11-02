package com.example.fitsync.ui.home;

import java.util.Calendar;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses the weekday/weekend hours entered in the admin gym settings. */
final class GymOpenStatus {

    private static final Pattern TIME = Pattern.compile(
            "(?i)(\\d{1,2})(?::(\\d{2}))?\\s*(a\\.?m\\.?|p\\.?m\\.?)?");

    private GymOpenStatus() {}

    static boolean isOpen(String weekdays, String weekend, Calendar now) {
        int day = now.get(Calendar.DAY_OF_WEEK);
        String schedule = (day == Calendar.SATURDAY || day == Calendar.SUNDAY) ? weekend : weekdays;
        if (schedule == null) return false;
        String normalized = schedule.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty() || normalized.contains("closed")) return false;
        if (normalized.contains("24 hour") || normalized.contains("24-hour")
                || normalized.contains("24/7") || normalized.contains("always open")) return true;

        Matcher matcher = TIME.matcher(schedule);
        if (!matcher.find()) return false;
        int start = minutes(matcher);
        if (!matcher.find()) return false;
        int end = minutes(matcher);
        if (start < 0 || end < 0) return false;
        int current = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        return start <= end ? current >= start && current < end : current >= start || current < end;
    }

    private static int minutes(Matcher matcher) {
        int hour = Integer.parseInt(matcher.group(1));
        int minute = matcher.group(2) == null ? 0 : Integer.parseInt(matcher.group(2));
        String meridiem = matcher.group(3);
        if (meridiem != null) {
            boolean pm = meridiem.toLowerCase(Locale.ROOT).startsWith("p");
            hour %= 12;
            if (pm) hour += 12;
        }
        if (hour > 23 || minute > 59) return -1;
        return hour * 60 + minute;
    }
}
