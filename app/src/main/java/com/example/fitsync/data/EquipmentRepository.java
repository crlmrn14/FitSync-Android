package com.example.fitsync.data;

import androidx.annotation.Nullable;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Equipment status for members. Same data as the admin website's Equipment page (includes/equipment.php):
 *
 *   equipment/{id}   name, cat (cardio | machine | free), units, about, muscles (list), ord,
 *                    status (available | maintenance | repairing | unavailable),
 *                    backAt ("yyyy-MM-dd HH:mm", "yyyy-MM-dd" or ""), notice, updatedAt (ms), updatedBy,
 *                    followers (uids that asked "tell me when it's back")
 *   users/{uid}.notifPrefs.equipmentAlerts   false = no equipment notifications at all (missing = on)
 *   users/{uid}.notifPrefs.equipmentAll      true  = every equipment change, not only followed machines (missing = off)
 *
 * The app only reads equipment and adds / removes the member's OWN uid in followers (the Firestore rules allow
 * nothing else). Status changes and the notifications themselves come from the website.
 */
public class EquipmentRepository {

    public static final String STATUS_AVAILABLE = "available";
    public static final String STATUS_MAINTENANCE = "maintenance";
    public static final String STATUS_REPAIRING = "repairing";
    public static final String STATUS_UNAVAILABLE = "unavailable";

    public static final String CAT_CARDIO = "cardio";
    public static final String CAT_MACHINE = "machine";
    public static final String CAT_FREE = "free";
    /** Display order of the categories (same as EQ_CATS on the website). */
    public static final String[] CATEGORIES = {CAT_CARDIO, CAT_MACHINE, CAT_FREE};

    public static final String PREF_EQUIPMENT_ALERTS = "equipmentAlerts";
    public static final String PREF_EQUIPMENT_ALL = "equipmentAll";

    /** One machine, normalised the same way as eq_normalize() on the website. */
    public static class Item {
        public String id = "";
        public String name = "";
        public String cat = CAT_MACHINE;
        public int units = 1;
        public String about = "";
        public List<String> muscles = new ArrayList<>();
        public int ord = 99;
        public String status = STATUS_AVAILABLE;
        public String backAt = "";
        public String notice = "";
        public long updatedAt;
        public List<String> followers = new ArrayList<>();

        public boolean isAvailable() {
            return STATUS_AVAILABLE.equals(status);
        }

        public boolean isFollowedBy(@Nullable String uid) {
            return uid != null && followers.contains(uid);
        }
    }

    public interface ListCallback {
        void onChanged(List<Item> items);
        void onError(String message);
    }

    public interface PrefsCallback {
        void onChanged(boolean equipmentAlerts, boolean equipmentAll);
        void onError(String message);
    }

    public interface ResultCallback {
        void onSuccess();
        void onError(String message);
    }

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();

