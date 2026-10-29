package com.example.fitsync.util;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.widget.Toast;

import com.example.fitsync.R;
import com.example.fitsync.data.AuthRepository;
import com.example.fitsync.data.model.User;
import com.google.mlkit.vision.face.FaceDetection;
import com.google.mlkit.vision.face.FaceDetector;
import com.google.mlkit.vision.face.FaceDetectorOptions;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Called right after a successful PASSWORD login. If the member allows face check-in and has a profile
 * picture, remembers their face + login on this phone (FaceVault). Otherwise removes any old entry.
 * When face check-in is on, a short message says whether face login is ready, or why not.
 */
public final class FaceLoginSetup {

    private static final ExecutorService POOL = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private FaceLoginSetup() { }

    public static void refresh(Context context, String email, String password) {
        Context app = context.getApplicationContext();
        new AuthRepository().loadCurrentUser(new AuthRepository.UserCallback() {
            @Override
            public void onUserLoaded(User user) {
                POOL.execute(() -> enroll(app, email, password, user));
            }

            @Override
            public void onError(String message) {
                android.util.Log.w("FaceLogin", "profile not loaded: " + message);
                tell(app, R.string.face_setup_failed);     // try again at the next password login
            }
        });
    }

    /**
     * Call after the member changes the profile picture or switches "Allow face check-in" on.
     * Needs no password: it reuses the one saved at the last password login.
     * Returns false (through onNeedsPassword) when no password is saved yet.
     */
    public static void refreshFromProfile(Context context, String email, Runnable onNeedsPassword) {
        Context app = context.getApplicationContext();
        String password = FaceVault.password(app, email);
        if (password == null) {
            if (onNeedsPassword != null) onNeedsPassword.run();
            return;
        }
        new AuthRepository().loadCurrentUser(new AuthRepository.UserCallback() {
            @Override
            public void onUserLoaded(User user) {
                POOL.execute(() -> enroll(app, email, password, user));
            }

            @Override
            public void onError(String message) {
                android.util.Log.w("FaceLogin", "profile not loaded: " + message);
                tell(app, R.string.face_setup_failed);
            }
        });
    }

    private static void enroll(Context app, String email, String password, User user) {
        String url = user.getPhotoUrl();
        if (!user.isFaceConsent()) {                       // member opted out: forget everything (no message)
            FaceVault.clear(app, email);
            return;
        }
        boolean wasReady = FaceVault.isEnrolled(app, email);
        // Consent is on: always keep the credential, so a picture added LATER can still be enrolled.
        FaceVault.savePassword(app, email, password);
        if (url == null || !url.startsWith("data:")) {
            FaceVault.clearEmbedding(app, email);          // no picture yet
            tell(app, R.string.face_setup_no_photo);
            return;
        }
        FaceEmbedder embedder = null;
        FaceDetector detector = null;
        try {
            int comma = url.indexOf(',');
            byte[] bytes = Base64.decode(url.substring(comma + 1), Base64.DEFAULT);
            Bitmap photo = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            if (photo == null) {
                FaceVault.clearEmbedding(app, email);
                tell(app, R.string.face_setup_no_face);
                return;
            }
            detector = FaceDetection.getClient(new FaceDetectorOptions.Builder()
                    .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE).build());
            embedder = new FaceEmbedder(app);
            float[] embedding = embedder.embedPhoto(detector, photo);
            if (embedding == null) {                       // no usable face in the photo
                FaceVault.clearEmbedding(app, email);
                tell(app, R.string.face_setup_no_face);
            } else {
                FaceVault.saveEmbedding(app, email, embedding);
                if (!FaceVault.isEnrolled(app, email)) tell(app, R.string.face_setup_failed);   // the save did not stick
                else if (!wasReady) tell(app, R.string.face_setup_ready);                      // newly set up on this phone
            }
        } catch (Throwable e) {
            android.util.Log.e("FaceLogin", "enrol failed", e);            // was silent before
            FaceVault.clearEmbedding(app, email);
            tell(app, R.string.face_setup_failed);
        } finally {
            if (embedder != null) embedder.close();
            if (detector != null) detector.close();
        }
    }

    /** Short message on screen; safe to call from any thread. */
    private static void tell(Context app, int message) {
        MAIN.post(() -> Toast.makeText(app, message, Toast.LENGTH_LONG).show());
    }
}
