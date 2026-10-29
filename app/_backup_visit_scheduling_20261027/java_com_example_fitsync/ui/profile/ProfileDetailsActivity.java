package com.example.fitsync.ui.profile;

import android.Manifest;
import com.example.fitsync.theme.AppSkin;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.util.Base64;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.lifecycle.ViewModelProvider;

import com.example.fitsync.R;
import com.example.fitsync.data.model.User;
import com.example.fitsync.ui.home.HomeViewModel;
import com.example.fitsync.util.DateHelper;
import com.example.fitsync.util.FaceLoginSetup;
import com.example.fitsync.util.FaceVault;
import com.example.fitsync.util.FormOptions;
import com.example.fitsync.util.FormUtils;
import com.example.fitsync.util.ImageLoader;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.google.android.material.textfield.TextInputLayout;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Shows the member's full profile.
 * ONLY first name, last name, region, province, city and barangay can be edited.
 * ID, email, phone, birthdate and gender are always read-only.
 * A problem is shown in red under the field (no pop-ups).
 *
 * Face check-in (saved right away, not part of Edit / Save):
 * the profile picture (pick or take a selfie -> small base64 JPEG -> users/{uid}.photoUrl)
 * and the "Allow face check-in" switch (users/{uid}.faceConsent).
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

    // Face check-in
    private ImageView photoView;
    private Button changePhotoButton;
    private ProgressBar photoProgress;
    private SwitchMaterial faceConsentSwitch;
    private Uri pendingSelfie;          // where the camera app is saving the selfie
    private boolean photoWasBusy;       // to clean up the selfie file once the upload finishes
    private static final String STATE_SELFIE = "pending_selfie";

    private final CompoundButton.OnCheckedChangeListener consentListener =
            (button, checked) -> {
                viewModel.setFaceConsent(checked);
                if (checked) refreshFaceLogin();
                if (!checked) {                                   // switched off: forget face login on this phone
                    User u = viewModel.getUser().getValue();
                    if (u != null && u.getEmail() != null) FaceVault.clear(this, u.getEmail());
                }
            };

    /** Re-enrols the face on this phone using the password saved at the last password login. */
    private void refreshFaceLogin() {
        User u = viewModel.getUser().getValue();
        if (u == null || u.getEmail() == null) return;
        FaceLoginSetup.refreshFromProfile(this, u.getEmail(), () ->
                Toast.makeText(this, R.string.face_need_password_once, Toast.LENGTH_LONG).show());
    }

    /** Gallery pick (no permission needed). */
    private final ActivityResultLauncher<String> pickPhoto =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) uploadPhoto(uri);
            });

    /** Camera selfie. Asks for the front camera; some camera apps ignore that. */
    private final ActivityResultLauncher<Uri> takePhoto =
            registerForActivityResult(new ActivityResultContracts.TakePicture() {
                @NonNull
                @Override
                public Intent createIntent(@NonNull Context context, @NonNull Uri input) {
                    Intent intent = super.createIntent(context, input);
                    intent.putExtra("android.intent.extras.CAMERA_FACING", 1);
                    intent.putExtra("android.intent.extras.LENS_FACING_FRONT", 1);
                    intent.putExtra("android.intent.extra.USE_FRONT_CAMERA", true);
                    intent.setClipData(ClipData.newRawUri("", input));
                    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                            | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                    return intent;
                }
            }, success -> {
                if (Boolean.TRUE.equals(success) && pendingSelfie != null) uploadPhoto(pendingSelfie);
            });

    /** The CAMERA permission is already declared for the QR scanner; the camera app needs it granted too. */
    private final ActivityResultLauncher<String> cameraPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) launchCamera();
                else FormUtils.showBanner(formError, getString(R.string.face_camera_denied));
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_profile_details);
        viewModel = new ViewModelProvider(this).get(HomeViewModel.class);

        findViewById(R.id.notificationButton).setOnClickListener(v -> startActivity(
                new android.content.Intent(this, com.example.fitsync.ui.notifications.NotificationsActivity.class)));
        com.example.fitsync.ui.notifications.NotificationsViewModel notifications =
                new ViewModelProvider(this).get(com.example.fitsync.ui.notifications.NotificationsViewModel.class);
        notifications.getUnreadCount().observe(this, count ->
                com.example.fitsync.ui.notifications.BellBadge.bind(getWindow().getDecorView(), count));
        notifications.startUnreadCount();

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
        photoView = findViewById(R.id.profilePhotoView);
        changePhotoButton = findViewById(R.id.changePhotoButton);
        photoProgress = findViewById(R.id.photoProgress);
        faceConsentSwitch = findViewById(R.id.faceConsentSwitch);

        if (savedInstanceState != null) {
            String saved = savedInstanceState.getString(STATE_SELFIE);
            if (saved != null) pendingSelfie = Uri.parse(saved);
        }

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
            bindFace(user);
        });

        changePhotoButton.setOnClickListener(v -> showPhotoChoices());
        faceConsentSwitch.setOnCheckedChangeListener(consentListener);
        viewModel.isPhotoBusy().observe(this, busy -> {
            photoProgress.setVisibility(busy ? View.VISIBLE : View.GONE);
            changePhotoButton.setEnabled(!busy);
            faceConsentSwitch.setEnabled(!busy);
            if (photoWasBusy && !busy) clearSelfieFiles();   // upload finished: don't keep the face photo
            photoWasBusy = busy;
        });
        viewModel.getConsentMessage().observe(this, message -> {
            if (message != null) {
                viewModel.consumeConsentMessage();
                Toast.makeText(this, message, Toast.LENGTH_LONG).show();
            }
        });
        viewModel.isPhotoUpdated().observe(this, updated -> {
            if (Boolean.TRUE.equals(updated)) {
                viewModel.consumePhotoUpdated();
                refreshFaceLogin();                      // re-enrol the NEW picture on this phone
                Toast.makeText(this, R.string.face_photo_updated, Toast.LENGTH_LONG).show();
            }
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

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (pendingSelfie != null) outState.putString(STATE_SELFIE, pendingSelfie.toString());
    }

    // ---------------------------------------------------------------- face check-in

    /** Shows the saved picture and the saved consent choice. */
    private void bindFace(User user) {
        String url = user.getPhotoUrl();
        Bitmap inline = decodeDataUrl(url);
        if (inline != null) {
            photoView.setTag(null);
            photoView.setImageBitmap(inline);
        } else if (url != null && url.startsWith("https://")) {
            ImageLoader.load(photoView, url);
        } else {
            photoView.setTag(null);
            photoView.setImageResource(R.drawable.ic_person);
        }
        // set the switch without triggering a save
        faceConsentSwitch.setOnCheckedChangeListener(null);
        faceConsentSwitch.setChecked(user.isFaceConsent());
        faceConsentSwitch.setOnCheckedChangeListener(consentListener);
    }

    /** The picture is stored as "data:image/jpeg;base64,..." in Firestore; null if it is not that. */
    private Bitmap decodeDataUrl(String url) {
        if (url == null || !url.startsWith("data:")) return null;
        int comma = url.indexOf(',');
        if (comma < 0) return null;
        try {
            byte[] bytes = Base64.decode(url.substring(comma + 1), Base64.DEFAULT);
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private void showPhotoChoices() {
        CharSequence[] choices = {
                getString(R.string.face_take_selfie),
                getString(R.string.face_choose_photo)
        };
        AppSkin.show(new MaterialAlertDialogBuilder(this, R.style.ThemeOverlay_Fs_Dialog)
                .setTitle(R.string.face_photo_hint)
                .setItems(choices, (dialog, which) -> {
                    if (which == 0) startSelfie();
                    else pickPhoto.launch("image/*");
                })
                .create());
    }

    private void startSelfie() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            launchCamera();
        } else {
            cameraPermission.launch(Manifest.permission.CAMERA);
        }
    }

    private void launchCamera() {
        try {
            clearSelfieFiles();
            File dir = new File(getCacheDir(), "selfies");
            if (!dir.exists() && !dir.mkdirs()) throw new IllegalStateException("no cache folder");
            File file = new File(dir, "selfie_" + System.currentTimeMillis() + ".jpg");
            pendingSelfie = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", file);
            takePhoto.launch(pendingSelfie);
        } catch (Exception e) {   // no camera app, or the folder could not be made
            FormUtils.showBanner(formError, getString(R.string.face_no_camera));
        }
    }

    private void uploadPhoto(Uri photo) {
        FormUtils.showBanner(formError, null);
        viewModel.uploadProfilePhoto(getApplicationContext().getContentResolver(), photo);
    }

    private void clearSelfieFiles() {
        File[] files = new File(getCacheDir(), "selfies").listFiles();
        if (files == null) return;
        for (File file : files) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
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