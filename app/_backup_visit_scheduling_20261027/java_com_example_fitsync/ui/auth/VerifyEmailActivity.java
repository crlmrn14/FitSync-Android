package com.example.fitsync.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;

import com.example.fitsync.R;
import com.example.fitsync.ui.home.MemberMainActivity;

/**
 * "Check your email". Shown after registering, and after logging in with an unverified account.
 * The member opens the link in the email, comes back and taps "I've verified". Home stays closed
 * until Firebase confirms the email is verified.
 */
public class VerifyEmailActivity extends AppCompatActivity {

    /** true = register() just sent the link, so the Resend cooldown starts right away. */
    public static final String EXTRA_JUST_SENT = "just_sent";
    /** Why the link could not be sent during registration (null when it was sent). */
    public static final String EXTRA_SEND_ERROR = "send_error";

    private VerifyEmailViewModel viewModel;
    private TextView emailText, statusText;
    private Button verifiedButton, resendButton;
    private ProgressBar progressBar;
    private CountDownTimer timer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        viewModel = new ViewModelProvider(this).get(VerifyEmailViewModel.class);

        // Not signed in (for example the session ended): nothing to verify here
        if (!viewModel.hasUser()) {
            goToLanding();
            return;
        }

        setContentView(R.layout.activity_verify_email);
        emailText = findViewById(R.id.emailText);
        statusText = findViewById(R.id.statusText);
        verifiedButton = findViewById(R.id.verifiedButton);
        resendButton = findViewById(R.id.resendButton);
        progressBar = findViewById(R.id.progressBar);
        TextView logoutButton = findViewById(R.id.logoutButton);

        emailText.setText(viewModel.getEmail());

        // Back leaves the app: the registration pages must not be reachable once the account exists
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finishAffinity();
            }
        });

        verifiedButton.setOnClickListener(v ->
                viewModel.checkVerified(getString(R.string.verify_not_yet)));
        resendButton.setOnClickListener(v ->
                viewModel.resend(getString(R.string.verify_sent, viewModel.getEmail())));
        logoutButton.setOnClickListener(v -> {
            viewModel.logout();
            goToLanding();
        });

        viewModel.isLoading().observe(this, loading -> {
            progressBar.setVisibility(loading ? View.VISIBLE : View.GONE);
            verifiedButton.setEnabled(!loading);
            updateResendButton();
        });

        viewModel.getStatus().observe(this, status -> {
            if (status == null || status.text == null || status.text.isEmpty()) {
                statusText.setVisibility(View.GONE);
                return;
            }
            statusText.setText(status.text);
            statusText.setTextColor(ContextCompat.getColor(this,
                    status.isError ? R.color.fs_red : R.color.fs_yellow));
            statusText.setVisibility(View.VISIBLE);
        });

        viewModel.isVerified().observe(this, ok -> {
            if (Boolean.TRUE.equals(ok)) goToHome();
        });

        viewModel.getCooldownChanged().observe(this, changed -> startTimer());

        // First time here after registering: say what happened (and start the wait if the link went out)
        if (savedInstanceState == null && getIntent().hasExtra(EXTRA_JUST_SENT)) {
            String sendError = getIntent().getStringExtra(EXTRA_SEND_ERROR);
            if (sendError == null) {
                viewModel.showStatus(getString(R.string.verify_sent, viewModel.getEmail()), false);
                viewModel.startCooldown();
            } else {
                viewModel.showStatus(sendError, true);
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (resendButton != null) startTimer();
    }

    @Override
    protected void onPause() {
        stopTimer();
        super.onPause();
    }

    // ------------------------------------------------------------------ Resend countdown

    private void startTimer() {
        stopTimer();
        long left = viewModel.cooldownLeftMs();
        if (left <= 0) {
            updateResendButton();
            return;
        }
        resendButton.setEnabled(false);
        timer = new CountDownTimer(left, 1000) {
            @Override
            public void onTick(long millisUntilFinished) {
                int seconds = (int) Math.ceil(millisUntilFinished / 1000.0);
                resendButton.setText(getString(R.string.verify_resend_wait, seconds));
            }

            @Override
            public void onFinish() {
                updateResendButton();
            }
        }.start();
    }

    private void stopTimer() {
        if (timer != null) {
            timer.cancel();
            timer = null;
        }
    }

    private void updateResendButton() {
        if (resendButton == null) return;
        boolean loading = Boolean.TRUE.equals(viewModel.isLoading().getValue());
        boolean waiting = viewModel.cooldownLeftMs() > 0;
        resendButton.setEnabled(!loading && !waiting);
        if (!waiting) resendButton.setText(R.string.verify_resend);
    }

    // ------------------------------------------------------------------ navigation

    private void goToHome() {
        Intent intent = new Intent(this, MemberMainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void goToLanding() {
        Intent intent = new Intent(this, LandingActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}
