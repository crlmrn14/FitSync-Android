package com.example.fitsync.ui.home;

import android.os.Bundle;
import com.example.fitsync.theme.AppSkin;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.example.fitsync.R;
import com.example.fitsync.util.VisitTime;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointForward;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;

import java.util.Calendar;

/** "Schedule a visit" tab: pick date, pick time, review, confirm. */
public class ScheduleFragment extends Fragment {

    private VisitViewModel viewModel;
    private Button selectDateButton;
    private Button selectTimeButton;
    private Button confirmButton;
    private TextView reviewText;

    public ScheduleFragment() {
        super(R.layout.fragment_schedule);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(requireActivity()).get(VisitViewModel.class);

        selectDateButton = view.findViewById(R.id.selectDateButton);
        selectTimeButton = view.findViewById(R.id.selectTimeButton);
        confirmButton = view.findViewById(R.id.confirmVisitButton);
        reviewText = view.findViewById(R.id.reviewText);

        selectDateButton.setOnClickListener(v -> showDatePicker());
        selectTimeButton.setOnClickListener(v -> showTimePicker());
        confirmButton.setOnClickListener(v -> viewModel.confirmVisit());

        viewModel.getSelectedDate().observe(getViewLifecycleOwner(), d -> refresh());
        viewModel.getSelectedTime().observe(getViewLifecycleOwner(), t -> refresh());
        viewModel.isSaving().observe(getViewLifecycleOwner(), s -> refresh());

        viewModel.isScheduleDone().observe(getViewLifecycleOwner(), done -> {
            if (Boolean.TRUE.equals(done)) {
                viewModel.consumeScheduleDone();
                ((MemberMainActivity) requireActivity()).openTab(R.id.nav_home);
            }
        });
    }

    private void showDatePicker() {
        Long current = viewModel.getSelectedDate().getValue() == null
                ? null : VisitTime.isoToUtcMillis(viewModel.getSelectedDate().getValue());
        CalendarConstraints constraints = new CalendarConstraints.Builder()
                .setValidator(DateValidatorPointForward.from(VisitTime.todayUtcMillis()))
                .build();
        MaterialDatePicker<Long> picker = MaterialDatePicker.Builder.datePicker()
                .setTitleText("Select visit date")
                .setCalendarConstraints(constraints)
                .setSelection(current == null ? VisitTime.todayUtcMillis() : current)
                .build();
        picker.addOnPositiveButtonClickListener(selection ->
                viewModel.setDate(VisitTime.utcMillisToIso(selection)));
        picker.show(getChildFragmentManager(), "visitDate");
    }

    private void showTimePicker() {
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        int minute = 0;
        String time = viewModel.getSelectedTime().getValue();
        if (time != null) {
            hour = Integer.parseInt(time.substring(0, 2));
            minute = Integer.parseInt(time.substring(3, 5));
        }
        MaterialTimePicker picker = new MaterialTimePicker.Builder()
                .setTimeFormat(TimeFormat.CLOCK_12H)
                .setHour(hour)
                .setMinute(minute)
                .setTitleText("Select visit time")
                .build();
        picker.addOnPositiveButtonClickListener(v ->
                viewModel.setTime(VisitTime.timeKey(picker.getHour(), picker.getMinute())));
        picker.show(getChildFragmentManager(), "visitTime");
    }

    /** Updates the buttons, the review box and the Confirm button from the current selection. */
    private void refresh() {
        String date = viewModel.getSelectedDate().getValue();
        String time = viewModel.getSelectedTime().getValue();
        boolean saving = Boolean.TRUE.equals(viewModel.isSaving().getValue());
        int muted  = AppSkin.color(requireContext(), R.color.fs_muted);
        int yellow = AppSkin.color(requireContext(), R.color.fs_yellow);
        int red    = AppSkin.color(requireContext(), R.color.fs_red);
        int text   = AppSkin.color(requireContext(), R.color.fs_text);

        selectDateButton.setText(date == null ? "Select date" : VisitTime.readableDate(date));
        selectDateButton.setTextColor(date == null ? muted : yellow);
        selectTimeButton.setText(time == null ? "Select time" : VisitTime.readableTime(time));
        selectTimeButton.setTextColor(time == null ? muted : yellow);

        String error = viewModel.validateSelection();
        if (date == null || time == null) {
            reviewText.setTextColor(muted);
            reviewText.setText("Select a date and a time to review your visit.");
        } else if (error != null) {
            reviewText.setTextColor(red);
            reviewText.setText(error);
        } else {
            reviewText.setTextColor(text);
            reviewText.setText("Date  " + VisitTime.readableDate(date)
                    + "\nTime  " + VisitTime.readableTime(time));
        }
        confirmButton.setEnabled(error == null && !saving);
        confirmButton.setText(saving ? "Saving..." : "Confirm visit");
    }
}
