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
            forwardNotificationTap(intent);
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

    /**
     * When the app was closed, Android shows the push itself and a tap opens this launcher screen with the
     * push data as extras ("target", "nid", "uid"). Pass them on so the main screen opens the right tab,
     * but only if the push was meant for the member who is signed in on this phone.
     */
    private void forwardNotificationTap(Intent main) {
        Intent tap = getIntent();
        String target = tap == null ? null : tap.getStringExtra("target");
        if (target == null) return;
        String forUid = tap.getStringExtra("uid");
        com.google.firebase.auth.FirebaseUser user = com.google.firebase.auth.FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || (forUid != null && !forUid.equals(user.getUid()))) return;
        main.putExtra(com.example.fitsync.notify.NotificationHelper.EXTRA_TARGET, target);
        main.putExtra(com.example.fitsync.notify.NotificationHelper.EXTRA_NOTIFICATION_ID, tap.getStringExtra("nid"));
    }
}