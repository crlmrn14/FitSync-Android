package com.example.fitsync.ui.home;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.example.fitsync.R;
import com.example.fitsync.data.VisitRepository;
import com.example.fitsync.data.model.Visit;
import com.example.fitsync.util.VisitTime;

import java.util.List;

/** Home tab: welcome, the next upcoming visit (or "No visit scheduled"), and visit history. */
public class HomeFragment extends Fragment {

    private VisitViewModel visitViewModel;
    private LinearLayout upcomingSection;
    private TextView upcomingText;
    private Button cancelUpcomingButton;
    private TextView noVisitText;
    private Button scheduleVisitButton;
    private LinearLayout historyContainer;
    private TextView emptyHistoryText;

    public HomeFragment() {
        super(R.layout.fragment_home);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        HomeViewModel viewModel = new ViewModelProvider(requireActivity()).get(HomeViewModel.class);
        visitViewModel = new ViewModelProvider(requireActivity()).get(VisitViewModel.class);

        TextView welcomeText = view.findViewById(R.id.welcomeText);
        upcomingSection = view.findViewById(R.id.upcomingSection);
        upcomingText = view.findViewById(R.id.upcomingText);
        cancelUpcomingButton = view.findViewById(R.id.cancelUpcomingButton);
        noVisitText = view.findViewById(R.id.noVisitText);
        scheduleVisitButton = view.findViewById(R.id.scheduleVisitButton);
        historyContainer = view.findViewById(R.id.historyContainer);
        emptyHistoryText = view.findViewById(R.id.emptyHistoryText);

        viewModel.getUser().observe(getViewLifecycleOwner(), user -> {
            String first = user.getFirstName() == null ? "" : user.getFirstName();
            welcomeText.setText("Welcome, " + first + "!");
        });

        scheduleVisitButton.setOnClickListener(v ->
                ((MemberMainActivity) requireActivity()).openTab(R.id.nav_schedule));

        visitViewModel.isLoaded().observe(getViewLifecycleOwner(), l -> render());
        visitViewModel.getUpcoming().observe(getViewLifecycleOwner(), u -> render());
        visitViewModel.getHistory().observe(getViewLifecycleOwner(), h -> render());
    }

    @Override
    public void onResume() {
        super.onResume();
        visitViewModel.loadVisits();
    }

    private void render() {
        boolean loaded = Boolean.TRUE.equals(visitViewModel.isLoaded().getValue());
        upcomingSection.setVisibility(loaded ? View.VISIBLE : View.GONE);

        Visit upcoming = visitViewModel.getUpcoming().getValue();
        if (upcoming == null) {
            noVisitText.setVisibility(View.VISIBLE);
            scheduleVisitButton.setVisibility(View.VISIBLE);
            upcomingText.setVisibility(View.GONE);
            cancelUpcomingButton.setVisibility(View.GONE);
        } else {
            noVisitText.setVisibility(View.GONE);
            scheduleVisitButton.setVisibility(View.GONE);
            upcomingText.setVisibility(View.VISIBLE);
            upcomingText.setText(VisitTime.readableDate(upcoming.getDate())
                    + "\n" + VisitTime.readableTime(upcoming.getTime())
                    + "\n" + VisitTime.readableStatus(upcoming.getStatus()));
            cancelUpcomingButton.setVisibility(View.VISIBLE);
            cancelUpcomingButton.setOnClickListener(v -> confirmCancel(upcoming));
        }

        historyContainer.removeAllViews();
        List<Visit> history = visitViewModel.getHistory().getValue();
        boolean hasHistory = history != null && !history.isEmpty();
        emptyHistoryText.setVisibility(loaded && !hasHistory ? View.VISIBLE : View.GONE);
        if (!hasHistory) return;

        LayoutInflater inflater = LayoutInflater.from(requireContext());
        long now = System.currentTimeMillis();
        for (Visit visit : history) {
            View row = inflater.inflate(R.layout.item_visit, historyContainer, false);
            ((TextView) row.findViewById(R.id.visitDateText))
                    .setText(VisitTime.readableDate(visit.getDate()));
            ((TextView) row.findViewById(R.id.visitTimeText))
                    .setText(VisitTime.readableTime(visit.getTime()));
            ((TextView) row.findViewById(R.id.visitStatusText))
                    .setText(VisitTime.readableStatus(visit.getStatus()));

            // A later visit that is still scheduled can also be cancelled from here
            Button cancel = row.findViewById(R.id.cancelVisitButton);
            boolean cancellable = VisitRepository.STATUS_SCHEDULED.equals(visit.getStatus())
                    && visit.getScheduledAt() > now;
            cancel.setVisibility(cancellable ? View.VISIBLE : View.GONE);
            cancel.setOnClickListener(v -> confirmCancel(visit));
            historyContainer.addView(row);
        }
    }

    private void confirmCancel(Visit visit) {
        new AlertDialog.Builder(requireContext())
                .setTitle("Cancel visit")
                .setMessage("Cancel your visit on " + VisitTime.readableDate(visit.getDate())
                        + " at " + VisitTime.readableTime(visit.getTime()) + "?")
                .setPositiveButton("Cancel visit", (d, w) -> visitViewModel.cancelVisit(visit))
                .setNegativeButton("Keep it", null)
                .show();
    }
}
