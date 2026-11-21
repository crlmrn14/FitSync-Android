package com.example.fitsync.data;

import android.util.Base64;

import com.example.fitsync.data.model.User;
import com.google.firebase.FirebaseNetworkException;
import com.google.firebase.FirebaseTooManyRequestsException;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import com.google.firebase.auth.FirebaseAuthInvalidUserException;
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** The ONLY class that talks to Firebase for accounts (Auth + Firestore). */
public class AuthRepository {

    public interface ResultCallback {
        void onSuccess();
        void onError(String message);
    }

    public interface UserCallback {
        void onUserLoaded(User user);
        void onError(String message);
    }

    /** Registration result. emailError is null when the verification link was sent, otherwise why it was not. */
    public interface RegisterCallback {
        void onRegistered(String emailError);
        void onError(String message);
    }

    /** Result of "I've verified": verified = true only when Firebase says the email link was opened. */
    public interface VerifiedCallback {
        void onChecked(boolean verified);
        void onError(String message);
    }

    /** Shown for Firebase's "too many requests" error. The screen compares against it to start the cooldown. */
    public static final String MSG_TOO_MANY_REQUESTS =
            "Too many requests. Please wait a few minutes before trying again.";

    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final CollectionReference usersRef =
            FirebaseFirestore.getInstance().collection("users");

    /** True only for a signed-in user whose email has been verified. */
    public boolean isLoggedIn() {
        FirebaseUser user = auth.getCurrentUser();
        return user != null && user.isEmailVerified();
    }

    /** Signed in, but the email link has not been opened yet: the "Check your email" screen applies. */
    public boolean needsVerification() {
        FirebaseUser user = auth.getCurrentUser();
        return user != null && !user.isEmailVerified();
    }

    /** Email of the signed-in user (shown on the "Check your email" screen), or null. */
    public String currentEmail() {
        FirebaseUser user = auth.getCurrentUser();
        return user == null ? null : user.getEmail();
    }

    /**
     * Step 1: create the Firebase Auth account (email + password).
     * Step 2: save the full profile in Firestore at users/{uid}.
     * Step 3: send the verification link. If only this step fails the account is still created:
     *         the member lands on "Check your email" and can tap Resend (see RegisterCallback).
     * "details" carries everything from the "More about you" page.
     */
    public void register(String email, String password, User details, RegisterCallback callback) {
        auth.createUserWithEmailAndPassword(email, password)
                .addOnSuccessListener(result -> {
                    FirebaseUser firebaseUser = result.getUser();
                    if (firebaseUser == null) {
                        callback.onError("Registration failed. Please try again.");
                        return;
                    }
                    saveProfile(firebaseUser, details, new ResultCallback() {
                        @Override
                        public void onSuccess() {
                            sendVerificationTo(firebaseUser, new ResultCallback() {
                                @Override
                                public void onSuccess() { callback.onRegistered(null); }

                                @Override
                                public void onError(String message) { callback.onRegistered(message); }
                            });
                        }

                        @Override
                        public void onError(String message) { callback.onError(message); }
                    });
                })
                .addOnFailureListener(e -> callback.onError(e.getMessage()));
    }

    private void saveProfile(FirebaseUser firebaseUser, User details, ResultCallback callback) {
        String uid = firebaseUser.getUid();

        Map<String, Object> profile = new HashMap<>();
        profile.put("memberId", "FS-" + uid.substring(0, 8).toUpperCase(Locale.ROOT));
        profile.put("firstName", details.getFirstName());
        profile.put("lastName", details.getLastName());
        profile.put("email", details.getEmail());
        profile.put("phone", details.getPhone());
        profile.put("birthdate", details.getBirthdate());   // "yyyy-MM-dd"
        profile.put("gender", details.getGender());
        profile.put("region", details.getRegion());
        profile.put("province", details.getProvince());
        profile.put("city", details.getCity());
        profile.put("barangay", details.getBarangay());
        profile.put("role", "member");
        profile.put("accountStatus", "active");
        profile.put("createdAt", System.currentTimeMillis());
        profile.put("qrSecret", com.example.fitsync.util.MemberQrCode.newSecret());   // live attendance QR

        usersRef.document(uid).set(profile)
                .addOnSuccessListener(unused -> callback.onSuccess())
                .addOnFailureListener(e -> {
                    firebaseUser.delete(); // don't leave an account without a profile
                    callback.onError("Could not save profile: " + e.getMessage());
                });
    }
        System.out.println("Ano ba"); //this is to test the new branch
        System.out.println("HUSS HUSS HUSS"); //this is to test the new branch
    public void login(String email, String password, ResultCallback callback) {
        auth.signInWithEmailAndPassword(email, password)
                .addOnSuccessListener(result -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(e.getMessage()));
    }

