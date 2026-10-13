package com.example.fitsync.ui.home;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.example.fitsync.R;
import com.example.fitsync.ui.attendance.AttendanceActivity;
import com.google.android.material.bottomnavigation.BottomNavigationView;

/**
 * Main screen after login. It only holds the bottom bar (Home, Schedule a visit, Profile)
 * and shows one fragment at a time above it.
 * The fragments share this activity's HomeViewModel (the logged-in user's data)
 * and VisitViewModel (visits).
 */
public class MemberMainActivity extends AppCompatActivity {

    private BottomNavigationView bottomNav;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_member_main);
        HomeViewModel viewModel = new ViewModelProvider(this).get(HomeViewModel.class);
        VisitViewModel visitViewModel = new ViewModelProvider(this).get(VisitViewModel.class);
        bottomNav = findViewById(R.id.bottomNav);

        ImageButton notificationButton = findViewById(R.id.notificationButton);
        View notificationBadge = findViewById(R.id.notificationBadge);
        notificationButton.setOnClickListener(v -> {
            // TODO: open the notifications screen later
            Toast.makeText(this, "Notifications coming soon", Toast.LENGTH_SHORT).show();
        });
        // When you have unread items later:  notificationBadge.setVisibility(View.VISIBLE);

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
        }
    }

    /** Lets a fragment switch tabs (e.g. Home -> Schedule a visit after confirming). */
    public void openTab(int menuItemId) {
        bottomNav.setSelectedItemId(menuItemId);
    }
}
