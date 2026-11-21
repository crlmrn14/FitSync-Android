package com.example.fitsync.ui.home;

import android.content.Intent;
import com.example.fitsync.theme.AppSkin;
import android.graphics.Paint;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.PagerSnapHelper;
import androidx.recyclerview.widget.RecyclerView;

import com.example.fitsync.R;
import com.example.fitsync.data.VisitRepository;
import com.example.fitsync.data.model.MembershipPlan;
import com.example.fitsync.data.model.Occupancy;
import com.example.fitsync.data.model.User;
import com.example.fitsync.data.model.Visit;
import com.example.fitsync.ui.gym.GymDetailsActivity;
import com.example.fitsync.ui.membership.MembershipPurchaseActivity;
import com.example.fitsync.ui.membership.PlanAdapter;
import com.example.fitsync.util.Membership;
import com.example.fitsync.util.VisitTime;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.progressindicator.CircularProgressIndicator;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Home tab: welcome, membership status, the next upcoming visit (or "No visit scheduled"),
 * membership plans carousel, visit history, and the gym card.
 */
public class HomeFragment extends Fragment {

    private VisitViewModel visitViewModel;
    private LinearLayout upcomingSection;
    private TextView upcomingText;
    private Button cancelUpcomingButton;
    private Button changeUpcomingButton;
    private TextView noVisitText;
    private Button scheduleVisitButton;
    private LinearLayout historyContainer;
    private TextView emptyHistoryText;

    // Membership status card
    private HomeViewModel homeViewModel;
    private TextView membershipTitleText;
    private TextView membershipDetailText;
    private TextView membershipPendingNoteText;
    private MaterialButton membershipActionButton;

    // Live occupancy card
    private static final long OCCUPANCY_TICK_MS = 30000;
    private OccupancyViewModel occupancyViewModel;
    private TextView occupancyStateText;
    private View occupancyContent;
    private CircularProgressIndicator occupancyRing;
    private TextView occupancyCountText;
    private TextView occupancyLevelText;
    private final Handler occupancyHandler = new Handler(Looper.getMainLooper());
    private final Runnable occupancyTick = this::tickOccupancy;

    // Plans carousel
    private static final long SLIDE_INTERVAL_MS = 5000;
    private PlansViewModel plansViewModel;
    private PlanAdapter planAdapter;
    private RecyclerView plansRecycler;
    private LinearLayoutManager plansLayoutManager;
    private PagerSnapHelper plansSnapHelper;
    private TextView plansStateText;
    private TextView plansPageText;
    private MaterialButton plansRetryButton;
    private final Handler slideHandler = new Handler(Looper.getMainLooper());
    private final Runnable slideRunnable = this::slideToNext;
    private boolean resumed;

