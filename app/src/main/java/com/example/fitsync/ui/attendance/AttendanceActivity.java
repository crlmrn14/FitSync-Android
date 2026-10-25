package com.example.fitsync.ui.attendance;

import android.Manifest;
import com.example.fitsync.theme.AppSkin;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;

import com.example.fitsync.R;
import com.example.fitsync.ui.home.HomeViewModel;
import com.example.fitsync.util.MemberQr;
import com.example.fitsync.util.Membership;
import com.google.android.material.button.MaterialButton;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.ResultPoint;
import com.journeyapps.barcodescanner.BarcodeCallback;
import com.journeyapps.barcodescanner.BarcodeResult;
import com.journeyapps.barcodescanner.CameraPreview;
import com.journeyapps.barcodescanner.DecoratedBarcodeView;
import com.journeyapps.barcodescanner.DefaultDecoderFactory;

import java.util.Collections;
import java.util.List;

/**
 * Attendance screen with two modes:
 *  - SCANNER: camera preview that reads QR codes and shows what it read (preview only).
 *  - MY QR:   the member's own QR, drawn by the existing MemberQr / Membership code.
 *
 * Scanning here NEVER checks the member in or out and never writes to Firebase.
 * Check-in / check-out stays on the admin website.
 */
public class AttendanceActivity extends AppCompatActivity {

    private static final int MODE_SCANNER = 0;
    private static final int MODE_MY_QR = 1;
    private static final String STATE_MODE = "mode";
    private static final String STATE_ASKED = "asked_camera";

    private HomeViewModel homeViewModel;

    private TextView modeScannerTab, modeMyQrTab;
    private View scannerPanel, myQrPanel;
    private TextView myQrStatusText;

    private DecoratedBarcodeView scannerView;
    private View statePanel, resultCard;
    private TextView stateTitle, stateBody, resultTitle, resultBody;
    private MaterialButton statePrimaryButton;

    private int mode = MODE_SCANNER;
    private boolean askedForCamera;     // we already showed the system permission dialog once
    private boolean cameraRunning;      // scannerView.resume() is active
    private boolean resultShowing;      // a scan result is on screen, so don't decode again yet
    private Runnable statePrimaryAction;

