package com.example.fitsync.ui.auth;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.media.Image;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.WindowManager;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;

import com.example.fitsync.R;
import com.example.fitsync.data.AuthRepository;
import com.example.fitsync.data.model.User;
import com.example.fitsync.ui.home.MemberMainActivity;
import com.example.fitsync.util.FaceEmbedder;
import com.example.fitsync.util.FaceVault;
import com.google.android.gms.tasks.Tasks;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.firebase.auth.FirebaseAuth;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.face.Face;
import com.google.mlkit.vision.face.FaceDetection;
import com.google.mlkit.vision.face.FaceDetector;
import com.google.mlkit.vision.face.FaceDetectorOptions;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Face login. Steps: find ONE centred face -> ask for one blink (a photo held up cannot blink)
 * -> compare 3 frames with the face saved on this phone -> only then sign in to Firebase with the
 * credential kept in FaceVault -> check the account still allows face login -> Home.
 *
 * Opened by LoginActivity with EXTRA_EMAIL. Finishes with RESULT_CANCELED and EXTRA_MESSAGE when the
 * member must use the password instead.
 */
public class FaceScanLoginActivity extends AppCompatActivity {

    public static final String EXTRA_EMAIL = "email";
    public static final String EXTRA_MESSAGE = "message";

    /** Cosine similarity needed to accept. Tune it: log your own score and a friend's score. */
    private static final float THRESHOLD = 0.55f;
    private static final int FRAMES_TO_CHECK = 3;
    private static final int MAX_TRIES = 3;
    private static final long TIMEOUT_MS = 40_000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService analysisExecutor = Executors.newSingleThreadExecutor();

    private PreviewView previewView;
    private TextView statusText;
    private ProgressBar progress;

    private String email;
    private float[] reference;           // the enrolled face, from FaceVault
    private FaceEmbedder embedder;
    private FaceDetector detector;
    private ProcessCameraProvider cameraProvider;

    // scan state (touched only on the analysis thread, except 'finished')
    private volatile boolean finished = false;
    private int stage = 0;               // 0 wait eyes open, 1 wait eyes closed, 2 wait eyes open again, 3 compare
    private int tries = 0;
    private long blinkDeadline = 0;
    private final List<Float> scores = new ArrayList<>();
    private long startedAt;

