package com.example.fitsync.ui.home;

import android.app.AlertDialog;
import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.example.fitsync.R;
import com.example.fitsync.data.VisitRepository;
import com.example.fitsync.data.model.Visit;
import com.example.fitsync.theme.AppSkin;
import com.example.fitsync.ui.widget.WheelView;
import com.example.fitsync.util.VisitSlots;
import com.example.fitsync.util.VisitTime;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * "Schedule a visit" tab, three screens (layout: visit-scheduling-app-redesign.html):
 *  1. Pick: a date strip, any time on the wheels, the live "booked / 40" of the hour that time falls in,
 *     and a grid of the other hours.
 *  2. Review: date, exact time, slot and the count after this visit, then Confirm.
 *  3. Booked: "You're booked" summary with Cancel visit (asks in a bottom sheet).
 * All numbers come from VisitViewModel (live slot counts); the slot rules live in VisitSlots.
 */
public class ScheduleFragment extends Fragment {

    private VisitViewModel viewModel;

    private View pickScreen;
    private View reviewScreen;
    private View bookedScreen;
    private LinearLayout dayStrip;
    private WheelView hourWheel;
    private WheelView minuteWheel;
    private WheelView ampmWheel;
    private TextView monthLabelText;
    private TextView rangeLabelText;
    private TextView slotRangeText;
    private TextView slotCountText;
    private TextView slotMessageText;
    private View slotFill;
    private GridLayout hoursContainer;
    private Button reviewButton;
    private Button confirmButton;
    private Button cancelScheduledVisitButton;
    private TextView reviewDateText;
    private TextView reviewTimeText;
    private TextView reviewSlotText;
    private TextView reviewAfterText;
    private TextView bookedDateText;
    private TextView bookedTimeText;
    private TextView bookedSlotText;

    private final List<String> dayDates = new ArrayList<>();
    private final List<View> dayChips = new ArrayList<>();
    private String hoursKey = "";       // what the "other hours" tiles were built from (skip identical rebuilds)

    private boolean reviewing;          // mirrors VisitViewModel.isReviewing
    private boolean inBooked;           // the "You're booked" screen is showing
    private String bookedDate;          // the visit that was just confirmed (the view model clears its selection)
    private String bookedTime;

