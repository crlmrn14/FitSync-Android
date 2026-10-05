package com.example.fitsync.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.example.fitsync.R;
import com.example.fitsync.ui.home.MemberMainActivity;

public class LoginActivity extends AppCompatActivity {

    private AuthViewModel viewModel;
    private EditText emailInput, passwordInput;
    private Button loginButton;
    private ProgressBar progressBar;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        viewModel = new ViewModelProvider(this).get(AuthViewModel.class);

        // Already logged in from a previous session? Skip straight to Home.
        if (viewModel.isLoggedIn()) {
            goToHome();
            return;
        }

        setContentView(R.layout.activity_login);
        emailInput = findViewById(R.id.emailInput);
        passwordInput = findViewById(R.id.passwordInput);
        loginButton = findViewById(R.id.loginButton);
        progressBar = findViewById(R.id.progressBar);
        TextView registerLink = findViewById(R.id.registerLink);

        loginButton.setOnClickListener(v ->
                viewModel.login(emailInput.getText().toString(), passwordInput.getText().toString()));
        registerLink.setOnClickListener(v ->
                startActivity(new Intent(this, RegisterActivity.class)));

        // Watch the ViewModel and react
        viewModel.isLoading().observe(this, loading -> {
            progressBar.setVisibility(loading ? android.view.View.VISIBLE : android.view.View.GONE);
            loginButton.setEnabled(!loading);
        });
        viewModel.getError().observe(this, message ->
                Toast.makeText(this, message, Toast.LENGTH_LONG).show());
        viewModel.isSuccess().observe(this, ok -> {
            if (Boolean.TRUE.equals(ok)) goToHome();
        });
    }

    private void goToHome() {
        Intent intent = new Intent(this, MemberMainActivity.class);
        // Clear the back stack so "Back" on Home doesn't return to Login
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}