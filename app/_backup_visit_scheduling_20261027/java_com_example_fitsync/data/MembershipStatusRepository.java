package com.example.fitsync.data;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.List;

/**
 * Read-only data for the Membership tab (Active / Pending / Completed). Nothing is written here.
 *  - users/{uid}: membershipType, membershipExp, accountStatus (set by the admin website)
 *  - requests where uid == me: the member's own payment requests
 *      status "pending"   = waiting for the admin to approve
 *      status "paid"      = approved (the admin adds paidAt, amount, newExp)
 *      status "cancelled" = turned down by the admin (cancelledAt, cancelReason)
 * Both are live listeners, so an approval on the website shows up right away.
 * Call remove() on each returned registration when the screen is gone.
 */
public class MembershipStatusRepository {

    /** One requests/{code} document. */
    public static class Request {
        public String code = "";
        public String plan = "";
        public String status = "pending";
        public String method = "";
        public String channel = "";
        public String ref = "";
        public String newExp = "";
        public String cancelReason = "";
        public long createdAt;      // ms
        public long paidAt;         // ms, 0 if not paid
        public long cancelledAt;    // ms, 0 if not cancelled
        public long amount;         // pesos: the confirmed amount if paid, else the price shown when buying
    }

    public interface RequestsCallback {
        void onRequests(List<Request> requests);
        void onError(String message);
    }

    public interface MembershipCallback {
        void onMembership(String plan, String exp, String accountStatus);
        void onError(String message);
    }

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final FirebaseAuth auth = FirebaseAuth.getInstance();

    public ListenerRegistration listenRequests(RequestsCallback callback) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            callback.onError("Not logged in.");
            return null;
        }
        // One equality filter (no composite index). The security rules only allow reading your own requests.
        return db.collection("requests").whereEqualTo("uid", user.getUid())
                .addSnapshotListener((snapshot, error) -> {
                    if (error != null) {
                        callback.onError("Could not load your membership requests. " + error.getMessage());
                        return;
                    }
                    if (snapshot == null) return;
                    List<Request> out = new ArrayList<>();
                    for (DocumentSnapshot doc : snapshot.getDocuments()) {
                        Request r = new Request();
                        r.code = doc.getId();
                        r.plan = text(doc, "plan");
                        String status = text(doc, "status").toLowerCase(java.util.Locale.ROOT);
                        r.status = status.isEmpty() ? "pending" : status;
                        r.method = text(doc, "method");
                        r.channel = text(doc, "channel");
                        r.ref = text(doc, "ref");
                        r.newExp = text(doc, "newExp");
                        r.cancelReason = text(doc, "cancelReason");
                        r.createdAt = millis(doc.get("createdAt"));
                        r.paidAt = millis(doc.get("paidAt"));
                        r.cancelledAt = millis(doc.get("cancelledAt"));
                        long confirmed = number(doc.get("amount"));
                        r.amount = confirmed > 0 ? confirmed : number(doc.get("amountShown"));
                        out.add(r);
                    }
                    callback.onRequests(out);
                });
    }

    public ListenerRegistration listenMembership(MembershipCallback callback) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            callback.onError("Not logged in.");
            return null;
        }
        return db.collection("users").document(user.getUid())
                .addSnapshotListener((doc, error) -> {
                    if (error != null) {
                        callback.onError("Could not load your membership. " + error.getMessage());
                        return;
                    }
                    if (doc == null || !doc.exists()) {
                        callback.onMembership("", "", "active");
                        return;
                    }
                    String account = text(doc, "accountStatus");
                    callback.onMembership(text(doc, "membershipType"), text(doc, "membershipExp"),
                            account.isEmpty() ? "active" : account);
                });
    }

    private static String text(DocumentSnapshot doc, String field) {
        Object v = doc.get(field);
        return v == null ? "" : v.toString().trim();
    }

    private static long number(Object v) {
        if (v instanceof Number) return ((Number) v).longValue();
        if (v instanceof String) {
            try {
                return Math.round(Double.parseDouble(((String) v).trim()));
            } catch (NumberFormatException ignored) {
                return 0;
            }
        }
        return 0;
    }

    /** Milliseconds; values saved in seconds are converted. */
    private static long millis(Object v) {
        long n = number(v);
        return n > 0 && n < 100000000000L ? n * 1000 : n;
    }
}
