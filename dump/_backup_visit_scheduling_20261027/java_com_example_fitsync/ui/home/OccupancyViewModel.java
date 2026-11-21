package com.example.fitsync.ui.home;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.fitsync.data.OccupancyRepository;
import com.example.fitsync.data.model.Occupancy;
import com.google.firebase.firestore.ListenerRegistration;

/** Live gym occupancy for the Home card. */
public class OccupancyViewModel extends ViewModel {

    public enum State { LOADING, READY, UNAVAILABLE }

    /** What the card shows. count is already held between 0 and capacity. */
    public static class Display {
        public final int count;
        public final int capacity;
        public final int percent;
        public final Occupancy.Level level;

        Display(int count, int capacity) {
            this.count = count;
            this.capacity = capacity;
            this.percent = Occupancy.percentOf(count, capacity);
            this.level = Occupancy.levelOf(percent);
        }
    }

    private final OccupancyRepository repository = new OccupancyRepository();
    private final MutableLiveData<State> state = new MutableLiveData<>(State.LOADING);
    private final MutableLiveData<Display> display = new MutableLiveData<>();
    private Occupancy latest;          // null = no usable data (missing document, or an error)
    private boolean answered;          // true after Firestore has answered once
    private ListenerRegistration registration;

    public OccupancyViewModel() {
        registration = repository.listen(new OccupancyRepository.Callback() {
            @Override
            public void onOccupancy(Occupancy occupancy) {
                answered = true;
                latest = occupancy;
                refresh();
            }

            @Override
            public void onError(String message) {
                answered = true;
                latest = null;         // never keep showing an old number after a failure
                refresh();
            }
        });
    }

    public LiveData<State> getState() { return state; }
    public LiveData<Display> getDisplay() { return display; }

    /** Re-applies the clock (walk-in timers ending, closing time). The screen calls this every 30 s. */
    public void refresh() {
        if (!answered) {
            state.setValue(State.LOADING);
            return;
        }
        if (latest == null) {
            display.setValue(null);
            state.setValue(State.UNAVAILABLE);
            return;
        }
        display.setValue(new Display(latest.insideAt(System.currentTimeMillis() / 1000), latest.getCapacity()));
        state.setValue(State.READY);
    }

    @Override
    protected void onCleared() {
        if (registration != null) registration.remove();
    }
}
