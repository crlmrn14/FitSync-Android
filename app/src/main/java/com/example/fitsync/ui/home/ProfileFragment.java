package com.example.fitsync.ui.home;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.example.fitsync.R;
import com.example.fitsync.ui.auth.LandingActivity;
import com.example.fitsync.ui.profile.ProfileDetailsActivity;
import com.example.fitsync.util.DateHelper;

/**
 * Profile tab: name at the top, "Joined October, 2026",
 * a "Profile details" button, and Log out.
 */
public class ProfileFragment extends Fragment {

    private HomeViewModel viewModel;

    public ProfileFragment() {
        super(R.layout.fragment_profile);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(requireActivity()).get(HomeViewModel.class);

        TextView nameText = view.findViewById(R.id.nameText);
        TextView joinedText = view.findViewById(R.id.joinedText);
        Button detailsButton = view.findViewById(R.id.profileDetailsButton);
        Button logoutButton = view.findViewById(R.id.logoutButton);

        viewModel.getUser().observe(getViewLifecycleOwner(), user -> {
            nameText.setText(user.getFullName());
            joinedText.setText(DateHelper.joinedText(user.getCreatedAt()));
        });

        detailsButton.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), ProfileDetailsActivity.class)));

        logoutButton.setOnClickListener(v -> {
            viewModel.logout();
            Intent intent = new Intent(requireContext(), LandingActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            requireActivity().finish();
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        // Coming back from "Profile details" after an edit? Reload so the name is up to date.
        viewModel.loadUser();
    }
}