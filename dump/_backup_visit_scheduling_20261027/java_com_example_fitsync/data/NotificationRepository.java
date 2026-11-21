package com.example.fitsync.data;

import android.util.Log;

import androidx.annotation.Nullable;

import com.example.fitsync.data.model.AppNotification;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.firestore.WriteBatch;
import com.google.firebase.messaging.FirebaseMessaging;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The ONLY class that talks to Firebase for notifications.
 *
 *   notifications/{uid}/items/{id}   the inbox (written by the admin server; the app can only mark items read)
 *   pushTokens/{token}               this phone's push token -> uid (so the server knows where to send)
 *   users/{uid}.notifPrefs           optional notification switches (missing = on)
 *
 * The app never sends notifications. Reminders, payment updates and announcements are created by the
 * admin website / its scheduled job, which hold the server credentials.
 */
public class NotificationRepository {

    private static final String TAG = "FitSyncNotif";

    /** Newest items shown in the notification center. */
    public static final int PAGE_SIZE = 100;
    /** The badge shows "99+" above this. */
    public static final int BADGE_MAX = 99;

    // users/{uid}.notifPrefs keys (same names as the website's includes/notify.php)
    public static final String PREF_VISIT_REMINDERS = "visitReminders";
    public static final String PREF_CROWD_ALERTS = "crowdAlerts";
    public static final String PREF_PROMOTIONS = "promotions";
    public static final String PREF_WORKOUT_REMINDERS = "workoutReminders";
    public static final String[] PREF_KEYS = {
            PREF_VISIT_REMINDERS, PREF_CROWD_ALERTS, PREF_PROMOTIONS, PREF_WORKOUT_REMINDERS
    };

    public interface ListCallback {
        void onChanged(List<AppNotification> items);
        void onError(String message);
    }

    public interface CountCallback {
        void onChanged(int unread);
    }

    public interface PrefsCallback {
        void onLoaded(Map<String, Boolean> prefs);
        void onError(String message);
    }

    public interface ResultCallback {
        void onSuccess();
        void onError(String message);
    }

    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final FirebaseFirestore db = FirebaseFirestore.getInstance();

    @Nullable
    private String uid() {
        FirebaseUser user = auth.getCurrentUser();
        return user == null ? null : user.getUid();
    }

    private CollectionReference itemsOf(String uid) {
        return db.collection("notifications").document(uid).collection("items");
    }

    /** Live list, newest first. Returns null when nobody is signed in. Remove the registration when done. */
    @Nullable
    public ListenerRegistration listen(ListCallback callback) {
        String uid = uid();
        if (uid == null) {
            callback.onError("Not logged in.");
            return null;
        }
        return itemsOf(uid).orderBy("createdAt", Query.Direction.DESCENDING).limit(PAGE_SIZE)
                .addSnapshotListener((snapshot, e) -> {
                    if (e != null || snapshot == null) {
                        Log.w(TAG, "inbox listener stopped", e);
                        callback.onError("Could not load notifications. Check your connection.");
                        return;
                    }
                    List<AppNotification> out = new ArrayList<>();
                    for (QueryDocumentSnapshot doc : snapshot) {
                        try {
                            AppNotification n = doc.toObject(AppNotification.class);
                            if (n.getTitle() == null && n.getBody() == null) continue;   // broken / foreign data
                            out.add(n);
                        } catch (RuntimeException bad) {
                            Log.w(TAG, "skipped unreadable notification " + doc.getId(), bad);
                        }
                    }
                    callback.onChanged(out);
                });
    }

    /** Live unread count for the bell badge (one equality filter, so no index is needed). */
    @Nullable
    public ListenerRegistration listenUnread(CountCallback callback) {
        String uid = uid();
        if (uid == null) {
            callback.onChanged(0);
            return null;
        }
        return itemsOf(uid).whereEqualTo("read", false).limit(BADGE_MAX + 1)
                .addSnapshotListener((snapshot, e) -> {
                    if (e != null || snapshot == null) {
                        Log.w(TAG, "unread listener stopped", e);
                        return;   // keep the last count; the list screen reports errors
                    }
                    callback.onChanged(snapshot.size());
                });
    }

    /** Marks one item read (the rules allow only read + readAt to change). */
    public void markRead(@Nullable String id) {
        String uid = uid();
        if (uid == null || id == null || id.isEmpty()) return;
        Map<String, Object> changes = new HashMap<>();
        changes.put("read", true);
        changes.put("readAt", System.currentTimeMillis());
        itemsOf(uid).document(id).update(changes)
                .addOnFailureListener(e -> Log.w(TAG, "markRead failed for " + id, e));
    }

    /** "Mark all as read": every unread item, in batches of up to 400 writes. */
    public void markAllRead(ResultCallback callback) {
        String uid = uid();
        if (uid == null) {
            callback.onError("Not logged in.");
            return;
        }
        itemsOf(uid).whereEqualTo("read", false).limit(400).get()
                .addOnSuccessListener(snapshot -> {
                    if (snapshot.isEmpty()) {
                        callback.onSuccess();
                        return;
                    }
                    WriteBatch batch = db.batch();
                    long now = System.currentTimeMillis();
                    for (DocumentSnapshot doc : snapshot.getDocuments()) {
                        Map<String, Object> changes = new HashMap<>();
                        changes.put("read", true);
                        changes.put("readAt", now);
                        batch.update(doc.getReference(), changes);
                    }
                    boolean more = snapshot.size() >= 400;
                    batch.commit()
                            .addOnSuccessListener(unused -> {
                                if (more) markAllRead(callback);   // very large inbox: next batch
                                else callback.onSuccess();
                            })
                            .addOnFailureListener(e -> callback.onError("Could not update notifications. Please try again."));
                })
                .addOnFailureListener(e -> callback.onError("Could not update notifications. Check your connection."));
    }

