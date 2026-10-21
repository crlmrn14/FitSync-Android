package com.example.fitsync.ui.auth;

import android.os.Bundle;
import android.os.CountDownTimer;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;

import com.example.fitsync.R;

/** "Forgot password": enter your email, get a reset link. The new password is set on the page the link opens. */
public class ForgotPasswordActivity extends AppCompatActivity {

    public static final String EXTRA_EMAIL = "email";

    private ForgotPasswordViewModel viewModel;
    private EditText emailInput;
    private TextView statusText;
    private Button sendButton;
    private ProgressBar progressBar;
    private CountDownTimer timer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_forgot_password);
        viewModel = new ViewModelProvider(this).get(ForgotPasswordViewModel.class);

        emailInput = findViewById(R.id.emailInput);
        statusText = findViewById(R.id.statusText);
        sendButton = findViewById(R.id.sendButton);
        progressBar = findViewById(R.id.progressBar);
        findViewById(R.id.backButton).setOnClickListener(v -> finish());

        if (savedInstanceState == null) {
            String prefill = getIntent().getStringExtra(EXTRA_EMAIL);
            if (prefill != null) emailInput.setText(prefill);
        }

        emailInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                statusText.setVisibility(View.GONE);
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        emailInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) { submit(); return true; }
            return false;
        });
        sendButton.setOnClickListener(v -> submit());

        viewModel.isLoading().observe(this, loading -> {
            progressBar.setVisibility(loading ? View.VISIBLE : View.GONE);
            updateButton();
        });
        viewModel.getStatus().observe(this, status -> {
            if (status == null) return;
            statusText.setText(status.text);
            statusText.setTextColor(ContextCompat.getColor(this,
                    status.isError ? R.color.fs_red : R.color.fs_yellow));
            statusText.setVisibility(View.VISIBLE);
        });
        viewModel.getCooldownChanged().observe(this, changed -> startTimer());
    }

    private void submit() {
        viewModel.send(emailInput.getText().toString().trim(),
                getString(R.string.forgot_email_empty),
                getString(R.string.forgot_email_invalid),
                getString(R.string.forgot_sent));
    }

    @Override
    protected void onResume() {
        super.onResume();
        startTimer();
    }

    @Override
    protected void onPause() {
        stopTimer();
        super.onPause();
    }

    private void startTimer() {
        stopTimer();
        long left = viewModel.cooldownLeftMs();
        if (left <= 0) {
            updateButton();
            return;
        }
        sendButton.setEnabled(false);
        timer = new CountDownTimer(left, 1000) {
            @Override
            public void onTick(long millisUntilFinished) {
                int seconds = (int) Math.ceil(millisUntilFinished / 1000.0);
                sendButton.setText(getString(R.string.forgot_wait, seconds));
            }

            @Override
            public void onFinish() {
                updateButton();
            }
        }.start();
    }

    private void stopTimer() {
        if (timer != null) {
            timer.cancel();
            timer = null;
        }
    }

    private void updateButton() {
        boolean loading = Boolean.TRUE.equals(viewModel.isLoading().getValue());
        boolean waiting = viewModel.cooldownLeftMs() > 0;
        sendButton.setEnabled(!loading && !waiting);
        if (!waiting) sendButton.setText(R.string.forgot_send);
    }
}
