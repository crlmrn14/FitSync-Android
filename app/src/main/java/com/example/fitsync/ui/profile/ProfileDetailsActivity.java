package com.example.fitsync.ui.profile;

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
import com.example.fitsync.ui.home.HomeViewModel;
import com.example.fitsync.util.DateHelper;
import com.example.fitsync.util.FormOptions;
import com.example.fitsync.util.FormUtils;
import com.google.android.material.textfield.TextInputLayout;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Shows the member's full profile.
 * ONLY first name, last name, region, province, city and barangay can be edited.
 * ID, email, phone, birthdate and gender are always read-only.
 * A problem is shown in red under the field (no pop-ups).
 */
public class ProfileDetailsActivity extends AppCompatActivity {

    private HomeViewModel viewModel;
    private boolean editing = false;

    private EditText memberIdInput, emailInput, phoneInput, birthdateInput, genderInput;
    private EditText firstNameInput, lastNameInput, provinceInput, cityInput, barangayInput;
    private AutoCompleteTextView regionInput;

    private TextInputLayout[] editableLayouts;
    private final Map<String, TextInputLayout> layouts = new LinkedHashMap<>();
    private Button editButton, saveButton, cancelButton;
    private View editActions;
    private ProgressBar progressBar;
    private TextView formError;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_profile_details);
        viewModel = new ViewModelProvider(this).get(HomeViewModel.class);

        findViewById(R.id.notificationButton).setOnClickListener(v -> {
            // TODO: open the notifications screen later
            android.widget.Toast.makeText(this, "Notifications coming soon", android.widget.Toast.LENGTH_SHORT).show();
        });

        memberIdInput = findViewById(R.id.memberIdInput);
        firstNameInput = findViewById(R.id.firstNameInput);
        lastNameInput = findViewById(R.id.lastNameInput);
        emailInput = findViewById(R.id.emailInput);
        phoneInput = findViewById(R.id.phoneInput);
        birthdateInput = findViewById(R.id.birthdateInput);
        genderInput = findViewById(R.id.genderInput);
        regionInput = findViewById(R.id.regionInput);
        provinceInput = findViewById(R.id.provinceInput);
        cityInput = findViewById(R.id.cityInput);
        barangayInput = findViewById(R.id.barangayInput);
        editButton = findViewById(R.id.editButton);
        saveButton = findViewById(R.id.saveButton);
        cancelButton = findViewById(R.id.cancelButton);
        editActions = findViewById(R.id.editActions);
        progressBar = findViewById(R.id.progressBar);
        formError = findViewById(R.id.formError);
        TextView backButton = findViewById(R.id.backButton);

        // Read-only fields: always greyed out
        int[] readOnlyLayouts = {R.id.memberIdLayout, R.id.emailLayout, R.id.phoneLayout,
                R.id.birthdateLayout, R.id.genderLayout};
        for (int id : readOnlyLayouts) {
            ((TextInputLayout) findViewById(id)).setEnabled(false);
        }

        // Editable fields: greyed out until the user taps "Edit"
        layouts.put(FormUtils.FIRST_NAME, findViewById(R.id.firstNameLayout));
        layouts.put(FormUtils.LAST_NAME, findViewById(R.id.lastNameLayout));
        layouts.put(FormUtils.REGION, findViewById(R.id.regionLayout));
        layouts.put(FormUtils.PROVINCE, findViewById(R.id.provinceLayout));
        layouts.put(FormUtils.CITY, findViewById(R.id.cityLayout));
        layouts.put(FormUtils.BARANGAY, findViewById(R.id.barangayLayout));
        editableLayouts = layouts.values().toArray(new TextInputLayout[0]);

        // The red message disappears as soon as the user fixes that field
        FormUtils.clearErrorOnChange(layouts.get(FormUtils.FIRST_NAME), firstNameInput);
        FormUtils.clearErrorOnChange(layouts.get(FormUtils.LAST_NAME), lastNameInput);
        FormUtils.clearErrorOnChange(layouts.get(FormUtils.REGION), regionInput);
        FormUtils.clearErrorOnChange(layouts.get(FormUtils.PROVINCE), provinceInput);
        FormUtils.clearErrorOnChange(layouts.get(FormUtils.CITY), cityInput);
        FormUtils.clearErrorOnChange(layouts.get(FormUtils.BARANGAY), barangayInput);

        regionInput.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_dropdown_item_1line, FormOptions.REGIONS));
        setEditing(false);

        backButton.setOnClickListener(v -> finish());
        editButton.setOnClickListener(v -> setEditing(true));
        cancelButton.setOnClickListener(v -> {
            setEditing(false);
            clearErrors();
            User current = viewModel.getUser().getValue();
            if (current != null) fillFields(current); // throw away unsaved typing
        });
        saveButton.setOnClickListener(v -> save());

        viewModel.getUser().observe(this, user -> {
            if (!editing) fillFields(user); // don't overwrite what the user is typing
        });
        // Errors (e.g. "could not save") show in red above the buttons
        viewModel.getError().observe(this, message -> FormUtils.showBanner(formError, message));
        viewModel.isSaving().observe(this, saving -> {
            progressBar.setVisibility(saving ? View.VISIBLE : View.GONE);
            saveButton.setEnabled(!saving);
        });
        viewModel.isSaved().observe(this, saved -> {
            if (Boolean.TRUE.equals(saved)) {
                viewModel.consumeSaved();
                setEditing(false);
                FormUtils.showBanner(formError, null);
                Toast.makeText(this, "Profile updated.", Toast.LENGTH_SHORT).show();
            }
        });

        if (savedInstanceState == null) {
            viewModel.loadUser();
        }
    }

    private void save() {
        FormUtils.showBanner(formError, null);
        String first = firstNameInput.getText().toString();
        String last = lastNameInput.getText().toString();
        String region = regionInput.getText().toString();
        String province = provinceInput.getText().toString();
        String city = cityInput.getText().toString();
        String barangay = barangayInput.getText().toString();

        Map<String, String> errors = viewModel.validateProfile(first, last, region, province, city, barangay);
        for (Map.Entry<String, TextInputLayout> entry : layouts.entrySet()) {
            FormUtils.setError(entry.getValue(), errors.get(entry.getKey())); // null = no error
        }
        if (errors.isEmpty()) {
            viewModel.updateProfile(first, last, region, province, city, barangay);
        }
    }

    private void clearErrors() {
        for (TextInputLayout layout : editableLayouts) layout.setError(null);
        FormUtils.showBanner(formError, null);
    }

    private void setEditing(boolean on) {
        editing = on;
        for (TextInputLayout layout : editableLayouts) {
            layout.setEnabled(on);
        }
        editButton.setVisibility(on ? View.GONE : View.VISIBLE);
        editActions.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    private void fillFields(User user) {
        memberIdInput.setText(orDash(user.getMemberId()));
        firstNameInput.setText(orEmpty(user.getFirstName()));
        lastNameInput.setText(orEmpty(user.getLastName()));
        emailInput.setText(orDash(user.getEmail()));
        phoneInput.setText(orDash(user.getPhone()));
        birthdateInput.setText(user.getBirthdate() == null
                ? "-" : DateHelper.isoToReadable(user.getBirthdate()));
        genderInput.setText(orDash(user.getGender()));
        regionInput.setText(orEmpty(user.getRegion()), false); // false = don't filter the list
        provinceInput.setText(orEmpty(user.getProvince()));
        cityInput.setText(orEmpty(user.getCity()));
        barangayInput.setText(orEmpty(user.getBarangay()));
    }

    private String orEmpty(String value) {
        return value == null ? "" : value;
    }

    /** Read-only fields show "-" when an older account has no value yet. */
    private String orDash(String value) {
        return (value == null || value.isEmpty()) ? "-" : value;
    }
}