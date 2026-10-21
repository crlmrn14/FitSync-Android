package com.example.fitsync.ui.auth;

import android.os.SystemClock;
import android.util.Patterns;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.fitsync.data.AuthRepository;

/** Logic of the "Reset password" screen: validate, send the reset link, 60-second cooldown after every send. */
public class ForgotPasswordViewModel extends ViewModel {

    /** A line under the field: a confirmation (isError = false) or a problem (isError = true). */
    public static final class Status {
        public final String text;
        public final boolean isError;

        Status(String text, boolean isError) {
            this.text = text;
            this.isError = isError;
        }
    }

    public static final long COOLDOWN_MS = 60_000;

    // Survives leaving and reopening the screen, so the wait can't be skipped. Lives as long as the app process.
    private static long lastSentAt = 0;

    private final AuthRepository repository = new AuthRepository();
    private final MutableLiveData<Boolean> loading = new MutableLiveData<>(false);
    private final MutableLiveData<Status> status = new MutableLiveData<>();
    private final MutableLiveData<Boolean> cooldownChanged = new MutableLiveData<>();

    public LiveData<Boolean> isLoading() { return loading; }
    public LiveData<Status> getStatus() { return status; }
    public LiveData<Boolean> getCooldownChanged() { return cooldownChanged; }

    public long cooldownLeftMs() {
        if (lastSentAt == 0) return 0;
        long left = lastSentAt + COOLDOWN_MS - SystemClock.elapsedRealtime();
        return Math.max(0, Math.min(left, COOLDOWN_MS));
    }

    private void startCooldown() {
        lastSentAt = SystemClock.elapsedRealtime();
        cooldownChanged.setValue(true);
    }

    public void send(String email, String emptyMsg, String invalidMsg, String sentMsg) {
        if (cooldownLeftMs() > 0 || Boolean.TRUE.equals(loading.getValue())) return;
        if (email.isEmpty()) {
            status.setValue(new Status(emptyMsg, true));
            return;
        }
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            status.setValue(new Status(invalidMsg, true));
            return;
        }
        loading.setValue(true);
        repository.sendPasswordReset(email, new AuthRepository.ResultCallback() {
            @Override
            public void onSuccess() {
                loading.setValue(false);
                // Same message whether or not the account exists
                status.setValue(new Status(sentMsg, false));
                startCooldown();
            }

            @Override
            public void onError(String message) {
                loading.setValue(false);
                status.setValue(new Status(message, true));
                // Firebase is already refusing: make the member wait instead of tapping again
                if (AuthRepository.MSG_TOO_MANY_REQUESTS.equals(message)) startCooldown();
            }
        });
    }
}
