package com.example.fitsync.ui.home;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.example.fitsync.R;
import com.example.fitsync.theme.AppSkin;
import com.example.fitsync.ui.widget.WheelView;
import com.example.fitsync.util.VisitSlots;
import com.example.fitsync.util.VisitTime;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * "Schedule a visit" tab, two steps:
 *  1. Pick: a day, any time on the wheels, and the live "booked / 40" of the hour that time falls in.
 *  2. Review: date, exact time, slot and the count after this visit, then Confirm.
 * All numbers come from VisitViewModel (live slot counts); the slot rules live in VisitSlots.
 */
public class ScheduleFragment extends Fragment {

    private VisitViewModel viewModel;

    private View pickScreen;
    private View reviewScreen;
    private LinearLayout dayStrip;
    private WheelView hourWheel;
    private WheelView minuteWheel;
    private WheelView ampmWheel;
    private TextView slotRangeText;
    private TextView slotCountText;
    private TextView slotMessageText;
    private View slotFill;
    private LinearLayout hoursContainer;
    private Button reviewButton;
    private Button confirmButton;
    private TextView reviewDateText;
    private TextView reviewTimeText;
    private TextView reviewSlotText;
    private TextView reviewAfterText;

    private final List<String> dayDates = new ArrayList<>();
    private final List<View> dayChips = new ArrayList<>();
    private String hoursKey = "";       // what the "other hours" rows were built from (skip identical rebuilds)