    public void logout() {
        auth.signOut();
    }

    // ------------------------------------------------------------------ email verification

    private void sendVerificationTo(FirebaseUser user, ResultCallback callback) {
        user.sendEmailVerification()
                .addOnSuccessListener(unused -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(readableError(e)));
    }

    /** "Resend link" on the Check your email screen. */
    public void resendVerification(ResultCallback callback) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            callback.onError("Your session has ended. Please log in again.");
            return;
        }
        if (user.isEmailVerified()) {
            callback.onError("Your email is already verified. Tap \"I\u2019ve verified\".");
            return;
        }
        sendVerificationTo(user, callback);
    }

    /**
     * "I've verified": asks Firebase for the latest account state. When the email is verified it also
     * refreshes the sign-in token, because Firestore's rules read email_verified from that token and
     * would otherwise keep refusing the profile until the token expires (up to an hour).
     */
    public void checkVerified(VerifiedCallback callback) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            callback.onError("Your session has ended. Please log in again.");
            return;
        }
        user.reload()
                .addOnSuccessListener(unused -> {
                    FirebaseUser fresh = auth.getCurrentUser();
                    if (fresh == null) {
                        callback.onError("Your session has ended. Please log in again.");
                    } else if (!fresh.isEmailVerified()) {
                        callback.onChecked(false);
                    } else {
                        fresh.getIdToken(true)
                                .addOnSuccessListener(token -> callback.onChecked(true))
                                .addOnFailureListener(e -> callback.onError(readableError(e)));
                    }
                })
                .addOnFailureListener(e -> callback.onError(readableError(e)));
    }

    // ------------------------------------------------------------------ forgot password

    /**
     * Sends Firebase's password reset email. The link opens Firebase's page where the member sets a NEW password.
     * "No account with this email" is reported as success on purpose, so the screen never reveals who is registered.
     */
    public void sendPasswordReset(String email, ResultCallback callback) {
        auth.sendPasswordResetEmail(email)
                .addOnSuccessListener(unused -> callback.onSuccess())
                .addOnFailureListener(e -> {
                    boolean noAccount = e instanceof FirebaseAuthInvalidUserException
                            && !"ERROR_USER_DISABLED".equals(((FirebaseAuthInvalidUserException) e).getErrorCode());
                    if (noAccount) callback.onSuccess();
                    else callback.onError(readableError(e));
                });
    }

    /** Turns a Firebase exception into a short message a member can understand. */
    static String readableError(Exception e) {
        if (e instanceof FirebaseTooManyRequestsException) return MSG_TOO_MANY_REQUESTS;
        if (e instanceof FirebaseNetworkException) {
            return "No internet connection. Check your network and try again.";
        }
        if (e instanceof FirebaseAuthRecentLoginRequiredException) {
            return "For your security, please log in again and retry.";
        }
        if (e instanceof FirebaseAuthInvalidUserException) {
            String code = ((FirebaseAuthInvalidUserException) e).getErrorCode();
            return "ERROR_USER_DISABLED".equals(code)
                    ? "This account has been disabled."
                    : "Your session has ended. Please log in again.";
        }
        if (e instanceof FirebaseAuthException) {
            String code = ((FirebaseAuthException) e).getErrorCode();
            if ("ERROR_INVALID_USER_TOKEN".equals(code) || "ERROR_USER_TOKEN_EXPIRED".equals(code)) {
                return "Your session has ended. Please log in again.";
            }
        }
        String message = e.getMessage() == null ? "" : e.getMessage().toLowerCase(Locale.ROOT);
        if (message.contains("too many") || message.contains("blocked all requests")) return MSG_TOO_MANY_REQUESTS;
        if (message.contains("network")) return "No internet connection. Check your network and try again.";
        return "Something went wrong. Please try again in a moment.";
    }

    public void loadCurrentUser(UserCallback callback) {
        FirebaseUser firebaseUser = auth.getCurrentUser();
        if (firebaseUser == null) {
            callback.onError("Not logged in.");
            return;
        }
        usersRef.document(firebaseUser.getUid()).get()
                .addOnSuccessListener(snapshot -> {
                    User user = snapshot.toObject(User.class);
                    if (user == null) {
                        callback.onError("Profile not found.");
                    } else {
                        callback.onUserLoaded(user);
                    }
                })
                .addOnFailureListener(e -> callback.onError(e.getMessage()));
    }

    /**
     * Only these fields can be changed by the member:
     * first name, last name, region, province, city, barangay.
     * (update() changes just these fields and leaves the rest of the document alone.)
     */
    public void updateProfile(String firstName, String lastName, String region,
                              String province, String city, String barangay,
                              ResultCallback callback) {
        FirebaseUser firebaseUser = auth.getCurrentUser();
        if (firebaseUser == null) {
            callback.onError("Not logged in.");
            return;
        }
        Map<String, Object> changes = new HashMap<>();
        changes.put("firstName", firstName);
        changes.put("lastName", lastName);
        changes.put("region", region);
        changes.put("province", province);
        changes.put("city", city);
        changes.put("barangay", barangay);
        changes.put("updatedAt", System.currentTimeMillis());

        usersRef.document(firebaseUser.getUid()).update(changes)
                .addOnSuccessListener(unused -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError("Could not update profile: " + e.getMessage()));
    }

    /**
     * Face check-in: saves the selfie (small JPEG bytes) as a base64 data URL in users/{uid}.photoUrl.
     * No Firebase Storage is needed (Storage requires the Blaze plan). The admin website reads
     * data: pictures from this field too.
     */
    public void uploadProfilePhoto(byte[] jpeg, ResultCallback callback) {
        FirebaseUser firebaseUser = auth.getCurrentUser();
        if (firebaseUser == null) {
            callback.onError("Not logged in.");
            return;
        }
        Map<String, Object> changes = new HashMap<>();
        changes.put("photoUrl", "data:image/jpeg;base64," + Base64.encodeToString(jpeg, Base64.NO_WRAP));
        changes.put("updatedAt", System.currentTimeMillis());

        usersRef.document(firebaseUser.getUid()).update(changes)
                .addOnSuccessListener(unused -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError("Could not save photo: " + e.getMessage()));
    }

    /**
     * Live attendance QR: saves users/{uid}.qrSecret (64 hex characters). Firestore rules allow this only
     * while the profile has no secret yet, so a member who registered before this update gets one once.
     */
    public void saveQrSecret(String secret, ResultCallback callback) {
        FirebaseUser firebaseUser = auth.getCurrentUser();
        if (firebaseUser == null) {
            callback.onError("Not logged in.");
            return;
        }
        Map<String, Object> changes = new HashMap<>();
        changes.put("qrSecret", secret);
        changes.put("updatedAt", System.currentTimeMillis());

        usersRef.document(firebaseUser.getUid()).update(changes)
                .addOnSuccessListener(unused -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError("Could not set up your QR: " + e.getMessage()));
    }

    /** "Allow face check-in" switch -> users/{uid}.faceConsent (true or false). */
    public void updateFaceConsent(boolean allowed, ResultCallback callback) {
        FirebaseUser firebaseUser = auth.getCurrentUser();
        if (firebaseUser == null) {
            callback.onError("Not logged in.");
            return;
        }
        Map<String, Object> changes = new HashMap<>();
        changes.put("faceConsent", allowed);
        changes.put("updatedAt", System.currentTimeMillis());

        usersRef.document(firebaseUser.getUid()).update(changes)
                .addOnSuccessListener(unused -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError("Could not save your choice: " + e.getMessage()));
    }
}