    private final ActivityResultLauncher<String> askCamera =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) startCamera();
                else leave(R.string.face_scan_denied);
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_face_scan_login);
        previewView = findViewById(R.id.previewView);
        statusText = findViewById(R.id.statusText);
        progress = findViewById(R.id.progress);
        findViewById(R.id.cancelButton).setOnClickListener(v -> finish());

        email = getIntent().getStringExtra(EXTRA_EMAIL);
        reference = email == null ? null : FaceVault.embedding(this, email);
        if (reference == null) {                    // not enrolled on this phone: never open the camera
            leave(R.string.face_login_not_enrolled);
            return;
        }
        try {
            embedder = new FaceEmbedder(this);
        } catch (Exception e) {                     // model file missing from assets
            leave(R.string.face_scan_no_model);
            return;
        }
        detector = FaceDetection.getClient(new FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)   // eye-open chances
                .setMinFaceSize(0.3f)
                .build());

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        } else {
            askCamera.launch(Manifest.permission.CAMERA);
        }
    }

    // ------------------------------------------------------------------ camera

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            try {
                cameraProvider = future.get();
                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(previewView.getSurfaceProvider());
                ImageAnalysis analysis = new ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build();
                analysis.setAnalyzer(analysisExecutor, this::analyze);
                startedAt = SystemClock.elapsedRealtime();
                cameraProvider.unbindAll();
                cameraProvider.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, preview, analysis);
                say(R.string.face_scan_centre);
            } catch (Exception e) {
                leave(R.string.face_scan_failed);
            }
        }, ContextCompat.getMainExecutor(this));
    }

    // ------------------------------------------------------------------ one camera frame (background thread)

    private void analyze(ImageProxy proxy) {
        try {
            if (finished) return;
            if (SystemClock.elapsedRealtime() - startedAt > TIMEOUT_MS) {
                fail(R.string.face_scan_failed);
                return;
            }
            Image media = proxy.getImage();
            if (media == null) return;
            int rotation = proxy.getImageInfo().getRotationDegrees();
            List<Face> faces = Tasks.await(detector.process(InputImage.fromMediaImage(media, rotation)));

            if (faces.size() != 1) {
                stage = 0;
                scores.clear();
                say(faces.isEmpty() ? R.string.face_scan_centre : R.string.face_scan_one);
                return;
            }
            Face face = faces.get(0);
            int w = rotation % 180 == 0 ? proxy.getWidth() : proxy.getHeight();     // upright size
            int h = rotation % 180 == 0 ? proxy.getHeight() : proxy.getWidth();
            Rect box = face.getBoundingBox();
            boolean centred = Math.abs(box.centerX() - w * 0.5f) < w * 0.22f
                    && Math.abs(box.centerY() - h * 0.38f) < h * 0.22f
                    && box.width() > w * 0.22f;
            if (!centred) {
                stage = 0;
                scores.clear();
                say(R.string.face_scan_centre);
                return;
            }

            Float left = face.getLeftEyeOpenProbability(), right = face.getRightEyeOpenProbability();
            if (left == null || right == null) return;
            float bothOpen = Math.min(left, right), anyOpen = Math.max(left, right);

            switch (stage) {
                case 0:                                            // wait for open eyes, then ask for a blink
                    say(R.string.face_scan_blink);
                    if (bothOpen > 0.7f) { stage = 1; blinkDeadline = SystemClock.elapsedRealtime() + 8000; }
                    break;
                case 1:                                            // eyes must close
                    if (anyOpen < 0.3f) stage = 2;
                    else if (SystemClock.elapsedRealtime() > blinkDeadline) stage = 0;
                    break;
                case 2:                                            // and open again = a real blink
                    if (bothOpen > 0.7f) { stage = 3; scores.clear(); say(R.string.face_scan_checking); }
                    break;
                default:                                           // compare this frame with the enrolled face
                    compareFrame(proxy, rotation, box);
            }
        } catch (Exception ignored) {
            // skip this frame
        } finally {
            proxy.close();
        }
    }

    private void compareFrame(ImageProxy proxy, int rotation, Rect box) {
        Bitmap frame = proxy.toBitmap();
        if (rotation != 0) {
            Matrix m = new Matrix();
            m.postRotate(rotation);
            frame = Bitmap.createBitmap(frame, 0, 0, frame.getWidth(), frame.getHeight(), m, true);
        }
        Bitmap crop = FaceEmbedder.crop(frame, box);
        if (crop == null) return;
        scores.add(FaceEmbedder.similarity(reference, embedder.embed(crop)));
        if (scores.size() < FRAMES_TO_CHECK) return;

        float sum = 0;
        for (float s : scores) sum += s;
        float average = sum / scores.size();
        android.util.Log.d("FaceLogin", "similarity=" + average);    // use this to tune THRESHOLD
        if (average >= THRESHOLD) {
            finished = true;                                          // MATCH: now (and only now) sign in
            main.post(this::signIn);
        } else if (++tries >= MAX_TRIES) {
            fail(R.string.face_scan_failed);
        } else {
            stage = 0;
            scores.clear();
            say(R.string.face_scan_retry);
        }
    }

    // ------------------------------------------------------------------ after a match

    private void signIn() {
        progress.setVisibility(View.VISIBLE);
        say(R.string.face_scan_checking);
        String password = FaceVault.password(this, email);
        if (password == null) { leave(R.string.face_scan_stale); return; }
        FirebaseAuth.getInstance().signInWithEmailAndPassword(email, password)
                .addOnSuccessListener(result -> {
                    // Face login is only for verified accounts; an unverified one must use the password
                    // screen, which leads to "Check your email".
                    if (result.getUser() == null || !result.getUser().isEmailVerified()) {
                        FirebaseAuth.getInstance().signOut();
                        leave(R.string.face_scan_unverified);
                        return;
                    }
                    verifyAccount();
                })
                .addOnFailureListener(e -> {                           // password changed elsewhere
                    FaceVault.clear(this, email);
                    leave(R.string.face_scan_stale);
                });
    }

    /** Signed in, but the account must still allow face login (the member may have switched it off). */
    private void verifyAccount() {
        new AuthRepository().loadCurrentUser(new AuthRepository.UserCallback() {
            @Override
            public void onUserLoaded(User user) {
                String photo = user.getPhotoUrl();
                if (user.isFaceConsent() && photo != null && !photo.isEmpty()) {
                    success();
                } else {
                    FirebaseAuth.getInstance().signOut();
                    FaceVault.clear(FaceScanLoginActivity.this, email);
                    leave(R.string.face_scan_off);
                }
            }

            @Override
            public void onError(String message) {
                FirebaseAuth.getInstance().signOut();
                leave(R.string.face_scan_failed);
            }
        });
    }

    private void success() {
        progress.setVisibility(View.GONE);
        statusText.setText(R.string.face_scan_ok);
        if (cameraProvider != null) cameraProvider.unbindAll();
        main.postDelayed(() -> {
            Intent intent = new Intent(this, MemberMainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
        }, 900);
    }

    // ------------------------------------------------------------------ helpers

    private void say(@StringRes int text) {
        main.post(() -> statusText.setText(text));
    }

    private void fail(@StringRes int text) {
        finished = true;
        main.post(() -> leave(text));
    }

    /** Back to the login screen with a message; the password login stays available. */
    private void leave(@StringRes int text) {
        Intent data = new Intent().putExtra(EXTRA_MESSAGE, getString(text));
        setResult(RESULT_CANCELED, data);
        finish();
    }

    @Override
    protected void onDestroy() {
        finished = true;
        super.onDestroy();
        if (cameraProvider != null) cameraProvider.unbindAll();
        // close the models after the frame being analysed (if any) is done
        analysisExecutor.execute(() -> {
            if (detector != null) detector.close();
            if (embedder != null) embedder.close();
        });
        analysisExecutor.shutdown();
    }
}
