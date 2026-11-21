package com.example.fitsync.util;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Pattern;

/**
 * Small date helpers.
 *
 * The birthdate is typed / picked as "MM/dd/yyyy" but saved in Firestore as "yyyy-MM-dd"
 * (that format sorts correctly and is easy to read on the admin website).
 * Birthdates are handled in UTC so the calendar picker never shifts the day.
 */
public class DateHelper {

    private static final Pattern TYPED_DATE = Pattern.compile("^\\d{2}/\\d{2}/\\d{4}$");

    private static SimpleDateFormat utcFormat(String pattern) {
        SimpleDateFormat format = new SimpleDateFormat(pattern, Locale.US);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        format.setLenient(false); // reject things like 02/31/2000
        return format;
    }

    /** "03/15/2002" -> "2002-03-15". Returns null if invalid, in the future, or before 1900. */
    public static String displayToIso(String text) {
        Date date = parseDisplay(text);
        return date == null ? null : utcFormat("yyyy-MM-dd").format(date);
    }

    /** True when the typed birthdate is valid and the person is at least 18 years old today (UTC). */
    public static boolean isAtLeast18(String text) {
        Date birthdate = parseDisplay(text);
        if (birthdate == null) return false;

        Calendar cutoff = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        cutoff.add(Calendar.YEAR, -18);
        return !birthdate.after(cutoff.getTime());
    }

    /** "03/15/2002" -> UTC milliseconds (for the calendar picker). Null if invalid. */
    public static Long displayToMillis(String text) {
        Date date = parseDisplay(text);
        return date == null ? null : date.getTime();
    }

    /** UTC milliseconds from the calendar picker -> "03/15/2002". */
    public static String millisToDisplay(long utcMillis) {
        return utcFormat("MM/dd/yyyy").format(new Date(utcMillis));
    }

    /** "2002-03-15" -> "March 15, 2002" (for the profile page). Returns the input if it can't be read. */
    public static String isoToReadable(String iso) {
        if (iso == null || iso.isEmpty()) return "";
        try {
            Date date = utcFormat("yyyy-MM-dd").parse(iso);
            return date == null ? iso : utcFormat("MMMM d, yyyy").format(date);
        } catch (ParseException e) {
            return iso;
        }
    }

    /** createdAt milliseconds -> "Joined October, 2026". Empty if unknown. */
    public static String joinedText(long createdAtMillis) {
        if (createdAtMillis <= 0) return "";
        SimpleDateFormat format = new SimpleDateFormat("MMMM, yyyy", Locale.ENGLISH);
        return "Joined " + format.format(new Date(createdAtMillis));
    }

    private static Date parseDisplay(String text) {
        if (text == null) return null;
        String trimmed = text.trim();
        if (!TYPED_DATE.matcher(trimmed).matches()) return null;
        try {
            Date date = utcFormat("MM/dd/yyyy").parse(trimmed);
            if (date == null || date.after(new Date())) return null; // no future birthdates
            Calendar calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
            calendar.setTime(date);
            if (calendar.get(Calendar.YEAR) < 1900) return null;
            return date;
        } catch (ParseException e) {
            return null;
        }
    }
}
