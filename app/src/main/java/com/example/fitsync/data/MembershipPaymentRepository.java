package com.example.fitsync.data;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.example.fitsync.R;
import com.example.fitsync.data.model.MembershipPlan;
import com.example.fitsync.data.model.PaymentReceipt;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.WriteBatch;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Writes pending membership payment requests. It never activates a membership. */
public class MembershipPaymentRepository {

    public interface SubmitCallback {
        void onSubmitted(PaymentReceipt receipt);
        void onError(String message);
    }

    private static final String CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final ExecutorService networkExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final String adminBaseUrl;

    public MembershipPaymentRepository(Context context) {
        adminBaseUrl = context.getApplicationContext().getString(R.string.admin_base_url).trim();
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

        Map<String, Object> request = new HashMap<>();
        request.put("uid", uid);
        request.put("plan", plan.getName());
        request.put("rateId", plan.getId());
        request.put("status", "pending");
        request.put("createdAt", now);
        request.put("source", "app");
        request.put("mock", true);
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
                .addOnSuccessListener(unused -> confirmWithAdmin(
                        firebaseUser,
                        new PaymentReceipt(code, ref, method, channel, plan.getName(), plan.getPrice(),
                                false, ""),
                        callback))
                .addOnFailureListener(e -> callback.onError("Could not submit payment: " + e.getMessage()));
    }

    private void confirmWithAdmin(FirebaseUser firebaseUser, PaymentReceipt pendingReceipt,
                                  SubmitCallback callback) {
        firebaseUser.getIdToken(false)
                .addOnSuccessListener(result -> {
                    String idToken = result == null ? null : result.getToken();
                    if (idToken == null || idToken.trim().isEmpty()) {
                        callback.onSubmitted(pendingReceipt);
                        return;
                    }
                    networkExecutor.execute(() -> {
                        PaymentReceipt confirmed = postConfirmation(pendingReceipt, idToken);
                        mainHandler.post(() -> callback.onSubmitted(confirmed));
                    });
                })
                .addOnFailureListener(e -> callback.onSubmitted(pendingReceipt));
    }

    private PaymentReceipt postConfirmation(PaymentReceipt receipt, String idToken) {
        HttpURLConnection connection = null;
        try {
            URL url = new URL(confirmUrl());
            JSONObject request = new JSONObject();
            request.put("code", receipt.getCode());
            request.put("idToken", idToken);
            byte[] body = request.toString().getBytes(StandardCharsets.UTF_8);

            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(10000);
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            connection.setRequestProperty("Accept", "application/json");
            try (OutputStream out = connection.getOutputStream()) {
                out.write(body);
            }

            InputStream stream = connection.getResponseCode() >= 200 && connection.getResponseCode() < 300
                    ? connection.getInputStream()
                    : connection.getErrorStream();
            String response = readAll(stream);
            JSONObject json = new JSONObject(response);
            boolean ok = json.optBoolean("ok", false);
            String newExp = json.optString("newExp", "");
            if (ok && !newExp.trim().isEmpty()) {
                return new PaymentReceipt(receipt.getCode(), receipt.getReference(), receipt.getMethod(),
                        receipt.getChannel(), receipt.getPlanName(), receipt.getAmount(), true, newExp);
            }
        } catch (Exception ignored) {
            // The Firestore request is already pending. Any confirmation problem safely falls back.
        } finally {
            if (connection != null) connection.disconnect();
        }
        return receipt;
    }

    private String confirmUrl() {
        String base = adminBaseUrl.endsWith("/")
                ? adminBaseUrl.substring(0, adminBaseUrl.length() - 1)
                : adminBaseUrl;
        return base + "/api_confirm.php";
    }

    private static String readAll(InputStream stream) throws java.io.IOException {
        if (stream == null) return "{}";
        StringBuilder out = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) out.append(line);
        }
        return out.toString();
    }

    private static String randomCode() {
        StringBuilder out = new StringBuilder(8);
        for (int i = 0; i < 8; i++) {
            out.append(CHARS.charAt(RANDOM.nextInt(CHARS.length())));
        }
        return out.toString().toUpperCase(Locale.ROOT);
    }
}