    public ScheduleFragment() {
        super(R.layout.fragment_schedule);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(requireActivity()).get(VisitViewModel.class);

        pickScreen = view.findViewById(R.id.pickScreen);
        reviewScreen = view.findViewById(R.id.reviewScreen);
        dayStrip = view.findViewById(R.id.dayStrip);
        hourWheel = view.findViewById(R.id.hourWheel);
        minuteWheel = view.findViewById(R.id.minuteWheel);
        ampmWheel = view.findViewById(R.id.ampmWheel);
        slotRangeText = view.findViewById(R.id.slotRangeText);
        slotCountText = view.findViewById(R.id.slotCountText);
        slotMessageText = view.findViewById(R.id.slotMessageText);
        slotFill = view.findViewById(R.id.slotFill);
        hoursContainer = view.findViewById(R.id.hoursContainer);
        reviewButton = view.findViewById(R.id.reviewButton);
        confirmButton = view.findViewById(R.id.confirmVisitButton);

        ((LinearLayout) slotFill.getParent()).setWeightSum(VisitSlots.CAPACITY);

        buildDayStrip();
        buildWheels();
        buildReviewRows(view.findViewById(R.id.reviewRows));

        reviewButton.setOnClickListener(v -> viewModel.showReview());
        confirmButton.setOnClickListener(v -> viewModel.confirmVisit());
        view.findViewById(R.id.reviewBack).setOnClickListener(v -> viewModel.backToPick());
        view.findViewById(R.id.reviewChangeTime).setOnClickListener(v -> viewModel.backToPick());

        // System Back on the review step goes back to the wheels instead of leaving the tab
        OnBackPressedCallback backToPick = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                viewModel.backToPick();
            }
        };
        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(), backToPick);

        // A fresh visit to the tab starts on the wheels; rotation keeps the step it was on
        if (savedInstanceState == null) viewModel.backToPick();

        // Starting selection (kept if the member already chose something and came back)
        long now = System.currentTimeMillis();
        String date = viewModel.getSelectedDate().getValue();
        if (date == null || !dayDates.contains(date)) date = VisitSlots.firstDay(now);
        viewModel.setDate(date);                                   // also starts the live slot counts
        if (viewModel.getSelectedTime().getValue() == null) {
            viewModel.setTime(VisitSlots.suggestedTime(date, now));
        }

        viewModel.getSelectedDate().observe(getViewLifecycleOwner(), d -> refresh());
        viewModel.getSelectedTime().observe(getViewLifecycleOwner(), t -> refresh());
        viewModel.getSlotCounts().observe(getViewLifecycleOwner(), c -> refresh());
        viewModel.isSlotsReady().observe(getViewLifecycleOwner(), r -> refresh());
        viewModel.isSaving().observe(getViewLifecycleOwner(), s -> refresh());
        viewModel.isReviewing().observe(getViewLifecycleOwner(), reviewing -> {
            boolean on = Boolean.TRUE.equals(reviewing);
            pickScreen.setVisibility(on ? View.GONE : View.VISIBLE);
            reviewScreen.setVisibility(on ? View.VISIBLE : View.GONE);
            backToPick.setEnabled(on);
        });

        viewModel.isScheduleDone().observe(getViewLifecycleOwner(), done -> {
            if (Boolean.TRUE.equals(done)) {
                viewModel.consumeScheduleDone();
                ((MemberMainActivity) requireActivity()).openTab(R.id.nav_home);
            }
        });
    }

    @Override
    public void onDestroyView() {
        viewModel.stopSlotUpdates();      // no live listener while the tab is not on screen
        super.onDestroyView();
    }

    /* ---------- building the static parts ---------- */

    private void buildDayStrip() {
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (int i = 0; i < VisitSlots.BOOKING_DAYS; i++) {
            String iso = VisitTime.isoPlusDays(i);
            View chip = inflater.inflate(R.layout.item_slot_day, dayStrip, false);
            ((TextView) chip.findViewById(R.id.dayNameText)).setText(VisitTime.weekdayShort(iso));
            ((TextView) chip.findViewById(R.id.dayNumberText)).setText(VisitTime.dayOfMonth(iso));
            if (i < VisitSlots.BOOKING_DAYS - 1) {
                ((LinearLayout.LayoutParams) chip.getLayoutParams()).setMarginEnd(dp(8));
            }
            chip.setOnClickListener(v -> viewModel.setDate(iso));
            dayStrip.addView(chip);
            dayDates.add(iso);
            dayChips.add(chip);
        }
    }

    private void buildWheels() {
        List<String> hours = new ArrayList<>();
        for (int h = 1; h <= 12; h++) hours.add(String.valueOf(h));
        List<String> minutes = new ArrayList<>();
        for (int m = 0; m < 60; m++) minutes.add(String.format(Locale.US, "%02d", m));
        hourWheel.setItems(hours);
        minuteWheel.setItems(minutes);
        ampmWheel.setItems(Arrays.asList("AM", "PM"));

        WheelView.OnSelectedListener changed = position -> viewModel.setTime(VisitTime.from12h(
                hourWheel.getSelectedPosition() + 1,
                minuteWheel.getSelectedPosition(),
                ampmWheel.getSelectedPosition() == 1));
        hourWheel.setOnSelectedListener(changed);
        minuteWheel.setOnSelectedListener(changed);
        ampmWheel.setOnSelectedListener(changed);
    }

    private void buildReviewRows(LinearLayout container) {
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        View top = new View(requireContext());
        top.setBackgroundColor(AppSkin.color(requireContext(), R.color.fs_line));
        container.addView(top, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(1.5f))));

        reviewDateText = addReviewRow(inflater, container, R.string.rev_date);
        reviewTimeText = addReviewRow(inflater, container, R.string.rev_time);
        reviewSlotText = addReviewRow(inflater, container, R.string.rev_slot);
        reviewAfterText = addReviewRow(inflater, container, R.string.rev_after);

        // The exact time the member chose stands out
        reviewTimeText.setTextColor(AppSkin.color(requireContext(), R.color.fs_yellow));
        reviewTimeText.setTypeface(ResourcesCompat.getFont(requireContext(), R.font.chivomono_semibold));
    }

    private TextView addReviewRow(LayoutInflater inflater, LinearLayout container, int labelRes) {
        View row = inflater.inflate(R.layout.item_review_row, container, false);
        ((TextView) row.findViewById(R.id.reviewLabelText)).setText(labelRes);
        container.addView(row);
        return row.findViewById(R.id.reviewValueText);
    }

    /* ---------- updating from the view model ---------- */

    private void refresh() {
        String date = viewModel.getSelectedDate().getValue();
        String time = viewModel.getSelectedTime().getValue();
        boolean ready = Boolean.TRUE.equals(viewModel.isSlotsReady().getValue());
        boolean saving = Boolean.TRUE.equals(viewModel.isSaving().getValue());

        updateDayChips(date);
        if (time != null) syncWheels(time);
        if (date == null || time == null) {         // right after a confirmed visit, before the tab closes
            reviewButton.setEnabled(false);
            confirmButton.setEnabled(false);
            return;
        }

        int hour = VisitTime.hourOf(time);
        int count = viewModel.slotCount(hour);
        VisitSlots.Status status = viewModel.currentStatus();
        boolean valid = viewModel.validateSelection() == null && ready;

        showSlotCard(date, time, hour, count, status, ready);
        showOtherHours(date, hour, ready);
        showReview(date, time, hour, count);

        reviewButton.setEnabled(valid);
        confirmButton.setEnabled(valid && !saving);
        confirmButton.setText(saving ? R.string.rev_saving : R.string.book_confirm);
    }

    private void updateDayChips(@Nullable String date) {
        for (int i = 0; i < dayChips.size(); i++) {
            View chip = dayChips.get(i);
            boolean selected = dayDates.get(i).equals(date);
            chip.setSelected(selected);
            ((TextView) chip.findViewById(R.id.dayNumberText)).setTextColor(
                    AppSkin.color(requireContext(), selected ? R.color.fs_ink : R.color.fs_text));
        }
    }

    /** Moves the wheels to the time (only the ones that differ, so a wheel being dragged is left alone). */
    private void syncWheels(String time) {
        int hour = VisitTime.hourOf(time);
        int hour12 = hour % 12 == 0 ? 12 : hour % 12;
        moveWheel(hourWheel, hour12 - 1);
        moveWheel(minuteWheel, VisitTime.minuteOf(time));
        moveWheel(ampmWheel, hour >= 12 ? 1 : 0);
    }

    private void moveWheel(WheelView wheel, int position) {
        if (wheel.getSelectedPosition() != position) wheel.setSelection(position);
    }

    /** The "10:00 - 10:59 AM  03/40" card: the booked count of the hour the picked time falls in. */
    private void showSlotCard(String date, String time, int hour, int count,
                              VisitSlots.Status status, boolean ready) {
        int red = AppSkin.color(requireContext(), R.color.fs_red);
        int yellow = AppSkin.color(requireContext(), R.color.fs_yellow);
        int muted = AppSkin.color(requireContext(), R.color.fs_muted);
        boolean closed = status == VisitSlots.Status.CLOSED;
        boolean full = status == VisitSlots.Status.FULL;

        slotRangeText.setText(VisitSlots.slotLabel(hour));
        if (closed) {
            slotCountText.setText(R.string.sched_closed_count);
        } else {
            slotCountText.setText(ready ? VisitSlots.counter(count) : VisitSlots.counterUnknown());
        }
        slotCountText.setTextColor(full || closed ? red : yellow);

        LinearLayout.LayoutParams fill = (LinearLayout.LayoutParams) slotFill.getLayoutParams();
        float booked = ready && !closed ? Math.min(count, VisitSlots.CAPACITY) : 0;
        if (fill.weight != booked) {
            fill.weight = booked;
            slotFill.setLayoutParams(fill);
        }
        slotFill.setBackgroundColor(full ? red : yellow);

        String readable = VisitTime.readableTime(time);
        int messageColor = muted;
        String message;
        if (closed) {
            message = getString(R.string.sched_slot_closed, VisitSlots.hoursText(date));
            messageColor = red;
        } else if (status == VisitSlots.Status.PASSED) {
            message = getString(R.string.sched_slot_passed);
            messageColor = red;
        } else if (full) {
            message = getString(R.string.sched_slot_full);
            messageColor = red;
        } else if (!ready) {
            message = getString(R.string.sched_checking);
        } else if (status == VisitSlots.Status.NEARLY_FULL) {
            int left = VisitSlots.spotsLeft(count);
            message = getString(R.string.sched_slot_nearly,
                    getResources().getQuantityString(R.plurals.sched_spots_left, left, left), readable);
        } else {
            message = getString(R.string.sched_slot_open, readable);
        }
        slotMessageText.setText(message);
        slotMessageText.setTextColor(messageColor);
    }

    /** "Other hours": every other hour still ahead with its booked count; tap one to move there. */
    private void showOtherHours(String date, int selectedHour, boolean ready) {
        long now = System.currentTimeMillis();
        Map<Integer, Integer> counts = viewModel.getSlotCounts().getValue();
        String key = date + "|" + selectedHour + "|" + ready + "|" + counts + "|" + (now / 60000);
        if (key.equals(hoursKey)) return;
        hoursKey = key;

        hoursContainer.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        int text = AppSkin.color(requireContext(), R.color.fs_text);
        int muted = AppSkin.color(requireContext(), R.color.fs_muted);

        for (int hour : VisitSlots.bookableHours(date)) {
            if (hour == selectedHour) continue;
            int count = viewModel.slotCount(hour);
            VisitSlots.Status status = VisitSlots.hourStatus(date, hour, count, now);
            if (status == VisitSlots.Status.PASSED) continue;          // hours already gone are not offered
            boolean pickable = status == VisitSlots.Status.OPEN || status == VisitSlots.Status.NEARLY_FULL;

            View row = inflater.inflate(R.layout.item_slot_hour, hoursContainer, false);
            TextView label = row.findViewById(R.id.hourLabelText);
            TextView booked = row.findViewById(R.id.hourCountText);
            label.setText(VisitSlots.slotLabel(hour));
            label.setTextColor(pickable ? text : muted);
            booked.setTextColor(muted);
            if (status == VisitSlots.Status.FULL) {
                booked.setText(getString(R.string.sched_full).toUpperCase(Locale.ROOT));
                booked.setLetterSpacing(0.18f);
                booked.setTextSize(11);
            } else {
                booked.setText(ready ? VisitSlots.counter(count) : VisitSlots.counterUnknown());
            }
            if (pickable) {
                row.setOnClickListener(v -> pickHour(date, hour));
            } else {
                row.setForeground(null);
            }
            hoursContainer.addView(row);
        }
    }

    /** Tap on an hour row: same minute in that hour (or the next free minute if that one has gone by). */
    private void pickHour(String date, int hour) {
        String current = viewModel.getSelectedTime().getValue();
        String time = VisitTime.timeKey(hour, current == null ? 0 : VisitTime.minuteOf(current));
        long now = System.currentTimeMillis();
        if (VisitTime.toMillis(date, time) <= now) {
            time = VisitSlots.suggestedTime(date, now);
        }
        viewModel.setTime(time);
    }

    private void showReview(String date, String time, int hour, int count) {
        reviewDateText.setText(VisitTime.reviewDate(date));
        reviewTimeText.setText(VisitTime.readableTime(time));
        reviewSlotText.setText(VisitSlots.slotLabel(hour));
        reviewAfterText.setText(VisitSlots.counter(Math.min(VisitSlots.CAPACITY, count + 1)));
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
