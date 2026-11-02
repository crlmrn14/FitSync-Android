package com.example.fitsync.data;

import android.content.Context;

import com.example.fitsync.data.model.MembershipPlan;
import com.example.fitsync.data.model.PaymentReceipt;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.WriteBatch;

import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Writes pending membership payment requests. It never activates a membership:
 * staff confirm the request on the admin website (App payments page), which then starts the plan.
 * (The old PHP site's api_confirm.php instant confirmation no longer exists on the new website.)
 */
public class MembershipPaymentRepository {

    public interface SubmitCallback {
        void onSubmitted(PaymentReceipt receipt);
        void onError(String message);
    }

    private static final String CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final FirebaseFirestore db = FirebaseFirestore.getInstance();

    public MembershipPaymentRepository(Context context) {
        // Context kept so existing callers do not change.
    }

    public void submitMockPayment(MembershipPlan plan, String channel, SubmitCallback callback) {
        FirebaseUser firebaseUser = auth.getCurrentUser();
        if (firebaseUser == null) {
            callback.onError("Not logged in.");
            return;
        }

        long now = System.currentTimeMillis();
        String uid = firebaseUser.getUid();
        String code = "FSR-" + randomCode();
        String prefix = "Maya".equals(channel) ? "MY" : "GC";
        String ref = "MOCK-" + prefix + "-" + randomCode();
        String method = "Online";

        // Exactly the fields firestore.rules allows for an app payment request.
        Map<String, Object> request = new HashMap<>();
        request.put("uid", uid);
        request.put("plan", plan.getName());
        request.put("rateId", plan.getId());
        request.put("status", "pending");
        request.put("createdAt", now);
        request.put("source", "app");
        request.put("mock", false);
        request.put("method", method);
        request.put("channel", channel);
        request.put("ref", ref);
        request.put("amountShown", plan.getPrice());

        Map<String, Object> userChanges = new HashMap<>();
        userChanges.put("membershipRequestStatus", "pending");
        userChanges.put("membershipRequestPlan", plan.getName());
        userChanges.put("updatedAt", now);

        WriteBatch batch = db.batch();
        batch.set(db.collection("requests").document(code), request);
        batch.update(db.collection("users").document(uid), userChanges);
        batch.commit()
                .addOnSuccessListener(unused -> callback.onSubmitted(
                        new PaymentReceipt(code, ref, method, channel, plan.getName(), plan.getPrice(),
                                false, "")))                       // pending until the gym confirms it
                .addOnFailureListener(e -> {
                    android.util.Log.e("FitSyncPay", "payment request not saved", e);
                    callback.onError("Could not submit payment: " + e.getMessage());
                });
    }

    private static String randomCode() {
        StringBuilder out = new StringBuilder(8);
        for (int i = 0; i < 8; i++) {
            out.append(CHARS.charAt(RANDOM.nextInt(CHARS.length())));
        }
        return out.toString().toUpperCase(Locale.ROOT);
    }
}
