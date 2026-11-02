package com.example.fitsync.ui.home;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.fitsync.data.MembershipRepository;
import com.example.fitsync.data.model.MembershipPlan;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.List;

/**
 * Live plans for the Home carousel and the plan-selection screen.
 *   getPlans()      : gym membership plans (rates cat == "Gym") - the only ones that can be bought in the app;
 *                     the confirm / payment screen uses this list, so a coach plan can never reach it.
 *   getCoachPlans() : personal coach plans (rates cat == "Coach") - shown next to them, paid at the front desk.
 */
public class PlansViewModel extends ViewModel {

    public enum State { LOADING, READY, EMPTY, ERROR }

    private final MembershipRepository repository = new MembershipRepository();
    private final MutableLiveData<State> state = new MutableLiveData<>(State.LOADING);
    private final MutableLiveData<List<MembershipPlan>> plans = new MutableLiveData<>(new ArrayList<>());
    private final MutableLiveData<List<MembershipPlan>> coachPlans = new MutableLiveData<>(new ArrayList<>());
    private final MutableLiveData<String> error = new MutableLiveData<>();
    private ListenerRegistration registration;
    private ListenerRegistration coachRegistration;

    public PlansViewModel() {
        start();
    }

    /** State of the gym membership plans. */
    public LiveData<State> getState() { return state; }
    public LiveData<List<MembershipPlan>> getPlans() { return plans; }
    /** Personal coach plans; an empty list while loading or when the gym has none. */
    public LiveData<List<MembershipPlan>> getCoachPlans() { return coachPlans; }
    public LiveData<String> getError() { return error; }

    /** Also used by the "Try again" button. */
    public void retry() {
        state.setValue(State.LOADING);
        start();
    }

    private void start() {
        if (registration != null) registration.remove();
        if (coachRegistration != null) coachRegistration.remove();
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
        coachRegistration = repository.listenToCoachPlans(new MembershipRepository.PlansCallback() {
            @Override
            public void onPlans(List<MembershipPlan> list) {
                coachPlans.setValue(list);
            }

            @Override
            public void onError(String message) {
                coachPlans.setValue(new ArrayList<>());   // the membership plans still show
            }
        });
    }

    @Override
    protected void onCleared() {
        if (registration != null) registration.remove();
        if (coachRegistration != null) coachRegistration.remove();
    }
}
