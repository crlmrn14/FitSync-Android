package com.example.fitsync.ui.gym;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.fitsync.data.MembershipRepository;
import com.example.fitsync.data.model.GymInfo;
import com.google.firebase.firestore.ListenerRegistration;

/** Live gym details (settings/gymInfo). */
public class GymViewModel extends ViewModel {

    private final MembershipRepository repository = new MembershipRepository();
    private final MutableLiveData<GymInfo> info = new MutableLiveData<>();
    private final MutableLiveData<String> error = new MutableLiveData<>();
    private ListenerRegistration registration;

    public GymViewModel() {
        registration = repository.listenToGymInfo(new MembershipRepository.GymCallback() {
            @Override
            public void onGym(GymInfo gym) {
                error.setValue(null);
                info.setValue(gym);
            }

            @Override
            public void onError(String message) {
                error.setValue(message);
                // Still show the screen with the built-in defaults so it is never blank
                if (info.getValue() == null) info.setValue(new GymInfo());
            }
        });
    }

    public LiveData<GymInfo> getInfo() { return info; }
    public LiveData<String> getError() { return error; }

    @Override
    protected void onCleared() {
        if (registration != null) registration.remove();
    }
}
