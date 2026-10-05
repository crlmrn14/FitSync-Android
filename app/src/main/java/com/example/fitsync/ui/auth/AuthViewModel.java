package com.example.fitsync.ui.auth;

import android.text.TextUtils;
import android.util.Patterns;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.fitsync.data.AuthRepository;
import com.example.fitsync.data.model.User;
import com.example.fitsync.util.DateHelper;

import java.util.regex.Pattern;

/**
 * Shared by the Landing, Login and Register screens.
 * Validates input, calls the repository, and exposes results as LiveData
 * (the screen just observes these and updates itself).
 */
public class AuthViewModel extends ViewModel {

    // PH mobile number: 09XXXXXXXXX or +639XXXXXXXXX
    private static final Pattern PH_PHONE = Pattern.compile("^(09|\\+639)\\d{9}$");

    private final AuthRepository repository = new AuthRepository();

    private final MutableLiveData<Boolean> loading = new MutableLiveData<>(false);
    private final MutableLiveData<String> error = new MutableLiveData<>();
    private final MutableLiveData<Boolean> success = new MutableLiveData<>();

    public LiveData<Boolean> isLoading() { return loading; }
    public LiveData<String> getError() { return error; }
    public LiveData<Boolean> isSuccess() { return success; }

    public boolean isLoggedIn() {
        return repository.isLoggedIn();
    }

    public void login(String email, String password) {
        if (!isValidEmail(email) || TextUtils.isEmpty(password)) {
            error.setValue("Enter a valid email and your password.");
            return;
        }
        loading.setValue(true);
        repository.login(email.trim(), password, callback());
    }

    /**
     * Registration step 1 ("Create account"): checks email + password only.
     * Nothing is sent to Firebase yet - the account is created at the end of step 2.
     * Returns true if the user may continue to the next page.
     */
    public boolean checkCredentials(String email, String password) {
        if (!isValidEmail(email)) {
            error.setValue("Enter a valid email address.");
            return false;
        }
        if (password == null || password.length() < 6) { // Firebase minimum
            error.setValue("Password must be at least 6 characters.");
            return false;
        }
        return true;
    }

    /**
     * Registration step 2 ("More about you"): validates the details,
     * then creates the account and saves the profile.
     * details.getBirthdate() arrives as typed ("MM/dd/yyyy") and is converted to "yyyy-MM-dd" here.
     */
    public void register(String email, String password, User details) {
        if (!checkCredentials(email, password)) return;

        if (TextUtils.isEmpty(details.getFirstName()) || TextUtils.isEmpty(details.getLastName())) {
            error.setValue("First name and last name are required.");
            return;
        }

        String phone = details.getPhone() == null ? "" : details.getPhone().replaceAll("[\\s-]", "");
        if (!PH_PHONE.matcher(phone).matches()) {
            error.setValue("Enter a valid mobile number (e.g. 09171234567).");
            return;
        }

        String birthdateIso = DateHelper.displayToIso(details.getBirthdate());
        if (birthdateIso == null) {
            error.setValue("Enter a valid birthdate (MM/DD/YYYY).");
            return;
        }

        if (TextUtils.isEmpty(details.getGender())) {
            error.setValue("Please select your gender.");
            return;
        }
        if (TextUtils.isEmpty(details.getRegion())) {
            error.setValue("Please select your region.");
            return;
        }
        if (TextUtils.isEmpty(details.getProvince()) || TextUtils.isEmpty(details.getCity())
                || TextUtils.isEmpty(details.getBarangay())) {
            error.setValue("Province, city and barangay are required.");
            return;
        }

        // Clean up what we are about to save
        details.setFirstName(details.getFirstName().trim());
        details.setLastName(details.getLastName().trim());
        details.setEmail(email.trim());
        details.setPhone(phone);
        details.setBirthdate(birthdateIso);
        details.setProvince(details.getProvince().trim());
        details.setCity(details.getCity().trim());
        details.setBarangay(details.getBarangay().trim());

        loading.setValue(true);
        repository.register(email.trim(), password, details, callback());
    }

    private boolean isValidEmail(String email) {
        return !TextUtils.isEmpty(email) && Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches();
    }

    private AuthRepository.ResultCallback callback() {
        return new AuthRepository.ResultCallback() {
            @Override
            public void onSuccess() {
                loading.setValue(false);
                success.setValue(true);
            }

            @Override
            public void onError(String message) {
                loading.setValue(false);
                error.setValue(message);
            }
        };
    }
}