    @Nullable
    public static String currentUid() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        return user == null ? null : user.getUid();
    }

    /** Every machine, sorted by category, then ord, then name (like the website). Live. Call remove() when done. */
    public ListenerRegistration listenAll(ListCallback callback) {
        return db.collection("equipment").addSnapshotListener((snapshot, error) -> {
            if (error != null) {
                callback.onError(friendly(error));
                return;
            }
            if (snapshot == null) return;
            List<Item> items = new ArrayList<>();
            for (DocumentSnapshot doc : snapshot.getDocuments()) {
                Item item = parse(doc);
                if (!item.name.isEmpty()) items.add(item);
            }
            Collections.sort(items, (a, b) -> {
                int ca = catIndex(a.cat), cb = catIndex(b.cat);
                if (ca != cb) return ca - cb;
                if (a.ord != b.ord) return a.ord - b.ord;
                return a.name.compareToIgnoreCase(b.name);
            });
            callback.onChanged(items);
        });
    }

    /** "Tell me when it's back": adds or removes ONLY this member's uid (all the rules allow). */
    public void setFollowing(String equipmentId, boolean follow, ResultCallback callback) {
        String uid = currentUid();
        if (uid == null) {
            callback.onError("Not logged in.");
            return;
        }
        db.collection("equipment").document(equipmentId)
                .update("followers", follow ? FieldValue.arrayUnion(uid) : FieldValue.arrayRemove(uid))
                .addOnSuccessListener(unused -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError("Could not save that. Check your connection and try again."));
    }

    /** users/{uid}.notifPrefs equipment switches, live. equipmentAlerts missing = on, equipmentAll missing = off. */
    @Nullable
    public ListenerRegistration listenPrefs(PrefsCallback callback) {
        String uid = currentUid();
        if (uid == null) {
            callback.onError("Not logged in.");
            return null;
        }
        return db.collection("users").document(uid).addSnapshotListener((doc, error) -> {
            if (error != null) {
                callback.onError("Could not load your notification settings.");
                return;
            }
            Object raw = doc == null ? null : doc.get("notifPrefs");
            Map<?, ?> prefs = raw instanceof Map ? (Map<?, ?>) raw : new HashMap<>();
            boolean alerts = !Boolean.FALSE.equals(prefs.get(PREF_EQUIPMENT_ALERTS));
            boolean all = Boolean.TRUE.equals(prefs.get(PREF_EQUIPMENT_ALL));
            callback.onChanged(alerts, all);
        });
    }

    /** Saves one equipment switch as users/{uid}.notifPrefs.{key} (same field path the rules check). */
    public void savePref(String key, boolean enabled, ResultCallback callback) {
        String uid = currentUid();
        if (uid == null || !(PREF_EQUIPMENT_ALERTS.equals(key) || PREF_EQUIPMENT_ALL.equals(key))) {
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

    // ------------------------------------------------------------------ parsing

    static Item parse(DocumentSnapshot doc) {
        Item item = new Item();
        item.id = doc.getId();
        item.name = text(doc.get("name"));
        String cat = text(doc.get("cat"));
        item.cat = catIndex(cat) < CATEGORIES.length ? cat : CAT_MACHINE;
        item.units = Math.max(1, (int) number(doc.get("units"), 1));
        item.about = text(doc.get("about"));
        item.muscles = strings(doc.get("muscles"));
        item.ord = (int) number(doc.get("ord"), 99);
        String status = text(doc.get("status")).toLowerCase(Locale.ROOT);
        item.status = STATUS_MAINTENANCE.equals(status) || STATUS_REPAIRING.equals(status)
                || STATUS_UNAVAILABLE.equals(status) ? status : STATUS_AVAILABLE;
        item.backAt = text(doc.get("backAt"));
        item.notice = text(doc.get("notice"));
        item.updatedAt = number(doc.get("updatedAt"), 0);
        item.followers = strings(doc.get("followers"));
        return item;
    }

    public static int catIndex(String cat) {
        for (int i = 0; i < CATEGORIES.length; i++) if (CATEGORIES[i].equals(cat)) return i;
        return CATEGORIES.length;
    }

    private static String text(Object v) {
        return v == null ? "" : v.toString().trim();
    }

    private static long number(Object v, long fallback) {
        if (v instanceof Number) return ((Number) v).longValue();
        if (v instanceof String) {
            try {
                return Math.round(Double.parseDouble(((String) v).trim()));
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    private static List<String> strings(Object v) {
        List<String> out = new ArrayList<>();
        if (v instanceof List) {
            for (Object o : (List<?>) v) {
                String s = text(o);
                if (!s.isEmpty()) out.add(s);
            }
        }
        return out;
    }

    private static String friendly(FirebaseFirestoreException e) {
        if (e.getCode() == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
            return "Couldn't load equipment. Ask the gym to publish the latest Firestore rules, and make sure your email is verified.";
        }
        return "Couldn't load equipment. Check your connection.";
    }
}
