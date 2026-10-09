package com.example.fitsync.ui.home;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.fitsync.data.AuthRepository;
import com.example.fitsync.data.model.User;
import com.example.fitsync.util.FormUtils;

import java.util.LinkedHashMap;
import java.util.Map;

/** Used by the bottom-bar screens (Home, Profile) and the Profile details screen. */
public class HomeViewModel extends ViewModel {

    private final AuthRepository repository = new AuthRepository();

    private final MutableLiveData<User> user = new MutableLiveData<>();
    private final MutableLiveData<String> error = new MutableLiveData<>();
    private final MutableLiveData<Boolean> saving = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> saved = new MutableLiveData<>(false);

    public LiveData<User> getUser() { return user; }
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

    public void logout() {
        repository.logout();
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}