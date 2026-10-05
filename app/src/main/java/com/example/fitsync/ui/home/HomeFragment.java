package com.example.fitsync.ui.home;

import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.example.fitsync.R;

/** Home tab. Placeholder for now - future member features (check-in, history, ...) go here. */
public class HomeFragment extends Fragment {

    public HomeFragment() {
        super(R.layout.fragment_home);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        HomeViewModel viewModel = new ViewModelProvider(requireActivity()).get(HomeViewModel.class);
        TextView welcomeText = view.findViewById(R.id.welcomeText);

        viewModel.getUser().observe(getViewLifecycleOwner(), user -> {
            String first = user.getFirstName() == null ? "" : user.getFirstName();
            welcomeText.setText("Welcome, " + first + "!");
        });
    }
}