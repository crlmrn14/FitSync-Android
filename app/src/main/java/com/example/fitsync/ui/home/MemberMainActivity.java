package com.example.fitsync.ui.home;

import android.os.Bundle;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.example.fitsync.R;
import com.google.android.material.bottomnavigation.BottomNavigationView;

/**
 * Main screen after login. It only holds the bottom bar (Home, Schedule a visit, Profile)
 * and shows one fragment at a time above it.
 * The three fragments share this activity's HomeViewModel (the logged-in user's data).
 */
public class MemberMainActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_member_main);
        HomeViewModel viewModel = new ViewModelProvider(this).get(HomeViewModel.class);
        BottomNavigationView bottomNav = findViewById(R.id.bottomNav);

        viewModel.getError().observe(this, message ->
                Toast.makeText(this, message, Toast.LENGTH_LONG).show());

        bottomNav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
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

        // Only on first creation (after rotation Android restores the fragment and the data)
        if (savedInstanceState == null) {
            bottomNav.setSelectedItemId(R.id.nav_home);
            viewModel.loadUser();
        }
    }
}
