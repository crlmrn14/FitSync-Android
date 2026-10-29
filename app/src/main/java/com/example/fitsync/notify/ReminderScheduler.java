package com.example.fitsync.notify;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.util.Log;

import com.example.fitsync.data.model.AppNotification;
import com.google.firebase.firestore.DocumentSnapshot;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/**
 * Membership reminders scheduled ON THE PHONE with Android alarms, so they arrive even when the app is
 * closed and the admin website's PC is off. They mirror the website's reminder job (includes/notify.php,
 * notif_run_schedule) exactly: same rules, same wording and the SAME notification IDs
 * (m-exp7-, m-exp3-, m-expired-). If the website already sent one, the phone sees that ID and
 * stays quiet, so a reminder never shows twice.
 *
 * The planned list is saved in SharedPreferences so BootReceiver can set the alarms again after a restart.
 */
public final class ReminderScheduler {

    private static final String TAG = "FitSyncReminders";
    private static final String PREFS = "fs_reminders";
    private static final String KEY_LIST = "list";
    private static final String KEY_UID = "uid";

    static final String ACTION_REMIND = "com.example.fitsync.notify.REMIND";
    static final String EXTRA_JSON = "com.example.fitsync.notify.REMINDER";

    // Same rules as notify.php
    private static final String GYM_TIMEZONE = "Asia/Manila";
    private static final long HOUR = 60 * 60_000L;
    private static final long DAY = 24 * HOUR;
    /** Membership reminders go out at 9:00 AM gym time (the website sends at its first run of that day). */
    private static final int MEMBERSHIP_HOUR = 9;

    static final String TYPE_EXP7 = "exp7";
    static final String TYPE_EXP3 = "exp3";
    static final String TYPE_EXPIRED = "expired";

    private ReminderScheduler() { }

    /** Re-plans membership reminders from the member's current user data. */
    static void sync(Context context, String uid, DocumentSnapshot user) {
        List<JSONObject> wanted = new ArrayList<>();
        long now = System.currentTimeMillis();

        boolean member = isMember(user);
        // ---- membership expiry: 7 days, 3 days (or "ends today"), and after it expired
        String exp = text(user, "membershipExp");
        String account = text(user, "accountStatus");
        long expStart = dayStart(exp);   // 00:00 of the expiry day, gym time; -1 if invalid
        if (member && expStart > 0 && (account == null || "active".equals(account))) {
            String plan = text(user, "membershipType");
            plan = plan == null || plan.trim().isEmpty() ? "membership" : plan.trim();
            long nine = MEMBERSHIP_HOUR * HOUR;
            // exp7: days left 4..7  -> from 7 days before until the end of the day 4 days before
            add(wanted, reminder(TYPE_EXP7, "m-exp7-" + exp, expStart - 7 * DAY + nine,
                    expStart - 3 * DAY, exp, plan), now);
            // exp3: days left 0..3  -> from 3 days before until the end of the expiry day
            add(wanted, reminder(TYPE_EXP3, "m-exp3-" + exp, expStart - 3 * DAY + nine,
                    expStart + DAY, exp, plan), now);
            // expired: 1..3 days after
            add(wanted, reminder(TYPE_EXPIRED, "m-expired-" + exp, expStart + DAY + nine,
                    expStart + 4 * DAY, exp, plan), now);
        }

        for (JSONObject r : wanted) {
            try {
                r.put("uid", uid);   // the receiver ignores reminders of another account
            } catch (JSONException ignored) { }
        }
        apply(context, uid, wanted);
    }

    /** After a restart (alarms are wiped by Android): set the saved ones again. */
    static void restore(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        List<JSONObject> saved = load(prefs);
        List<JSONObject> keep = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (JSONObject r : saved) add(keep, r, now);
        apply(context, prefs.getString(KEY_UID, null), keep);
    }

    /** Logout: cancel every reminder of this phone. */
    public static void clearAll(Context context) {
        apply(context, null, new ArrayList<>());
    }

    // ------------------------------------------------------------------ alarms

    private static void apply(Context context, String uid, List<JSONObject> wanted) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Map<String, JSONObject> next = new HashMap<>();
        for (JSONObject r : wanted) {
            String id = r.optString("id");
            if (NotificationHelper.alreadyShown(context, id)) continue;   // done: shown, or the website sent it
            next.put(id, r);
        }