    public ScheduleFragment() {
        super(R.layout.fragment_schedule);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(requireActivity()).get(VisitViewModel.class);

        pickScreen = view.findViewById(R.id.pickScreen);
        reviewScreen = view.findViewById(R.id.reviewScreen);
        bookedScreen = view.findViewById(R.id.bookedScreen);
        dayStrip = view.findViewById(R.id.dayStrip);
        hourWheel = view.findViewById(R.id.hourWheel);
        minuteWheel = view.findViewById(R.id.minuteWheel);
        ampmWheel = view.findViewById(R.id.ampmWheel);
        monthLabelText = view.findViewById(R.id.monthLabelText);
        rangeLabelText = view.findViewById(R.id.rangeLabelText);
        slotRangeText = view.findViewById(R.id.slotRangeText);
        slotCountText = view.findViewById(R.id.slotCountText);
        slotMessageText = view.findViewById(R.id.slotMessageText);
        slotFill = view.findViewById(R.id.slotFill);
        hoursContainer = view.findViewById(R.id.hoursContainer);
        reviewButton = view.findViewById(R.id.reviewButton);
        confirmButton = view.findViewById(R.id.confirmVisitButton);
        cancelScheduledVisitButton = view.findViewById(R.id.cancelScheduledVisitButton);

        ((LinearLayout) slotFill.getParent()).setWeightSum(VisitSlots.CAPACITY);

        buildDayStrip();
        buildWheels();
        buildReviewRows(view.findViewById(R.id.reviewRows));
        buildBookedRows(view.findViewById(R.id.bookedRows));

        reviewButton.setOnClickListener(v -> viewModel.showReview());
        confirmButton.setOnClickListener(v -> {
            // remember what is being booked: the view model clears its selection once the visit is saved
            bookedDate = viewModel.getSelectedDate().getValue();
            bookedTime = viewModel.getSelectedTime().getValue();
            viewModel.confirmVisit();
        });
        cancelScheduledVisitButton.setOnClickListener(v -> chooseVisitToCancel());
        view.findViewById(R.id.bookedCancelButton).setOnClickListener(v -> cancelJustBooked());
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

        startSelection();

        viewModel.getSelectedDate().observe(getViewLifecycleOwner(), d -> refresh());
        viewModel.getSelectedTime().observe(getViewLifecycleOwner(), t -> refresh());
        viewModel.getSlotCounts().observe(getViewLifecycleOwner(), c -> refresh());
        viewModel.isSlotsReady().observe(getViewLifecycleOwner(), r -> refresh());
        viewModel.isSaving().observe(getViewLifecycleOwner(), s -> refresh());
        viewModel.isReviewing().observe(getViewLifecycleOwner(), isReviewing -> {
            reviewing = Boolean.TRUE.equals(isReviewing);
            showScreen();
            backToPick.setEnabled(reviewing);
        });

        viewModel.isScheduleDone().observe(getViewLifecycleOwner(), done -> {
            if (Boolean.TRUE.equals(done)) {
                viewModel.consumeScheduleDone();
                if (bookedDate != null && bookedTime != null) {
                    showBooked();
                } else {
                    ((MemberMainActivity) requireActivity()).openTab(R.id.nav_home);
                }
            }
        });

        viewModel.getUpcoming().observe(getViewLifecycleOwner(), ignored -> updateCancelButton());
        viewModel.getHistory().observe(getViewLifecycleOwner(), ignored -> updateCancelButton());
        viewModel.loadVisits();
    }

    @Override
    public void onDestroyView() {
        viewModel.stopSlotUpdates();      // no live listener while the tab is not on screen
        super.onDestroyView();
    }

    /** Starting selection (kept if the member already chose something and came back). */
    private void startSelection() {
        long now = System.currentTimeMillis();
        String date = viewModel.getSelectedDate().getValue();
        if (date == null || !dayDates.contains(date)) date = VisitSlots.firstDay(now);
        viewModel.setDate(date);                                   // also starts the live slot counts
        if (viewModel.getSelectedTime().getValue() == null) {
            viewModel.setTime(VisitSlots.suggestedTime(date, now));
        }
    }

    /** Shows exactly one of the three screens. */
    private void showScreen() {
        pickScreen.setVisibility(!inBooked && !reviewing ? View.VISIBLE : View.GONE);
        reviewScreen.setVisibility(!inBooked && reviewing ? View.VISIBLE : View.GONE);
        bookedScreen.setVisibility(inBooked ? View.VISIBLE : View.GONE);
    }

    /* ---------- building the static parts ---------- */

    private void buildDayStrip() {
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (int i = 0; i < VisitSlots.BOOKING_DAYS; i++) {
            String iso = VisitTime.isoPlusDays(i);
            View chip = inflater.inflate(R.layout.item_slot_day, dayStrip, false);
            ((TextView) chip.findViewById(R.id.dayNameText)).setText(VisitTime.weekdayShort(iso));
            ((TextView) chip.findViewById(R.id.dayNumberText)).setText(VisitTime.dayOfMonth(iso));
            chip.findViewById(R.id.dayTodayDot).setVisibility(i == 0 ? View.VISIBLE : View.INVISIBLE);
            chip.setOnClickListener(v -> viewModel.setDate(iso));
            dayStrip.addView(chip);
            dayDates.add(iso);
            dayChips.add(chip);
        }
        String first = dayDates.get(0);
        String last = dayDates.get(dayDates.size() - 1);
        rangeLabelText.setText(getString(R.string.sched_range,
                formatIso(first, "MMM d"), formatIso(last, "MMM d"), VisitSlots.BOOKING_DAYS));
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
        reviewDateText = addReviewRow(inflater, container, R.string.rev_date, false);
        reviewTimeText = addReviewRow(inflater, container, R.string.rev_time, true);
        reviewSlotText = addReviewRow(inflater, container, R.string.rev_slot, false);
        reviewAfterText = addReviewRow(inflater, container, R.string.rev_after, false);
        hideLastDivider(container);
    }

