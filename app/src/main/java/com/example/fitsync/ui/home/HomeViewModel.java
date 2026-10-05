package com.example.fitsync.ui.home;

import android.text.TextUtils;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.fitsync.data.AuthRepository;
import com.example.fitsync.data.model.User;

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

    /** Saves the six editable profile fields. Everything else on the profile is read-only. */
    public void updateProfile(String firstName, String lastName, String region,
                              String province, String city, String barangay) {
        if (TextUtils.isEmpty(firstName) || TextUtils.isEmpty(lastName)) {
            error.setValue("First name and last name are required.");
            return;
        }
        if (TextUtils.isEmpty(region) || TextUtils.isEmpty(province)
                || TextUtils.isEmpty(city) || TextUtils.isEmpty(barangay)) {
            error.setValue("Region, province, city and barangay are required.");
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
}