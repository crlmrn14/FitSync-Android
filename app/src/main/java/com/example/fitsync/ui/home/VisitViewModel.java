package com.example.fitsync.ui.home;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.fitsync.data.VisitRepository;
import com.example.fitsync.data.model.Visit;
import com.example.fitsync.util.VisitSlots;
import com.example.fitsync.util.VisitTime;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Shared by Home and Schedule (activity scope): the form selection, the live slot counts of the
 * selected date, the upcoming visit and the history.
 */
public class VisitViewModel extends ViewModel {

    private final VisitRepository repository = new VisitRepository();

    private final MutableLiveData<String> selectedDate = new MutableLiveData<>();  // yyyy-MM-dd
    private final MutableLiveData<String> selectedTime = new MutableLiveData<>();  // HH:mm (any minute)
    private final MutableLiveData<Boolean> reviewing = new MutableLiveData<>(false);
    private final MutableLiveData<Map<Integer, Integer>> slotCounts = new MutableLiveData<>(new HashMap<>());
    private final MutableLiveData<Boolean> slotsReady = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> saving = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> scheduleDone = new MutableLiveData<>(false);
    private final MutableLiveData<String> message = new MutableLiveData<>();
    private final MutableLiveData<Boolean> loaded = new MutableLiveData<>(false);
    private final MutableLiveData<Visit> upcoming = new MutableLiveData<>();
    private final MutableLiveData<List<Visit>> history = new MutableLiveData<>(new ArrayList<>());

    private ListenerRegistration slotListener;
    private String watchedDate;

    public LiveData<String> getSelectedDate() { return selectedDate; }
    public LiveData<String> getSelectedTime() { return selectedTime; }
    public LiveData<Boolean> isReviewing() { return reviewing; }
    public LiveData<Map<Integer, Integer>> getSlotCounts() { return slotCounts; }
    /** False until the booked counts of the selected date have arrived (or while they cannot be loaded). */
    public LiveData<Boolean> isSlotsReady() { return slotsReady; }
    public LiveData<Boolean> isSaving() { return saving; }
    public LiveData<Boolean> isScheduleDone() { return scheduleDone; }
    public LiveData<String> getMessage() { return message; }
    public LiveData<Boolean> isLoaded() { return loaded; }
    public LiveData<Visit> getUpcoming() { return upcoming; }
    public LiveData<List<Visit>> getHistory() { return history; }

    /** Picking a date also starts the live slot counts of that date. */
    public void setDate(String isoDate) {
        selectedDate.setValue(isoDate);
        watchSlots(isoDate);
    }

    public void setTime(String time) { selectedTime.setValue(time); }

    public void consumeMessage() { message.setValue(null); }
    public void consumeScheduleDone() { scheduleDone.setValue(false); }

    /** Pick screen -> Review screen, but only with a valid selection. */
    public void showReview() {
        String error = validateSelection();
        if (error != null) {
            message.setValue(error);
            return;
        }
        reviewing.setValue(true);
    }

    public void backToPick() { reviewing.setValue(false); }

    /** Booked count of one hour of the selected date. */
    public int slotCount(int hour) {
        Map<Integer, Integer> counts = slotCounts.getValue();
        Integer count = counts == null ? null : counts.get(hour);
        return count == null ? 0 : count;
    }

    /** Status of the picked date + time, or null when the selection is not complete. */
    public VisitSlots.Status currentStatus() {
        String date = selectedDate.getValue();
        String time = selectedTime.getValue();
        if (date == null || time == null) return null;
        return VisitSlots.statusOf(date, time, slotCount(VisitTime.hourOf(time)), System.currentTimeMillis());
    }

    /** Returns an error message, or null when the selection is complete, open and in the future. */
    public String validateSelection() {
        String date = selectedDate.getValue();
        if (date == null) return "Please select a date.";
        if (selectedTime.getValue() == null) return "Please select a time.";
        switch (currentStatus()) {
            case CLOSED:
                return "The gym is closed at that time. Open " + VisitSlots.hoursText(date) + ".";
            case PASSED:
                return "That date and time has already passed. Please pick a future time.";
            case FULL:
                return "That hour is full. Please pick another hour.";
            default:
                return null;
        }
    }

    public void confirmVisit() {
        if (Boolean.TRUE.equals(saving.getValue())) return;
        String error = validateSelection();
        if (error != null) {
            message.setValue(error);
            return;
        }
        if (!Boolean.TRUE.equals(slotsReady.getValue())) {
            message.setValue("Still checking which places are free. Try again in a moment.");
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
                        reviewing.setValue(false);
                        selectedTime.setValue(null);
                        setDate(null);
                        message.setValue("Visit scheduled.");
                        scheduleDone.setValue(true);
                        loadVisits();
                    }

                    @Override
                    public void onError(String errorMessage) {
                        saving.setValue(false);
                        if (VisitRepository.MSG_SLOT_FULL.equals(errorMessage)) {
                            reviewing.setValue(false);      // back to the hours, the counts update by themselves
                        }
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

    /** The Schedule tab was left: stop the live counts (setDate on the same date starts them again). */
    public void stopSlotUpdates() { stopWatching(); }

    /** One live listener at a time: the booked counts of the date on screen. */
    private void watchSlots(String date) {
        if (date == null) {
            stopWatching();
            return;
        }
        if (date.equals(watchedDate) && slotListener != null) return;
        stopWatching();
        watchedDate = date;
        slotListener = repository.listenSlots(date, new VisitRepository.SlotsCallback() {
            @Override
            public void onChanged(Map<Integer, Integer> countsByHour) {
                slotCounts.setValue(countsByHour);
                slotsReady.setValue(true);
            }

            @Override
            public void onError(String errorMessage) {
                slotsReady.setValue(false);
                message.setValue(errorMessage);
            }
        });
    }

    private void stopWatching() {
        if (slotListener != null) slotListener.remove();
        slotListener = null;
        watchedDate = null;
        slotCounts.setValue(new HashMap<>());     // never show another day's numbers
        slotsReady.setValue(false);
    }

    @Override
    protected void onCleared() {
        if (slotListener != null) slotListener.remove();
        slotListener = null;
    }
}
