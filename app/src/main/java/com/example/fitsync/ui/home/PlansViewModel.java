package com.example.fitsync.ui.home;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.fitsync.data.MembershipRepository;
import com.example.fitsync.data.model.MembershipPlan;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.List;

/** Live list of membership plans for the carousel and the purchase screen. */
public class PlansViewModel extends ViewModel {

    public enum State { LOADING, READY, EMPTY, ERROR }

    private final MembershipRepository repository = new MembershipRepository();
    private final MutableLiveData<State> state = new MutableLiveData<>(State.LOADING);
    private final MutableLiveData<List<MembershipPlan>> plans = new MutableLiveData<>(new ArrayList<>());
    private final MutableLiveData<String> error = new MutableLiveData<>();
    private ListenerRegistration registration;

    public PlansViewModel() {
        start();
    }

    public LiveData<State> getState() { return state; }
    public LiveData<List<MembershipPlan>> getPlans() { return plans; }
    public LiveData<String> getError() { return error; }

    /** Also used by the "Try again" button. */
    public void retry() {
        state.setValue(State.LOADING);
        start();
    }

    private void start() {
        if (registration != null) registration.remove();
        registration = repository.listenToPlans(new MembershipRepository.PlansCallback() {
            @Override
            public void onPlans(List<MembershipPlan> list) {
                plans.setValue(list);
                state.setValue(list.isEmpty() ? State.EMPTY : State.READY);
            }

            @Override
            public void onError(String message) {
                error.setValue(message);
                state.setValue(State.ERROR);
            }
        });
    }

    @Override
    protected void onCleared() {
        if (registration != null) registration.remove();
    }
}
