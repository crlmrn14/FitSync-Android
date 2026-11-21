package com.example.fitsync.ui.home;

import android.content.Intent;
import com.example.fitsync.theme.AppSkin;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.example.fitsync.R;
import com.example.fitsync.ui.auth.LandingActivity;
import com.example.fitsync.ui.profile.LegalActivity;
import com.example.fitsync.ui.profile.ProfileDetailsActivity;
import com.example.fitsync.util.DateHelper;
import com.example.fitsync.util.MemberQr;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * Profile tab: name at the top, "Joined October, 2026",
 * a "Profile details" button, the About block (Terms / Privacy) and Log out.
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
        TextView memberIdText = view.findViewById(R.id.memberIdText);
        TextView emailText    = view.findViewById(R.id.emailText);
        TextView phoneText    = view.findViewById(R.id.phoneText);
        TextView cityText     = view.findViewById(R.id.cityText);

        viewModel.getUser().observe(getViewLifecycleOwner(), user -> {
            String first = user.getFirstName() == null ? "" : user.getFirstName();
            String last  = user.getLastName()  == null ? "" : user.getLastName();
            nameText.setText((first + "\n" + last).trim());          // two lines, like the pass design
            joinedText.setText(DateHelper.joinedText(user.getCreatedAt()));
            memberIdText.setText("ID [" + (user.getMemberId() == null ? "-" : user.getMemberId()) + "]");
            emailText.setText(user.getEmail() == null ? "-" : user.getEmail());
            phoneText.setText(user.getPhone() == null ? "-" : user.getPhone());
            cityText.setText(user.getCity() == null ? "-" : user.getCity());
            MemberQr.bind(view, user);
        });

        detailsButton.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), ProfileDetailsActivity.class)));

        // About Bright Fitness / FitSync
        view.findViewById(R.id.termsRow).setOnClickListener(v ->
                startActivity(LegalActivity.newIntent(requireContext(), LegalActivity.TYPE_TERMS)));
        view.findViewById(R.id.privacyRow).setOnClickListener(v ->
                startActivity(LegalActivity.newIntent(requireContext(), LegalActivity.TYPE_PRIVACY)));

        logoutButton.setOnClickListener(v -> showLogoutConfirmationDialog());
    }

    private void showLogoutConfirmationDialog() {
        View dialogView = getLayoutInflater().inflate(R.layout.dialog_logout, null);
        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext(), R.style.ThemeOverlay_Fs_Dialog)
                .setView(dialogView)
                .create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        Button cancelButton = dialogView.findViewById(R.id.cancelButton);
        Button continueButton = dialogView.findViewById(R.id.continueButton);

        cancelButton.setOnClickListener(v -> dialog.dismiss());
        continueButton.setOnClickListener(v -> {
            dialog.dismiss();
            new ViewModelProvider(requireActivity())
                    .get(com.example.fitsync.ui.notifications.NotificationsViewModel.class).stopLiveUpdates();
            com.example.fitsync.data.NotificationRepository.unregisterDevice();   // no more pushes on this phone
            viewModel.logout();
            Intent intent = new Intent(requireContext(), LandingActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            requireActivity().finish();
        });

        AppSkin.show(dialog);
    }

    @Override
    public void onResume() {
        super.onResume();
        // Coming back from "Profile details" after an edit? Reload so the name is up to date.
        viewModel.loadUser();
    }
}
