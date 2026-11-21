package com.example.fitsync.data;

import com.example.fitsync.data.model.Visit;
import com.example.fitsync.util.VisitSlots;
import com.example.fitsync.util.VisitTime;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.SetOptions;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The ONLY class that talks to Firestore for visits (collection "visits") and for the hourly
 * slot counters (collection "slots", one document per date + hour, see {@link VisitSlots}).
 */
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

    /** Live "how many are booked" for every hour of one date: hour (0..23) -> count. */
    public interface SlotsCallback {
        void onChanged(Map<Integer, Integer> countsByHour);
        void onError(String message);
    }

    /** Shown (and checked by the screen) when somebody else took the last place first. */
    public static final String MSG_SLOT_FULL = "That hour just filled up. Please pick another hour.";

    private static final int RESULT_OK = 0;
    private static final int RESULT_DUPLICATE = 1;
    private static final int RESULT_FULL = 2;
    private static final int RESULT_INVALID = 3;
    private static final int RESULT_NOT_FOUND = 4;
    private static final int RESULT_PASSED = 5;

    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final CollectionReference visitsRef = db.collection("visits");
    private final CollectionReference slotsRef = db.collection("slots");

    /**
     * Saves a new visit for the logged-in user and counts it in its hourly slot.
     * The visit and the slot counter change in ONE transaction, so two members can never both
     * take the last place. Document id = uid_date_HH, so a member holds one visit per hour; a
     * cancelled visit in the same hour is re-activated (with the new minute) instead of duplicated.
     */
    public void scheduleVisit(String date, String time, long scheduledAt, ResultCallback callback) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            callback.onError("Not logged in.");
            return;
        }
        int hour = VisitTime.hourOf(time);
        if (!VisitSlots.isOpenHour(date, hour)) {
            callback.onError("The gym is closed at that time. Open " + VisitSlots.hoursText(date) + ".");
            return;
        }
        String uid = user.getUid();
        String slotKey = VisitSlots.slotKey(date, hour);
        DocumentReference visitRef = visitsRef.document(uid + "_" + slotKey);
        DocumentReference slotRef = slotsRef.document(slotKey);
        long now = System.currentTimeMillis();

        db.runTransaction(transaction -> {
            // Firestore transactions: every read first, then the writes
            DocumentSnapshot existing = transaction.get(visitRef);
            DocumentSnapshot slot = transaction.get(slotRef);

            if (existing.exists() && STATUS_SCHEDULED.equals(existing.getString("status"))) {
                return RESULT_DUPLICATE;
            }
            Long stored = slot.getLong("count");
            int count = stored == null ? 0 : Math.max(0, stored.intValue());
            if (count >= VisitSlots.CAPACITY) {
                return RESULT_FULL;
            }

            Map<String, Object> slotData = new HashMap<>();
            slotData.put("date", date);
            slotData.put("hour", hour);
            slotData.put("count", count + 1);
            slotData.put("updatedAt", now);
            transaction.set(slotRef, slotData, SetOptions.merge());

            Map<String, Object> visit = new HashMap<>();
            visit.put("userId", uid);
            visit.put("date", date);
            visit.put("time", time);
            visit.put("scheduledAt", scheduledAt);
            visit.put("slotKey", slotKey);
            visit.put("slotHour", hour);
            visit.put("status", STATUS_SCHEDULED);
            visit.put("createdAt", now);
            visit.put("updatedAt", now);
            transaction.set(visitRef, visit);
            return RESULT_OK;
        }).addOnSuccessListener(result -> {
            if (result == RESULT_OK) {
                callback.onSuccess();
            } else if (result == RESULT_FULL) {
                callback.onError(MSG_SLOT_FULL);
            } else {
                callback.onError("You already have a visit scheduled in that hour.");
            }
        }).addOnFailureListener(e -> callback.onError(friendly(e, "Could not schedule the visit.")));
    }

    /** Moves an existing visit and updates both affected slot counters atomically. */
    public void rescheduleVisit(String visitId, String newDate, String newTime, ResultCallback callback) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            callback.onError("Not logged in.");
            return;
        }
        final int newHour;
        try {
            newHour = VisitTime.hourOf(newTime);
            VisitTime.minuteOf(newTime);
        } catch (RuntimeException e) {
            callback.onError("Please choose a valid date and time.");
            return;
        }
        if (!VisitSlots.isOpenHour(newDate, newHour)) {
            callback.onError("The gym is closed at that time. Open " + VisitSlots.hoursText(newDate) + ".");
            return;
        }
        final long newScheduledAt;
        try {
            newScheduledAt = VisitTime.toMillis(newDate, newTime);
        } catch (RuntimeException e) {
            callback.onError("Please choose a valid date and time.");
            return;
        }
        if (newScheduledAt <= System.currentTimeMillis()) {
            callback.onError("That date and time has already passed. Please pick a future time.");
            return;
        }

        String uid = user.getUid();
        String newSlotKey = VisitSlots.slotKey(newDate, newHour);
        DocumentReference oldVisitRef = visitsRef.document(visitId);
        DocumentReference newVisitRef = visitsRef.document(uid + "_" + newSlotKey);
        DocumentReference newSlotRef = slotsRef.document(newSlotKey);
        long now = System.currentTimeMillis();

        db.runTransaction(transaction -> {
            // Firestore requires all reads before any writes. The old slot key comes from the visit.
            DocumentSnapshot oldVisit = transaction.get(oldVisitRef);
            String oldSlotKey = oldVisit.getString("slotKey");
            DocumentReference oldSlotRef = oldSlotKey == null ? null : slotsRef.document(oldSlotKey);
            DocumentSnapshot oldSlot = oldSlotRef == null ? null : transaction.get(oldSlotRef);
            DocumentSnapshot newVisit = transaction.get(newVisitRef);
            DocumentSnapshot newSlot = transaction.get(newSlotRef);

            if (!oldVisit.exists() || !uid.equals(oldVisit.getString("userId"))
                    || !STATUS_SCHEDULED.equals(oldVisit.getString("status"))) {
                return RESULT_NOT_FOUND;
            }
            if (oldSlotKey == null) return RESULT_INVALID;
            if (newScheduledAt <= System.currentTimeMillis()) return RESULT_PASSED;

            boolean sameSlot = oldSlotKey.equals(newSlotKey);
            if (sameSlot) {
                Map<String, Object> changes = new HashMap<>();
                changes.put("time", newTime);
                changes.put("scheduledAt", newScheduledAt);
                changes.put("updatedAt", now);
                transaction.update(oldVisitRef, changes);
                return RESULT_OK;
            }

            if (newVisit.exists() && !STATUS_CANCELLED.equals(newVisit.getString("status"))) {
                return RESULT_DUPLICATE;
            }
            Long storedNewCount = newSlot.getLong("count");
            int newCount = storedNewCount == null ? 0 : Math.max(0, storedNewCount.intValue());
            if (newCount >= VisitSlots.CAPACITY) return RESULT_FULL;

            Map<String, Object> oldChanges = new HashMap<>();
            oldChanges.put("status", STATUS_CANCELLED);
            oldChanges.put("updatedAt", now);
            transaction.update(oldVisitRef, oldChanges);

            Long storedOldCount = oldSlot.getLong("count");
            Map<String, Object> oldSlotChanges = new HashMap<>();
            oldSlotChanges.put("count", Math.max(0, (storedOldCount == null ? 0 : storedOldCount.intValue()) - 1));
            oldSlotChanges.put("updatedAt", now);
            if (oldSlot != null && oldSlot.exists()) transaction.update(oldSlotRef, oldSlotChanges);

            Map<String, Object> newSlotData = new HashMap<>();
            newSlotData.put("date", newDate);
            newSlotData.put("hour", newHour);
            newSlotData.put("count", newCount + 1);
            newSlotData.put("updatedAt", now);
            transaction.set(newSlotRef, newSlotData, SetOptions.merge());

            Map<String, Object> movedVisit = new HashMap<>();
            movedVisit.put("userId", uid);
            movedVisit.put("date", newDate);
            movedVisit.put("time", newTime);
            movedVisit.put("scheduledAt", newScheduledAt);
            movedVisit.put("slotKey", newSlotKey);
            movedVisit.put("slotHour", newHour);
            movedVisit.put("status", STATUS_SCHEDULED);
            Long previousCreatedAt = newVisit.exists() ? newVisit.getLong("createdAt") : null;
            movedVisit.put("createdAt", previousCreatedAt == null ? now : previousCreatedAt);
            movedVisit.put("updatedAt", now);
            transaction.set(newVisitRef, movedVisit);
            return RESULT_OK;
        }).addOnSuccessListener(result -> {
            if (result == RESULT_OK) callback.onSuccess();
            else if (result == RESULT_FULL) callback.onError(MSG_SLOT_FULL);
            else if (result == RESULT_DUPLICATE) callback.onError("You already have a visit scheduled in that hour.");
            else if (result == RESULT_NOT_FOUND) callback.onError("That scheduled visit is no longer available.");
            else if (result == RESULT_PASSED) callback.onError("That date and time has already passed. Please pick a future time.");
            else callback.onError("That visit cannot be rescheduled because its slot information is missing.");
        }).addOnFailureListener(e -> callback.onError(friendly(e, "Could not reschedule the visit.")));
    }

    /**
     * Cancelling never deletes: it only changes the status to "cancelled" and gives the place back
     * to the hourly slot (same transaction). Visits made before slots existed have no slotKey, so
     * there is no counter to give back.
     */
    public void cancelVisit(String visitId, ResultCallback callback) {
        if (auth.getCurrentUser() == null) {
            callback.onError("Not logged in.");
            return;
        }
        DocumentReference visitRef = visitsRef.document(visitId);
        long now = System.currentTimeMillis();

        db.runTransaction(transaction -> {
            DocumentSnapshot visit = transaction.get(visitRef);
            if (!visit.exists()) return false;
            if (!STATUS_SCHEDULED.equals(visit.getString("status"))) return true;   // already cancelled

            String slotKey = visit.getString("slotKey");
            DocumentReference slotRef = slotKey == null ? null : slotsRef.document(slotKey);
            DocumentSnapshot slot = slotRef == null ? null : transaction.get(slotRef);

            Map<String, Object> changes = new HashMap<>();
            changes.put("status", STATUS_CANCELLED);
            changes.put("updatedAt", now);
            transaction.update(visitRef, changes);

            if (slot != null && slot.exists()) {
                Long stored = slot.getLong("count");
                Map<String, Object> slotChanges = new HashMap<>();
                slotChanges.put("count", Math.max(0, (stored == null ? 0 : stored.intValue()) - 1));
                slotChanges.put("updatedAt", now);
                transaction.update(slotRef, slotChanges);
            }
            return true;
        }).addOnSuccessListener(found -> {
            if (Boolean.TRUE.equals(found)) {
                callback.onSuccess();
            } else {
                callback.onError("That visit no longer exists.");
            }
        }).addOnFailureListener(e -> callback.onError(friendly(e, "Could not cancel the visit.")));
    }

    /**
     * Live booked count of every hour of one date (a filter on the "date" field, so it needs no index).
     * Call remove() on the returned registration when the date changes or the screen is gone.
     */
    public ListenerRegistration listenSlots(String date, SlotsCallback callback) {
        return slotsRef.whereEqualTo("date", date).addSnapshotListener((snapshot, error) -> {
            if (error != null) {
                callback.onError(friendly(error, "Could not load slot availability."));
                return;
            }
            if (snapshot == null) return;
            Map<Integer, Integer> counts = new HashMap<>();
            for (DocumentSnapshot doc : snapshot.getDocuments()) {
                Long hour = doc.getLong("hour");
                Long count = doc.getLong("count");
                if (hour != null && count != null) {
                    counts.put(hour.intValue(), Math.max(0, count.intValue()));
                }
            }
            callback.onChanged(counts);
        });
    }

    /** Live visits for the logged-in user. Remove this listener when its owner is cleared. */
    public ListenerRegistration listenMyVisits(VisitsCallback callback) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            callback.onError("Not logged in.");
            return null;
        }
        return visitsRef.whereEqualTo("userId", user.getUid())
                .addSnapshotListener((snapshot, error) -> {
                    if (error != null) {
                        callback.onError(friendly(error, "Could not load visits."));
                    } else if (snapshot != null) {
                        callback.onLoaded(snapshot.toObjects(Visit.class));
                    }
                });
    }

    private String friendly(Exception e, String fallback) {
        if (e instanceof FirebaseFirestoreException
                && ((FirebaseFirestoreException) e).getCode()
                == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
            return fallback + " Permission denied. Check that the visits and slots security rules are published.";
        }
        return e.getMessage() == null ? fallback : fallback + " " + e.getMessage();
    }
}