    private void buildBookedRows(LinearLayout container) {
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        bookedDateText = addReviewRow(inflater, container, R.string.rev_date, false);
        bookedTimeText = addReviewRow(inflater, container, R.string.rev_time, true);
        bookedSlotText = addReviewRow(inflater, container, R.string.rev_slot, false);
        hideLastDivider(container);
    }

    private TextView addReviewRow(LayoutInflater inflater, LinearLayout container, int labelRes,
                                  boolean highlight) {
        View row = inflater.inflate(R.layout.item_review_row, container, false);
        ((TextView) row.findViewById(R.id.reviewLabelText)).setText(labelRes);
        TextView value = row.findViewById(R.id.reviewValueText);
        // The exact time the member chose stands out
        if (highlight) value.setTextColor(AppSkin.color(requireContext(), R.color.fs_yellow));
        container.addView(row);
        return value;
    }

    private void hideLastDivider(LinearLayout container) {
        View last = container.getChildAt(container.getChildCount() - 1);
        if (last != null) last.findViewById(R.id.reviewDivider).setVisibility(View.GONE);
    }

    /* ---------- updating from the view model ---------- */

    private void refresh() {
        String date = viewModel.getSelectedDate().getValue();
        String time = viewModel.getSelectedTime().getValue();
        boolean ready = Boolean.TRUE.equals(viewModel.isSlotsReady().getValue());
        boolean saving = Boolean.TRUE.equals(viewModel.isSaving().getValue());

        updateDayChips(date);
        if (time != null) syncWheels(time);
        if (date == null || time == null) {         // right after a confirmed visit, before the next screen shows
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
        reviewButton.setText(Boolean.TRUE.equals(viewModel.isRescheduling().getValue())
                ? R.string.sched_review_change_button : R.string.sched_review_button);
        confirmButton.setEnabled(valid && !saving);
        confirmButton.setText(saving ? R.string.rev_saving
                : Boolean.TRUE.equals(viewModel.isRescheduling().getValue())
                ? R.string.rev_save_change : R.string.book_confirm);
    }

    private void updateDayChips(@Nullable String date) {
        for (int i = 0; i < dayChips.size(); i++) {
            View chip = dayChips.get(i);
            boolean selected = dayDates.get(i).equals(date);
            chip.setSelected(selected);
            ((TextView) chip.findViewById(R.id.dayNumberText)).setTextColor(
                    AppSkin.color(requireContext(), selected ? R.color.fs_ink : R.color.fs_text));
        }
        if (date != null) monthLabelText.setText(formatIso(date, "MMMM yyyy"));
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

        LinearLayout.LayoutParams fill = (LinearLayout.LayoutParams) slotFill.getLayoutParams();
        float booked = ready && !closed ? Math.min(count, VisitSlots.CAPACITY) : 0;
        if (fill.weight != booked) {
            fill.weight = booked;
            slotFill.setLayoutParams(fill);
        }
        slotFill.setBackgroundColor(isHot(booked) ? red : yellow);      // the bar turns red from 90% full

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
        } else {
            int open = VisitSlots.spotsLeft(count);
            message = getString(R.string.sched_slot_open,
                    getResources().getQuantityString(R.plurals.sched_spots_open, open, open), readable);
        }
        slotMessageText.setText(message);
        slotMessageText.setTextColor(messageColor);
    }

    private static boolean isHot(float booked) {
        return booked >= VisitSlots.CAPACITY * 0.9f;
    }

