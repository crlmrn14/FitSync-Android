package com.example.fitsync.ui.auth;

import android.os.SystemClock;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.fitsync.data.AuthRepository;

/** Logic of the "Check your email" screen: resend (with cooldown), "I've verified", log out. */
public class VerifyEmailViewModel extends ViewModel {

    /** A line shown under the email address: a hint (isError = false) or a problem (isError = true). */
    public static final class Status {
        public final String text;
        public final boolean isError;

        Status(String text, boolean isError) {
            this.text = text;
            this.isError = isError;
        }
    }

    public static final long COOLDOWN_MS = 60_000;

    // Remembers when a link was last sent, so leaving and reopening the screen does not skip the wait.
    // Lives as long as the app process.
    private static long lastSentAt = 0;

    private final AuthRepository repository = new AuthRepository();
    private final MutableLiveData<Boolean> loading = new MutableLiveData<>(false);
    private final MutableLiveData<Status> status = new MutableLiveData<>();
    private final MutableLiveData<Boolean> verified = new MutableLiveData<>();
    private final MutableLiveData<Boolean> cooldownChanged = new MutableLiveData<>();

    public LiveData<Boolean> isLoading() { return loading; }
    public LiveData<Status> getStatus() { return status; }
    public LiveData<Boolean> isVerified() { return verified; }

    /** Fires when a new cooldown started, so the screen can start its countdown. */
    public LiveData<Boolean> getCooldownChanged() { return cooldownChanged; }

    public String getEmail() {
        return repository.currentEmail();
    }

    public boolean hasUser() {
        return repository.currentEmail() != null;
    }

    public void showStatus(String text, boolean isError) {
        status.setValue(new Status(text, isError));
    }

    public void startCooldown() {
        lastSentAt = SystemClock.elapsedRealtime();
        cooldownChanged.setValue(true);
    }

    public long cooldownLeftMs() {
        if (lastSentAt == 0) return 0;
        long left = lastSentAt + COOLDOWN_MS - SystemClock.elapsedRealtime();
        return Math.max(0, Math.min(left, COOLDOWN_MS));
    }

    /** "Resend link". Ignored while the cooldown is running. */
    public void resend(String sentMessage) {
        if (cooldownLeftMs() > 0 || Boolean.TRUE.equals(loading.getValue())) return;
        loading.setValue(true);
        repository.resendVerification(new AuthRepository.ResultCallback() {
            @Override
            public void onSuccess() {
                loading.setValue(false);
                showStatus(sentMessage, false);
                startCooldown();
            }

            @Override
            public void onError(String message) {
                loading.setValue(false);
                showStatus(message, true);
                // Firebase is already refusing: make the member wait instead of letting them tap again
                if (AuthRepository.MSG_TOO_MANY_REQUESTS.equals(message)) startCooldown();
            }
        });
    }

    /** "I've verified": true result opens Home, false shows "Not verified yet". */
    public void checkVerified(String notYetMessage) {
        if (Boolean.TRUE.equals(loading.getValue())) return;
        loading.setValue(true);
        repository.checkVerified(new AuthRepository.VerifiedCallback() {
            @Override
            public void onChecked(boolean isVerified) {
                loading.setValue(false);
                if (isVerified) {
                    verified.setValue(true);
                } else {
                    showStatus(notYetMessage, true);
                }
            }

            @Override
            public void onError(String message) {
                loading.setValue(false);
                showStatus(message, true);
            }
        });
    }

    public void logout() {
        repository.logout();
    }
}
