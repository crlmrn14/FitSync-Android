package com.example.fitsync.ui.attendance;

import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.example.fitsync.R;
import com.example.fitsync.ui.home.HomeViewModel;
import com.example.fitsync.util.MemberQr;

/**
 * Attendance screen: shows the member's own QR (view only), drawn by the existing MemberQr code.
 * There is no camera scanner; check-in / check-out is done at the front desk on the admin website.
 */
public class AttendanceActivity extends AppCompatActivity {

    private HomeViewModel homeViewModel;
    private View myQrPanel;
    private TextView myQrStatusText;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_attendance);
        homeViewModel = new ViewModelProvider(this).get(HomeViewModel.class);

        myQrPanel = findViewById(R.id.myQrPanel);
        myQrStatusText = findViewById(R.id.myQrStatusText);
        findViewById(R.id.backButton).setOnClickListener(v -> finish());

        // Same user data + same QR / eligibility code as the Pass tab
        homeViewModel.getUser().observe(this, user -> {
            if (user == null) return;
            myQrStatusText.setVisibility(View.GONE);
            MemberQr.bind(myQrPanel, user);
        });
        homeViewModel.getError().observe(this, message -> {
            if (homeViewModel.getUser().getValue() == null) {
                myQrStatusText.setText(R.string.att_myqr_error);
                myQrStatusText.setVisibility(View.VISIBLE);
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        homeViewModel.loadUser();   // refresh membership each time (like the Pass tab)
    }
}
