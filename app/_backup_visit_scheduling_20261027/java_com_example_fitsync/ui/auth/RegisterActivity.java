package com.example.fitsync.ui.auth;

import android.content.Intent;
import com.example.fitsync.theme.AppSkin;
import android.graphics.Color;
import android.os.Bundle;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.example.fitsync.R;
import com.example.fitsync.util.FormUtils;
import com.example.fitsync.util.PasswordValidator;
import com.google.android.material.textfield.TextInputLayout;

import java.util.Map;

/** Registration step 1 of 2: email + password. "Next" opens the "More about you" page. */
public class RegisterActivity extends AppCompatActivity {

    private static final int GREEN = Color.parseColor("#FFD60A");
    private static final int GREY = Color.parseColor("#9A9CA6");

    private AuthViewModel viewModel;
    private EditText emailInput, passwordInput, confirmPasswordInput;
    private TextInputLayout emailLayout, passwordLayout, confirmPasswordLayout;
    private TextView passwordRules;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_register);
        viewModel = new ViewModelProvider(this).get(AuthViewModel.class);

        emailInput = findViewById(R.id.emailInput);
        passwordInput = findViewById(R.id.passwordInput);
        confirmPasswordInput = findViewById(R.id.confirmPasswordInput);
        emailLayout = findViewById(R.id.emailLayout);
        passwordLayout = findViewById(R.id.passwordLayout);
        confirmPasswordLayout = findViewById(R.id.confirmPasswordLayout);
        passwordRules = findViewById(R.id.passwordRules);
        Button nextButton = findViewById(R.id.nextButton);
        TextView loginLink = findViewById(R.id.loginLink);
        TextView backButton = findViewById(R.id.backButton);
        backButton.setOnClickListener(v -> finish());

        FormUtils.colorAsterisks(findViewById(android.R.id.content)); // red * on required labels
        FormUtils.clearErrorOnChange(emailLayout, emailInput);
        FormUtils.clearErrorOnChange(passwordLayout, passwordInput);
        FormUtils.clearErrorOnChange(confirmPasswordLayout, confirmPasswordInput);

        // Live checklist: updates (and turns green) while the user types the password
        showPasswordRules("");
        passwordInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                showPasswordRules(s.toString());
            }
            @Override public void afterTextChanged(Editable s) { }
        });

        nextButton.setOnClickListener(v -> {
            String email = emailInput.getText().toString();
            String password = passwordInput.getText().toString();
            String confirmPassword = confirmPasswordInput.getText().toString();

            Map<String, String> errors = viewModel.validateCredentials(email, password, confirmPassword);
            FormUtils.setError(emailLayout, errors.get(FormUtils.EMAIL));       // null = no error
            FormUtils.setError(passwordLayout, errors.get(FormUtils.PASSWORD));
            FormUtils.setError(confirmPasswordLayout, errors.get(FormUtils.CONFIRM_PASSWORD));

            if (errors.isEmpty()) {
                Intent intent = new Intent(this, RegisterDetailsActivity.class);
                intent.putExtra(RegisterDetailsActivity.EXTRA_EMAIL, email.trim());
                intent.putExtra(RegisterDetailsActivity.EXTRA_PASSWORD, password);
                startActivity(intent);
            }
        });
        loginLink.setOnClickListener(v -> {
            startActivity(new Intent(this, LoginActivity.class));
            finish();
        });
    }

    /** "Your password needs:" followed by one line per rule - green with a tick once met. */
    private void showPasswordRules(String password) {
        SpannableStringBuilder text = new SpannableStringBuilder("Your password needs:");
        text.setSpan(new ForegroundColorSpan(AppSkin.map(GREY)), 0, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        for (PasswordValidator.Rule rule : PasswordValidator.rules(password)) {
            int start = text.length();
            text.append("\n").append(rule.met ? "✓  " : "○  ").append(rule.label);
            text.setSpan(new ForegroundColorSpan(AppSkin.map(rule.met ? GREEN : GREY)), start, text.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        passwordRules.setText(text);
    }
}