package com.example.fitsync.ui.auth;

import android.content.Intent;
import com.example.fitsync.theme.AppSkin;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.example.fitsync.R;
import com.example.fitsync.ui.home.MemberMainActivity;
import com.example.fitsync.util.FaceLoginSetup;
import com.example.fitsync.util.FaceVault;
import com.example.fitsync.util.FormUtils;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public class LoginActivity extends AppCompatActivity {

    private AuthViewModel viewModel;
    private EditText emailInput, passwordInput;
    private TextView emailError, passwordError;
    private TextView passwordToggle;
    private Button loginButton;
    private ProgressBar progressBar;
    private boolean isPasswordVisible = false;
    private Button faceLoginButton;
    private String typedEmail = "", typedPassword = "";   // kept to set up face login after a password login

    /** Result of the face scan: only comes back here when the member must use the password instead. */
    private final ActivityResultLauncher<Intent> faceScan =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                Intent data = result.getData();
                String message = data == null ? null : data.getStringExtra(FaceScanLoginActivity.EXTRA_MESSAGE);
                if (message != null) showFieldError(passwordError, message);
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        viewModel = new ViewModelProvider(this).get(AuthViewModel.class);

        // Already logged in from a previous session? Skip straight to Home.
        if (viewModel.isLoggedIn()) {
            goToHome();
            return;
        }
        // Signed in but the email is not verified: show "Check your email" instead of Home.
        if (viewModel.isSignedInButUnverified()) {
            goToVerifyEmail();
            return;
        }

        setContentView(R.layout.activity_login);
        emailInput = findViewById(R.id.emailInput);
        passwordInput = findViewById(R.id.passwordInput);
        emailError = findViewById(R.id.emailError);
        passwordError = findViewById(R.id.passwordError);
        passwordToggle = findViewById(R.id.passwordToggle);
        loginButton = findViewById(R.id.loginButton);
        faceLoginButton = findViewById(R.id.faceLoginButton);
        progressBar = findViewById(R.id.progressBar);
        TextView registerLink = findViewById(R.id.registerLink);
        TextView backButton = findViewById(R.id.backButton);

        if (passwordToggle != null) {
            passwordToggle.setOnClickListener(v -> togglePasswordVisibility());
        }

        if (backButton != null) {
            backButton.setOnClickListener(v -> {
                if (isTaskRoot()) {
                    startActivity(new Intent(this, LandingActivity.class));
                }
                finish();
            });
        }

        emailInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (emailError != null) emailError.setVisibility(View.GONE);
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        passwordInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (passwordError != null) passwordError.setVisibility(View.GONE);
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        loginButton.setOnClickListener(v -> {
            typedEmail = emailInput.getText().toString().trim();
            typedPassword = passwordInput.getText().toString();
            viewModel.login(typedEmail, typedPassword);
        });
        faceLoginButton.setOnClickListener(v -> startFaceLogin());
        findViewById(R.id.forgotPasswordLink).setOnClickListener(v -> {
            Intent intent = new Intent(this, ForgotPasswordActivity.class);
            intent.putExtra(ForgotPasswordActivity.EXTRA_EMAIL, emailInput.getText().toString().trim());
            startActivity(intent);
        });
        registerLink.setOnClickListener(v ->
                startActivity(new Intent(this, RegisterActivity.class)));

        // Watch the ViewModel and react
        viewModel.isLoading().observe(this, loading -> {
            progressBar.setVisibility(loading ? View.VISIBLE : View.GONE);
            loginButton.setEnabled(!loading);
            faceLoginButton.setEnabled(!loading);
        });

        viewModel.getLoginErrors().observe(this, errors -> {
            if (errors == null) return;
            showFieldError(emailError, errors.get(FormUtils.EMAIL));
            showFieldError(passwordError, errors.get(FormUtils.PASSWORD));
        });

        viewModel.isSuccess().observe(this, ok -> {
            if (Boolean.TRUE.equals(ok)) {
                // remember this member's face + login on this phone, so "Login with face" works next time
                FaceLoginSetup.refresh(this, typedEmail, typedPassword);
                goToHome();
            }
        });

        // Correct password but the email is not verified yet
        viewModel.isVerificationNeeded().observe(this, needed -> {
            if (Boolean.TRUE.equals(needed)) {
                viewModel.resetVerificationNeeded();
                goToVerifyEmail();
            }
        });
    }

    /** "Login with face": email first, then enrolment check, then confirmation, then the camera. */
    private void startFaceLogin() {
        String email = emailInput.getText().toString().trim();
        if (email.isEmpty()) {
            showFieldError(emailError, getString(R.string.face_login_need_email));
            return;
        }
        // Not enrolled on this phone: the camera is never opened.
        if (!FaceVault.isEnrolled(this, email)) {
            AppSkin.show(new MaterialAlertDialogBuilder(this)
                    .setMessage(R.string.face_login_not_enrolled)
                    .setPositiveButton(android.R.string.ok, null)
                    .create());
            return;
        }
        AppSkin.show(new MaterialAlertDialogBuilder(this)
                .setMessage(R.string.face_login_confirm)
                .setPositiveButton(R.string.face_login_proceed, (d, w) -> {
                    Intent intent = new Intent(this, FaceScanLoginActivity.class);
                    intent.putExtra(FaceScanLoginActivity.EXTRA_EMAIL, email);
                    faceScan.launch(intent);
                })
                .setNegativeButton(R.string.face_login_cancel, null)
                .create());
    }

    private void showFieldError(TextView errorTextView, String message) {
        if (errorTextView == null) return;
        if (message != null && !message.isEmpty()) {
            errorTextView.setText(message);
            errorTextView.setVisibility(View.VISIBLE);
        } else {
            errorTextView.setVisibility(View.GONE);
        }
    }

    private void togglePasswordVisibility() {
        if (passwordInput == null) return;
        int selection = passwordInput.getSelectionEnd();
        Typeface typeface = passwordInput.getTypeface();
        if (isPasswordVisible) {
            passwordInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            if (passwordToggle != null) {
                passwordToggle.setText(R.string.login_show);
            }
            isPasswordVisible = false;
        } else {
            passwordInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
            if (passwordToggle != null) {
                passwordToggle.setText(R.string.login_hide);
            }
            isPasswordVisible = true;
        }
        passwordInput.setTypeface(typeface);
        if (selection >= 0) {
            passwordInput.setSelection(selection);
        }
    }

    private void goToVerifyEmail() {
        Intent intent = new Intent(this, VerifyEmailActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void goToHome() {
        Intent intent = new Intent(this, MemberMainActivity.class);
        // Clear the back stack so "Back" on Home doesn't return to Login
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}