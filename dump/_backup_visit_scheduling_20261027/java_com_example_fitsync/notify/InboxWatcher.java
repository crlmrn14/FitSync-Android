package com.example.fitsync.notify;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.example.fitsync.data.model.AppNotification;
import com.example.fitsync.data.model.Visit;
import com.google.firebase.firestore.DocumentChange;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QuerySnapshot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * On-device notifications (no server needed), started by FitSyncApp when a member is signed in.
 *
 * 1. Listens to the member's inbox (notifications/{uid}/items). When a NEW item arrives, it waits a few seconds
 *    for the FCM push; if the push did not show it (website could not reach FCM, no token, phone blocks FCM),
 *    the app puts it in the notification bar itself.
 * 2. Listens to the member's visits and users/{uid} and keeps the phone's own reminder alarms up to date
 *    (ReminderScheduler), so visit and membership reminders work even when the website's PC is off.
 *
 * Works while Android keeps the app process alive (open, or for a while in the background). The reminder alarms
 * themselves work even when the app is closed.
 */
public final class InboxWatcher {

    private static final String TAG = "FitSyncWatcher";
    /** How long to give the FCM push before the app shows the item itself. */
    private static final long PUSH_GRACE_MS = 10_000L;
    /** Items older than this when the watcher starts are not shown (no flood of old unread items). */
    private static final long START_WINDOW_MS = 2 * 60_000L;

    private static InboxWatcher instance;

    private final Context context;
    private final String uid;
    private final long startedAt = System.currentTimeMillis();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<String, AppNotification> latest = new HashMap<>();
    private final List<ListenerRegistration> registrations = new ArrayList<>();

    private List<Visit> visits;          // null until loaded
    private DocumentSnapshot userDoc;    // null until loaded

    private InboxWatcher(Context context, String uid) {
        this.context = context.getApplicationContext();
        this.uid = uid;
    }

    /** Start for this member (does nothing if already running for them). Called on the main thread. */
    public static synchronized void start(Context context, String uid) {
        if (uid == null) return;
        if (instance != null && instance.uid.equals(uid)) return;
        stop();
        instance = new InboxWatcher(context, uid);
        instance.listen();
    }

    /** Logout: stop listening. */
    public static synchronized void stop() {
        if (instance == null) return;
        for (ListenerRegistration r : instance.registrations) r.remove();
        instance.registrations.clear();
        instance.handler.removeCallbacksAndMessages(null);
        instance = null;
    }

    private void listen() {
        FirebaseFirestore db = FirebaseFirestore.getInstance();

        registrations.add(db.collection("notifications").document(uid).collection("items")
                .orderBy("createdAt", Query.Direction.DESCENDING).limit(20)
                .addSnapshotListener((snapshot, e) -> {
                    if (e != null || snapshot == null) {
                        Log.w(TAG, "inbox listener stopped", e);
                        return;
                    }
                    onInbox(snapshot);
                }));

        registrations.add(db.collection("visits").whereEqualTo("userId", uid)
                .addSnapshotListener((snapshot, e) -> {
                    if (e != null || snapshot == null) {
                        Log.w(TAG, "visits listener stopped", e);
                        return;
                    }
                    List<Visit> list = new ArrayList<>();
                    for (DocumentSnapshot doc : snapshot.getDocuments()) {
                        try {
                            Visit v = doc.toObject(Visit.class);
                            if (v != null) list.add(v);
                        } catch (RuntimeException bad) {
                            Log.w(TAG, "skipped unreadable visit " + doc.getId(), bad);
                        }
                    }
                    visits = list;
                    syncReminders();
                }));

        registrations.add(db.collection("users").document(uid)
                .addSnapshotListener((snapshot, e) -> {
                    if (e != null || snapshot == null) {
                        Log.w(TAG, "user listener stopped", e);
                        return;
                    }
                    userDoc = snapshot;
                    syncReminders();
                }));
    }

    private void syncReminders() {
        if (visits == null || userDoc == null) return;   // wait until both have loaded once
        ReminderScheduler.sync(context, uid, visits, userDoc);
    }

    private void onInbox(QuerySnapshot snapshot) {
        for (DocumentChange change : snapshot.getDocumentChanges()) {
            AppNotification item;
            try {
                item = change.getDocument().toObject(AppNotification.class);
            } catch (RuntimeException bad) {
                continue;
            }
            String id = item.getId();
            if (id == null) continue;
            latest.put(id, item);
            if (change.getType() != DocumentChange.Type.ADDED) continue;
            if (item.isRead() || item.getTitle() == null || item.getBody() == null) continue;
            if (item.getCreatedAt() < startedAt - START_WINDOW_MS) continue;   // old: already in the bell
            handler.postDelayed(() -> showIfMissed(id), PUSH_GRACE_MS);
        }
    }

    /** After the grace period: show it unless the push (or anything else) already did, or it was read. */
    private void showIfMissed(String id) {
        if (instance != this) return;   // logged out meanwhile
        AppNotification item = latest.get(id);
        if (item == null || item.isRead()) return;
        if (NotificationHelper.alreadyShown(context, id)) return;
        NotificationHelper.show(context, id, item.getTitle(), item.getBody(), item.getKind(), item.safeTarget());
    }
}
