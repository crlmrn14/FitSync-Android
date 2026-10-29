package com.example.fitsync.ui.home;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.widget.TextViewCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.example.fitsync.R;
import com.example.fitsync.data.NotificationRepository;
import com.example.fitsync.data.model.AppNotification;
import com.example.fitsync.notify.NotificationHelper;
import com.example.fitsync.ui.attendance.AttendanceActivity;
import com.example.fitsync.ui.auth.LandingActivity;
import com.example.fitsync.ui.equipment.EquipmentFragment;
import com.example.fitsync.ui.membership.MembershipStatusFragment;
import com.example.fitsync.ui.notifications.BellBadge;
import com.example.fitsync.ui.notifications.NotificationsActivity;
import com.example.fitsync.ui.notifications.NotificationsViewModel;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.firebase.auth.FirebaseAuth;

/**
 * Main screen after login. It holds the bottom bar (Home, Equipment, Plans, Profile)
 * and shows one fragment at a time above it.
 * The fragments share this activity's HomeViewModel (the logged-in user's data)
 * and the other member data view models.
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

        // Header: "WELCOME BACK," (small label) over the member's first name (large) in place of the gym name.
        // Stacked, so the name gets the whole width between the logo and OPEN / the bell; a long name ends with "...".
        TextView headerTitleA = findViewById(R.id.headerTitleA);
        TextView headerTitleB = findViewById(R.id.headerTitleB);
        LinearLayout headerTitles = (LinearLayout) headerTitleA.getParent();
        headerTitles.setOrientation(LinearLayout.VERTICAL);
        headerTitles.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        TextViewCompat.setTextAppearance(headerTitleA, R.style.Fs_Label);
        headerTitleA.setText(R.string.hdr_welcome);
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        nameParams.topMargin = Math.round(2 * getResources().getDisplayMetrics().density);
        headerTitleB.setLayoutParams(nameParams);
        headerTitleB.setText("");
        viewModel.getUser().observe(this, user -> {
            String first = user == null || user.getFirstName() == null ? "" : user.getFirstName().trim();
            headerTitleB.setText(first.isEmpty() ? getString(R.string.hdr_member) : first);
        });

        bottomNav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            scanButton.setVisibility(id == R.id.nav_profile || id == R.id.nav_plans
                    || id == R.id.nav_equipment ? View.GONE : View.VISIBLE);
            Fragment fragment;
            if (id == R.id.nav_profile) {
                fragment = new ProfileFragment();
            } else if (id == R.id.nav_equipment) {
                fragment = new EquipmentFragment();
            } else if (id == R.id.nav_plans) {
                fragment = new MembershipStatusFragment();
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

        if (AppNotification.TARGET_HOME.equals(target)
                || AppNotification.TARGET_SCHEDULE.equals(target)
                || AppNotification.TARGET_GYM.equals(target)) {   // gym info is the carousel at the top of Home
            openTab(R.id.nav_home);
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

    /** Lets another screen select a tab in the main navigation. */
    public void openTab(int menuItemId) {
        bottomNav.setSelectedItemId(menuItemId);
    }
}
