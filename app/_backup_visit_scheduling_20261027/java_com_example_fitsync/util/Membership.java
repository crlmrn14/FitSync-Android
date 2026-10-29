package com.example.fitsync.util;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Pattern;

/**
 * Membership rules, copied from the admin website (includes/bootstrap.php -> process_scan()):
 *   account must be "active", membershipExp must exist, and membershipExp must not be before today.
 * "Today" uses the website's timezone (Asia/Manila), so the app and the scanner never disagree.
 */
public final class Membership {

    public enum Status { ACTIVE, NO_PLAN, EXPIRED, INACTIVE }

    /** Same timezone as 'timezone' in the admin site's config.php. */
    private static final String GYM_TIMEZONE = "Asia/Manila";
    private static final Pattern DATE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");
    /** Same pattern as valid_member_id() on the website. */
    private static final Pattern MEMBER_ID = Pattern.compile("^FS-([A-Z0-9]{8}|\\d{4}-\\d{3,6})$");

    private Membership() { }

    public static Status statusOf(String accountStatus, String membershipExp) {
        return statusOf(accountStatus, membershipExp, todayInGymTimezone());
    }

    /** today = "yyyy-MM-dd". Split out so it can be tested. */
    public static Status statusOf(String accountStatus, String membershipExp, String today) {
        String account = accountStatus == null ? "active" : accountStatus;   // website default
        if (!"active".equals(account)) return Status.INACTIVE;
        String exp = membershipExp == null ? "" : membershipExp.trim();
        if (!DATE.matcher(exp).matches()) return Status.NO_PLAN;
        return exp.compareTo(today) < 0 ? Status.EXPIRED : Status.ACTIVE;   // expiry day itself is still valid
    }

    /**
     * The ID the website's scanner looks up: users/{uid}.memberId, or "FS-" + first 8 characters
     * of the uid if the field is missing (the website uses the same fallback).
     * Returns null if the result is not a valid member ID.
     */
    public static String memberIdFor(String storedMemberId, String uid) {
        String id = storedMemberId == null ? "" : storedMemberId.trim();
        if (id.isEmpty() && uid != null && uid.length() >= 8) {
            id = "FS-" + uid.substring(0, 8);
        }
        id = id.toUpperCase(Locale.ROOT);
        return MEMBER_ID.matcher(id).matches() ? id : null;
    }

    /** Same window as the admin website's "Expiring in 7 days" (index.php / notices.php). */
    public static final int EXPIRING_SOON_DAYS = 7;

    /**
     * Whole days from today (gym timezone) until membershipExp; 0 = ends today, negative = already expired.
     * Returns Integer.MIN_VALUE if the date is not a valid yyyy-MM-dd.
     */
    public static int daysUntil(String membershipExp) {
        String exp = membershipExp == null ? "" : membershipExp.trim();
        if (!DATE.matcher(exp).matches()) return Integer.MIN_VALUE;
        try {
            SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            format.setTimeZone(TimeZone.getTimeZone(GYM_TIMEZONE));
            long end = format.parse(exp).getTime();
            long start = format.parse(todayInGymTimezone()).getTime();
            return (int) Math.round((end - start) / 86400000.0);
        } catch (java.text.ParseException e) {
            return Integer.MIN_VALUE;
        }
    }

    /** True for an ACTIVE membership that ends within EXPIRING_SOON_DAYS days. */
    public static boolean isExpiringSoon(String membershipExp) {
        int days = daysUntil(membershipExp);
        return days != Integer.MIN_VALUE && days >= 0 && days <= EXPIRING_SOON_DAYS;
    }

    /**
     * Optional users/{uid}.membershipRequestStatus. Any value starting with "pending"
     * (e.g. "pending", "pending_payment") means a purchase is waiting for payment verification.
     * It never makes a membership active: only membershipExp (set by the admin) does that.
     */
    public static boolean isRequestPending(String membershipRequestStatus) {
        return membershipRequestStatus != null
                && membershipRequestStatus.trim().toLowerCase(Locale.ROOT).startsWith("pending");
    }

    /**
     * Estimates the new expiry date for a pending purchase. The base date is the later of the
     * current expiry and today in the gym timezone, then the plan duration is added.
     */
    public static String estimateNewExpiry(String currentExp, int days) {
        String today = todayInGymTimezone();
        String exp = currentExp == null ? "" : currentExp.trim();
        String base = DATE.matcher(exp).matches() && exp.compareTo(today) > 0 ? exp : today;
        try {
            SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            format.setTimeZone(TimeZone.getTimeZone(GYM_TIMEZONE));
            Calendar calendar = Calendar.getInstance(TimeZone.getTimeZone(GYM_TIMEZONE), Locale.US);
            calendar.setTime(format.parse(base));
            calendar.add(Calendar.DAY_OF_MONTH, Math.max(days, 0));
            return format.format(calendar.getTime());
        } catch (java.text.ParseException e) {
            return today;
        }
    }

    /** Today as "yyyy-MM-dd" in the gym timezone (Asia/Manila), same day the admin website uses. */
    public static String todayInGymTimezone() {
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        format.setTimeZone(TimeZone.getTimeZone(GYM_TIMEZONE));
        return format.format(new Date());
    }
}
