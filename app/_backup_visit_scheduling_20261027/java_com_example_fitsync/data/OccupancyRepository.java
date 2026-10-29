package com.example.fitsync.data;

import com.example.fitsync.data.model.Occupancy;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.List;

/** Read-only live listener on settings/occupancy (written by the admin website). */
public class OccupancyRepository {

    public interface Callback {
        /** occupancy is null when the document does not exist yet. */
        void onOccupancy(Occupancy occupancy);
        void onError(String message);
    }

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();

    /** Caller must call remove() on the result when done. */
    public ListenerRegistration listen(Callback callback) {
        return db.collection("settings").document("occupancy").addSnapshotListener((doc, error) -> {
            if (error != null) {
                callback.onError(error.getMessage());
                return;
            }
            if (doc == null || !doc.exists()) {
                callback.onOccupancy(null);
                return;
            }
            callback.onOccupancy(parse(doc));
        });
    }

    private static Occupancy parse(DocumentSnapshot doc) {
        List<Long> ends = new ArrayList<>();
        Object raw = doc.get("walkinEnds");
        if (raw instanceof List) {                       // an empty list is stored by the website as an empty map
            for (Object item : (List<?>) raw) {
                if (item instanceof Number) ends.add(((Number) item).longValue());
            }
        }
        return new Occupancy(
                (int) number(doc.get("members")),
                number(doc.get("memberCloseTs")),
                (int) number(doc.get("walkinPaused")),
                ends,
                (int) number(doc.get("cap")),
                doc.getString("day"));
    }

    private static long number(Object value) {
        return value instanceof Number ? ((Number) value).longValue() : 0;
    }
}
