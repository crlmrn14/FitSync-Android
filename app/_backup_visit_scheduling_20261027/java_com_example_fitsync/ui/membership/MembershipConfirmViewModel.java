package com.example.fitsync.ui.membership;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.AndroidViewModel;

import com.example.fitsync.R;
import com.example.fitsync.data.AuthRepository;
import com.example.fitsync.data.MembershipPaymentRepository;
import com.example.fitsync.data.model.MembershipPlan;
import com.example.fitsync.data.model.PaymentReceipt;
import com.example.fitsync.data.model.User;

public class MembershipConfirmViewModel extends AndroidViewModel {

    public enum UserState { LOADING, READY, ERROR }

    private final AuthRepository authRepository = new AuthRepository();
    private final MembershipPaymentRepository paymentRepository;

    private final MutableLiveData<UserState> userState = new MutableLiveData<>(UserState.LOADING);
    private final MutableLiveData<User> user = new MutableLiveData<>();
    private final MutableLiveData<String> error = new MutableLiveData<>("");
    private final MutableLiveData<Boolean> paymentOpen = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> submitting = new MutableLiveData<>(false);
    private final MutableLiveData<PaymentReceipt> receipt = new MutableLiveData<>();

    private String selectedChannel = "GCash";
    private boolean userLoadStarted;

    public MembershipConfirmViewModel(@NonNull Application application) {
        super(application);
        paymentRepository = new MembershipPaymentRepository(application);
    }

    public LiveData<UserState> getUserState() { return userState; }
    public LiveData<User> getUser() { return user; }
    public LiveData<String> getError() { return error; }
    public LiveData<Boolean> isPaymentOpen() { return paymentOpen; }
    public LiveData<Boolean> isSubmitting() { return submitting; }
    public LiveData<PaymentReceipt> getReceipt() { return receipt; }
    public String getSelectedChannel() { return selectedChannel; }

    public void loadUser() {
        if (userLoadStarted) return;
        userLoadStarted = true;
        userState.setValue(UserState.LOADING);
        authRepository.loadCurrentUser(new AuthRepository.UserCallback() {
            @Override
            public void onUserLoaded(User loadedUser) {
                user.setValue(loadedUser);
                userState.setValue(UserState.READY);
            }

            @Override
            public void onError(String message) {
                error.setValue(getApplication().getString(R.string.pay_user_error));
                userState.setValue(UserState.ERROR);
            }
        });
    }

    public void selectChannel(String channel) {
        selectedChannel = channel;
        error.setValue("");
    }

    public boolean beginPayment() {
        Boolean open = paymentOpen.getValue();
        Boolean busy = submitting.getValue();
        if (Boolean.TRUE.equals(open) || Boolean.TRUE.equals(busy)) return false;
        paymentOpen.setValue(true);
        error.setValue("");
        return true;
    }

    public void onPaymentReturned() {
        paymentOpen.setValue(false);
    }

    public void showMessage(String message) {
        error.setValue(message == null ? "" : message);
    }

    public void submitApprovedPayment(MembershipPlan plan) {
        Boolean busy = submitting.getValue();
        if (Boolean.TRUE.equals(busy)) return;
        submitting.setValue(true);
        error.setValue("");
        paymentRepository.submitMockPayment(plan, selectedChannel, new MembershipPaymentRepository.SubmitCallback() {
            @Override
            public void onSubmitted(PaymentReceipt savedReceipt) {
                submitting.setValue(false);
                receipt.setValue(savedReceipt);
            }

            @Override
            public void onError(String message) {
                submitting.setValue(false);
                error.setValue(getApplication().getString(R.string.pay_submit_error));
            }
        });
    }
}