    private final ActivityResultLauncher<String> cameraPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(),
                    granted -> refreshScanner());

    private final BarcodeCallback scanCallback = new BarcodeCallback() {
        @Override
        public void barcodeResult(BarcodeResult result) {
            onScanned(result == null ? null : result.getText());
        }

        @Override
        public void possibleResultPoints(List<ResultPoint> resultPoints) { }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_attendance);
        homeViewModel = new ViewModelProvider(this).get(HomeViewModel.class);

        modeScannerTab = findViewById(R.id.modeScannerTab);
        modeMyQrTab = findViewById(R.id.modeMyQrTab);
        scannerPanel = findViewById(R.id.scannerPanel);
        myQrPanel = findViewById(R.id.myQrPanel);
        myQrStatusText = findViewById(R.id.myQrStatusText);
        scannerView = findViewById(R.id.scannerView);
        statePanel = findViewById(R.id.statePanel);
        stateTitle = findViewById(R.id.stateTitle);
        stateBody = findViewById(R.id.stateBody);
        statePrimaryButton = findViewById(R.id.statePrimaryButton);
        MaterialButton stateSecondaryButton = findViewById(R.id.stateSecondaryButton);
        resultCard = findViewById(R.id.resultCard);
        resultTitle = findViewById(R.id.resultTitle);
        resultBody = findViewById(R.id.resultBody);
        MaterialButton scanAgainButton = findViewById(R.id.scanAgainButton);

        if (savedInstanceState != null) {
            mode = savedInstanceState.getInt(STATE_MODE, MODE_SCANNER);
            askedForCamera = savedInstanceState.getBoolean(STATE_ASKED, false);
        }

        // Scanner: QR codes only (the member QR is a QR code)
        scannerView.getBarcodeView().setDecoderFactory(
                new DefaultDecoderFactory(Collections.singletonList(BarcodeFormat.QR_CODE)));
        scannerView.setStatusText(getString(R.string.att_scan_hint));
        scannerView.getBarcodeView().addStateListener(new CameraPreview.StateListener() {
            @Override public void previewSized() { }
            @Override public void previewStarted() { }
            @Override public void previewStopped() { }
            @Override
            public void cameraError(Exception error) {
                runOnUiThread(() -> {
                    if (mode == MODE_SCANNER) {
                        showState(R.string.att_cam_error_title, R.string.att_cam_error_body,
                                R.string.att_try_again, AttendanceActivity.this::refreshScanner);
                    }
                });
            }
            public void cameraClosed() { }
        });

        findViewById(R.id.backButton).setOnClickListener(v -> finish());
        modeScannerTab.setOnClickListener(v -> setMode(MODE_SCANNER));
        modeMyQrTab.setOnClickListener(v -> setMode(MODE_MY_QR));
        statePrimaryButton.setOnClickListener(v -> {
            if (statePrimaryAction != null) statePrimaryAction.run();
        });
        stateSecondaryButton.setOnClickListener(v -> setMode(MODE_MY_QR));
        scanAgainButton.setOnClickListener(v -> {
            resultCard.setVisibility(View.GONE);
            resultShowing = false;
            scannerView.decodeSingle(scanCallback);
        });

        // My QR mode: same user data + same QR / eligibility code as the Pass tab
        homeViewModel.getUser().observe(this, user -> {
            if (user == null) return;
            myQrStatusText.setVisibility(View.GONE);
            MemberQr.bind(myQrPanel, user);
        });
        homeViewModel.getError().observe(this, message -> {
            if (homeViewModel.getUser().getValue() == null) {
                myQrStatusText.setText(R.string.att_myqr_error);
                myQrStatusText.setVisibility(View.VISIBLE);
            }
        });

        applyMode();   // visibility only; the camera is started in onResume()
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_MODE, mode);
        outState.putBoolean(STATE_ASKED, askedForCamera);
    }

    @Override
    protected void onResume() {
        super.onResume();
        homeViewModel.loadUser();          // refresh membership each time (like the Pass tab)
        if (mode == MODE_SCANNER) refreshScanner();
    }

    @Override
    protected void onPause() {
        stopCamera();
        super.onPause();
    }

    // ---------------------------------------------------------------- modes

    private void setMode(int newMode) {
        if (newMode == mode) return;
        mode = newMode;
        applyMode();
        if (mode == MODE_SCANNER) {
            refreshScanner();
        } else {
            stopCamera();
        }
    }

    private void applyMode() {
        boolean scanner = mode == MODE_SCANNER;
        modeScannerTab.setSelected(scanner);
        modeMyQrTab.setSelected(!scanner);
        scannerPanel.setVisibility(scanner ? View.VISIBLE : View.GONE);
        myQrPanel.setVisibility(scanner ? View.GONE : View.VISIBLE);
    }

    // -------------------------------------------------------------- scanner

    /** Decides what the Scanner panel shows: camera, permission request, or a problem message. */
    private void refreshScanner() {
        if (mode != MODE_SCANNER) return;

        if (!getPackageManager().hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) {
            showState(R.string.att_no_camera_title, R.string.att_no_camera_body, 0, null);
            return;
        }
        if (hasCameraPermission()) {
            startCamera();
            return;
        }

        stopCamera();
        if (!askedForCamera) {
            // First time on this screen: ask right away (the message is shown behind the dialog)
            askedForCamera = true;
            showState(R.string.att_perm_title, R.string.att_perm_body,
                    R.string.att_perm_allow, this::requestCamera);
            requestCamera();
        } else if (ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.CAMERA)) {
            // Denied once: explain and let the member try again
            showState(R.string.att_perm_title, R.string.att_perm_body,
                    R.string.att_perm_allow, this::requestCamera);
        } else {
            // "Don't ask again" / denied twice: only the system Settings can turn it on now
            showState(R.string.att_perm_denied_title, R.string.att_perm_denied_body,
                    R.string.att_open_settings, this::openAppSettings);
        }
    }

    private boolean hasCameraPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestCamera() {
        cameraPermission.launch(Manifest.permission.CAMERA);
    }

    private void openAppSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getPackageName(), null)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.att_perm_denied_body, Toast.LENGTH_LONG).show();
        }
    }

    private void startCamera() {
        statePanel.setVisibility(View.GONE);
        if (!cameraRunning) {
            scannerView.resume();
            cameraRunning = true;
        }
        if (!resultShowing) {
            scannerView.decodeSingle(scanCallback);   // read one QR, then wait for "Scan again"
        }
    }

    private void stopCamera() {
        if (cameraRunning) {
            scannerView.pause();
            cameraRunning = false;
        }
    }

    /** Covers the preview with a message. primaryLabel = 0 hides the main button. */
    private void showState(int titleRes, int bodyRes, int primaryLabelRes, Runnable primaryAction) {
        stopCamera();
        resultCard.setVisibility(View.GONE);
        resultShowing = false;
        stateTitle.setText(titleRes);
        stateBody.setText(bodyRes);
        statePrimaryAction = primaryAction;
        if (primaryLabelRes == 0 || primaryAction == null) {
            statePrimaryButton.setVisibility(View.GONE);
        } else {
            statePrimaryButton.setText(primaryLabelRes);
            statePrimaryButton.setVisibility(View.VISIBLE);
        }
        statePanel.setVisibility(View.VISIBLE);
    }

    /** Shows what the QR contained. Preview only: nothing is saved, opened or sent anywhere. */
    private void onScanned(String raw) {
        if (mode != MODE_SCANNER) return;
        resultShowing = true;

        boolean blank = raw == null || raw.trim().isEmpty();
        if (blank) {
            resultTitle.setText(R.string.att_result_invalid_title);
            resultTitle.setTextColor(AppSkin.color(this, R.color.fs_red));
            resultBody.setText(R.string.att_result_invalid_body);
        } else {
            // Same member-ID format the website scanner accepts (Membership rules)
            boolean memberId = Membership.memberIdFor(raw, null) != null
                    || com.example.fitsync.util.MemberQrCode.memberIdIn(raw) != null;   // live member QR
            resultTitle.setText(memberId ? R.string.att_result_member : R.string.att_result_other);
            resultTitle.setTextColor(AppSkin.color(this, memberId ? R.color.fs_yellow : R.color.fs_text));
            resultBody.setText(raw.trim());
        }
        resultCard.setVisibility(View.VISIBLE);
    }
}
