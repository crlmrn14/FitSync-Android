package com.example.fitsync.ui.home;

import com.example.fitsync.theme.AppSkin;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.PagerSnapHelper;
import androidx.recyclerview.widget.RecyclerView;

import com.example.fitsync.R;
import com.example.fitsync.data.model.MembershipPlan;
import com.example.fitsync.data.model.Occupancy;
import com.example.fitsync.data.model.User;
import com.example.fitsync.ui.gym.GymCarouselAdapter;
import com.example.fitsync.ui.gym.GymViewModel;
import com.example.fitsync.ui.membership.MembershipPurchaseActivity;
import com.example.fitsync.ui.membership.PlanAdapter;
import com.example.fitsync.util.Membership;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.progressindicator.CircularProgressIndicator;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.List;
import java.util.Locale;

/**
 * Home tab: gym carousel (photo / hours, contact, coaches / map), membership status, live occupancy,
 * and the plans carousel. The "Welcome, name" line is in the screen header (MemberMainActivity).
 */
public class HomeFragment extends Fragment {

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
    private static final long GYM_SLIDE_INTERVAL_MS = 6000;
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

    // Gym carousel (settings/gymInfo): same swipe / auto-slide behaviour as the plans carousel
    private GymCarouselAdapter gymAdapter;
    private RecyclerView gymRecycler;
    private LinearLayoutManager gymLayoutManager;
    private PagerSnapHelper gymSnapHelper;
    private TextView gymPageText;
    private TextView gymTitleText;
    private final Runnable gymSlideRunnable = this::gymSlideToNext;

    public HomeFragment() {
        super(R.layout.fragment_home);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        HomeViewModel viewModel = new ViewModelProvider(requireActivity()).get(HomeViewModel.class);
        homeViewModel = viewModel;
        membershipTitleText = view.findViewById(R.id.membershipTitleText);
        membershipDetailText = view.findViewById(R.id.membershipDetailText);
        membershipPendingNoteText = view.findViewById(R.id.membershipPendingNoteText);
        membershipActionButton = view.findViewById(R.id.membershipActionButton);
        membershipActionButton.setOnClickListener(v -> openPurchase(null));
        setupGymCarousel(view);
        setupOccupancy(view);
        setupPlansCarousel(view);

        viewModel.getUser().observe(getViewLifecycleOwner(), this::renderMembership);

    }

    @Override
    public void onResume() {
        super.onResume();
        homeViewModel.loadUser();   // pick up a plan the admin just assigned / renewed
        resumed = true;
        scheduleSlide();
        scheduleGymSlide();
        occupancyViewModel.refresh();                       // re-apply the clock right away
        occupancyHandler.removeCallbacks(occupancyTick);
        occupancyHandler.postDelayed(occupancyTick, OCCUPANCY_TICK_MS);
    }

    @Override
    public void onPause() {
        super.onPause();
        resumed = false;
        slideHandler.removeCallbacks(slideRunnable);
        slideHandler.removeCallbacks(gymSlideRunnable);
        occupancyHandler.removeCallbacks(occupancyTick);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        slideHandler.removeCallbacks(slideRunnable);
        slideHandler.removeCallbacks(gymSlideRunnable);
        occupancyHandler.removeCallbacks(occupancyTick);
        plansRecycler.setAdapter(null);
        gymRecycler.setAdapter(null);
    }

    // ---------------------------------------------------------------- gym carousel

    private void setupGymCarousel(View view) {
        gymRecycler = view.findViewById(R.id.gymCarousel);
        gymPageText = view.findViewById(R.id.gymCarouselPageText);
        gymTitleText = view.findViewById(R.id.gymCarouselTitle);

        gymAdapter = new GymCarouselAdapter();
        gymLayoutManager = new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false);
        gymRecycler.setLayoutManager(gymLayoutManager);
        gymRecycler.setAdapter(gymAdapter);
        gymRecycler.setItemViewCacheSize(GymCarouselAdapter.PAGE_MAP + 1);   // keep all 3 cards (no map reloads)
        gymSnapHelper = new PagerSnapHelper();         // one card per swipe
        gymSnapHelper.attachToRecyclerView(gymRecycler);
        gymRecycler.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView rv, int newState) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                    slideHandler.removeCallbacks(gymSlideRunnable);   // member is swiping: stop auto-slide
                } else if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    updateGymPageText();
                    scheduleGymSlide();
                }
            }
        });
        updateGymPageText();

        GymViewModel gymViewModel = new ViewModelProvider(requireActivity()).get(GymViewModel.class);
        gymViewModel.getInfo().observe(getViewLifecycleOwner(), info -> {
            gymAdapter.setInfo(info, true);
            gymTitleText.setText(info.name.isEmpty() ? getString(R.string.gym_card_title) : info.name);
        });
    }

    private int currentGymPage() {
        View snap = gymSnapHelper.findSnapView(gymLayoutManager);
        return snap == null ? 0 : gymLayoutManager.getPosition(snap);
    }

    private void updateGymPageText() {
        gymPageText.setText(getString(R.string.gymc_page, currentGymPage() + 1, gymAdapter.getItemCount()));
    }

    /** Auto-slide like the plans carousel: one card every 6 seconds while Home is on screen. */
    private void scheduleGymSlide() {
        slideHandler.removeCallbacks(gymSlideRunnable);
        if (resumed && gymAdapter != null) slideHandler.postDelayed(gymSlideRunnable, GYM_SLIDE_INTERVAL_MS);
    }

    private void gymSlideToNext() {
        if (!resumed || gymAdapter == null) return;
        gymRecycler.smoothScrollToPosition((currentGymPage() + 1) % gymAdapter.getItemCount());   // back to the photo
        scheduleGymSlide();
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

}