    public HomeFragment() {
        super(R.layout.fragment_home);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        HomeViewModel viewModel = new ViewModelProvider(requireActivity()).get(HomeViewModel.class);
        homeViewModel = viewModel;
        visitViewModel = new ViewModelProvider(requireActivity()).get(VisitViewModel.class);

        TextView welcomeText = view.findViewById(R.id.welcomeText);
        upcomingSection = view.findViewById(R.id.upcomingSection);
        upcomingText = view.findViewById(R.id.upcomingText);
        cancelUpcomingButton = view.findViewById(R.id.cancelUpcomingButton);
        changeUpcomingButton = view.findViewById(R.id.changeUpcomingButton);
        noVisitText = view.findViewById(R.id.noVisitText);
        scheduleVisitButton = view.findViewById(R.id.scheduleVisitButton);
        historyContainer = view.findViewById(R.id.historyContainer);
        emptyHistoryText = view.findViewById(R.id.emptyHistoryText);

        membershipTitleText = view.findViewById(R.id.membershipTitleText);
        membershipDetailText = view.findViewById(R.id.membershipDetailText);
        membershipPendingNoteText = view.findViewById(R.id.membershipPendingNoteText);
        membershipActionButton = view.findViewById(R.id.membershipActionButton);
        membershipActionButton.setOnClickListener(v -> openPurchase(null));
        setupOccupancy(view);
        setupPlansCarousel(view);
        view.findViewById(R.id.gymCard).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), GymDetailsActivity.class)));

        // Big date block
        TextView dayNumberText = view.findViewById(R.id.dayNumberText);
        TextView dateLabelText = view.findViewById(R.id.dateLabelText);
        Calendar now = Calendar.getInstance(TimeZone.getTimeZone("Asia/Manila"));
        dayNumberText.setText(String.format(Locale.US, "%02d", now.get(Calendar.DAY_OF_MONTH)));
        SimpleDateFormat homeDateFormat = new SimpleDateFormat("EEE / MMM yyyy", Locale.US);
        homeDateFormat.setTimeZone(TimeZone.getTimeZone("Asia/Manila"));
        dateLabelText.setText(homeDateFormat.format(now.getTime()).toUpperCase(Locale.US));

        viewModel.getUser().observe(getViewLifecycleOwner(), user -> {
            String first = user.getFirstName() == null ? "" : user.getFirstName();
            SpannableString text = new SpannableString("Welcome back,\n" + first);
            int start = "Welcome back,\n".length();
            text.setSpan(new ForegroundColorSpan(AppSkin.color(requireContext(), R.color.fs_yellow)),
                    start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            welcomeText.setText(text);
            renderMembership(user);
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
        homeViewModel.loadUser();   // pick up a plan the admin just assigned / renewed
        resumed = true;
        scheduleSlide();
        occupancyViewModel.refresh();                       // re-apply the clock right away
        occupancyHandler.removeCallbacks(occupancyTick);
        occupancyHandler.postDelayed(occupancyTick, OCCUPANCY_TICK_MS);
    }

    @Override
    public void onPause() {
        super.onPause();
        resumed = false;
        slideHandler.removeCallbacks(slideRunnable);
        occupancyHandler.removeCallbacks(occupancyTick);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        slideHandler.removeCallbacks(slideRunnable);
        occupancyHandler.removeCallbacks(occupancyTick);
        plansRecycler.setAdapter(null);
    }

    // ---------------------------------------------------------------- live occupancy card

    private void setupOccupancy(View view) {
        occupancyStateText = view.findViewById(R.id.occupancyStateText);
        occupancyContent = view.findViewById(R.id.occupancyContent);
        occupancyRing = view.findViewById(R.id.occupancyRing);
        occupancyCountText = view.findViewById(R.id.occupancyCountText);
        occupancyLevelText = view.findViewById(R.id.occupancyLevelText);

        occupancyViewModel = new ViewModelProvider(requireActivity()).get(OccupancyViewModel.class);
        occupancyViewModel.getState().observe(getViewLifecycleOwner(), s -> renderOccupancy());
        occupancyViewModel.getDisplay().observe(getViewLifecycleOwner(), d -> renderOccupancy());
    }

    /** Real numbers only: while loading or unavailable no count is shown at all. */
    private void renderOccupancy() {
        OccupancyViewModel.State state = occupancyViewModel.getState().getValue();
        OccupancyViewModel.Display d = occupancyViewModel.getDisplay().getValue();
        if (state != OccupancyViewModel.State.READY || d == null) {
            occupancyContent.setVisibility(View.GONE);
            occupancyStateText.setVisibility(View.VISIBLE);
            occupancyStateText.setText(state == OccupancyViewModel.State.UNAVAILABLE
                    ? R.string.occ_unavailable : R.string.occ_loading);
            return;
        }
        occupancyStateText.setVisibility(View.GONE);
        occupancyContent.setVisibility(View.VISIBLE);

        int levelName;
        int colorRes;
        if (d.level == Occupancy.Level.CROWDED) {
            levelName = R.string.occ_crowded;
            colorRes = R.color.fs_red;
        } else if (d.level == Occupancy.Level.MODERATE) {
            levelName = R.string.occ_moderate;
            colorRes = R.color.fs_yellow;
        } else {
            levelName = R.string.occ_low;
            colorRes = R.color.fs_text;
        }
        int color = AppSkin.color(requireContext(), colorRes);
        occupancyRing.setIndicatorColor(color);
        occupancyRing.setProgressCompat(d.percent, true);
        occupancyCountText.setText(getString(R.string.occ_count, d.count, d.capacity));
        occupancyLevelText.setText(levelName);
        occupancyLevelText.setTextColor(color);
        occupancyRing.setContentDescription(
                getString(R.string.occ_ring_desc, d.count, d.capacity, getString(levelName)));
    }

    /** Every 30 s: walk-in timers end and closing time passes without any new data arriving. */
    private void tickOccupancy() {
        if (!resumed) return;
        occupancyViewModel.refresh();
        occupancyHandler.postDelayed(occupancyTick, OCCUPANCY_TICK_MS);
    }

    private void openPurchase(String planId) {
        startActivity(MembershipPurchaseActivity.intent(requireContext(), planId));
    }

    // ---------------------------------------------------------------- membership status card

    /**
     * Uses the same rules as the admin website (Membership.statusOf) and only ever READS the user document.
     * A pending request never makes the membership active: only membershipExp, set by the admin, does that.
     */
    private void renderMembership(User user) {
        Membership.Status status = Membership.statusOf(user.getAccountStatus(), user.getMembershipExp());
        boolean pending = Membership.isRequestPending(user.getMembershipRequestStatus());
        String plan = isBlank(user.getMembershipType()) ? "" : user.getMembershipType().trim();
        String expiry = readableExpiry(user.getMembershipExp());

        membershipPendingNoteText.setVisibility(View.GONE);
        membershipActionButton.setVisibility(View.GONE);
        membershipDetailText.setVisibility(View.VISIBLE);

        if (status == Membership.Status.INACTIVE) {
            membershipTitleText.setText(R.string.ms_inactive);
            membershipDetailText.setText(R.string.ms_inactive_body);
        } else if (status == Membership.Status.ACTIVE) {
            boolean soon = Membership.isExpiringSoon(user.getMembershipExp());
            int days = Membership.daysUntil(user.getMembershipExp());
            membershipTitleText.setText(soon ? R.string.ms_expiring : R.string.ms_active);
            String line;
            if (!soon) {
                line = getString(R.string.ms_plan_expires, plan.isEmpty() ? "-" : plan, expiry);
            } else if (days == 0) {
                line = getString(R.string.ms_expires_today, expiry);
            } else {
                line = getString(R.string.ms_expires_in, expiry, days);
            }
            if (soon && !plan.isEmpty()) line = plan + " · " + line;
            membershipDetailText.setText(line);
            if (pending) {
                membershipPendingNoteText.setVisibility(View.VISIBLE);   // renewal waiting; no second purchase
            } else if (soon) {
                showAction(R.string.ms_btn_renew);
            }
        } else if (pending) {
            // No valid membership yet but a request is waiting for payment verification
            membershipTitleText.setText(R.string.ms_pending);
            String requested = isBlank(user.getMembershipRequestPlan()) ? "" : user.getMembershipRequestPlan().trim();
            membershipDetailText.setText(requested.isEmpty()
                    ? getString(R.string.ms_pending_generic)
                    : getString(R.string.ms_pending_body, requested));
        } else if (status == Membership.Status.EXPIRED) {
            membershipTitleText.setText(R.string.ms_expired);
            membershipDetailText.setText(getString(R.string.ms_expired_on, plan.isEmpty() ? "-" : plan, expiry));
            showAction(R.string.ms_btn_renew);
        } else {
            membershipTitleText.setText(R.string.ms_none);
            membershipDetailText.setText(R.string.ms_none_body);
            showAction(R.string.ms_btn_purchase);
        }
    }

    private void showAction(int labelRes) {
        membershipActionButton.setText(labelRes);
        membershipActionButton.setVisibility(View.VISIBLE);
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    /** "2026-11-05" -> "Nov 5, 2026" (falls back to the raw text). */
    private static String readableExpiry(String iso) {
        if (iso == null) return "-";
        try {
            SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            return new SimpleDateFormat("MMM d, yyyy", Locale.US).format(in.parse(iso.trim()));
        } catch (ParseException e) {
            return iso;
        }
    }

    // ---------------------------------------------------------------- plans carousel

    private void setupPlansCarousel(View view) {
        plansRecycler = view.findViewById(R.id.plansRecycler);
        plansStateText = view.findViewById(R.id.plansStateText);
        plansPageText = view.findViewById(R.id.plansPageText);
        plansRetryButton = view.findViewById(R.id.plansRetryButton);

        planAdapter = new PlanAdapter(plan -> openPurchase(plan.getId()));
        plansLayoutManager = new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false);
        plansRecycler.setLayoutManager(plansLayoutManager);
        plansRecycler.setAdapter(planAdapter);
        plansSnapHelper = new PagerSnapHelper();       // one plan per swipe
        plansSnapHelper.attachToRecyclerView(plansRecycler);
        plansRecycler.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView rv, int newState) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                    slideHandler.removeCallbacks(slideRunnable);   // user is swiping: stop auto-slide
                } else if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    updatePageText();
                    scheduleSlide();                               // 5 s after the last movement
                }
            }
        });

        plansViewModel = new ViewModelProvider(requireActivity()).get(PlansViewModel.class);
        plansRetryButton.setOnClickListener(v -> plansViewModel.retry());
        plansViewModel.getState().observe(getViewLifecycleOwner(), s -> renderPlans());
        plansViewModel.getPlans().observe(getViewLifecycleOwner(), p -> renderPlans());
    }

    private void renderPlans() {
        PlansViewModel.State state = plansViewModel.getState().getValue();
        List<MembershipPlan> plans = plansViewModel.getPlans().getValue();
        plansRetryButton.setVisibility(View.GONE);
        plansRecycler.setVisibility(View.GONE);
        plansPageText.setVisibility(View.GONE);
        plansStateText.setVisibility(View.VISIBLE);

        if (state == PlansViewModel.State.ERROR) {
            plansStateText.setText(R.string.plans_error);
            plansRetryButton.setVisibility(View.VISIBLE);
        } else if (state == PlansViewModel.State.EMPTY) {
            plansStateText.setText(R.string.plans_empty);
        } else if (state == PlansViewModel.State.READY && plans != null && !plans.isEmpty()) {
            plansStateText.setVisibility(View.GONE);
            plansRecycler.setVisibility(View.VISIBLE);
            planAdapter.setPlans(plans);
            if (plans.size() > 1) plansPageText.setVisibility(View.VISIBLE);
            plansRecycler.post(this::updatePageText);
            scheduleSlide();
        } else {
            plansStateText.setText(R.string.plans_loading);
        }
    }

    private int currentPlanPage() {
        View snap = plansSnapHelper.findSnapView(plansLayoutManager);
        return snap == null ? 0 : plansLayoutManager.getPosition(snap);
    }

    private void updatePageText() {
        int count = planAdapter.getItemCount();
        if (count > 0) plansPageText.setText(getString(R.string.plans_page, currentPlanPage() + 1, count));
    }

    /** Auto-slide: one plan every 5 seconds while Home is on screen and there is more than one plan. */
    private void scheduleSlide() {
        slideHandler.removeCallbacks(slideRunnable);
        if (resumed && planAdapter != null && planAdapter.getItemCount() > 1) {
            slideHandler.postDelayed(slideRunnable, SLIDE_INTERVAL_MS);
        }
    }

    private void slideToNext() {
        int count = planAdapter.getItemCount();
        if (!resumed || count < 2) return;
        plansRecycler.smoothScrollToPosition((currentPlanPage() + 1) % count);   // wraps back to the first plan
        scheduleSlide();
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
            changeUpcomingButton.setVisibility(View.GONE);
        } else {
            noVisitText.setVisibility(View.GONE);
            scheduleVisitButton.setVisibility(View.GONE);
            upcomingText.setVisibility(View.VISIBLE);
            upcomingText.setText(VisitTime.readableDate(upcoming.getDate())
                    + "\n" + VisitTime.readableTime(upcoming.getTime())
                    + "\n" + VisitTime.readableStatus(upcoming.getStatus()));
            cancelUpcomingButton.setVisibility(View.VISIBLE);
            cancelUpcomingButton.setOnClickListener(v -> confirmCancel(upcoming));
            changeUpcomingButton.setVisibility(View.VISIBLE);
            changeUpcomingButton.setOnClickListener(v -> {
                visitViewModel.beginReschedule(upcoming);
                ((MemberMainActivity) requireActivity()).openTab(R.id.nav_schedule);
            });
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

            String iso = visit.getDate();                                   // "yyyy-MM-dd"
            TextView dayText = row.findViewById(R.id.visitDayText);
            TextView monthText = row.findViewById(R.id.visitMonthText);
            if (iso != null && iso.length() >= 10) {
                dayText.setText(iso.substring(8, 10));
                String[] months = {"JAN","FEB","MAR","APR","MAY","JUN","JUL","AUG","SEP","OCT","NOV","DEC"};
                monthText.setText(months[Integer.parseInt(iso.substring(5, 7)) - 1]);
            }
            boolean cancelled = VisitRepository.STATUS_CANCELLED.equals(visit.getStatus());
            TextView timeText = row.findViewById(R.id.visitTimeText);
            TextView statusText = row.findViewById(R.id.visitStatusText);
            AppSkin.setBackground(statusText, cancelled ? R.drawable.bg_stamp_red : R.drawable.bg_stamp);
            statusText.setTextColor(AppSkin.color(requireContext(), cancelled ? R.color.fs_red : R.color.fs_yellow));
            timeText.setTextColor(AppSkin.color(requireContext(), cancelled ? R.color.fs_muted : R.color.fs_text));
            timeText.setPaintFlags(cancelled
                    ? timeText.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG
                    : timeText.getPaintFlags() & ~Paint.STRIKE_THRU_TEXT_FLAG);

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
        AppSkin.show(new AlertDialog.Builder(requireContext())
                .setTitle("Cancel visit")
                .setMessage("Cancel your visit on " + VisitTime.readableDate(visit.getDate())
                        + " at " + VisitTime.readableTime(visit.getTime()) + "?")
                .setPositiveButton("Cancel visit", (d, w) -> visitViewModel.cancelVisit(visit))
                .setNegativeButton("Keep it", null)
                .create());
    }
}
