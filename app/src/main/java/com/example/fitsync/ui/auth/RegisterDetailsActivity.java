package com.example.fitsync.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.example.fitsync.R;
import com.example.fitsync.data.model.User;
import com.example.fitsync.util.DateHelper;
import com.example.fitsync.util.FormOptions;
import com.example.fitsync.util.FormUtils;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointBackward;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.textfield.TextInputLayout;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Registration step 2 of 2: "More about you".
 * The account is created here (not on step 1) so nobody ends up with half a profile.
 * Every field is required; a problem is shown in red under the field (no pop-ups).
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
    private TextView formError;
    private ScrollView scrollView;

    // field key (FormUtils.FIRST_NAME ...) -> the box that shows its error, in screen order
    private final Map<String, TextInputLayout> layouts = new LinkedHashMap<>();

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

        scrollView = findViewById(R.id.scrollView);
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
        formError = findViewById(R.id.formError);
        TextView backLink = findViewById(R.id.backLink);
        TextInputLayout birthdateLayout = findViewById(R.id.birthdateLayout);

        // Which box shows which error (LinkedHashMap keeps screen order)
        layouts.put(FormUtils.FIRST_NAME, findViewById(R.id.firstNameLayout));
        layouts.put(FormUtils.LAST_NAME, findViewById(R.id.lastNameLayout));
        layouts.put(FormUtils.PHONE, findViewById(R.id.phoneLayout));
        layouts.put(FormUtils.BIRTHDATE, birthdateLayout);
        layouts.put(FormUtils.GENDER, findViewById(R.id.genderLayout));
        layouts.put(FormUtils.REGION, findViewById(R.id.regionLayout));
        layouts.put(FormUtils.PROVINCE, findViewById(R.id.provinceLayout));
        layouts.put(FormUtils.CITY, findViewById(R.id.cityLayout));
        layouts.put(FormUtils.BARANGAY, findViewById(R.id.barangayLayout));

        FormUtils.colorAsterisks(findViewById(android.R.id.content)); // red * on required labels

        // The red message disappears as soon as the user fixes that field
        FormUtils.clearErrorOnChange(layouts.get(FormUtils.FIRST_NAME), firstNameInput);
        FormUtils.clearErrorOnChange(layouts.get(FormUtils.LAST_NAME), lastNameInput);
        FormUtils.clearErrorOnChange(layouts.get(FormUtils.PHONE), phoneInput);
        FormUtils.clearErrorOnChange(birthdateLayout, birthdateInput);
        FormUtils.clearErrorOnChange(layouts.get(FormUtils.GENDER), genderInput);
        FormUtils.clearErrorOnChange(layouts.get(FormUtils.REGION), regionInput);
        FormUtils.clearErrorOnChange(layouts.get(FormUtils.PROVINCE), provinceInput);
        FormUtils.clearErrorOnChange(layouts.get(FormUtils.CITY), cityInput);
        FormUtils.clearErrorOnChange(layouts.get(FormUtils.BARANGAY), barangayInput);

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
        // Errors from Firebase (e.g. "email already in use") show in red above the button
        viewModel.getError().observe(this, message -> FormUtils.showBanner(formError, message));
        viewModel.isSuccess().observe(this, ok -> {
            if (Boolean.TRUE.equals(ok)) {
                // Account created. Firebase signed the member in, but Home stays closed until the
                // email link is opened: go to "Check your email" (the link was sent by register()).
                String sendError = viewModel.getVerificationSendError();
                Intent intent = new Intent(this, VerifyEmailActivity.class);
                intent.putExtra(VerifyEmailActivity.EXTRA_JUST_SENT, sendError == null);
                intent.putExtra(VerifyEmailActivity.EXTRA_SEND_ERROR, sendError);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(intent);
                finish();
            }
        });
    }

    private void submit() {
        FormUtils.showBanner(formError, null);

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

        Map<String, String> errors = viewModel.validateDetails(details);

        // Show a message under every field that has a problem, clear the rest
        TextInputLayout firstWithError = null;
        for (Map.Entry<String, TextInputLayout> entry : layouts.entrySet()) {
            String message = errors.get(entry.getKey());
            FormUtils.setError(entry.getValue(), message);
            if (message != null && firstWithError == null) firstWithError = entry.getValue();
        }

        if (firstWithError != null) {
            scrollTo(firstWithError); // bring the first problem into view
            return;
        }
        viewModel.register(email, password, details);
    }

    private void scrollTo(View target) {
        int margin = (int) (32 * getResources().getDisplayMetrics().density);
        scrollView.post(() -> scrollView.smoothScrollTo(0, Math.max(0, target.getTop() - margin)));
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