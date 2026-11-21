package com.example.fitsync.ui.auth;

import android.text.TextUtils;
import android.util.Patterns;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.fitsync.data.AuthRepository;
import com.example.fitsync.data.model.User;
import com.example.fitsync.util.DateHelper;
import com.example.fitsync.util.FormUtils;
import com.example.fitsync.util.PasswordValidator;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Shared by the Landing, Login and Register screens.
 * Validates input, calls the repository, and exposes results as LiveData
 * (the screen just observes these and updates itself).
 *
 * The validate...() methods return a map of  field key -> error message.
 * An empty map means everything is fine. The screen shows each message under its field.
 */
public class AuthViewModel extends ViewModel {

    // PH mobile number: 09XXXXXXXXX or +639XXXXXXXXX
    private static final Pattern PH_PHONE = Pattern.compile("^(09|\\+639)\\d{9}$");

    private final AuthRepository repository = new AuthRepository();

    private final MutableLiveData<Boolean> loading = new MutableLiveData<>(false);
    private final MutableLiveData<String> error = new MutableLiveData<>();
    private final MutableLiveData<Map<String, String>> loginErrors = new MutableLiveData<>();
    private final MutableLiveData<Boolean> success = new MutableLiveData<>();
    private final MutableLiveData<Boolean> verificationNeeded = new MutableLiveData<>();
    private String verificationSendError;   // null = the link was sent after registering

    public LiveData<Boolean> isLoading() { return loading; }
    public LiveData<String> getError() { return error; }
    public LiveData<Map<String, String>> getLoginErrors() { return loginErrors; }
    public LiveData<Boolean> isSuccess() { return success; }

    /** True after a correct login when the account's email is not verified yet. */
    public LiveData<Boolean> isVerificationNeeded() { return verificationNeeded; }

    public void resetVerificationNeeded() {
        verificationNeeded.setValue(null);
    }

    /** After registering: null if the verification link was sent, otherwise the reason it was not. */
    public String getVerificationSendError() { return verificationSendError; }

    /** Call after reacting to success, so a screen rotation does not react twice. */
    public void resetResult() {
        success.setValue(null);
    }

    public void logout() {
        repository.logout();
    }

    /** True only for a signed-in member whose email is verified. */
    public boolean isLoggedIn() {
        return repository.isLoggedIn();
    }

    /** Signed in but not verified yet: show "Check your email" instead of Home. */
    public boolean isSignedInButUnverified() {
        return repository.needsVerification();
    }

    public Map<String, String> validateLoginInput(String email, String password) {
        Map<String, String> errors = new LinkedHashMap<>();
        if (TextUtils.isEmpty(email) || email.trim().isEmpty()) {
            errors.put(FormUtils.EMAIL, "Email address is required");
        } else if (!isValidEmail(email)) {
            errors.put(FormUtils.EMAIL, "Enter a valid email address");
        }

        if (TextUtils.isEmpty(password)) {
            errors.put(FormUtils.PASSWORD, "Password is required");
        }
        return errors;
    }

    public void login(String email, String password) {
        Map<String, String> validationErrors = validateLoginInput(email, password);
        if (!validationErrors.isEmpty()) {
            loginErrors.setValue(validationErrors);
            return;
        }

        loginErrors.setValue(new LinkedHashMap<>());
        loading.setValue(true);
        repository.login(email.trim(), password, new AuthRepository.ResultCallback() {
            @Override
            public void onSuccess() {
                loading.setValue(false);
                loginErrors.setValue(new LinkedHashMap<>());
                if (repository.needsVerification()) {
                    verificationNeeded.setValue(true);      // correct password, email not verified
                } else {
                    success.setValue(true);
                }
            }

            @Override
            public void onError(String message) {
                loading.setValue(false);
                Map<String, String> errors = parseLoginError(message);
                loginErrors.setValue(errors);
                error.setValue(message);
            }
        });
    }

    private Map<String, String> parseLoginError(String message) {
        Map<String, String> errors = new LinkedHashMap<>();
        if (message == null) {
            errors.put(FormUtils.PASSWORD, "Incorrect email or password. Please try again.");
            return errors;
        }

        String lower = message.toLowerCase(Locale.ROOT);
        if (lower.contains("no user record") || lower.contains("user-not-found") || lower.contains("user not found")) {
            errors.put(FormUtils.EMAIL, "No account found with this email address.");
        } else if (lower.contains("badly formatted") || lower.contains("invalid-email") || lower.contains("invalid email")) {
            errors.put(FormUtils.EMAIL, "Enter a valid email address.");
        } else if (lower.contains("password") || lower.contains("wrong-password")) {
            errors.put(FormUtils.PASSWORD, "Incorrect password. Please try again.");
        } else if (lower.contains("invalid-credential") || lower.contains("invalid_login_credentials") || lower.contains("invalid credential")) {
            errors.put(FormUtils.PASSWORD, "Incorrect email or password. Please try again.");
        } else if (lower.contains("blocked") || lower.contains("too-many-requests")) {
            errors.put(FormUtils.PASSWORD, "Too many failed attempts. Please try again later.");
        } else if (lower.contains("disabled")) {
            errors.put(FormUtils.EMAIL, "This account has been disabled.");
        } else {
            errors.put(FormUtils.PASSWORD, message);
        }
        return errors;
    }

