package com.example.fitsync.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.example.fitsync.R;

/** Registration step 1 of 2: email + password. "Next" opens the "More about you" page. */
public class RegisterActivity extends AppCompatActivity {

    private AuthViewModel viewModel;
    private EditText emailInput, passwordInput;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_register);
        viewModel = new ViewModelProvider(this).get(AuthViewModel.class);

        emailInput = findViewById(R.id.emailInput);
        passwordInput = findViewById(R.id.passwordInput);
        Button nextButton = findViewById(R.id.nextButton);
        TextView loginLink = findViewById(R.id.loginLink);

        nextButton.setOnClickListener(v -> {
            String email = emailInput.getText().toString();
            String password = passwordInput.getText().toString();
            if (viewModel.checkCredentials(email, password)) {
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

        viewModel.getError().observe(this, message ->
                Toast.makeText(this, message, Toast.LENGTH_LONG).show());
    }
}