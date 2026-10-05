package com.example.fitsync.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.example.fitsync.R;
import com.example.fitsync.data.model.User;
import com.example.fitsync.ui.home.MemberMainActivity;
import com.example.fitsync.util.DateHelper;
import com.example.fitsync.util.FormOptions;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointBackward;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.textfield.TextInputLayout;

/**
 * Registration step 2 of 2: "More about you".
 * The account is created here (not on step 1) so nobody ends up with half a profile.
 */
public class RegisterDetailsActivity extends AppCompatActivity {

    public static final String EXTRA_EMAIL = "extra_email";
    public static final String EXTRA_PASSWORD = "extra_password";

    // 01/01/2000 in UTC milliseconds - where the calendar opens when the field is empty
    private static final long DEFAULT_PICKER_DATE = 946684800000L;

    private AuthViewModel viewModel;
    private String email, password;

    private EditText firstNameInput, lastNameInput, phoneInput, birthdateInput;
    private EditText provinceInput, cityInput, barangayInput;
    private AutoCompleteTextView genderInput, regionInput;
    private Button registerButton;
    private ProgressBar progressBar;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        email = getIntent().getStringExtra(EXTRA_EMAIL);
        password = getIntent().getStringExtra(EXTRA_PASSWORD);
        if (email == null || password == null) { // opened without step 1
            finish();
            return;
        }

        setContentView(R.layout.activity_register_details);
        viewModel = new ViewModelProvider(this).get(AuthViewModel.class);

        firstNameInput = findViewById(R.id.firstNameInput);
        lastNameInput = findViewById(R.id.lastNameInput);
        EditText emailInput = findViewById(R.id.emailInput);
        phoneInput = findViewById(R.id.phoneInput);
        birthdateInput = findViewById(R.id.birthdateInput);
        genderInput = findViewById(R.id.genderInput);
        regionInput = findViewById(R.id.regionInput);
        provinceInput = findViewById(R.id.provinceInput);
        cityInput = findViewById(R.id.cityInput);
        barangayInput = findViewById(R.id.barangayInput);
        registerButton = findViewById(R.id.registerButton);
        progressBar = findViewById(R.id.progressBar);
        TextView backLink = findViewById(R.id.backLink);
        TextInputLayout birthdateLayout = findViewById(R.id.birthdateLayout);

        // The email was typed on step 1 - shown here, but not editable
        emailInput.setText(email);

        genderInput.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_dropdown_item_1line, FormOptions.GENDERS));
        regionInput.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_dropdown_item_1line, FormOptions.REGIONS));

        // Birthdate can be typed (MM/DD/YYYY) OR picked from the calendar icon
        birthdateLayout.setEndIconOnClickListener(v -> showDatePicker());

        registerButton.setOnClickListener(v -> submit());
        backLink.setOnClickListener(v -> finish()); // back to step 1

        viewModel.isLoading().observe(this, loading -> {
            progressBar.setVisibility(loading ? View.VISIBLE : View.GONE);
            registerButton.setEnabled(!loading);
        });
        viewModel.getError().observe(this, message ->
                Toast.makeText(this, message, Toast.LENGTH_LONG).show());
        viewModel.isSuccess().observe(this, ok -> {
            if (Boolean.TRUE.equals(ok)) {
                // Firebase signs the new user in automatically after registering
                Intent intent = new Intent(this, MemberMainActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(intent);
                finish();
            }
        });
    }

    private void submit() {
        User details = new User();
        details.setFirstName(firstNameInput.getText().toString().trim());
        details.setLastName(lastNameInput.getText().toString().trim());
        details.setPhone(phoneInput.getText().toString());
        details.setBirthdate(birthdateInput.getText().toString()); // converted in the ViewModel
        details.setGender(genderInput.getText().toString());
        details.setRegion(regionInput.getText().toString());
        details.setProvince(provinceInput.getText().toString());
        details.setCity(cityInput.getText().toString());
        details.setBarangay(barangayInput.getText().toString());
        viewModel.register(email, password, details);
    }

    private void showDatePicker() {
        Long current = DateHelper.displayToMillis(birthdateInput.getText().toString());

        MaterialDatePicker<Long> picker = MaterialDatePicker.Builder.datePicker()
                .setTitleText("Select your birthdate")
                .setSelection(current != null ? current : DEFAULT_PICKER_DATE)
                .setCalendarConstraints(new CalendarConstraints.Builder()
                        .setValidator(DateValidatorPointBackward.now()) // no future dates
                        .build())
                .build();
        picker.addOnPositiveButtonClickListener(selection ->
                birthdateInput.setText(DateHelper.millisToDisplay(selection)));
        picker.show(getSupportFragmentManager(), "birthdate");
    }
}