    // ------------------------------------------------------------------ preferences

    /** Reads users/{uid}.notifPrefs. Missing switches are reported as true (on). */
    public void loadPrefs(PrefsCallback callback) {
        String uid = uid();
        if (uid == null) {
            callback.onError("Not logged in.");
            return;
        }
        db.collection("users").document(uid).get()
                .addOnSuccessListener(snapshot -> {
                    Map<String, Boolean> out = new HashMap<>();
                    Object raw = snapshot.get("notifPrefs");
                    Map<?, ?> stored = raw instanceof Map ? (Map<?, ?>) raw : new HashMap<>();
                    for (String key : PREF_KEYS) {
                        out.put(key, !Boolean.FALSE.equals(stored.get(key)));
                    }
                    callback.onLoaded(out);
                })
                .addOnFailureListener(e -> callback.onError("Could not load your notification settings."));
    }

    /** Saves one switch as users/{uid}.notifPrefs.{key}. Only the four optional keys are accepted (also by the rules). */
    public void savePref(String key, boolean enabled, ResultCallback callback) {
        String uid = uid();
        boolean known = false;
        for (String k : PREF_KEYS) known |= k.equals(key);
        if (uid == null || !known) {
            callback.onError("Could not save that setting.");
            return;
        }
        Map<String, Object> changes = new HashMap<>();
        changes.put("notifPrefs." + key, enabled);
        changes.put("updatedAt", System.currentTimeMillis());
        db.collection("users").document(uid).update(changes)
                .addOnSuccessListener(unused -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError("Could not save that setting. Check your connection."));
    }

    // ------------------------------------------------------------------ push token (this phone)

    /** After login / on every app start: make sure the server knows this phone's current push token. */
    public static void registerDevice() {
        registerDevice(null);
    }

    /**
     * Same, and reports the result (the notification center shows the reason when this phone cannot be registered,
     * because without a saved token the server has nowhere to send phone notifications).
     */
    public static void registerDevice(@Nullable ResultCallback callback) {
        if (FirebaseAuth.getInstance().getCurrentUser() == null) {
            if (callback != null) callback.onError("Not logged in.");
            return;
        }
        FirebaseMessaging.getInstance().getToken()
                .addOnSuccessListener(token -> saveToken(token, callback))
                .addOnFailureListener(e -> {
                    Log.w(TAG, "no push token", e);
                    if (callback != null) callback.onError("Firebase did not give this phone a push token: " + describe(e)
                            + ". Check that Google Play services is installed and up to date, and that the Android API key"
                            + " allows the Firebase Installations API and FCM Registration API.");
                });
    }

    /** pushTokens/{token} = {uid, platform, updatedAt}. Called by registerDevice() and by the messaging service. */
    public static void saveToken(@Nullable String token) {
        saveToken(token, null);
    }

    private static void saveToken(@Nullable String token, @Nullable ResultCallback callback) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || token == null || token.isEmpty() || token.contains("/")) {
            if (callback != null) callback.onError(user == null ? "Not logged in." : "Firebase returned an empty push token.");
            return;
        }
        Map<String, Object> doc = new HashMap<>();
        doc.put("uid", user.getUid());
        doc.put("platform", "android");
        doc.put("updatedAt", System.currentTimeMillis());
        FirebaseFirestore.getInstance().collection("pushTokens").document(token).set(doc)
                .addOnSuccessListener(unused -> {
                    Log.i(TAG, "push token saved for this phone");
                    if (callback != null) callback.onSuccess();
                })
                .addOnFailureListener(e -> {
                    Log.w(TAG, "could not save the push token", e);
                    if (callback != null) callback.onError("Could not save this phone in Firestore: " + describe(e)
                            + ". If it says PERMISSION_DENIED, publish the new Firestore rules.");
                });
    }

    private static String describe(Exception e) {
        Throwable t = e;
        while (t.getCause() != null && t.getCause() != t) t = t.getCause();   // the root cause has the useful text
        String m = t.getMessage() != null ? t.getMessage() : e.getMessage();
        return m == null ? e.getClass().getSimpleName() : m;
    }

    /**
     * Logout: forget this phone. The Firestore delete is attempted while still signed in, and the token itself
     * is deleted at Firebase, so even if the delete does not reach the server, nothing more is delivered here
     * (the server removes tokens Firebase reports as unregistered).
     */
    public static void unregisterDevice() {
        FirebaseMessaging messaging = FirebaseMessaging.getInstance();
        messaging.getToken().addOnSuccessListener(token -> {
            if (token != null && !token.isEmpty() && !token.contains("/")
                    && FirebaseAuth.getInstance().getCurrentUser() != null) {
                FirebaseFirestore.getInstance().collection("pushTokens").document(token).delete();
            }
            messaging.deleteToken();
        });
    }
}
