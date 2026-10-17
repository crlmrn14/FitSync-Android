package com.example.fitsync.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.example.fitsync.R;
import com.example.fitsync.ui.home.MemberMainActivity;

/** First screen of the app: asks the user to create an account or log in. */
public class LandingActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AuthViewModel viewModel = new ViewModelProvider(this).get(AuthViewModel.class);

        // Already logged in from a previous session? Skip straight to the app.
        if (viewModel.isLoggedIn()) {
            Intent intent = new Intent(this, MemberMainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
            return;
        }

        // Signed in but the email link was never opened? Back to "Check your email".
        if (viewModel.isSignedInButUnverified()) {
            Intent intent = new Intent(this, VerifyEmailActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
            return;
        }

        setContentView(R.layout.activity_landing);
        Button createAccountButton = findViewById(R.id.createAccountButton);
        Button loginButton = findViewById(R.id.loginButton);

        createAccountButton.setOnClickListener(v ->
                startActivity(new Intent(this, RegisterActivity.class)));
        loginButton.setOnClickListener(v ->
                startActivity(new Intent(this, LoginActivity.class)));
    }
}