package com.example.fitsync.notify;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * A reminder alarm fired (ReminderScheduler). Works with the app closed.
 *
 * Nothing is shown if the same reminder (same ID as the website's) is already in the notification bar, was shown
 * before, or the member already read it in the app. Otherwise (website offline, push failed or never displayed,
 * or no internet to check) the phone shows the reminder itself. "push": "sent" alone is not trusted, because FCM
 * can accept a push that the phone never displays.
 */
public class ReminderReceiver extends BroadcastReceiver {

    /** How long to wait for Firestore before deciding without it. */
    private static final long CHECK_TIMEOUT_MS = 8_000L;

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!ReminderScheduler.ACTION_REMIND.equals(intent.getAction())) return;
        JSONObject r;
        try {
            r = new JSONObject(String.valueOf(intent.getStringExtra(ReminderScheduler.EXTRA_JSON)));
        } catch (JSONException e) {
            return;
        }
        String id = r.optString("id");
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (id.isEmpty() || user == null) return;                         // logged out: no reminders
        if (!user.getUid().equals(r.optString("uid"))) return;            // planned for another account
        if (System.currentTimeMillis() >= r.optLong("deadline")) return;  // too late now
        if (NotificationHelper.alreadyShown(context, id)) return;
        String[] text = ReminderScheduler.textFor(r);
        if (text == null) return;                                         // no longer applies (e.g. renewed)

        Context app = context.getApplicationContext();
        PendingResult pending = goAsync();
        AtomicBoolean done = new AtomicBoolean(false);
        Handler handler = new Handler(Looper.getMainLooper());

        Runnable showIt = () -> {
            if (!done.compareAndSet(false, true)) return;
            if (!NotificationHelper.alreadyShown(app, id)) {
                NotificationHelper.show(app, id, text[0], text[1],
                        ReminderScheduler.kindFor(r), ReminderScheduler.targetFor(r));
            }
            pending.finish();
        };
        handler.postDelayed(showIt, CHECK_TIMEOUT_MS);   // no answer from Firestore in time: show it

        FirebaseFirestore.getInstance().collection("notifications").document(user.getUid())
                .collection("items").document(id).get()
                .addOnCompleteListener(task -> {
                    if (task.isSuccessful() && task.getResult() != null && task.getResult().exists()) {
                        Object read = task.getResult().get("read");
                        if (Boolean.TRUE.equals(read)) {
                            // Already read in the app's notification center: stay quiet
                            if (done.compareAndSet(false, true)) {
                                handler.removeCallbacks(showIt);
                                NotificationHelper.markShown(app, id);
                                pending.finish();
                            }
                            return;
                        }
                    }
                    handler.removeCallbacks(showIt);
                    showIt.run();
                });
    }
}
