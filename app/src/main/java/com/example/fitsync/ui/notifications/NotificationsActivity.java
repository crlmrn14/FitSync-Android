package com.example.fitsync.ui.notifications;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.fitsync.R;
import com.example.fitsync.data.NotificationRepository;
import com.example.fitsync.data.model.AppNotification;
import com.example.fitsync.notify.NotificationHelper;
import com.example.fitsync.theme.AppSkin;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.switchmaterial.SwitchMaterial;

import java.util.List;
import java.util.Map;

/**
 * Notification center (header bell): All / Unread, Mark all as read, tap to read the full message
 * and jump to the screen it is about, plus the optional notification switches.
 */
public class NotificationsActivity extends AppCompatActivity {

    /** Optional: open this item's message right away (used when a phone notification without a screen is tapped). */
    public static final String EXTRA_OPEN_ID = NotificationHelper.EXTRA_NOTIFICATION_ID;

    private NotificationsViewModel viewModel;
    private View permissionBanner;
    private TextView deviceStatusText;
    private String pendingOpenId;

    private final ActivityResultLauncher<String> notificationPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (!granted) startActivity(NotificationHelper.systemSettingsIntent(this));   // blocked for good: Settings
                refreshPermissionBanner();
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_notifications);
        viewModel = new ViewModelProvider(this).get(NotificationsViewModel.class);
        pendingOpenId = savedInstanceState == null ? getIntent().getStringExtra(EXTRA_OPEN_ID) : null;

        TextView allTab = findViewById(R.id.filterAllTab);
        TextView unreadTab = findViewById(R.id.filterUnreadTab);
        TextView markAll = findViewById(R.id.markAllButton);
        TextView emptyText = findViewById(R.id.emptyText);
        ProgressBar loading = findViewById(R.id.loadingProgress);
        RecyclerView list = findViewById(R.id.notificationList);
        permissionBanner = findViewById(R.id.permissionBanner);
        deviceStatusText = findViewById(R.id.deviceStatusText);
        deviceStatusText.setOnClickListener(v -> checkDeviceRegistration());   // tap to try again

        findViewById(R.id.backButton).setOnClickListener(v -> finish());
        findViewById(R.id.settingsButton).setOnClickListener(v -> showPreferences());
        findViewById(R.id.permissionButton).setOnClickListener(v -> askForPhoneNotifications());

        NotificationAdapter adapter = new NotificationAdapter(this::openItem);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(adapter);

        allTab.setOnClickListener(v -> viewModel.setUnreadOnly(false));
        unreadTab.setOnClickListener(v -> viewModel.setUnreadOnly(true));
        markAll.setOnClickListener(v -> viewModel.markAllRead());

        viewModel.isUnreadOnly().observe(this, only -> {
            boolean unreadOnly = Boolean.TRUE.equals(only);
            allTab.setSelected(!unreadOnly);
            unreadTab.setSelected(unreadOnly);
            emptyText.setText(unreadOnly ? R.string.notif_empty_unread : R.string.notif_empty_all);
        });
        viewModel.isLoading().observe(this, busy ->
                loading.setVisibility(Boolean.TRUE.equals(busy) ? View.VISIBLE : View.GONE));
        viewModel.getShown().observe(this, items -> {
            adapter.setItems(items);
            boolean busy = Boolean.TRUE.equals(viewModel.isLoading().getValue());
            emptyText.setVisibility(!busy && (items == null || items.isEmpty()) ? View.VISIBLE : View.GONE);
            openPendingItem(items);
        });
        viewModel.getUnreadCount().observe(this, count -> {
            boolean any = count != null && count > 0;
            markAll.setEnabled(any);
            markAll.setAlpha(any ? 1f : 0.4f);
        });
        viewModel.getMessage().observe(this, text -> {
            if (text != null) {
                Toast.makeText(this, text, Toast.LENGTH_LONG).show();
                viewModel.consumeMessage();
            }
        });

        viewModel.startList();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshPermissionBanner();   // the member may have changed it in Android settings
        checkDeviceRegistration();
    }

    /** Registers this phone for push messages and shows the exact reason if that is not possible. */
    private void checkDeviceRegistration() {
        NotificationRepository.registerDevice(new NotificationRepository.ResultCallback() {
            @Override
            public void onSuccess() {
                if (!isFinishing()) deviceStatusText.setVisibility(View.GONE);
            }

            @Override
            public void onError(String message) {
                if (isFinishing()) return;
                deviceStatusText.setText(getString(R.string.notif_device_error, message));
                deviceStatusText.setVisibility(View.VISIBLE);
            }
        });
    }

    private void refreshPermissionBanner() {
        permissionBanner.setVisibility(NotificationHelper.canPost(this) ? View.GONE : View.VISIBLE);
    }

    private void askForPhoneNotifications() {
        if (Build.VERSION.SDK_INT >= 33
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
        } else {
            startActivity(NotificationHelper.systemSettingsIntent(this));   // switched off in Android settings
        }
    }

    /** Opened from a phone notification: show that message once the list has it. */
    private void openPendingItem(List<AppNotification> items) {
        if (pendingOpenId == null || items == null) return;
        for (AppNotification n : items) {
            if (pendingOpenId.equals(n.getId())) {
                pendingOpenId = null;
                openItem(n);
                return;
            }
        }
    }

    /** Full message + a button to the screen it is about (when there is one). Marks it read. */
    private void openItem(AppNotification item) {
        viewModel.markRead(item);
        String target = item.safeTarget();
        // Equipment notices (inbox id "e-<machine>-<time>"): the button opens that machine
        if (item.getId() != null && item.getId().startsWith("e-")) {
            MaterialAlertDialogBuilder eq = new MaterialAlertDialogBuilder(this, R.style.ThemeOverlay_Fs_Dialog)
                    .setTitle(item.getTitle())
                    .setMessage(item.getBody())
                    .setNegativeButton(R.string.notif_close, null)
                    .setPositiveButton(R.string.eq_open_machine, (d, w) -> startActivity(
                            NotificationHelper.openIntent(this, NotificationHelper.KIND_EQUIPMENT, item.getId())));
            AppSkin.show(eq.create());
            return;
        }
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(this, R.style.ThemeOverlay_Fs_Dialog)
                .setTitle(item.getTitle())
                .setMessage(item.getBody())
                .setNegativeButton(R.string.notif_close, null);
        int openLabel = openLabelFor(target);
        if (openLabel != 0) {
            builder.setPositiveButton(openLabel, (d, w) -> goTo(target));
        }
        AlertDialog dialog = builder.create();
        AppSkin.show(dialog);
    }

    private static int openLabelFor(String target) {
        switch (target) {
            case AppNotification.TARGET_HOME: return R.string.notif_open_home;
            case AppNotification.TARGET_SCHEDULE: return R.string.notif_open_home;
            case AppNotification.TARGET_GYM: return R.string.notif_open_gym;
            default: return 0;
        }
    }

    private void goTo(String target) {
        // Home tab of the main screen (brought to the front, not opened twice). Gym info is the carousel on Home.
        startActivity(NotificationHelper.openIntent(this, target, null));
        finish();
    }

    // ------------------------------------------------------------------ preferences

    private void showPreferences() {
        View content = getLayoutInflater().inflate(R.layout.dialog_notification_settings, null);
        AlertDialog dialog = new MaterialAlertDialogBuilder(this, R.style.ThemeOverlay_Fs_Dialog)
                .setView(content)
                .create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        SwitchMaterial crowd = content.findViewById(R.id.prefCrowdSwitch);
        SwitchMaterial promo = content.findViewById(R.id.prefPromotionsSwitch);
        SwitchMaterial workout = content.findViewById(R.id.prefWorkoutSwitch);
        MaterialButton done = content.findViewById(R.id.prefsDoneButton);
        done.setOnClickListener(v -> dialog.dismiss());

        SwitchMaterial[] switches = {crowd, promo, workout};
        String[] keys = {
                NotificationRepository.PREF_CROWD_ALERTS,
                NotificationRepository.PREF_PROMOTIONS, NotificationRepository.PREF_WORKOUT_REMINDERS
        };
        // Switches stay disabled until the saved values arrive, so a tap never saves a guessed value
        viewModel.getPrefs().observe(this, new androidx.lifecycle.Observer<Map<String, Boolean>>() {
            @Override
            public void onChanged(Map<String, Boolean> prefs) {
                if (prefs == null || !dialog.isShowing()) return;
                for (int i = 0; i < switches.length; i++) {
                    final String key = keys[i];
                    switches[i].setOnCheckedChangeListener(null);
                    switches[i].setChecked(!Boolean.FALSE.equals(prefs.get(key)));
                    switches[i].setEnabled(true);
                    switches[i].setOnCheckedChangeListener((b, on) -> viewModel.savePref(key, on));
                }
            }
        });
        dialog.setOnDismissListener(d -> viewModel.getPrefs().removeObservers(this));
        AppSkin.show(dialog);
        viewModel.loadPrefs();
    }
}
