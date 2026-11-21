package com.example.fitsync.ui.auth;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;

import com.example.fitsync.R;
import com.example.fitsync.data.model.User;
import com.example.fitsync.ui.profile.LegalActivity;
import com.example.fitsync.util.DateHelper;
import com.example.fitsync.util.FormOptions;
import com.example.fitsync.util.FormUtils;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointBackward;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.textfield.TextInputLayout;

import java.util.LinkedHashMap;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;

/**
 * Registration steps 2–4: personal, contact and address details.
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
    private Button previousButton;
    private CheckBox legalAgreement;
    private ProgressBar progressBar;
    private TextView trackerStep2;
    private TextView trackerStep3;
    private TextView trackerStep4;
    private View trackerLine23;
    private View trackerLine34;
    private TextView formError;
    private TextView stepProgressLabel;
    private TextView stepNumber;
    private TextView stepSticker;
    private TextView addressSectionTitle;
    private TextInputLayout emailLayout;
    private ScrollView scrollView;
    private int page;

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
        emailLayout = findViewById(R.id.emailLayout);
        phoneInput = findViewById(R.id.phoneInput);
        birthdateInput = findViewById(R.id.birthdateInput);
        genderInput = findViewById(R.id.genderInput);
        regionInput = findViewById(R.id.regionInput);
        provinceInput = findViewById(R.id.provinceInput);
        cityInput = findViewById(R.id.cityInput);
        barangayInput = findViewById(R.id.barangayInput);
        registerButton = findViewById(R.id.registerButton);
        previousButton = findViewById(R.id.previousButton);
        legalAgreement = findViewById(R.id.legalAgreement);
        progressBar = findViewById(R.id.progressBar);
        formError = findViewById(R.id.formError);
        trackerStep2 = findViewById(R.id.trackerStep2);
        trackerStep3 = findViewById(R.id.trackerStep3);
        trackerStep4 = findViewById(R.id.trackerStep4);
        trackerLine23 = findViewById(R.id.trackerLine23);
        trackerLine34 = findViewById(R.id.trackerLine34);
        stepProgressLabel = findViewById(R.id.stepProgressLabel);
        stepNumber = findViewById(R.id.stepNumber);
        stepSticker = findViewById(R.id.stepSticker);
        addressSectionTitle = findViewById(R.id.addressSectionTitle);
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

        setupLegalAgreementLinks();
        legalAgreement.setOnCheckedChangeListener((button, checked) -> updateRegisterButtonEnabled());

        registerButton.setOnClickListener(v -> continueRegistration());
        previousButton.setOnClickListener(v -> showPage(page - 1));
        backLink.setOnClickListener(v -> {
            if (page > 0) showPage(page - 1);
            else finish();
        });
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (page > 0) showPage(page - 1);
                else finish();
            }
        });

        page = savedInstanceState == null ? 0 : savedInstanceState.getInt("registrationPage", 0);
        showPage(page);

        viewModel.isLoading().observe(this, loading -> {
            progressBar.setVisibility(loading ? View.VISIBLE : View.GONE);
            updateRegisterButtonEnabled(Boolean.TRUE.equals(loading));
            previousButton.setEnabled(!loading);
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

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putInt("registrationPage", page);
        super.onSaveInstanceState(outState);
    }

    private void continueRegistration() {
        if (page == 2) {
            submit();
            return;
        }

        User details = collectDetails();
        Map<String, String> errors = viewModel.validateDetails(details);
        String[] fields = fieldsForPage(page);
        TextInputLayout firstWithError = null;
        for (String key : fields) {
            TextInputLayout layout = layouts.get(key);
            String message = errors.get(key);
            FormUtils.setError(layout, message);
            if (message != null && firstWithError == null) firstWithError = layout;
        }
        if (firstWithError != null) {
            scrollTo(firstWithError);
            return;
        }
        showPage(page + 1);
    }

    private void showPage(int nextPage) {
        View focused = getCurrentFocus();
        if (focused != null) {
            InputMethodManager keyboard = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (keyboard != null) keyboard.hideSoftInputFromWindow(focused.getWindowToken(), 0);
            focused.clearFocus();
        }
        page = Math.max(0, Math.min(2, nextPage));
        String[] visibleFields = fieldsForPage(page);
        for (Map.Entry<String, TextInputLayout> entry : layouts.entrySet()) {
            setFieldVisible(entry.getValue(), Arrays.asList(visibleFields).contains(entry.getKey()));
        }
        setFieldVisible(emailLayout, page == 1);
        addressSectionTitle.setVisibility(page == 2 ? View.VISIBLE : View.GONE);
        legalAgreement.setVisibility(page == 2 ? View.VISIBLE : View.GONE);
        previousButton.setVisibility(page == 0 ? View.GONE : View.VISIBLE);
        registerButton.setText(page == 2 ? R.string.reg_create : R.string.reg_next);
        updateRegisterButtonEnabled();

        int step = page + 2;
        int label = page == 0 ? R.string.reg_page_about
                : page == 1 ? R.string.reg_page_contact : R.string.reg_page_address;
        stepProgressLabel.setText(getString(R.string.reg_progress, step, getString(label)));
        updateStepTracker(step);
        stepNumber.setText(String.format(Locale.US, "%02d", step));
        stepSticker.setText(getString(R.string.reg_step_sticker, step));
        formError.setVisibility(View.GONE);
        scrollView.post(() -> scrollView.smoothScrollTo(0, 0));
    }

    private void updateStepTracker(int currentStep) {
        updateTrackerStep(trackerStep2, 2, currentStep);
        updateTrackerStep(trackerStep3, 3, currentStep);
        updateTrackerStep(trackerStep4, 4, currentStep);
        trackerLine23.setBackgroundColor(ContextCompat.getColor(this,
                currentStep > 2 ? R.color.fs_yellow : R.color.fs_line));
        trackerLine34.setBackgroundColor(ContextCompat.getColor(this,
                currentStep > 3 ? R.color.fs_yellow : R.color.fs_line));
    }

    private void updateTrackerStep(TextView indicator, int step, int currentStep) {
        boolean complete = step < currentStep;
        boolean current = step == currentStep;
        indicator.setText(complete ? "✓" : String.valueOf(step));
        indicator.setTextColor(ContextCompat.getColor(this,
                complete || current ? R.color.fs_bg : R.color.fs_muted));

        GradientDrawable background = new GradientDrawable();
        background.setShape(GradientDrawable.OVAL);
        background.setColor(ContextCompat.getColor(this,
                complete || current ? R.color.fs_yellow : R.color.fs_surface));
        if (!complete && !current) {
            background.setStroke(Math.max(1, (int) (getResources().getDisplayMetrics().density * 1.5f)),
                    ContextCompat.getColor(this, R.color.fs_line));
        }
        indicator.setBackground(background);
        indicator.setContentDescription(getString(complete ? R.string.reg_step_completed : R.string.reg_step_sticker, step));
    }

    private static String[] fieldsForPage(int page) {
        if (page == 0) return new String[]{FormUtils.FIRST_NAME, FormUtils.LAST_NAME,
                FormUtils.BIRTHDATE, FormUtils.GENDER};
        if (page == 1) return new String[]{FormUtils.PHONE};
        return new String[]{FormUtils.REGION, FormUtils.PROVINCE, FormUtils.CITY, FormUtils.BARANGAY};
    }

    private static void setFieldVisible(TextInputLayout layout, boolean visible) {
        if (layout == null) return;
        layout.setVisibility(visible ? View.VISIBLE : View.GONE);
        ViewGroup parent = (ViewGroup) layout.getParent();
        int index = parent.indexOfChild(layout);
        if (index > 0) parent.getChildAt(index - 1).setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    private void submit() {
        FormUtils.showBanner(formError, null);
        User details = collectDetails();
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
        if (!legalAgreement.isChecked()) {
            FormUtils.showBanner(formError, getString(R.string.reg_legal_required));
            scrollView.post(() -> scrollView.smoothScrollTo(0, legalAgreement.getTop()));
            return;
        }
        viewModel.register(email, password, details);
    }

    private void setupLegalAgreementLinks() {
        String text = getString(R.string.reg_legal_agreement);
        SpannableString linkedText = new SpannableString(text);
        addLegalLink(linkedText, getString(R.string.about_terms), LegalActivity.TYPE_TERMS);
        addLegalLink(linkedText, getString(R.string.about_privacy), LegalActivity.TYPE_PRIVACY);
        legalAgreement.setText(linkedText);
        legalAgreement.setMovementMethod(LinkMovementMethod.getInstance());
        legalAgreement.setHighlightColor(Color.TRANSPARENT);
    }

    private void addLegalLink(SpannableString text, String label, String type) {
        int start = text.toString().indexOf(label);
        if (start < 0) return;
        text.setSpan(new ClickableSpan() {
            @Override
            public void onClick(View widget) {
                startActivity(LegalActivity.newIntent(RegisterDetailsActivity.this, type));
            }

            @Override
            public void updateDrawState(TextPaint drawState) {
                drawState.setColor(ContextCompat.getColor(RegisterDetailsActivity.this, R.color.fs_yellow));
                drawState.setUnderlineText(true);
            }
        }, start, start + label.length(), SpannableString.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private void updateRegisterButtonEnabled() {
        updateRegisterButtonEnabled(false);
    }

    private void updateRegisterButtonEnabled(boolean loading) {
        registerButton.setEnabled(!loading && (page != 2 || legalAgreement.isChecked()));
        registerButton.setAlpha(registerButton.isEnabled() ? 1f : 0.55f);
    }

    private User collectDetails() {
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
        return details;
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
