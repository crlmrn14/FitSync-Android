package com.example.fitsync.ui.home;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.example.fitsync.R;
import com.example.fitsync.data.NotificationRepository;
import com.example.fitsync.data.model.AppNotification;
import com.example.fitsync.notify.NotificationHelper;
import com.example.fitsync.ui.attendance.AttendanceActivity;
import com.example.fitsync.ui.auth.LandingActivity;
import com.example.fitsync.ui.gym.GymDetailsActivity;
import com.example.fitsync.ui.notifications.BellBadge;
import com.example.fitsync.ui.notifications.NotificationsActivity;
import com.example.fitsync.ui.notifications.NotificationsViewModel;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.firebase.auth.FirebaseAuth;

/**
 * Main screen after login. It only holds the bottom bar (Home, Schedule a visit, Profile)
 * and shows one fragment at a time above it.
 * The fragments share this activity's HomeViewModel (the logged-in user's data)
 * and VisitViewModel (visits).
 */
public class MemberMainActivity extends AppCompatActivity {

    private BottomNavigationView bottomNav;
    private NotificationsViewModel notificationsViewModel;

    // Android 13+: asked once, the first time the main screen opens (the notification center can ask again)
    private final ActivityResultLauncher<String> notificationPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> { });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Opened from a phone notification after the member logged out: go to the start screen instead
        if (FirebaseAuth.getInstance().getCurrentUser() == null) {
            Intent intent = new Intent(this, LandingActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
            return;
        }
        setContentView(R.layout.activity_member_main);
        HomeViewModel viewModel = new ViewModelProvider(this).get(HomeViewModel.class);
        VisitViewModel visitViewModel = new ViewModelProvider(this).get(VisitViewModel.class);
        bottomNav = findViewById(R.id.bottomNav);

        // Notification bell: opens the notification center; the badge shows the live unread count
        ImageButton notificationButton = findViewById(R.id.notificationButton);
        notificationButton.setOnClickListener(v ->
                startActivity(new Intent(this, NotificationsActivity.class)));
        notificationsViewModel = new ViewModelProvider(this).get(NotificationsViewModel.class);
        notificationsViewModel.getUnreadCount().observe(this, count ->
                BellBadge.bind(getWindow().getDecorView(), count));
        notificationsViewModel.startUnreadCount();
        NotificationHelper.createChannels(this);
        NotificationRepository.registerDevice();   // tells the server where to send this member's push messages
        askForNotificationPermissionOnce();

        // Round scan button -> Attendance screen (Scanner / My QR). Shown on the Home tab only.
        View scanButton = findViewById(R.id.scanButton);
        scanButton.setOnClickListener(v ->
                startActivity(new Intent(this, AttendanceActivity.class)));

        viewModel.getError().observe(this, message ->
                Toast.makeText(this, message, Toast.LENGTH_LONG).show());

        // Success / error messages for scheduling and cancelling visits
        visitViewModel.getMessage().observe(this, message -> {
            if (message != null) {
                Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                visitViewModel.consumeMessage();
            }
        });

        bottomNav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            scanButton.setVisibility(
                    id == R.id.nav_schedule || id == R.id.nav_profile ? View.GONE : View.VISIBLE);
            Fragment fragment;
            if (id == R.id.nav_schedule) {
                fragment = new ScheduleFragment();
            } else if (id == R.id.nav_profile) {
                fragment = new ProfileFragment();
            } else {
                fragment = new HomeFragment();
            }
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.fragmentContainer, fragment)
                    .commit();
            return true;
        });
        // After rotation Android restores the current fragment without calling the listener above
        Fragment current = getSupportFragmentManager().findFragmentById(R.id.fragmentContainer);
        scanButton.setVisibility(
                current == null || current instanceof HomeFragment ? View.VISIBLE : View.GONE);

        // Only on first creation (after rotation Android restores the fragment and the data)
        if (savedInstanceState == null) {
            bottomNav.setSelectedItemId(R.id.nav_home);
            viewModel.loadUser();
            openFromNotification(getIntent());
        }
    }

    /** A tapped phone notification while this screen is already open. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        openFromNotification(intent);
    }

    /** Goes to the screen a notification is about and marks it read. */
    private void openFromNotification(Intent intent) {
        if (intent == null || !intent.hasExtra(NotificationHelper.EXTRA_TARGET)) return;
        String target = intent.getStringExtra(NotificationHelper.EXTRA_TARGET);
        String id = intent.getStringExtra(NotificationHelper.EXTRA_NOTIFICATION_ID);
        intent.removeExtra(NotificationHelper.EXTRA_TARGET);   // handle it once (not again after rotation)
        if (id != null) new NotificationRepository().markRead(id);

        if (AppNotification.TARGET_SCHEDULE.equals(target)) {
            openTab(R.id.nav_schedule);
        } else if (AppNotification.TARGET_HOME.equals(target)) {
            openTab(R.id.nav_home);
        } else if (AppNotification.TARGET_GYM.equals(target)) {
            startActivity(new Intent(this, GymDetailsActivity.class));
        } else if (id != null) {
            // nothing to open (e.g. an announcement): show the message in the notification center
            startActivity(new Intent(this, NotificationsActivity.class)
                    .putExtra(NotificationsActivity.EXTRA_OPEN_ID, id));
        }
    }

    private void askForNotificationPermissionOnce() {
        if (Build.VERSION.SDK_INT < 33) return;
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED) return;
        SharedPreferences prefs = getSharedPreferences("fs_notifications", Context.MODE_PRIVATE);
        if (prefs.getBoolean("askedPermission", false)) return;
        prefs.edit().putBoolean("askedPermission", true).apply();
        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
    }

    /** Lets a fragment switch tabs (e.g. Home -> Schedule a visit after confirming). */
    public void openTab(int menuItemId) {
        bottomNav.setSelectedItemId(menuItemId);
    }
}
