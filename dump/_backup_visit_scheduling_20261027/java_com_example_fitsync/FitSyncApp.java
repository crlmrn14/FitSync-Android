package com.example.fitsync;

import android.app.Application;

import com.example.fitsync.notify.InboxWatcher;
import com.example.fitsync.notify.NotificationHelper;
import com.example.fitsync.notify.ReminderScheduler;
import com.example.fitsync.theme.AppSkin;
import com.example.fitsync.ui.membership.PlansTab;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

/** Starts the member-app theme (admin website > Appearance > Member app) and on-device notifications. */
public class FitSyncApp extends Application {

    private String watchedUid;

    @Override
    public void onCreate() {
        super.onCreate();
        AppSkin.init(this);
        // Bottom bar PLANS tab -> Plans page (Active / Pending / Completed)
        PlansTab.install(this);
        // Notification channels must exist before Android shows a push while the app is closed
        NotificationHelper.createChannels(this);

        // On-device notifications follow the signed-in member: start at login (or app start), stop at logout.
        // Called once right away with the current state, then on every sign-in / sign-out.
        FirebaseAuth.getInstance().addAuthStateListener(auth -> {
            FirebaseUser user = auth.getCurrentUser();
            if (user != null) {
                watchedUid = user.getUid();
                InboxWatcher.start(this, watchedUid);
            } else if (watchedUid != null) {
                // Logout: nothing more for the previous member on this phone
                watchedUid = null;
                InboxWatcher.stop();
                ReminderScheduler.clearAll(this);
                NotificationHelper.clearShown(this);
            }
        });
    }
}
