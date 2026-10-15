package com.example.fitsync.data;

import android.util.Base64;

import com.example.fitsync.data.model.User;
import com.google.firebase.auth.FirebaseAuth;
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

    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final CollectionReference usersRef =
            FirebaseFirestore.getInstance().collection("users");

    public boolean isLoggedIn() {
        return auth.getCurrentUser() != null;
    }

    /**
     * Step 1: create the Firebase Auth account (email + password).
     * Step 2: save the full profile in Firestore at users/{uid}.
     * "details" carries everything from the "More about you" page.
     */
    public void register(String email, String password, User details, ResultCallback callback) {
        auth.createUserWithEmailAndPassword(email, password)
                .addOnSuccessListener(result -> {
                    FirebaseUser firebaseUser = result.getUser();
                    if (firebaseUser == null) {
                        callback.onError("Registration failed. Please try again.");
                        return;
                    }
                    saveProfile(firebaseUser, details, callback);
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

        usersRef.document(uid).set(profile)
                .addOnSuccessListener(unused -> callback.onSuccess())
                .addOnFailureListener(e -> {
                    firebaseUser.delete(); // don't leave an account without a profile
                    callback.onError("Could not save profile: " + e.getMessage());
                });
    }

    public void login(String email, String password, ResultCallback callback) {
        auth.signInWithEmailAndPassword(email, password)
                .addOnSuccessListener(result -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(e.getMessage()));
    }

    public void logout() {
        auth.signOut();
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