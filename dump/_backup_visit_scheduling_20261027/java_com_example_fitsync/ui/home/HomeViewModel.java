package com.example.fitsync.ui.home;

import android.content.ContentResolver;
import android.net.Uri;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.fitsync.data.AuthRepository;
import com.example.fitsync.data.model.User;
import com.example.fitsync.util.FormUtils;
import com.example.fitsync.util.PhotoUtils;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Used by the bottom-bar screens (Home, Profile) and the Profile details screen. */
public class HomeViewModel extends ViewModel {

    private final AuthRepository repository = new AuthRepository();

    private final MutableLiveData<User> user = new MutableLiveData<>();
    private final MutableLiveData<String> error = new MutableLiveData<>();
    private final MutableLiveData<Boolean> saving = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> saved = new MutableLiveData<>(false);

    // Face check-in: profile picture upload (photoBusy) and "picture saved" event (photoUpdated)
    private final MutableLiveData<Boolean> photoBusy = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> photoUpdated = new MutableLiveData<>(false);
    private final MutableLiveData<String> consentMessage = new MutableLiveData<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    public LiveData<User> getUser() { return user; }
    public LiveData<Boolean> isPhotoBusy() { return photoBusy; }
    public LiveData<Boolean> isPhotoUpdated() { return photoUpdated; }
    public LiveData<String> getConsentMessage() { return consentMessage; }
    public LiveData<String> getError() { return error; }
    public LiveData<Boolean> isSaving() { return saving; }
    public LiveData<Boolean> isSaved() { return saved; }

    public void loadUser() {
        repository.loadCurrentUser(new AuthRepository.UserCallback() {
            @Override
            public void onUserLoaded(User loaded) {
                user.setValue(loaded);
            }

            @Override
            public void onError(String message) {
                error.setValue(message);
            }
        });
    }

    /**
     * Checks the six editable profile fields.
     * Returns field key -> error message; an empty map means everything is fine.
     */
    public Map<String, String> validateProfile(String firstName, String lastName, String region,
                                               String province, String city, String barangay) {
        Map<String, String> errors = new LinkedHashMap<>();
        if (isBlank(firstName)) errors.put(FormUtils.FIRST_NAME, "First name is required");
        if (isBlank(lastName)) errors.put(FormUtils.LAST_NAME, "Last name is required");
        if (isBlank(region)) errors.put(FormUtils.REGION, "Please select your region");
        if (isBlank(province)) errors.put(FormUtils.PROVINCE, "Province is required");
        if (isBlank(city)) errors.put(FormUtils.CITY, "City / municipality is required");
        if (isBlank(barangay)) errors.put(FormUtils.BARANGAY, "Barangay is required");
        return errors;
    }

    /**
     * Saves the six editable profile fields. Everything else on the profile is read-only.
     * The screen should call validateProfile() first.
     */
    public void updateProfile(String firstName, String lastName, String region,
                              String province, String city, String barangay) {
        if (!validateProfile(firstName, lastName, region, province, city, barangay).isEmpty()) {
            error.setValue("Please fix the highlighted fields.");
            return;
        }
        saving.setValue(true);
        repository.updateProfile(firstName.trim(), lastName.trim(), region,
                province.trim(), city.trim(), barangay.trim(),
                new AuthRepository.ResultCallback() {
                    @Override
                    public void onSuccess() {
                        saving.setValue(false);
                        saved.setValue(true);
                        loadUser(); // refresh so every screen shows the new values
                    }

                    @Override
                    public void onError(String message) {
                        saving.setValue(false);
                        error.setValue(message);
                    }
                });
    }

    /** The screen calls this after it has reacted to "saved", so it only reacts once. */
    public void consumeSaved() {
        saved.setValue(false);
    }

    /**
     * Face check-in: shrinks the picked / taken photo and saves it in users/{uid}.photoUrl
     * (base64 JPEG). Pass the application's ContentResolver (not an Activity).
     */
    public void uploadProfilePhoto(ContentResolver resolver, Uri photo) {
        if (Boolean.TRUE.equals(photoBusy.getValue())) return;   // one upload at a time
        photoBusy.setValue(true);
        worker.execute(() -> {
            byte[] jpeg = PhotoUtils.toJpeg(resolver, photo);
            if (jpeg == null) {
                error.postValue("Could not read that photo. Please try another one.");
                photoBusy.postValue(false);
                return;
            }
            repository.uploadProfilePhoto(jpeg, new AuthRepository.ResultCallback() {
                @Override
                public void onSuccess() {
                    photoBusy.postValue(false);
                    photoUpdated.postValue(true);
                    loadUser();   // refresh so the new picture shows
                }

                @Override
                public void onError(String message) {
                    photoBusy.postValue(false);
                    error.postValue(message);
                }
            });
        });
    }

    /** The screen calls this after it has shown "photo updated", so it only reacts once. */
    public void consumePhotoUpdated() {
        photoUpdated.setValue(false);
    }

    public void consumeConsentMessage() {
        consentMessage.setValue(null);
    }

    /** "Allow face check-in" switch. Saved right away; the screen reloads the real value after. */
    public void setFaceConsent(boolean allowed) {
        repository.updateFaceConsent(allowed, new AuthRepository.ResultCallback() {
            @Override
            public void onSuccess() {
                consentMessage.setValue(allowed ? "Face login enabled" : "Face login disabled");
                loadUser();
            }

            @Override
            public void onError(String message) {
                error.setValue(message);
                loadUser();   // puts the switch back to what is really saved
            }
        });
    }

    @Override
    protected void onCleared() {
        worker.shutdown();
    }

    public void logout() {
        repository.logout();
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}