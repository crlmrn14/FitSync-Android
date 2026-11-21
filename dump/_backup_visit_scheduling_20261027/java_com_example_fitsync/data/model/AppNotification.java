package com.example.fitsync.data.model;

import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.Exclude;

/**
 * Matches one document in Firestore: notifications/{uid}/items/{id}.
 * Written ONLY by the admin server (website). The app reads them and may only set read = true.
 */
public class AppNotification {

    // kind: what it is about (see includes/notify.php on the website)
    public static final String KIND_ACCOUNT = "account";      // membership, payments, requests: always on
    public static final String KIND_VISIT = "visit";          // planned-visit reminders (optional)
    public static final String KIND_SCHEDULE = "schedule";    // gym schedule change (always on)
    public static final String KIND_CLOSURE = "closure";      // temporary closure (always on)
    public static final String KIND_GENERAL = "general";      // general announcement (always on)
    public static final String KIND_CROWD = "crowd";          // crowd alert (optional)
    public static final String KIND_PROMOTION = "promotion";  // promotion (optional)
    public static final String KIND_WORKOUT = "workout";      // workout reminder (optional)

    // target: which screen opens when it is tapped
    public static final String TARGET_HOME = "home";
    public static final String TARGET_SCHEDULE = "schedule";
    public static final String TARGET_GYM = "gym";
    public static final String TARGET_NONE = "none";

    @DocumentId
    private String id;
    private String title;
    private String body;
    private String kind;
    private String target;
    private String ref;
    private long createdAt;   // milliseconds
    private boolean read;
    private long readAt;      // milliseconds, set by the app when read
    private String push;      // delivery status written by the server (sent, no_device, queued, failed)

    public AppNotification() { }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getBody() { return body; }
    public void setBody(String body) { this.body = body; }

    public String getKind() { return kind; }
    public void setKind(String kind) { this.kind = kind; }

    public String getTarget() { return target; }
    public void setTarget(String target) { this.target = target; }

    public String getRef() { return ref; }
    public void setRef(String ref) { this.ref = ref; }

    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }

    public boolean isRead() { return read; }
    public void setRead(boolean read) { this.read = read; }

    public long getReadAt() { return readAt; }
    public void setReadAt(long readAt) { this.readAt = readAt; }

    public String getPush() { return push; }
    public void setPush(String push) { this.push = push; }

    /** Missing or unknown target = nothing to open (the full text is shown instead). */
    @Exclude
    public String safeTarget() {
        if (TARGET_HOME.equals(target) || TARGET_SCHEDULE.equals(target) || TARGET_GYM.equals(target)) return target;
        return TARGET_NONE;
    }

    /** Short label shown on the card ("Membership", "Visit", ...). */
    @Exclude
    public String kindLabel() {
        if (kind == null) return "Notice";
        switch (kind) {
            case KIND_ACCOUNT: return "Account";
            case KIND_VISIT: return "Visit";
            case KIND_SCHEDULE: return "Schedule";
            case KIND_CLOSURE: return "Closure";
            case KIND_CROWD: return "Crowd alert";
            case KIND_PROMOTION: return "Promo";
            case KIND_WORKOUT: return "Workout";
            default: return "Announcement";
        }
    }
}
