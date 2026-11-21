package com.example.fitsync.ui.profile;

import android.Manifest;

import android.content.ClipData;
import android.content.ClipboardManager;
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
 * Shows the member's full profile in three tabs: Personal, Address and Face ID.
 * ONLY first name, last name (Personal) and region, province, city, barangay (Address) can be edited.
 * ID, email, phone, birthdate and gender are always read-only.
 * The two edit blocks (name, address) share the same validation and save; only one is open at a time.
 * A problem is shown in red under the field (no pop-ups).
 *
 * Face check-in (saved right away, not part of Edit / Save):
 * the profile picture (camera selfie -> small base64 JPEG -> users/{uid}.photoUrl)
 * and the "Allow face check-in" switch (users/{uid}.faceConsent).
 */
public class ProfileDetailsActivity extends AppCompatActivity {

    private static final int SECTION_NONE = 0;
    private static final int SECTION_NAME = 1;
    private static final int SECTION_ADDRESS = 2;
    private static final String STATE_TAB = "pd_tab";

    private HomeViewModel viewModel;
    private int editingSection = SECTION_NONE;     // which block is open for editing
    private int tab = ProfileUi.TAB_PERSONAL;

    // read-only values (plain text)
    private TextView memberIdInput, emailInput, phoneInput, birthdateInput, genderInput;
    private TextView firstNameText, lastNameText, regionText, provinceText, cityText, barangayText;
    // editable fields
    private TextView firstNameInput, lastNameInput, provinceInput, cityInput, barangayInput;
    private AutoCompleteTextView regionInput;

    private TextInputLayout[] nameLayouts, addressLayouts;
    private final Map<String, TextInputLayout> layouts = new LinkedHashMap<>();
    private View editButton, addressEditButton;
    private Button saveButton, cancelButton, addressSaveButton, addressCancelButton;
    private View nameView, nameEditGroup, addressView, addressEditGroup;
    private View nameUnsavedPill, addressUnsavedPill;
    private ProgressBar progressBar;
    private TextView formError;

    // Face check-in
    private ImageView photoView, identityPhoto;
    private View photoPlaceholder, identityPlaceholder;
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
        firstNameText = findViewById(R.id.firstNameText);
        lastNameText = findViewById(R.id.lastNameText);
        regionText = findViewById(R.id.regionText);
        provinceText = findViewById(R.id.provinceText);
        cityText = findViewById(R.id.cityText);
        barangayText = findViewById(R.id.barangayText);
        editButton = findViewById(R.id.editButton);
        saveButton = findViewById(R.id.saveButton);
        cancelButton = findViewById(R.id.cancelButton);
        addressEditButton = findViewById(R.id.addressEditButton);
        addressSaveButton = findViewById(R.id.addressSaveButton);
        addressCancelButton = findViewById(R.id.addressCancelButton);
        nameView = findViewById(R.id.nameView);
        nameEditGroup = findViewById(R.id.nameEditGroup);
        addressView = findViewById(R.id.addressView);
        addressEditGroup = findViewById(R.id.addressEditGroup);
        nameUnsavedPill = findViewById(R.id.nameUnsavedPill);
        addressUnsavedPill = findViewById(R.id.addressUnsavedPill);
        progressBar = findViewById(R.id.progressBar);
        formError = findViewById(R.id.formError);
        View backButton = findViewById(R.id.backButton);
        photoView = findViewById(R.id.profilePhotoView);
        photoPlaceholder = findViewById(R.id.photoPlaceholder);
        identityPhoto = findViewById(R.id.identityPhoto);
        identityPlaceholder = findViewById(R.id.identityPlaceholder);
        changePhotoButton = findViewById(R.id.changePhotoButton);
        photoProgress = findViewById(R.id.photoProgress);
        faceConsentSwitch = findViewById(R.id.faceConsentSwitch);

        if (savedInstanceState != null) {
            String saved = savedInstanceState.getString(STATE_SELFIE);
            if (saved != null) pendingSelfie = Uri.parse(saved);
            tab = savedInstanceState.getInt(STATE_TAB, ProfileUi.TAB_PERSONAL);
        }

