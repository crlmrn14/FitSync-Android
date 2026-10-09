package com.example.fitsync.ui.home;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.fitsync.data.VisitRepository;
import com.example.fitsync.data.model.Visit;
import com.example.fitsync.util.VisitTime;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Shared by Home and Schedule (activity scope): the form selection, upcoming visit and history. */
public class VisitViewModel extends ViewModel {

    private final VisitRepository repository = new VisitRepository();

    private final MutableLiveData<String> selectedDate = new MutableLiveData<>();  // yyyy-MM-dd
    private final MutableLiveData<String> selectedTime = new MutableLiveData<>();  // HH:mm
    private final MutableLiveData<Boolean> saving = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> scheduleDone = new MutableLiveData<>(false);
    private final MutableLiveData<String> message = new MutableLiveData<>();
    private final MutableLiveData<Boolean> loaded = new MutableLiveData<>(false);
    private final MutableLiveData<Visit> upcoming = new MutableLiveData<>();
    private final MutableLiveData<List<Visit>> history = new MutableLiveData<>(new ArrayList<>());

    public LiveData<String> getSelectedDate() { return selectedDate; }
    public LiveData<String> getSelectedTime() { return selectedTime; }
    public LiveData<Boolean> isSaving() { return saving; }
    public LiveData<Boolean> isScheduleDone() { return scheduleDone; }
    public LiveData<String> getMessage() { return message; }
    public LiveData<Boolean> isLoaded() { return loaded; }
    public LiveData<Visit> getUpcoming() { return upcoming; }
    public LiveData<List<Visit>> getHistory() { return history; }

    public void setDate(String isoDate) { selectedDate.setValue(isoDate); }
    public void setTime(String time) { selectedTime.setValue(time); }

    public void consumeMessage() { message.setValue(null); }
    public void consumeScheduleDone() { scheduleDone.setValue(false); }

    /** Returns an error message, or null when the selection is complete and in the future. */
    public String validateSelection() {
        String date = selectedDate.getValue();
        String time = selectedTime.getValue();
        if (date == null) return "Please select a date.";
        if (time == null) return "Please select a time.";
        if (VisitTime.toMillis(date, time) <= System.currentTimeMillis()) {
            return "That date and time has already passed. Please pick a future time.";
        }
        return null;
    }

    public void confirmVisit() {
        if (Boolean.TRUE.equals(saving.getValue())) return;
        String error = validateSelection();
        if (error != null) {
            message.setValue(error);
            return;
        }
        String date = selectedDate.getValue();
        String time = selectedTime.getValue();
        saving.setValue(true);
        repository.scheduleVisit(date, time, VisitTime.toMillis(date, time),
                new VisitRepository.ResultCallback() {
                    @Override
                    public void onSuccess() {
                        saving.setValue(false);
                        selectedDate.setValue(null);
                        selectedTime.setValue(null);
                        message.setValue("Visit scheduled.");
                        scheduleDone.setValue(true);
                        loadVisits();
                    }

                    @Override
                    public void onError(String errorMessage) {
                        saving.setValue(false);
                        message.setValue(errorMessage);
                    }
                });
    }

    public void cancelVisit(Visit visit) {
        if (visit == null || visit.getId() == null) return;
        repository.cancelVisit(visit.getId(), new VisitRepository.ResultCallback() {
            @Override
            public void onSuccess() {
                message.setValue("Visit cancelled.");
                loadVisits();
            }

            @Override
            public void onError(String errorMessage) {
                message.setValue(errorMessage);
            }
        });
    }

    /** Loads only the current user's visits, then splits them into "next upcoming" and "the rest". */
    public void loadVisits() {
        repository.loadMyVisits(new VisitRepository.VisitsCallback() {
            @Override
            public void onLoaded(List<Visit> visits) {
                long now = System.currentTimeMillis();
                Visit next = null;
                for (Visit v : visits) {
                    boolean active = VisitRepository.STATUS_SCHEDULED.equals(v.getStatus())
                            && v.getScheduledAt() > now;
                    if (active && (next == null || v.getScheduledAt() < next.getScheduledAt())) {
                        next = v;
                    }
                }
                List<Visit> rest = new ArrayList<>(visits);
                rest.remove(next);
                Collections.sort(rest, (a, b) -> Long.compare(b.getScheduledAt(), a.getScheduledAt()));

                upcoming.setValue(next);
                history.setValue(rest);
                loaded.setValue(true);
            }

            @Override
            public void onError(String errorMessage) {
                message.setValue(errorMessage);
            }
        });
    }
}