    /** "Other hours": every other hour still ahead as a tile with its booked count; tap one to move there. */
    private void showOtherHours(String date, int selectedHour, boolean ready) {
        long now = System.currentTimeMillis();
        Map<Integer, Integer> counts = viewModel.getSlotCounts().getValue();
        String key = date + "|" + selectedHour + "|" + ready + "|" + counts + "|" + (now / 60000);
        if (key.equals(hoursKey)) return;
        hoursKey = key;

        hoursContainer.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        int red = AppSkin.color(requireContext(), R.color.fs_red);
        int yellow = AppSkin.color(requireContext(), R.color.fs_yellow);
        int gap = dp(4);

        for (int hour : VisitSlots.bookableHours(date)) {
            if (hour == selectedHour) continue;
            int count = viewModel.slotCount(hour);
            VisitSlots.Status status = VisitSlots.hourStatus(date, hour, count, now);
            if (status == VisitSlots.Status.PASSED) continue;          // hours already gone are not offered
            boolean pickable = status == VisitSlots.Status.OPEN || status == VisitSlots.Status.NEARLY_FULL;

            View tile = inflater.inflate(R.layout.item_slot_hour, hoursContainer, false);
            TextView label = tile.findViewById(R.id.hourLabelText);
            TextView booked = tile.findViewById(R.id.hourCountText);
            View fill = tile.findViewById(R.id.hourFill);
            ((LinearLayout) fill.getParent()).setWeightSum(VisitSlots.CAPACITY);

            label.setText(shortHour(hour));
            if (status == VisitSlots.Status.FULL) {
                booked.setText(R.string.sched_full);
            } else {
                booked.setText(ready ? VisitSlots.counter(count) : VisitSlots.counterUnknown());
            }
            float bookedCount = ready ? Math.min(count, VisitSlots.CAPACITY) : 0;
            LinearLayout.LayoutParams fillParams = (LinearLayout.LayoutParams) fill.getLayoutParams();
            fillParams.weight = bookedCount;
            fill.setLayoutParams(fillParams);
            fill.setBackgroundColor(isHot(bookedCount) ? red : yellow);

            if (pickable) {
                tile.setOnClickListener(v -> pickHour(date, hour));
            } else {
                tile.setEnabled(false);
                tile.setAlpha(0.45f);                                   // full / closed: shown but not pickable
            }

            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(
                    GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
            lp.width = 0;
            lp.setMargins(gap, gap, gap, gap);
            hoursContainer.addView(tile, lp);
        }
        if (hoursContainer.getChildCount() == 0) {
            TextView empty = new TextView(requireContext());
            empty.setText(R.string.sched_no_more_hours);
            empty.setTextColor(AppSkin.color(requireContext(), R.color.fs_muted));
            empty.setTextSize(13);
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(
                    GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(0, 3, 1f));
            lp.width = GridLayout.LayoutParams.MATCH_PARENT;
            lp.setMargins(gap, gap, gap, gap);
            hoursContainer.addView(empty, lp);
        }
    }

    /** 10 -> "10 AM", 13 -> "1 PM" */
    private static String shortHour(int hour) {
        return (hour % 12 == 0 ? 12 : hour % 12) + " " + (hour >= 12 ? "PM" : "AM");
    }

    /** Tap on an hour tile: same minute in that hour (or the next free minute if that one has gone by). */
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
        int after = viewModel.isEditingSameSlot() ? count : count + 1;
        reviewAfterText.setText(VisitSlots.counter(Math.min(VisitSlots.CAPACITY, after)));
    }

    /* ---------- booked screen ---------- */

    private void showBooked() {
        bookedDateText.setText(VisitTime.reviewDate(bookedDate));
        bookedTimeText.setText(VisitTime.readableTime(bookedTime));
        bookedSlotText.setText(VisitSlots.slotLabel(VisitTime.hourOf(bookedTime)));
        inBooked = true;
        showScreen();
    }

    private void leaveBooked() {
        inBooked = false;
        bookedDate = null;
        bookedTime = null;
        hoursKey = "";
        viewModel.backToPick();
        startSelection();
        showScreen();
    }

