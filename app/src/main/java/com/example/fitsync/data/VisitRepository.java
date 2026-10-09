package com.example.fitsync.data;

import com.example.fitsync.data.model.Visit;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The ONLY class that talks to Firestore for visits (collection "visits"). */
public class VisitRepository {

    public static final String STATUS_SCHEDULED = "scheduled";
    public static final String STATUS_CANCELLED = "cancelled";

    public interface ResultCallback {
        void onSuccess();
        void onError(String message);
    }

    public interface VisitsCallback {
        void onLoaded(List<Visit> visits);
        void onError(String message);
    }

    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final CollectionReference visitsRef = db.collection("visits");

    /**
     * Saves a new visit for the logged-in user.
     * Document id = uid_date_time, so a transaction can check for a duplicate safely.
     * If the same slot exists but was cancelled, it is re-activated instead of duplicated.
     */
    public void scheduleVisit(String date, String time, long scheduledAt, ResultCallback callback) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            callback.onError("Not logged in.");
            return;
        }
        String uid = user.getUid();
        DocumentReference ref = visitsRef.document(uid + "_" + date + "_" + time.replace(":", ""));
        long now = System.currentTimeMillis();

        db.runTransaction(transaction -> {
            DocumentSnapshot existing = transaction.get(ref);
            if (existing.exists()) {
                if (STATUS_SCHEDULED.equals(existing.getString("status"))) {
                    return false; // duplicate active visit
                }
                Map<String, Object> reactivate = new HashMap<>();
                reactivate.put("status", STATUS_SCHEDULED);
                reactivate.put("scheduledAt", scheduledAt);
                reactivate.put("createdAt", now);
                reactivate.put("updatedAt", now);
                transaction.update(ref, reactivate);
            } else {
                Map<String, Object> visit = new HashMap<>();
                visit.put("userId", uid);
                visit.put("date", date);
                visit.put("time", time);
                visit.put("scheduledAt", scheduledAt);
                visit.put("status", STATUS_SCHEDULED);
                visit.put("createdAt", now);
                transaction.set(ref, visit);
            }
            return true;
        }).addOnSuccessListener(created -> {
            if (Boolean.TRUE.equals(created)) {
                callback.onSuccess();
            } else {
                callback.onError("You already have a visit scheduled at that date and time.");
            }
        }).addOnFailureListener(e -> callback.onError(friendly(e, "Could not schedule the visit.")));
    }

    /** Cancelling never deletes: it only changes the status to "cancelled". */
    public void cancelVisit(String visitId, ResultCallback callback) {
        if (auth.getCurrentUser() == null) {
            callback.onError("Not logged in.");
            return;
        }
        Map<String, Object> changes = new HashMap<>();
        changes.put("status", STATUS_CANCELLED);
        changes.put("updatedAt", System.currentTimeMillis());

        visitsRef.document(visitId).update(changes)
                .addOnSuccessListener(unused -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(friendly(e, "Could not cancel the visit.")));
    }

    /** Only the logged-in user's visits (filtered by uid). */
    public void loadMyVisits(VisitsCallback callback) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            callback.onError("Not logged in.");
            return;
        }
        visitsRef.whereEqualTo("userId", user.getUid()).get()
                .addOnSuccessListener(snapshot -> callback.onLoaded(snapshot.toObjects(Visit.class)))
                .addOnFailureListener(e -> callback.onError(friendly(e, "Could not load visits.")));
    }

    private String friendly(Exception e, String fallback) {
        if (e instanceof FirebaseFirestoreException
                && ((FirebaseFirestoreException) e).getCode()
                == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
            return fallback + " Permission denied. Check that the visits security rules are published.";
        }
        return e.getMessage() == null ? fallback : fallback + " " + e.getMessage();
    }
}
