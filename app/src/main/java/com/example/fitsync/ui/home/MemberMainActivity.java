package com.example.fitsync.ui.home;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.res.ColorStateList;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.example.fitsync.R;
import com.example.fitsync.theme.AppSkin;
import com.example.fitsync.data.NotificationRepository;
import com.example.fitsync.data.model.AppNotification;
import com.example.fitsync.data.model.GymInfo;
import com.example.fitsync.notify.NotificationHelper;
import com.example.fitsync.ui.attendance.AttendanceActivity;
import com.example.fitsync.ui.auth.LandingActivity;
import com.example.fitsync.ui.equipment.EquipmentFragment;
import com.example.fitsync.ui.gym.GymViewModel;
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

    private final Handler gymStatusHandler = new Handler(Looper.getMainLooper());
    private View gymStatusDot;
    private TextView gymStatusText;
    private GymInfo gymInfo;
    private AnimatorSet gymPulse;
    private final Runnable gymStatusTick = new Runnable() {
        @Override public void run() {
            renderGymStatus();
            gymStatusHandler.postDelayed(this, 60_000);
        }
    };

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
        gymStatusDot = findViewById(R.id.gymStatusDot);
        gymStatusText = findViewById(R.id.gymStatusText);
        GymViewModel gymViewModel = new ViewModelProvider(this).get(GymViewModel.class);
        gymViewModel.getInfo().observe(this, info -> {
            gymInfo = info;
            renderGymStatus();
        });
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

        // Header (dashboard design): "WELCOME," + the member's first name in yellow, on one line in place of the
        // gym name. The name takes the free width between "WELCOME," and OPEN / the bell, and ends with "..."
        // when it is too long, so nothing ever overlaps (view_header.xml: weight 1 + ellipsize end).
        TextView headerTitleA = findViewById(R.id.headerTitleA);
        TextView headerTitleB = findViewById(R.id.headerTitleB);
        View sharedHeader = (View) headerTitleA.getParent().getParent();
        headerTitleA.setText(R.string.home_welcome);
        headerTitleB.setText("");
        viewModel.getUser().observe(this, user -> {
            String first = user == null || user.getFirstName() == null ? "" : user.getFirstName().trim();
            headerTitleB.setText(first.isEmpty() ? getString(R.string.hdr_member) : first);
            headerTitleB.post(() -> fitHeader(headerTitleA, headerTitleB));
        });

        bottomNav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            sharedHeader.setVisibility(id == R.id.nav_plans ? View.GONE : View.VISIBLE);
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
        sharedHeader.setVisibility(current instanceof MembershipStatusFragment ? View.GONE : View.VISIBLE);

        // Only on first creation (after rotation Android restores the fragment and the data)
        if (savedInstanceState == null) {
            bottomNav.setSelectedItemId(R.id.nav_home);
            viewModel.loadUser();
            openFromNotification(getIntent());
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        gymStatusHandler.removeCallbacks(gymStatusTick);
        gymStatusHandler.post(gymStatusTick);
    }

    @Override
    protected void onPause() {
        gymStatusHandler.removeCallbacks(gymStatusTick);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        stopGymPulse();
        gymStatusHandler.removeCallbacks(gymStatusTick);
        super.onDestroy();
    }

    private void renderGymStatus() {
        if (gymStatusDot == null || gymStatusText == null) return;
        java.util.Calendar now = java.util.Calendar.getInstance();
        boolean open = gymInfo != null && GymOpenStatus.isOpen(
                gymInfo.hoursWeekdays, gymInfo.hoursWeekend, now);
        int color = AppSkin.color(this, open ? R.color.fs_ok : R.color.fs_red);   // dashboard: green / red dot
        gymStatusDot.setBackgroundTintList(ColorStateList.valueOf(color));
        gymStatusText.setText(open ? R.string.fs_open : R.string.fs_closed);
        if (open) startGymPulse(); else stopGymPulse();
    }

    private void startGymPulse() {
        if (gymPulse != null && gymPulse.isRunning()) return;
        stopGymPulse();
        ObjectAnimator alpha = ObjectAnimator.ofFloat(gymStatusDot, View.ALPHA, 0.45f, 1f);
        ObjectAnimator scaleX = ObjectAnimator.ofFloat(gymStatusDot, View.SCALE_X, 0.82f, 1.18f);
        ObjectAnimator scaleY = ObjectAnimator.ofFloat(gymStatusDot, View.SCALE_Y, 0.82f, 1.18f);
        for (ObjectAnimator animator : new ObjectAnimator[]{alpha, scaleX, scaleY}) {
            animator.setRepeatCount(ValueAnimator.INFINITE);
            animator.setRepeatMode(ValueAnimator.REVERSE);
        }
        gymPulse = new AnimatorSet();
        gymPulse.playTogether(alpha, scaleX, scaleY);
        gymPulse.setDuration(850);
        gymPulse.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
        gymPulse.start();
    }

    private void stopGymPulse() {
        if (gymPulse != null) {
            gymPulse.cancel();
            gymPulse = null;
        }
        if (gymStatusDot != null) {
            gymStatusDot.setAlpha(1f);
            gymStatusDot.setScaleX(1f);
            gymStatusDot.setScaleY(1f);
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

    /**
     * "WELCOME, NAME" on one line: on a narrow phone both words get smaller together (26dp down to 18dp) so the
     * name stays readable; only a name that still does not fit then ends with "...".
     */
    private static void fitHeader(TextView welcome, TextView name) {
        View row = (View) welcome.getParent();
        android.view.ViewGroup.MarginLayoutParams lp =
                (android.view.ViewGroup.MarginLayoutParams) name.getLayoutParams();
        int room = row.getWidth() - row.getPaddingLeft() - row.getPaddingRight() - lp.getMarginStart();
        if (room <= 0) return;
        float size = 26f;
        while (true) {
            welcome.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, size);
            name.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, size);
            if (size <= 18f || HomeShapes.shownWidth(welcome) + HomeShapes.shownWidth(name) <= room) break;
            size -= 1f;
        }
    }

    /** Lets another screen select a tab in the main navigation. */
    public void openTab(int menuItemId) {
        bottomNav.setSelectedItemId(menuItemId);
    }
}