    /** "Cancel visit" on the booked screen: finds the saved visit and asks in the bottom sheet. */
    private void cancelJustBooked() {
        Visit visit = null;
        for (Visit candidate : getCancellableVisits()) {
            if (bookedDate != null && bookedDate.equals(candidate.getDate())
                    && bookedTime != null && bookedTime.equals(candidate.getTime())) {
                visit = candidate;
                break;
            }
        }
        if (visit == null) {            // the list has not caught up yet
            Toast.makeText(requireContext(), R.string.sched_cancel_not_found, Toast.LENGTH_SHORT).show();
            return;
        }
        confirmCancel(visit, true);
    }

    /* ---------- cancelling ---------- */

    private void updateCancelButton() {
        if (cancelScheduledVisitButton == null) return;
        cancelScheduledVisitButton.setVisibility(getCancellableVisits().isEmpty() ? View.GONE : View.VISIBLE);
    }

    private List<Visit> getCancellableVisits() {
        List<Visit> visits = new ArrayList<>();
        Visit upcoming = viewModel.getUpcoming().getValue();
        if (isCancellable(upcoming)) visits.add(upcoming);
        List<Visit> history = viewModel.getHistory().getValue();
        if (history != null) {
            for (Visit visit : history) {
                if (isCancellable(visit)) visits.add(visit);
            }
        }
        Collections.sort(visits, (a, b) -> Long.compare(a.getScheduledAt(), b.getScheduledAt()));
        return visits;
    }

    private boolean isCancellable(@Nullable Visit visit) {
        return visit != null
                && VisitRepository.STATUS_SCHEDULED.equals(visit.getStatus())
                && visit.getScheduledAt() > System.currentTimeMillis();
    }

    private void chooseVisitToCancel() {
        List<Visit> visits = getCancellableVisits();
        if (visits.isEmpty()) {
            updateCancelButton();
            return;
        }
        if (visits.size() == 1) {
            confirmCancel(visits.get(0), false);
            return;
        }
        String[] labels = new String[visits.size()];
        for (int i = 0; i < visits.size(); i++) {
            Visit visit = visits.get(i);
            labels[i] = VisitTime.readableDate(visit.getDate()) + " · "
                    + VisitTime.readableTime(visit.getTime());
        }
        AppSkin.show(new AlertDialog.Builder(requireContext())
                .setTitle(R.string.ticket_cancel)
                .setItems(labels, (dialog, which) -> confirmCancel(visits.get(which), false))
                .setNegativeButton(android.R.string.cancel, null)
                .create());
    }

    /** "Cancel this visit?" bottom sheet: Keep visit / Cancel visit. */
    private void confirmCancel(Visit visit, boolean fromBooked) {
        BottomSheetDialog sheet = new BottomSheetDialog(requireContext());
        View content = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_cancel_visit, null);
        ((TextView) content.findViewById(R.id.sheetText)).setText(getString(R.string.cancel_sheet_text,
                VisitTime.readableDate(visit.getDate()), VisitTime.readableTime(visit.getTime())));
        content.findViewById(R.id.sheetKeep).setOnClickListener(v -> sheet.dismiss());
        content.findViewById(R.id.sheetCancel).setOnClickListener(v -> {
            sheet.dismiss();
            viewModel.cancelVisit(visit);
            if (fromBooked) leaveBooked();
        });
        sheet.setContentView(content);
        sheet.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        sheet.getBehavior().setSkipCollapsed(true);
        AppSkin.show(sheet);
        View container = (View) content.getParent();                   // let the rounded sheet show through
        if (container != null) container.setBackgroundColor(Color.TRANSPARENT);
    }

    /* ---------- small helpers ---------- */

    /** "2026-10-24" -> text in the gym's time zone (Asia/Manila). */
    private static String formatIso(String iso, String pattern) {
        SimpleDateFormat format = new SimpleDateFormat(pattern, Locale.US);
        format.setTimeZone(TimeZone.getTimeZone("Asia/Manila"));
        return format.format(new Date(VisitTime.toMillis(iso, "12:00")));
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