    /** Registration step 1: email + password (password must follow PasswordValidator's rules). */
    public Map<String, String> validateCredentials(String email, String password) {
        return validateCredentials(email, password, password);
    }

    public Map<String, String> validateCredentials(String email, String password, String confirmPassword) {
        Map<String, String> errors = new LinkedHashMap<>();
        if (TextUtils.isEmpty(email) || email.trim().isEmpty()) {
            errors.put(FormUtils.EMAIL, "Email address is required");
        } else if (!isValidEmail(email)) {
            errors.put(FormUtils.EMAIL, "Enter a valid email address");
        }
        String passwordProblem = PasswordValidator.firstProblem(password, email);
        if (passwordProblem != null) {
            errors.put(FormUtils.PASSWORD, passwordProblem);
        }
        if (TextUtils.isEmpty(confirmPassword)) {
            errors.put(FormUtils.CONFIRM_PASSWORD, "Confirm password is required");
        } else if (!password.equals(confirmPassword)) {
            errors.put(FormUtils.CONFIRM_PASSWORD, "Passwords do not match");
        }
        return errors;
    }

    /**
     * Registration step 2 ("More about you"): checks every field.
     * details.getBirthdate() is the text as typed ("MM/dd/yyyy").
     */
    public Map<String, String> validateDetails(User details) {
        Map<String, String> errors = new LinkedHashMap<>();

        if (isBlank(details.getFirstName())) errors.put(FormUtils.FIRST_NAME, "First name is required");
        if (isBlank(details.getLastName())) errors.put(FormUtils.LAST_NAME, "Last name is required");

        String phone = details.getPhone() == null ? "" : details.getPhone().replaceAll("[\\s-]", "");
        if (phone.isEmpty()) {
            errors.put(FormUtils.PHONE, "Mobile number is required");
        } else if (!PH_PHONE.matcher(phone).matches()) {
            errors.put(FormUtils.PHONE, "Enter a valid mobile number (e.g. 09171234567)");
        }

        if (isBlank(details.getBirthdate())) {
            errors.put(FormUtils.BIRTHDATE, "Birthdate is required");
        } else if (DateHelper.displayToIso(details.getBirthdate()) == null) {
            errors.put(FormUtils.BIRTHDATE, "Enter a valid birthdate (MM/DD/YYYY)");
        } else if (!DateHelper.isAtLeast18(details.getBirthdate())) {
            errors.put(FormUtils.BIRTHDATE, "You must be at least 18 years old to register");
        }

        if (isBlank(details.getGender())) errors.put(FormUtils.GENDER, "Please select your gender");
        if (isBlank(details.getRegion())) errors.put(FormUtils.REGION, "Please select your region");
        if (isBlank(details.getProvince())) errors.put(FormUtils.PROVINCE, "Province is required");
        if (isBlank(details.getCity())) errors.put(FormUtils.CITY, "City / municipality is required");
        if (isBlank(details.getBarangay())) errors.put(FormUtils.BARANGAY, "Barangay is required");

        return errors;
    }

    /**
     * Registration step 2: creates the account and saves the profile.
     * The screen should call validateDetails() first and only call this when it is empty.
     */
    public void register(String email, String password, User details) {
        if (!validateCredentials(email, password).isEmpty() || !validateDetails(details).isEmpty()) {
            error.setValue("Please fix the highlighted fields.");
            return;
        }

        String phone = details.getPhone().replaceAll("[\\s-]", "");

        // Clean up what we are about to save
        details.setFirstName(details.getFirstName().trim());
        details.setLastName(details.getLastName().trim());
        details.setEmail(email.trim());
        details.setPhone(phone);
        details.setBirthdate(DateHelper.displayToIso(details.getBirthdate())); // "yyyy-MM-dd"
        details.setProvince(details.getProvince().trim());
        details.setCity(details.getCity().trim());
        details.setBarangay(details.getBarangay().trim());

        loading.setValue(true);
        repository.register(email.trim(), password, details, new AuthRepository.RegisterCallback() {
            @Override
            public void onRegistered(String emailError) {
                verificationSendError = emailError;
                loading.setValue(false);
                success.setValue(true);
            }

            @Override
            public void onError(String message) {
                loading.setValue(false);
                error.setValue(message);
            }
        });
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private boolean isValidEmail(String email) {
        return !TextUtils.isEmpty(email) && Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches();
    }

}