        // Cancel alarms that are no longer wanted (visit cancelled or moved, membership renewed, logout)
        Set<String> previous = new HashSet<>();
        for (JSONObject r : load(prefs)) previous.add(r.optString("id"));
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        if (alarms == null) return;
        for (String id : previous) {
            if (!next.containsKey(id)) {
                PendingIntent old = pendingIntent(context, id, null, PendingIntent.FLAG_NO_CREATE);
                if (old != null) {
                    alarms.cancel(old);
                    old.cancel();
                }
            }
        }
        // (Re)set the wanted ones; FLAG_UPDATE_CURRENT replaces an alarm with the same id
        JSONArray store = new JSONArray();
        for (JSONObject r : next.values()) {
            PendingIntent pi = pendingIntent(context, r.optString("id"), r, PendingIntent.FLAG_UPDATE_CURRENT);
            if (pi == null) continue;
            setAlarm(alarms, r.optLong("fireAt"), pi);
            store.put(r);
        }
        prefs.edit().putString(KEY_LIST, store.toString()).putString(KEY_UID, uid).apply();
        Log.i(TAG, "reminders planned: " + store.length());
    }

    private static PendingIntent pendingIntent(Context context, String id, JSONObject r, int flag) {
        Intent intent = new Intent(context, ReminderReceiver.class)
                .setAction(ACTION_REMIND)
                .setData(Uri.parse("fitsync://reminder/" + Uri.encode(id)));   // one alarm per reminder id
        if (r != null) intent.putExtra(EXTRA_JSON, r.toString());
        return PendingIntent.getBroadcast(context, 0, intent, flag | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Exact when Android allows it; otherwise a normal alarm (may be a few minutes late in battery saver). */
    private static void setAlarm(AlarmManager alarms, long at, PendingIntent pi) {
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            } else {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            }
        } catch (SecurityException e) {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        }
    }

    // ------------------------------------------------------------------ building reminders

    /**
     * fireAt   when the phone should show it
     * deadline after this it is too late (skipped); if fireAt already passed but the deadline has not
     *          (e.g. after a restart or the app was installed late), it fires right away
     */
    private static JSONObject reminder(String type, String id, long fireAt, long deadline,
                                       String exp, String plan) {
        JSONObject r = new JSONObject();
        try {
            r.put("type", type);
            r.put("id", id.replaceAll("[^A-Za-z0-9_\\-]", "_"));   // same cleanup as the website
            r.put("fireAt", fireAt);
            r.put("deadline", deadline);
            if (exp != null) r.put("exp", exp);
            if (plan != null) r.put("plan", plan);
        } catch (JSONException ignored) {
            // cannot happen with these values
        }
        return r;
    }

    private static void add(List<JSONObject> out, JSONObject r, long now) {
        long deadline = r.optLong("deadline");
        if (now >= deadline) return;   // too late
        if (r.optLong("fireAt") < now) {
            try {
                r.put("fireAt", now + 30_000L);   // missed while off: show it soon
            } catch (JSONException ignored) { }
        }
        out.add(r);
    }

    private static List<JSONObject> load(SharedPreferences prefs) {
        List<JSONObject> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs.getString(KEY_LIST, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject r = arr.optJSONObject(i);
                if (r != null) out.add(r);
            }
        } catch (JSONException ignored) { }
        return out;
    }

    // ------------------------------------------------------------------ text (same wording as notify.php)

    /** Title and body for a reminder at the moment it fires, or null if it no longer applies. */
    static String[] textFor(JSONObject r) {
        String type = r.optString("type");
        String exp = r.optString("exp");
        String plan = r.optString("plan", "membership");
        int d = com.example.fitsync.util.Membership.daysUntil(exp);
        if (d == Integer.MIN_VALUE) return null;
        String when = expWhen(exp);
        if (TYPE_EXP7.equals(type) && d >= 4 && d <= 7) {
            return new String[]{"Membership expires in " + d + " days",
                    "Your " + plan + " ends on " + when + ". Renew in the app or at the front desk to keep training without a break."};
        }
        if (TYPE_EXP3.equals(type) && d >= 0 && d <= 3) {
            return new String[]{d == 0 ? "Membership ends today" : "Membership expires in " + d + " day" + (d == 1 ? "" : "s"),
                    "Your " + plan + " ends on " + when + ". Renew now so your QR keeps working at the entrance."};
        }
        if (TYPE_EXPIRED.equals(type) && d < 0 && d >= -3) {
            return new String[]{"Membership expired",
                    "Your " + plan + " expired on " + when + ". Your QR will not open the gym until you renew."};
        }
        return null;
    }

    static String kindFor(JSONObject r) {
        String type = r.optString("type");
        return AppNotification.KIND_ACCOUNT;
    }

    static String targetFor(JSONObject r) {
        return AppNotification.TARGET_HOME;
    }

    /** "Nov 2, 2026", like fmt_date($exp, 'M j, Y'). */
    private static String expWhen(String exp) {
        long start = dayStart(exp);
        if (start < 0) return exp;
        SimpleDateFormat f = new SimpleDateFormat("MMM d, yyyy", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone(GYM_TIMEZONE));
        return f.format(new java.util.Date(start));
    }

    // ------------------------------------------------------------------ helpers

    private static long dayStart(String date) {
        if (date == null || !date.trim().matches("\\d{4}-\\d{2}-\\d{2}")) return -1;
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone(GYM_TIMEZONE));
        f.setLenient(false);
        try {
            return f.parse(date.trim()).getTime();
        } catch (ParseException e) {
            return -1;
        }
    }

    /** The website only reminds members (staff/admin accounts are skipped). Missing role = member. */
    private static boolean isMember(DocumentSnapshot user) {
        String role = text(user, "role");
        return role == null || "member".equals(role);
    }

    /** A text field, or null if missing or not text (getString() would throw on a number or date). */
    private static String text(DocumentSnapshot doc, String field) {
        Object v = doc.get(field);
        return v instanceof String ? (String) v : null;
    }

}
