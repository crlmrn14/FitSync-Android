package com.example.fitsync.notify;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.example.fitsync.R;
import com.example.fitsync.data.model.AppNotification;
import com.example.fitsync.ui.equipment.EquipmentDetailActivity;
import com.example.fitsync.ui.home.MemberMainActivity;

/**
 * Shows phone notifications for push messages and owns the notification channels.
 * Channels let the member silence a whole group in Android settings; important account messages
 * have their own channel, separate from optional reminders and promotions.
 */
public final class NotificationHelper {

    // "_v2": Android never lets an app raise the importance of an existing channel, so the pop-up (high importance)
    // channels get new IDs and the first versions are deleted. MUST match notif_channel() in the website's notify.php.
    public static final String CHANNEL_ACCOUNT = "fs_account_v2";
    public static final String CHANNEL_REMINDERS = "fs_reminders_v2";
    public static final String CHANNEL_ANNOUNCEMENTS = "fs_announcements_v2";
    public static final String CHANNEL_PROMOTIONS = "fs_promotions_v2";
    private static final String[] OLD_CHANNELS = {"fs_account", "fs_reminders", "fs_announcements", "fs_promotions"};

    /** Extras on the intent that opens MemberMainActivity from a notification. */
    public static final String EXTRA_TARGET = "com.example.fitsync.notify.TARGET";
    public static final String EXTRA_NOTIFICATION_ID = "com.example.fitsync.notify.NID";

    private NotificationHelper() { }