        // Editable fields: greyed out until the user taps "Edit" on their block
        layouts.put(FormUtils.FIRST_NAME, findViewById(R.id.firstNameLayout));
        layouts.put(FormUtils.LAST_NAME, findViewById(R.id.lastNameLayout));
        layouts.put(FormUtils.REGION, findViewById(R.id.regionLayout));
        layouts.put(FormUtils.PROVINCE, findViewById(R.id.provinceLayout));
        layouts.put(FormUtils.CITY, findViewById(R.id.cityLayout));
        layouts.put(FormUtils.BARANGAY, findViewById(R.id.barangayLayout));
        nameLayouts = new TextInputLayout[]{layouts.get(FormUtils.FIRST_NAME), layouts.get(FormUtils.LAST_NAME)};
        addressLayouts = new TextInputLayout[]{layouts.get(FormUtils.REGION), layouts.get(FormUtils.PROVINCE),
                layouts.get(FormUtils.CITY), layouts.get(FormUtils.BARANGAY)};

        // The red message disappears as soon as the user fixes that field
        FormUtils.clearErrorOnChange(layouts.get(FormUtils.FIRST_NAME), firstNameInput);
        FormUtils.clearErrorOnChange(layouts.get(FormUtils.LAST_NAME), lastNameInput);
        FormUtils.clearErrorOnChange(layouts.get(FormUtils.REGION), regionInput);
        FormUtils.clearErrorOnChange(layouts.get(FormUtils.PROVINCE), provinceInput);
        FormUtils.clearErrorOnChange(layouts.get(FormUtils.CITY), cityInput);
        FormUtils.clearErrorOnChange(layouts.get(FormUtils.BARANGAY), barangayInput);

