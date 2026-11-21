package com.example.fitsync.notify;

import androidx.annotation.NonNull;

import com.example.fitsync.data.NotificationRepository;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

import java.util.Map;

/**
 * Receives push messages from Firebase Cloud Messaging. Messages are sent ONLY by the admin server
 * (it holds the service account); this app has no way to send them.
 *
 * The server sends data-only messages: nid, title, body, kind, target, uid. The app always builds the
 * notification itself, so a tap opens the right screen whether the app was open, in the background or closed.
 */
public class FitSyncMessagingService extends FirebaseMessagingService {

    @Override
    public void onNewToken(@NonNull String token) {
        // Firebase rotated this phone's token: tell the server (only possible while signed in;
        // otherwise MemberMainActivity registers it after the next login).
        NotificationRepository.saveToken(token);
    }

    @Override
    public void onMessageReceived(@NonNull RemoteMessage message) {
        Map<String, String> data = message.getData();
        String title = data.get("title");
        String body = data.get("body");
        if (title == null && message.getNotification() != null) {   // a console test message
            title = message.getNotification().getTitle();
            body = message.getNotification().getBody();
        }
        if (title == null || title.trim().isEmpty() || body == null) return;

        // Never show someone else's notice: nobody signed in, or another account on this phone now.
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        String forUid = data.get("uid");
        if (user == null || (forUid != null && !forUid.equals(user.getUid()))) return;

        NotificationHelper.show(this, data.get("nid"), title, body, data.get("kind"), data.get("target"));
    }
}
