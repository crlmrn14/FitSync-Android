package com.example.fitsync.ui.notifications;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.fitsync.data.NotificationRepository;
import com.example.fitsync.data.model.AppNotification;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Notification center + bell badge. Live from Firestore while the screen exists.
 * Call stopLiveUpdates() before logging out (the listeners would otherwise fail without permission).
 */
public class NotificationsViewModel extends ViewModel {

    private final NotificationRepository repository = new NotificationRepository();

    private final MutableLiveData<List<AppNotification>> all = new MutableLiveData<>(Collections.emptyList());
    private final MutableLiveData<List<AppNotification>> shown = new MutableLiveData<>(Collections.emptyList());
    private final MutableLiveData<Integer> unread = new MutableLiveData<>(0);
    private final MutableLiveData<Boolean> unreadOnly = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> loading = new MutableLiveData<>(true);
    private final MutableLiveData<String> message = new MutableLiveData<>();
    private final MutableLiveData<Map<String, Boolean>> prefs = new MutableLiveData<>();

    private ListenerRegistration listRegistration;
    private ListenerRegistration unreadRegistration;

    public LiveData<List<AppNotification>> getShown() { return shown; }
    public LiveData<Integer> getUnreadCount() { return unread; }
    public LiveData<Boolean> isUnreadOnly() { return unreadOnly; }
    public LiveData<Boolean> isLoading() { return loading; }
    public LiveData<String> getMessage() { return message; }
    public LiveData<Map<String, Boolean>> getPrefs() { return prefs; }

    /** Bell badge only (MemberMainActivity, Profile details). */
    public void startUnreadCount() {
        if (unreadRegistration != null) return;
        unreadRegistration = repository.listenUnread(unread::setValue);
    }

    /** Full list (notification center). Also starts the unread count. */
    public void startList() {
        startUnreadCount();
        if (listRegistration != null) return;
        loading.setValue(true);
        listRegistration = repository.listen(new NotificationRepository.ListCallback() {
            @Override
            public void onChanged(List<AppNotification> items) {
                loading.setValue(false);
                all.setValue(items);
                applyFilter();
            }

            @Override
            public void onError(String text) {
                loading.setValue(false);
                message.setValue(text);
            }
        });
    }

    public void setUnreadOnly(boolean only) {
        unreadOnly.setValue(only);
        applyFilter();
    }

    private void applyFilter() {
        List<AppNotification> source = all.getValue();
        if (source == null) source = Collections.emptyList();
        if (!Boolean.TRUE.equals(unreadOnly.getValue())) {
            shown.setValue(source);
            return;
        }
        List<AppNotification> out = new ArrayList<>();
        for (AppNotification n : source) if (!n.isRead()) out.add(n);
        shown.setValue(out);
    }

    public void markRead(AppNotification item) {
        if (item != null && !item.isRead()) repository.markRead(item.getId());
    }

    public void markAllRead() {
        repository.markAllRead(new NotificationRepository.ResultCallback() {
            @Override
            public void onSuccess() { }

            @Override
            public void onError(String text) { message.setValue(text); }
        });
    }

    public void loadPrefs() {
        repository.loadPrefs(new NotificationRepository.PrefsCallback() {
            @Override
            public void onLoaded(Map<String, Boolean> loaded) { prefs.setValue(loaded); }

            @Override
            public void onError(String text) { message.setValue(text); }
        });
    }

    /** Saves one switch; on failure reloads so the switch shows what is really saved. */
    public void savePref(String key, boolean enabled) {
        repository.savePref(key, enabled, new NotificationRepository.ResultCallback() {
            @Override
            public void onSuccess() { }

            @Override
            public void onError(String text) {
                message.setValue(text);
                loadPrefs();
            }
        });
    }

    public void consumeMessage() {
        message.setValue(null);
    }

    public void stopLiveUpdates() {
        if (listRegistration != null) listRegistration.remove();
        if (unreadRegistration != null) unreadRegistration.remove();
        listRegistration = null;
        unreadRegistration = null;
    }

    @Override
    protected void onCleared() {
        stopLiveUpdates();
    }
}