        regionInput.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_dropdown_item_1line, FormOptions.REGIONS));

        ProfileUi.style(this);
        applyEditing();
        showTab(tab);

        backButton.setOnClickListener(v -> finish());
        findViewById(R.id.memberIdChip).setOnClickListener(v -> copyMemberId());
        findViewById(R.id.tabPersonal).setOnClickListener(v -> showTab(ProfileUi.TAB_PERSONAL));
        findViewById(R.id.tabAddress).setOnClickListener(v -> showTab(ProfileUi.TAB_ADDRESS));
        findViewById(R.id.tabFace).setOnClickListener(v -> showTab(ProfileUi.TAB_FACE));

        editButton.setOnClickListener(v -> startEditing(SECTION_NAME));
        addressEditButton.setOnClickListener(v -> startEditing(SECTION_ADDRESS));
        View.OnClickListener cancel = v -> cancelEditing();
        cancelButton.setOnClickListener(cancel);
        addressCancelButton.setOnClickListener(cancel);
        View.OnClickListener saveClick = v -> save();
        saveButton.setOnClickListener(saveClick);
        addressSaveButton.setOnClickListener(saveClick);

        viewModel.getUser().observe(this, user -> {
            if (editingSection == SECTION_NONE) fillFields(user); // don't overwrite what the user is typing
            ProfileUi.identity(this, user.getFirstName(), user.getLastName());
            bindFace(user);
        });

        changePhotoButton.setOnClickListener(v -> startSelfie());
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
            addressSaveButton.setEnabled(!saving);
        });
        viewModel.isSaved().observe(this, saved -> {
            if (Boolean.TRUE.equals(saved)) {
                viewModel.consumeSaved();
                stopEditing();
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
        outState.putInt(STATE_TAB, tab);
    }

    // ---------------------------------------------------------------- face check-in

    /** Shows the saved picture (in the Face ID box and in the avatar) and the saved consent choice. */
    private void bindFace(User user) {
        String url = user.getPhotoUrl();
        Bitmap inline = decodeDataUrl(url);
        boolean https = url != null && url.startsWith("https://");
        if (inline != null) {
            photoView.setTag(null);
            photoView.setImageBitmap(inline);
            identityPhoto.setTag(null);
            identityPhoto.setImageBitmap(inline);
        } else if (https) {
            ImageLoader.load(photoView, url);
            ImageLoader.load(identityPhoto, url);
        } else {
            photoView.setTag(null);
            photoView.setImageDrawable(null);
            identityPhoto.setTag(null);
            identityPhoto.setImageDrawable(null);
        }
        boolean hasPhoto = inline != null || https;
        photoPlaceholder.setVisibility(hasPhoto ? View.GONE : View.VISIBLE);
        identityPlaceholder.setVisibility(hasPhoto ? View.GONE : View.VISIBLE);
        ProfileUi.photoPill(this, hasPhoto);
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
        // The problem may be in the block that is not open (an older account with no address yet): say where
        boolean nameBad = errors.containsKey(FormUtils.FIRST_NAME) || errors.containsKey(FormUtils.LAST_NAME);
        boolean addressBad = errors.containsKey(FormUtils.REGION) || errors.containsKey(FormUtils.PROVINCE)
                || errors.containsKey(FormUtils.CITY) || errors.containsKey(FormUtils.BARANGAY);
        if (editingSection == SECTION_NAME && addressBad) {
            FormUtils.showBanner(formError, getString(R.string.pdx_fix_address));
            showTab(ProfileUi.TAB_ADDRESS);
            return;
        }
        if (editingSection == SECTION_ADDRESS && nameBad) {
            FormUtils.showBanner(formError, getString(R.string.pdx_fix_name));
            showTab(ProfileUi.TAB_PERSONAL);
            return;
        }
        if (errors.isEmpty()) {
            viewModel.updateProfile(first, last, region, province, city, barangay);
        }
    }

    private void clearErrors() {
        for (TextInputLayout layout : layouts.values()) layout.setError(null);
        FormUtils.showBanner(formError, null);
    }

    // ---------------------------------------------------------------- tabs, editing

    private void showTab(int index) {
        tab = index;
        ProfileUi.tabs(this, index);
    }

    private void copyMemberId() {
        String id = memberIdInput.getText().toString();
        if (id.isEmpty() || "-".equals(id)) return;
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) return;
        clipboard.setPrimaryClip(ClipData.newPlainText("FitSync member ID", id));
        Toast.makeText(this, R.string.pdx_id_copied, Toast.LENGTH_SHORT).show();
    }

    /** Opens one block for editing. A block that was open and unsaved is thrown away first. */
    private void startEditing(int section) {
        if (editingSection != SECTION_NONE && editingSection != section) discardEdits();
        editingSection = section;
        applyEditing();
    }

    private void cancelEditing() {
        discardEdits();
        applyEditing();
    }

    private void stopEditing() {
        editingSection = SECTION_NONE;
        applyEditing();
    }

    /** Throws away unsaved typing and the red messages. */
    private void discardEdits() {
        editingSection = SECTION_NONE;
        clearErrors();
        User current = viewModel.getUser().getValue();
        if (current != null) fillFields(current);
    }

    /** Shows the fields of the open block, the plain text of the others. */
    private void applyEditing() {
        boolean name = editingSection == SECTION_NAME;
        boolean address = editingSection == SECTION_ADDRESS;
        for (TextInputLayout layout : nameLayouts) layout.setEnabled(name);
        for (TextInputLayout layout : addressLayouts) layout.setEnabled(address);

        nameView.setVisibility(name ? View.GONE : View.VISIBLE);
        nameEditGroup.setVisibility(name ? View.VISIBLE : View.GONE);
        editButton.setVisibility(name ? View.GONE : View.VISIBLE);
        nameUnsavedPill.setVisibility(name ? View.VISIBLE : View.GONE);

        addressView.setVisibility(address ? View.GONE : View.VISIBLE);
        addressEditGroup.setVisibility(address ? View.VISIBLE : View.GONE);
        addressEditButton.setVisibility(address ? View.GONE : View.VISIBLE);
        addressUnsavedPill.setVisibility(address ? View.VISIBLE : View.GONE);

        ProfileUi.editing(this, name, address);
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

        firstNameText.setText(orDash(user.getFirstName()));
        lastNameText.setText(orDash(user.getLastName()));
        regionText.setText(orDash(user.getRegion()));
        provinceText.setText(orDash(user.getProvince()));
        cityText.setText(orDash(user.getCity()));
        barangayText.setText(orDash(user.getBarangay()));
    }

    private String orEmpty(String value) {
        return value == null ? "" : value;
    }

    /** Read-only fields show "-" when an older account has no value yet. */
    private String orDash(String value) {
        return (value == null || value.isEmpty()) ? "-" : value;
    }
}