    /**
     * Creates the channels (safe to call again; FitSyncApp calls it at every start). Android 8+ only.
     * All are HIGH importance: the notification pops up at the top of the screen with sound, and stays in the
     * notification bar. Members can still lower any group in Android Settings > Apps > FitSync > Notifications.
     */
    public static void createChannels(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) return;
        for (String old : OLD_CHANNELS) manager.deleteNotificationChannel(old);
        manager.createNotificationChannel(channel(CHANNEL_ACCOUNT, context.getString(R.string.notif_channel_account)));
        manager.createNotificationChannel(channel(CHANNEL_REMINDERS, context.getString(R.string.notif_channel_reminders)));
        manager.createNotificationChannel(channel(CHANNEL_ANNOUNCEMENTS, context.getString(R.string.notif_channel_announcements)));
        manager.createNotificationChannel(channel(CHANNEL_PROMOTIONS, context.getString(R.string.notif_channel_promotions)));
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.O)
    private static NotificationChannel channel(String id, String name) {
        NotificationChannel c = new NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH);
        c.enableVibration(true);
        c.enableLights(true);
        c.setShowBadge(true);   // dot on the app icon
        c.setLockscreenVisibility(android.app.Notification.VISIBILITY_PRIVATE);
        return c;
    }

    /** Equipment notices: kind and target "equipment", inbox id "e-<equipment id>-<time>" (website includes/equipment.php). */
    public static final String KIND_EQUIPMENT = "equipment";
    private static final String EQUIPMENT_ID_PREFIX = "e-";

    static String channelFor(String kind) {
        if (kind == null) return CHANNEL_ANNOUNCEMENTS;
        if (KIND_EQUIPMENT.equals(kind)) return CHANNEL_REMINDERS;   // same channel the website uses for them
        switch (kind) {
            case AppNotification.KIND_ACCOUNT: return CHANNEL_ACCOUNT;
            case AppNotification.KIND_VISIT: return CHANNEL_REMINDERS;
            case AppNotification.KIND_PROMOTION:
            case AppNotification.KIND_CROWD:
            case AppNotification.KIND_WORKOUT: return CHANNEL_PROMOTIONS;
            default: return CHANNEL_ANNOUNCEMENTS;
        }
    }

    /** True when the phone allows this app to show notifications (Android 13 permission + app switch). */
    public static boolean canPost(Context context) {
        if (Build.VERSION.SDK_INT >= 33
                && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled();
    }

    /** Intent that opens the app's notification settings page in Android Settings. */
    public static Intent systemSettingsIntent(Context context) {
        Intent intent;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.getPackageName());
        } else {
            intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.getPackageName(), null));
        }
        return intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    /** Intent that opens the right screen for a notification (handled by MemberMainActivity). */
    public static Intent openIntent(Context context, String target, String notificationId) {
        // Equipment: straight to that machine's details (its id is inside the inbox id)
        String equipmentId = equipmentIdOf(target, notificationId);
        if (equipmentId != null) {
            return EquipmentDetailActivity.intent(context, equipmentId)
                    .putExtra(EXTRA_NOTIFICATION_ID, notificationId)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                            | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        }
        Intent intent = new Intent(context, MemberMainActivity.class);
        intent.putExtra(EXTRA_TARGET, target == null ? AppNotification.TARGET_NONE : target);
        intent.putExtra(EXTRA_NOTIFICATION_ID, notificationId);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return intent;
    }

    /**
     * The equipment id of an equipment notification, or null. The website names these inbox items
     * "e-" + equipment id + "-" + updatedAt, so the id is between the prefix and the last dash.
     */
    @androidx.annotation.Nullable
    static String equipmentIdOf(String target, String notificationId) {
        if (notificationId == null || !notificationId.startsWith(EQUIPMENT_ID_PREFIX)) return null;
        if (target != null && !KIND_EQUIPMENT.equals(target) && !AppNotification.TARGET_NONE.equals(target)) return null;
        String rest = notificationId.substring(EQUIPMENT_ID_PREFIX.length());
        int dash = rest.lastIndexOf('-');
        if (dash <= 0) return null;
        String id = rest.substring(0, dash);
        return id.matches("[A-Za-z0-9_\\-]{1,40}") ? id : null;
    }

    /**
     * Shows one notification. The Android notification id comes from the inbox id, so if the same
     * message arrives twice (a retried delivery) it replaces the first instead of showing a duplicate.
     */
    @SuppressLint("MissingPermission")   // checked by canPost() above the call; SecurityException is caught too
    public static void show(Context context, String notificationId, String title, String body,
                            String kind, String target) {
        if (!canPost(context)) return;   // permission off: the item is still in the in-app notification center
        createChannels(context);
        // Same tag as the server's push (tag = inbox id), so a message delivered twice replaces itself
        String key = notificationId == null || notificationId.isEmpty() ? title + "|" + body : notificationId;
        int androidId = key.hashCode();

        PendingIntent tap = PendingIntent.getActivity(context, androidId,
                openIntent(context, target, notificationId),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, channelFor(kind))
                .setSmallIcon(R.drawable.ic_bell)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setContentIntent(tap)
                .setColor(ContextCompat.getColor(context, R.color.fs_yellow))
                .setDefaults(NotificationCompat.DEFAULT_ALL)              // sound + vibration (Android 7 and older)
                .setPriority(NotificationCompat.PRIORITY_HIGH)            // heads-up pop-up on Android 7 and older
                .setCategory(AppNotification.KIND_VISIT.equals(kind)
                        ? NotificationCompat.CATEGORY_REMINDER : NotificationCompat.CATEGORY_MESSAGE)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE);
        try {
            NotificationManagerCompat.from(context).notify(key, 0, builder.build());
            markShown(context, key);
        } catch (SecurityException ignored) {
            // permission was revoked between the check and the call; the inbox still has it
        }
    }

    // ------------------------------------------------------------------ "already shown" record
    // The same message can reach this phone three ways: an FCM push, the in-app inbox watcher, and a reminder
    // alarm scheduled on the phone. All use the inbox id as the key (the server's id), so each is shown only once.

    private static final String SHOWN_PREFS = "fs_notif_shown";
    private static final long SHOWN_KEEP_MS = 30L * 86400000L;   // forget ids after 30 days

    /** True if this phone already showed the notification, or it is in the notification bar right now. */
    public static boolean alreadyShown(Context context, String notificationId) {
        if (notificationId == null || notificationId.isEmpty()) return false;
        if (isInNotificationBar(context, notificationId)) return true;
        return context.getSharedPreferences(SHOWN_PREFS, Context.MODE_PRIVATE).contains(notificationId);
    }

    /** Records that this id needs no more showing (shown here, or delivered by the website's push). */
    public static void markShown(Context context, String key) {
        android.content.SharedPreferences prefs = context.getSharedPreferences(SHOWN_PREFS, Context.MODE_PRIVATE);
        android.content.SharedPreferences.Editor editor = prefs.edit();
        long now = System.currentTimeMillis();
        for (java.util.Map.Entry<String, ?> e : prefs.getAll().entrySet()) {   // tidy up old ids
            if (!(e.getValue() instanceof Long) || now - (Long) e.getValue() > SHOWN_KEEP_MS) editor.remove(e.getKey());
        }
        editor.putLong(key, now).apply();
    }

    /** A push that Android displayed by itself (app in background) uses the inbox id as its tag. */
    private static boolean isInNotificationBar(Context context, String tag) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) return false;
        try {
            for (android.service.notification.StatusBarNotification sbn : manager.getActiveNotifications()) {
                if (tag.equals(sbn.getTag())) return true;
            }
        } catch (RuntimeException ignored) {
            // some phones throw here; fall back to the saved record
        }
        return false;
    }

    /** Logout: forget which notifications were shown (the next account starts clean). */
    public static void clearShown(Context context) {
        context.getSharedPreferences(SHOWN_PREFS, Context.MODE_PRIVATE).edit().clear().apply();
    }
}
