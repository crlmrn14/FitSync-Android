package com.example.fitsync.data;

import com.example.fitsync.data.model.GymInfo;
import com.example.fitsync.data.model.MembershipPlan;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.GeoPoint;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.QueryDocumentSnapshot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Reads the membership plans (admin "rates" collection, cat == "Gym"), the personal coach plans
 * (cat == "Coach", the website's "PERSONAL COACH" rates) and the gym details
 * (settings/gymInfo). Read-only. Uses snapshot listeners, so a price changed on the admin
 * website shows up in the app without reopening it.
 */
public class MembershipRepository {

    public interface PlansCallback {
        void onPlans(List<MembershipPlan> plans);
        void onError(String message);
    }

    public interface GymCallback {
        void onGym(GymInfo info);
        void onError(String message);
    }

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();

    /** Gym membership plans (cat == "Gym"). Caller must call remove() on the result when done. */
    public ListenerRegistration listenToPlans(PlansCallback callback) {
        return listenToRates(MembershipPlan.CAT_GYM, callback);
    }

    /** Personal coach plans (cat == "Coach"). Caller must call remove() on the result when done. */
    public ListenerRegistration listenToCoachPlans(PlansCallback callback) {
        return listenToRates(MembershipPlan.CAT_COACH, callback);
    }

    private ListenerRegistration listenToRates(String category, PlansCallback callback) {
        // Single-field filter only (no composite index needed); sorting is done here.
        return db.collection("rates").whereEqualTo("cat", category)
                .addSnapshotListener((snapshot, error) -> {
                    if (error != null) {
                        callback.onError(error.getMessage());
                        return;
                    }
                    if (snapshot == null) return;
                    List<MembershipPlan> plans = new ArrayList<>();
                    for (QueryDocumentSnapshot doc : snapshot) {
                        String name = doc.getString("name");
                        if (name == null || name.trim().isEmpty()) continue;
                        plans.add(new MembershipPlan(
                                doc.getId(),
                                name.trim(),
                                (int) number(doc.get("days"), 30),
                                number(doc.get("price"), 0),
                                doc.getString("desc") == null ? "" : doc.getString("desc"),
                                number(doc.get("ord"), 0),
                                category));
                    }
                    Collections.sort(plans, new Comparator<MembershipPlan>() {
                        @Override
                        public int compare(MembershipPlan a, MembershipPlan b) {
                            if (a.getOrder() != b.getOrder()) {
                                return a.getOrder() < b.getOrder() ? -1 : 1;
                            }
                            return a.getId().compareTo(b.getId());   // same tie-break as the website
                        }
                    });
                    callback.onPlans(plans);
                });
    }

    public ListenerRegistration listenToGymInfo(GymCallback callback) {
        return db.collection("settings").document("gymInfo")
                .addSnapshotListener((doc, error) -> {
                    if (error != null) {
                        callback.onError(error.getMessage());
                        return;
                    }
                    GymInfo info = new GymInfo();
                    if (doc != null && doc.exists()) {
                        info.name = text(doc, "name");
                        info.address = text(doc, "address");
                        info.phone = text(doc, "phone");
                        info.hoursWeekdays = text(doc, "hoursWeekdays");
                        info.hoursWeekend = text(doc, "hoursWeekend");
                        info.latitude = coordinate(doc, "latitude", "lat");
                        info.longitude = coordinate(doc, "longitude", "lng");
                        // Also accept a single GeoPoint field if the admin site saves one
                        if (!info.hasCoordinates()) {
                            Object point = doc.get("location");
                            if (point instanceof GeoPoint) {
                                info.latitude = ((GeoPoint) point).getLatitude();
                                info.longitude = ((GeoPoint) point).getLongitude();
                            }
                        }
                        info.photos = list(doc, "photos");
                        info.equipment = list(doc, "equipment");
                        info.amenities = list(doc, "amenities");
                        info.coaches = list(doc, "coaches");
                    }
                    callback.onGym(info);
                });
    }

    private static long number(Object value, long fallback) {
        return value instanceof Number ? ((Number) value).longValue() : fallback;
    }

    /**
     * Reads a coordinate saved as a number OR as text (e.g. "14.5547"). doc.getDouble() would
     * throw on a text value, so it is not used here. Returns null when missing or invalid.
     */
    private static Double coordinate(DocumentSnapshot doc, String field, String altField) {
        Object raw = doc.get(field);
        if (raw == null) raw = doc.get(altField);
        Double value = null;
        if (raw instanceof Number) {
            value = ((Number) raw).doubleValue();
        } else if (raw instanceof String) {
            try {
                value = Double.parseDouble(((String) raw).trim());
            } catch (NumberFormatException ignored) {
                value = null;
            }
        }
        if (value == null || value.isNaN() || value.isInfinite()) return null;
        return value;
    }

    private static String text(DocumentSnapshot doc, String field) {
        String value = doc.getString(field);
        return value == null ? "" : value.trim();
    }

    private static List<String> list(DocumentSnapshot doc, String field) {
        List<String> out = new ArrayList<>();
        Object raw = doc.get(field);
        if (raw instanceof List) {
            for (Object item : (List<?>) raw) {
                if (item != null && !item.toString().trim().isEmpty()) out.add(item.toString().trim());
            }
        }
        return out;
    }
}
