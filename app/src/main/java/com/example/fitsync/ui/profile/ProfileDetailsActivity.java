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
import com.google.android.material.textfield.TextInputLayout;

/**
 * Shows the member's full profile.
 * ONLY first name, last name, region, province, city and barangay can be edited.
 * ID, email, phone, birthdate and gender are always read-only.
 */
public class ProfileDetailsActivity extends AppCompatActivity {

    private HomeViewModel viewModel;
    private boolean editing = false;

    private EditText memberIdInput, emailInput, phoneInput, birthdateInput, genderInput;
    private EditText firstNameInput, lastNameInput, provinceInput, cityInput, barangayInput;
    private AutoCompleteTextView regionInput;

    private TextInputLayout[] editableLayouts;
    private Button editButton, saveButton, cancelButton;
    private View editActions;
    private ProgressBar progressBar;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_profile_details);
        viewModel = new ViewModelProvider(this).get(HomeViewModel.class);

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
        TextView backButton = findViewById(R.id.backButton);

        // Read-only fields: always greyed out
        int[] readOnlyLayouts = {R.id.memberIdLayout, R.id.emailLayout, R.id.phoneLayout,
                R.id.birthdateLayout, R.id.genderLayout};
        for (int id : readOnlyLayouts) {
            ((TextInputLayout) findViewById(id)).setEnabled(false);
        }

        // Editable fields: greyed out until the user taps "Edit"
        editableLayouts = new TextInputLayout[]{
                findViewById(R.id.firstNameLayout), findViewById(R.id.lastNameLayout),
                findViewById(R.id.regionLayout), findViewById(R.id.provinceLayout),
                findViewById(R.id.cityLayout), findViewById(R.id.barangayLayout)};

        regionInput.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_dropdown_item_1line, FormOptions.REGIONS));
        setEditing(false);

        backButton.setOnClickListener(v -> finish());
        editButton.setOnClickListener(v -> setEditing(true));
        cancelButton.setOnClickListener(v -> {
            setEditing(false);
            User current = viewModel.getUser().getValue();
            if (current != null) fillFields(current); // throw away unsaved typing
        });
        saveButton.setOnClickListener(v -> viewModel.updateProfile(
                firstNameInput.getText().toString(),
                lastNameInput.getText().toString(),
                regionInput.getText().toString(),
                provinceInput.getText().toString(),
                cityInput.getText().toString(),
                barangayInput.getText().toString()));

        viewModel.getUser().observe(this, user -> {
            if (!editing) fillFields(user); // don't overwrite what the user is typing
        });
        viewModel.getError().observe(this, message ->
                Toast.makeText(this, message, Toast.LENGTH_LONG).show());
        viewModel.isSaving().observe(this, saving -> {
            progressBar.setVisibility(saving ? View.VISIBLE : View.GONE);
            saveButton.setEnabled(!saving);
        });
        viewModel.isSaved().observe(this, saved -> {
            if (Boolean.TRUE.equals(saved)) {
                viewModel.consumeSaved();
                setEditing(false);
                Toast.makeText(this, "Profile updated.", Toast.LENGTH_SHORT).show();
            }
        });

        if (savedInstanceState == null) {
            viewModel.loadUser();
        }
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