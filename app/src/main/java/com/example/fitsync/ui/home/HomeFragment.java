package com.example.fitsync.ui.home;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.ImageViewCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;

import com.example.fitsync.R;
import com.example.fitsync.data.model.MembershipPlan;
import com.example.fitsync.data.model.Occupancy;
import com.example.fitsync.data.model.User;
import com.example.fitsync.ui.gym.GymCarouselAdapter;
import com.example.fitsync.ui.gym.GymViewModel;
import com.example.fitsync.ui.membership.MembershipPurchaseActivity;
import com.example.fitsync.ui.membership.PlanCards;
import com.example.fitsync.util.Membership;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.progressindicator.CircularProgressIndicator;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Home tab, laid out as the dashboard design (fitsync-home-dashboard-proposal.html):
 *   1. gym carousel (photo / hours, contact, coaches / map), auto-slides every 6 s
 *   2. live occupancy, tinted by level (Low green, Moderate yellow, Crowded red)
 *   3. membership card (gold while active; pending / expired / none / inactive states) + "My plans"
 *   4. membership AND personal coach plans carousel, auto-slides every 5 s, + "View all"
 * The "Welcome, name" line is in the screen header (MemberMainActivity).
 */
public class HomeFragment extends Fragment {

    private static final long GYM_SLIDE_INTERVAL_MS = 6000;
    private static final long PLAN_SLIDE_INTERVAL_MS = 5000;
    private static final long OCCUPANCY_TICK_MS = 30000;
    private static final int TRACK_FALLBACK_DAYS = 30;

    private HomeViewModel homeViewModel;
    private PlansViewModel plansViewModel;
    private OccupancyViewModel occupancyViewModel;
    private boolean resumed;
    @Nullable private User lastUser;

    // Gym carousel
    private GymCarouselAdapter gymAdapter;
    private RecyclerView gymRecycler;
    private HomeCarousel gymCarousel;
    private TextView gymTitleText;

    // Occupancy
    private View occupancyCard, occupancyContent, occupancyLivePill, occupancyLiveDot;
    private TextView occupancyStateText, occupancyLiveText, occupancyHintText;
    private TextView occupancyCountText, occupancyCapText, occupancyLevelText;
    private CircularProgressIndicator occupancyRing;
    private OccupancyMeter occupancyMeter;
    private LinearLayout occupancyZones;
    @Nullable private ObjectAnimator livePulse;
    private final Handler tickHandler = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::onTick;

    // Membership
    private LinearLayout membershipCard;
    private TextView msPill, msMeta, msTitle, msDays, msUntil, msNote, msActionText, msEmptyTitle;
    private View msTopRow, msEmptyBlock, msDaysRow, msSteps, msAction;
    private ImageView msActionIcon;
    private LinearProgressIndicator msTrack;

    // Plans carousel
    private PlanCards.Adapter planAdapter;
    private RecyclerView plansRecycler;
    private HomeCarousel plansCarousel;
    private TextView plansStateText;
    private View plansPager;
    private MaterialButton plansRetryButton;

    public HomeFragment() {
        super(R.layout.fragment_home);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        homeViewModel = new ViewModelProvider(requireActivity()).get(HomeViewModel.class);
        plansViewModel = new ViewModelProvider(requireActivity()).get(PlansViewModel.class);
        setupGymCarousel(view);
        setupOccupancy(view);
        setupMembership(view);
        setupPlansCarousel(view);
        homeViewModel.getUser().observe(getViewLifecycleOwner(), user -> {
            lastUser = user;
            renderMembership();
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        homeViewModel.loadUser();   // pick up a plan the admin just assigned / renewed
        resumed = true;
        gymCarousel.setResumed(true);
        plansCarousel.setResumed(true);
        occupancyViewModel.refresh();                       // re-apply the clock right away
        gymAdapter.refreshClock();
        tickHandler.removeCallbacks(tick);
        tickHandler.postDelayed(tick, OCCUPANCY_TICK_MS);
        updateLivePulse();
    }

    @Override
    public void onPause() {
        super.onPause();
        resumed = false;
        gymCarousel.setResumed(false);
        plansCarousel.setResumed(false);
        tickHandler.removeCallbacks(tick);
        stopLivePulse();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        tickHandler.removeCallbacks(tick);
        stopLivePulse();
        gymCarousel.destroy();
        plansCarousel.destroy();
        plansRecycler.setAdapter(null);
        gymRecycler.setAdapter(null);
    }

    /** Every 30 s: walk-in timers end, closing time passes, the open / closed chip changes. */
    private void onTick() {
        if (!resumed) return;
        occupancyViewModel.refresh();
        gymAdapter.refreshClock();
        tickHandler.postDelayed(tick, OCCUPANCY_TICK_MS);
    }

    private int token(int res) {
        return HomeShapes.token(requireContext(), res);
    }

    // ================================================================ 1. gym carousel

    private void setupGymCarousel(View view) {
        gymRecycler = view.findViewById(R.id.gymCarousel);
        gymTitleText = view.findViewById(R.id.gymCarouselTitle);
        gymAdapter = new GymCarouselAdapter();
        gymRecycler.setAdapter(gymAdapter);
        gymRecycler.setItemViewCacheSize(GymCarouselAdapter.PAGE_MAP + 1);   // keep all 3 cards (no map reloads)
        gymCarousel = new HomeCarousel(gymRecycler, view.findViewById(R.id.gymCarouselBars),
                view.findViewById(R.id.gymCarouselPageText), GYM_SLIDE_INTERVAL_MS);
        gymCarousel.onDataChanged();

        GymViewModel gymViewModel = new ViewModelProvider(requireActivity()).get(GymViewModel.class);
        gymViewModel.getInfo().observe(getViewLifecycleOwner(), info -> {
            gymAdapter.setInfo(info, true);
            gymTitleText.setText(info.name.isEmpty() ? getString(R.string.gym_card_title) : info.name);
            gymCarousel.onDataChanged();
        });
    }

    // ================================================================ 2. live occupancy

    private void setupOccupancy(View view) {
        occupancyCard = view.findViewById(R.id.occupancyCard);
        occupancyStateText = view.findViewById(R.id.occupancyStateText);
        occupancyContent = view.findViewById(R.id.occupancyContent);
        occupancyLivePill = view.findViewById(R.id.occupancyLivePill);
        occupancyLiveDot = view.findViewById(R.id.occupancyLiveDot);
        occupancyLiveText = view.findViewById(R.id.occupancyLiveText);
        occupancyHintText = view.findViewById(R.id.occupancyHintText);
        occupancyRing = view.findViewById(R.id.occupancyRing);
        occupancyCountText = view.findViewById(R.id.occupancyCountText);
        occupancyCapText = view.findViewById(R.id.occupancyCapText);
        occupancyLevelText = view.findViewById(R.id.occupancyLevelText);
        occupancyMeter = view.findViewById(R.id.occupancyMeter);
        occupancyZones = view.findViewById(R.id.occupancyZones);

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
            occupancyLivePill.setVisibility(View.GONE);
            occupancyHintText.setText("");
            occupancyStateText.setVisibility(View.VISIBLE);
            occupancyStateText.setText(state == OccupancyViewModel.State.UNAVAILABLE
                    ? R.string.occ_unavailable : R.string.occ_loading);
            paintOccupancyCard(0, false);
            updateLivePulse();
            return;
        }
        occupancyStateText.setVisibility(View.GONE);
        occupancyContent.setVisibility(View.VISIBLE);
        occupancyLivePill.setVisibility(View.VISIBLE);

        int levelName;
        int hint;
        int colorRes;
        if (d.level == Occupancy.Level.CROWDED) {
            levelName = R.string.occ_crowded;
            hint = R.string.home_hint_crowded;
            colorRes = R.color.fs_red;
        } else if (d.level == Occupancy.Level.MODERATE) {
            levelName = R.string.occ_moderate;
            hint = R.string.home_hint_moderate;
            colorRes = R.color.fs_yellow;
        } else {
            levelName = R.string.occ_low;
            hint = R.string.home_hint_low;
            colorRes = R.color.fs_ok;
        }
        int lc = token(colorRes);
        paintOccupancyCard(lc, true);
        occupancyLivePill.setBackground(HomeShapes.round(requireContext(), HomeShapes.alpha(lc, 0.16f), 99));
        occupancyLiveDot.setBackground(HomeShapes.oval(lc));
        occupancyLiveText.setTextColor(lc);
        occupancyHintText.setText(hint);

        occupancyRing.setIndicatorColor(lc);
        occupancyRing.setTrackColor(HomeShapes.blend(token(R.color.fs_line), lc, 0.14f));
        occupancyRing.setProgressCompat(d.percent, true);
        occupancyCountText.setText(String.valueOf(d.count));
        occupancyCapText.setText(getString(R.string.home_of_cap, d.capacity));
        occupancyLevelText.setText(levelName);
        occupancyLevelText.setTextColor(lc);
        occupancyLevelText.post(() -> HomeShapes.fitWidth(occupancyLevelText, 38, 24));
        occupancyMeter.set(d.percent, d.level, true);
        occupancyZones.post(this::fitZones);
        String desc = getString(R.string.occ_ring_desc, d.count, d.capacity, getString(levelName));
        occupancyRing.setContentDescription(desc);
        occupancyContent.setContentDescription(desc);
        updateLivePulse();
    }

    /** "LOW  MODERATE  CROWDED" must never touch: on a narrow phone they lose the letter spacing, then get smaller. */
    private void fitZones() {
        if (occupancyZones == null) return;
        int room = occupancyZones.getWidth() - HomeShapes.px(occupancyZones.getContext(), 8);
        List<TextView> labels = new ArrayList<>();
        for (int i = 0; i < occupancyZones.getChildCount(); i++) {
            if (occupancyZones.getChildAt(i) instanceof TextView) labels.add((TextView) occupancyZones.getChildAt(i));
        }
        float[][] steps = {{9f, 0.1f}, {9f, 0f}, {8f, 0f}, {7f, 0f}};
        for (float[] st : steps) {
            float total = 0;
            for (TextView t : labels) {
                t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, st[0]);
                t.setLetterSpacing(st[1]);
                total += HomeShapes.shownWidth(t);
            }
            if (total <= room) break;
        }
    }

    /** Border, glow and tint in the level colour (design: 50% border, 20% radial glow from the top-left). */
    private void paintOccupancyCard(int lc, boolean ready) {
        Context c = requireContext();
        GradientDrawable base = HomeShapes.round(c, token(R.color.fs_surface), 26);
        if (!ready) {
            occupancyCard.setBackground(HomeShapes.round(c, token(R.color.fs_surface), 26, 1, token(R.color.fs_line)));
            return;
        }
        GradientDrawable glow = new GradientDrawable();
        glow.setShape(GradientDrawable.RECTANGLE);
        glow.setCornerRadius(HomeShapes.dp(c, 26));
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glow.setGradientCenter(0f, 0f);
        glow.setGradientRadius(c.getResources().getDisplayMetrics().widthPixels * 0.7f);
        glow.setColors(new int[]{HomeShapes.alpha(lc, 0.20f), HomeShapes.alpha(lc, 0f)});
        GradientDrawable border = HomeShapes.round(c, Color.TRANSPARENT, 26, 1, HomeShapes.alpha(lc, 0.5f));
        occupancyCard.setBackground(new LayerDrawable(new Drawable[]{base, glow, border}));
    }

    private void updateLivePulse() {
        boolean want = resumed && occupancyLivePill != null && occupancyLivePill.getVisibility() == View.VISIBLE;
        if (!want) {
            stopLivePulse();
            return;
        }
        if (livePulse != null) return;
        livePulse = ObjectAnimator.ofFloat(occupancyLiveDot, View.ALPHA, 1f, 0.3f);
        livePulse.setDuration(900);
        livePulse.setRepeatCount(ValueAnimator.INFINITE);
        livePulse.setRepeatMode(ValueAnimator.REVERSE);
        livePulse.start();
    }

    private void stopLivePulse() {
        if (livePulse != null) {
            livePulse.cancel();
            livePulse = null;
        }
        if (occupancyLiveDot != null) occupancyLiveDot.setAlpha(1f);
    }

    // ================================================================ 3. membership

    private void setupMembership(View view) {
        membershipCard = view.findViewById(R.id.membershipCard);
        msTopRow = view.findViewById(R.id.membershipTopRow);
        msPill = view.findViewById(R.id.membershipPill);
        msMeta = view.findViewById(R.id.membershipMetaText);
        msEmptyBlock = view.findViewById(R.id.membershipEmptyBlock);
        msEmptyTitle = view.findViewById(R.id.membershipEmptyTitle);
        msTitle = view.findViewById(R.id.membershipTitleText);
        msDaysRow = view.findViewById(R.id.membershipDaysRow);
        msDays = view.findViewById(R.id.membershipDaysText);
        msUntil = view.findViewById(R.id.membershipUntilText);
        msTrack = view.findViewById(R.id.membershipTrack);
        msSteps = view.findViewById(R.id.membershipSteps);
        msNote = view.findViewById(R.id.membershipNoteText);
        msAction = view.findViewById(R.id.membershipActionButton);
        msActionText = view.findViewById(R.id.membershipActionText);
        msActionIcon = view.findViewById(R.id.membershipActionIcon);
        msAction.setOnClickListener(v -> openPurchase(null));

        Context c = requireContext();
        View tile = view.findViewById(R.id.membershipEmptyTile);
        GradientDrawable dashed = HomeShapes.round(c, Color.TRANSPARENT, 18);
        dashed.setStroke(HomeShapes.px(c, 1.5f), token(R.color.fs_line), HomeShapes.dp(c, 5), HomeShapes.dp(c, 4));
        tile.setBackground(dashed);
        tile.setLayerType(View.LAYER_TYPE_SOFTWARE, null);      // dashed strokes need it on some devices
        ImageViewCompat.setImageTintList(view.findViewById(R.id.membershipEmptyIcon),
                ColorStateList.valueOf(token(R.color.fs_yellow)));

        View link = view.findViewById(R.id.membershipPlansLink);
        link.setOnClickListener(v -> openPlansTab());
        ImageViewCompat.setImageTintList(view.findViewById(R.id.membershipPlansLinkIcon),
                ColorStateList.valueOf(token(R.color.fs_yellow)));

        // Re-draw when the plans arrive: the track uses the plan's length
        plansViewModel.getPlans().observe(getViewLifecycleOwner(), p -> renderMembership());
    }

    /**
     * Uses the same rules as the admin website (Membership.statusOf) and only ever READS the user document.
     * A pending request never makes the membership active: only membershipExp, set by the admin, does that.
     */
    private void renderMembership() {
        User user = lastUser;
        if (user == null) return;
        Context c = requireContext();
        Membership.Status status = Membership.statusOf(user.getAccountStatus(), user.getMembershipExp());
        boolean pending = Membership.isRequestPending(user.getMembershipRequestStatus());
        String plan = isBlank(user.getMembershipType()) ? "" : user.getMembershipType().trim();
        String exp = user.getMembershipExp();

        resetMembership();
        if (status == Membership.Status.INACTIVE) {
            surfaceCard();
            pill(R.string.ms_inactive, R.color.fs_plan_red, true);
            msTitle.setText(R.string.ms_inactive);
            note(getString(R.string.ms_inactive_body), false);
        } else if (status == Membership.Status.ACTIVE) {
            boolean soon = Membership.isExpiringSoon(exp);
            int days = Math.max(0, Membership.daysUntil(exp));
            goldCard();
            msPill.setText(soon ? R.string.ms_expiring : R.string.ms_active);
            msPill.setTextColor(token(soon ? R.color.fs_yellow : R.color.fs_plan_ok));
            msPill.setBackground(HomeShapes.round(c, token(R.color.home_on_gold), 99));
            meta(getString(R.string.home_ms_expires, readable(exp, "MMM d, yyyy")));
            msTitle.setText(planName(plan.isEmpty() ? getString(R.string.ms_label) : plan));
            msDaysRow.setVisibility(View.VISIBLE);
            msDays.setText(days == 0 ? getString(R.string.home_ms_last_day)
                    : getResources().getQuantityString(R.plurals.home_ms_days_left, days, days));
            msUntil.setText(getString(R.string.home_ms_until, readable(exp, "MMM d")));
            msTrack.setVisibility(View.VISIBLE);
            msTrack.setProgressCompat(usedPercent(plan, days), false);
            if (pending) {
                note(getString(R.string.ms_renewal_pending), true);   // renewal waiting; no second purchase
            } else if (soon) {
                action(R.string.home_ms_renew, true);
            }
            membershipCard.setClickable(true);
            membershipCard.setFocusable(true);
            membershipCard.setOnClickListener(v -> openPlansTab());
            membershipCard.setContentDescription(getString(R.string.home_ms_open_plans) + ". "
                    + msPill.getText() + ". " + msTitle.getText() + ". " + msDays.getText());
            msDays.post(() -> HomeShapes.fitWidth(msDays, 36, 24));
        } else if (pending) {
            // No valid membership yet but a request is waiting for payment verification
            surfaceCard();
            pill(R.string.home_ms_pending_title, R.color.fs_yellow, true);
            String requested = isBlank(user.getMembershipRequestPlan()) ? "" : user.getMembershipRequestPlan().trim();
            msTitle.setText(requested.isEmpty() ? getString(R.string.home_ms_pending_title) : planName(requested));
            showSteps();
            note(requested.isEmpty() ? getString(R.string.ms_pending_generic)
                    : getString(R.string.ms_pending_body, requested), false);
        } else if (status == Membership.Status.EXPIRED) {
            surfaceCard();
            pill(R.string.ms_expired, R.color.fs_plan_red, true);
            meta(getString(R.string.home_ms_ended, readable(exp, "MMM d, yyyy")));
            msTitle.setText(planName(plan.isEmpty() ? getString(R.string.ms_label) : plan));
            note(getString(R.string.ms_expired_on, plan.isEmpty() ? "-" : planName(plan),
                    readable(exp, "MMM d, yyyy")), false);
            action(R.string.home_ms_renew, false);
        } else {
            surfaceCard();
            msTopRow.setVisibility(View.GONE);
            msTitle.setVisibility(View.GONE);
            msEmptyBlock.setVisibility(View.VISIBLE);
            action(R.string.home_ms_purchase, false);
        }
    }

    private void resetMembership() {
        msTopRow.setVisibility(View.VISIBLE);
        msMeta.setText("");
        msMeta.setVisibility(View.GONE);
        msEmptyBlock.setVisibility(View.GONE);
        msTitle.setVisibility(View.VISIBLE);
        msDaysRow.setVisibility(View.GONE);
        msTrack.setVisibility(View.GONE);
        msSteps.setVisibility(View.GONE);
        msNote.setVisibility(View.GONE);
        msAction.setVisibility(View.GONE);
        membershipCard.setOnClickListener(null);
        membershipCard.setClickable(false);
        membershipCard.setFocusable(false);
        membershipCard.setContentDescription(null);
    }

    /** Gold card of an active membership (same gold as the Plans tab). */
    private void goldCard() {
        membershipCard.setBackground(new GoldCardDrawable(requireContext()));
        int ink = token(R.color.home_on_gold);
        msTitle.setTextColor(ink);
        msDays.setTextColor(ink);
        msUntil.setTextColor(HomeShapes.alpha(ink, 0.85f));
        msMeta.setTextColor(HomeShapes.alpha(ink, 0.85f));
        msTrack.setIndicatorColor(ink);
        msTrack.setTrackColor(HomeShapes.alpha(ink, 0.16f));
    }

    private void surfaceCard() {
        membershipCard.setBackground(HomeShapes.round(requireContext(), token(R.color.fs_surface), 24, 1,
                token(R.color.fs_line)));
        msTitle.setTextColor(token(R.color.fs_text));
        msMeta.setTextColor(token(R.color.fs_muted));
    }

    private void pill(int text, int colorRes, boolean tinted) {
        int col = token(colorRes);
        msPill.setText(text);
        msPill.setTextColor(col);
        msPill.setBackground(HomeShapes.round(requireContext(), tinted ? HomeShapes.alpha(col, 0.14f)
                : token(R.color.fs_surface2), 99));
    }

    private void meta(String text) {
        msMeta.setText(text);
        msMeta.setVisibility(View.VISIBLE);
    }

    private void note(String text, boolean gold) {
        Context c = requireContext();
        msNote.setText(text);
        msNote.setVisibility(View.VISIBLE);
        if (gold) {
            int ink = token(R.color.home_on_gold);
            msNote.setTextColor(ink);
            msNote.setBackground(HomeShapes.round(c, HomeShapes.alpha(ink, 0.12f), 12));
            msNote.setPadding(HomeShapes.px(c, 12), HomeShapes.px(c, 10), HomeShapes.px(c, 12), HomeShapes.px(c, 10));
        } else {
            msNote.setTextColor(token(R.color.fs_muted));
            msNote.setBackground(null);
            msNote.setPadding(0, 0, 0, 0);
        }
    }

    /** Yellow button (expired / no plan), or the dark one with a chevron on the gold card (expiring soon). */
    private void action(int text, boolean onGold) {
        Context c = requireContext();
        msAction.setVisibility(View.VISIBLE);
        msActionText.setText(text);
        int fg = token(onGold ? R.color.fs_yellow : R.color.fs_ink);
        msActionText.setTextColor(fg);
        msAction.setBackground(HomeShapes.round(c, token(onGold ? R.color.home_on_gold : R.color.fs_yellow), 18));
        msActionIcon.setVisibility(onGold ? View.VISIBLE : View.GONE);
        ImageViewCompat.setImageTintList(msActionIcon, ColorStateList.valueOf(fg));
        msAction.setContentDescription(msActionText.getText());
        msAction.post(() -> {                                   // never wider than the button
            int room = msAction.getWidth() - HomeShapes.px(c, 24)
                    - (onGold ? HomeShapes.px(c, 28) : 0);
            HomeShapes.fitTo(msActionText, room, 24, 16);
        });
    }

    /** Submitted (done) -> Front desk review (current) -> Plan active (to do). */
    private void showSteps() {
        msSteps.setVisibility(View.VISIBLE);
        paintStep(msSteps.findViewById(R.id.membershipStep1), R.string.home_step_submitted, 2, false, true);
        paintStep(msSteps.findViewById(R.id.membershipStep2), R.string.home_step_review, 1, true, false);
        paintStep(msSteps.findViewById(R.id.membershipStep3), R.string.home_step_active, 0, false, false);
    }

    /** state: 2 = done, 1 = current, 0 = to do. leftDone: the line coming in is yellow. */
    private void paintStep(View step, int label, int state, boolean leftDone, boolean first) {
        Context c = requireContext();
        int yellow = token(R.color.fs_yellow);
        int line = token(R.color.fs_line);
        View left = step.findViewById(R.id.stepLineLeft);
        View right = step.findViewById(R.id.stepLineRight);
        boolean last = step.getId() == R.id.membershipStep3;
        left.setBackgroundColor(first ? Color.TRANSPARENT : (leftDone || state == 2 ? yellow : line));
        right.setBackgroundColor(last ? Color.TRANSPARENT : (state == 2 ? yellow : line));
        View circle = step.findViewById(R.id.stepCircle);
        View glow = step.findViewById(R.id.stepGlow);
        ImageView icon = step.findViewById(R.id.stepIcon);
        TextView text = step.findViewById(R.id.stepLabel);
        text.setText(label);
        GradientDrawable dot = HomeShapes.oval(state == 2 ? yellow : token(R.color.fs_surface2));
        dot.setStroke(HomeShapes.px(c, 2), state == 0 ? line : yellow);
        circle.setBackground(dot);
        glow.setBackground(state == 1 ? HomeShapes.oval(HomeShapes.alpha(yellow, 0.14f)) : null);
        icon.setImageResource(state == 1 ? R.drawable.ic_mp_clock : R.drawable.ic_mp_check);
        int iconColor = state == 2 ? token(R.color.fs_ink) : state == 1 ? yellow : token(R.color.fs_muted);
        ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(iconColor));
        text.setTextColor(token(state == 0 ? R.color.fs_muted : R.color.fs_text));
    }

    /** Share of the plan already used, for the gold card's bar (plan length from the rates; 30 days if unknown). */
    private int usedPercent(String planName, int daysLeft) {
        int total = TRACK_FALLBACK_DAYS;
        List<MembershipPlan> plans = plansViewModel.getPlans().getValue();
        if (plans != null) {
            for (MembershipPlan p : plans) {
                if (p.getName().equalsIgnoreCase(planName) && p.getDays() > 0) total = p.getDays();
            }
        }
        if (daysLeft > total) total = daysLeft;
        return Math.max(0, Math.min(100, Math.round(100f * (total - daysLeft) / total)));
    }

    /** "Monthly" -> "Monthly Plan" (left as is when it already ends with "plan"). Same rule as the Plans tab. */
    private String planName(String name) {
        String n = name.trim();
        return n.toLowerCase(Locale.ROOT).endsWith("plan") ? n : getString(R.string.home_plan_gym_name, n);
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    /** "2026-11-05" -> "Nov 5, 2026" (falls back to the raw text). */
    private static String readable(String iso, String pattern) {
        if (iso == null || iso.trim().isEmpty()) return "-";
        try {
            SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            return new SimpleDateFormat(pattern, Locale.US).format(in.parse(iso.trim()));
        } catch (ParseException e) {
            return iso;
        }
    }

    private void openPlansTab() {
        if (getActivity() instanceof MemberMainActivity) {
            ((MemberMainActivity) getActivity()).openTab(R.id.nav_plans);
        }
    }

    private void openPurchase(String planId) {
        startActivity(MembershipPurchaseActivity.intent(requireContext(), planId));
    }

    // ================================================================ 4. plans carousel

    private void setupPlansCarousel(View view) {
        plansRecycler = view.findViewById(R.id.plansRecycler);
        plansStateText = view.findViewById(R.id.plansStateText);
        plansPager = view.findViewById(R.id.plansPager);
        plansRetryButton = view.findViewById(R.id.plansRetryButton);

        planAdapter = new PlanCards.Adapter(plan -> openPurchase(plan.getId()));
        plansRecycler.setAdapter(planAdapter);
        plansCarousel = new HomeCarousel(plansRecycler, view.findViewById(R.id.plansBars),
                view.findViewById(R.id.plansPageText), PLAN_SLIDE_INTERVAL_MS);

        view.findViewById(R.id.plansViewAllLink).setOnClickListener(v -> openPurchase(null));
        ImageViewCompat.setImageTintList(view.findViewById(R.id.plansViewAllIcon),
                ColorStateList.valueOf(token(R.color.fs_yellow)));

        plansRetryButton.setOnClickListener(v -> plansViewModel.retry());
        plansViewModel.getState().observe(getViewLifecycleOwner(), s -> renderPlans());
        plansViewModel.getPlans().observe(getViewLifecycleOwner(), p -> renderPlans());
        plansViewModel.getCoachPlans().observe(getViewLifecycleOwner(), p -> renderPlans());
    }

    /** Membership plans first, then the personal coach plans. */
    private void renderPlans() {
        PlansViewModel.State state = plansViewModel.getState().getValue();
        List<MembershipPlan> gym = plansViewModel.getPlans().getValue();
        List<MembershipPlan> coach = plansViewModel.getCoachPlans().getValue();
        List<MembershipPlan> all = new ArrayList<>();
        if (state == PlansViewModel.State.READY && gym != null) all.addAll(gym);
        if (coach != null) all.addAll(coach);

        plansRetryButton.setVisibility(View.GONE);
        if (all.isEmpty()) {
            plansRecycler.setVisibility(View.GONE);
            plansPager.setVisibility(View.GONE);
            plansStateText.setVisibility(View.VISIBLE);
            if (state == PlansViewModel.State.ERROR) {
                plansStateText.setText(R.string.plans_error);
                plansRetryButton.setVisibility(View.VISIBLE);
            } else if (state == PlansViewModel.State.EMPTY) {
                plansStateText.setText(R.string.plans_empty);
            } else {
                plansStateText.setText(R.string.plans_loading);
            }
            return;
        }
        plansStateText.setVisibility(View.GONE);
        plansRecycler.setVisibility(View.VISIBLE);
        plansPager.setVisibility(all.size() > 1 ? View.VISIBLE : View.GONE);
        int width = HomeCarousel.cardWidth(requireContext());
        planAdapter.setPlans(all, PlanCards.tallest(plansRecycler, all, width));   // same height for every card
        plansCarousel.onDataChanged();
    }

    // ================================================================ gold card background

    /** Gold gradient (top-left light, bottom-right deep) with the design's faint ring in the top-right corner. */
    private static final class GoldCardDrawable extends Drawable {
        private final android.graphics.Paint fill = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint ring = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path clip = new android.graphics.Path();
        private final android.graphics.RectF box = new android.graphics.RectF();
        private final float radius, ringR, ringW, ringRight, ringTop;
        private final int goldA, goldB;

        GoldCardDrawable(Context c) {
            radius = HomeShapes.dp(c, 24);
            ringW = HomeShapes.dp(c, 26);
            ringR = HomeShapes.dp(c, 95) - ringW / 2f;     // 190dp circle, 26dp border inside it
            ringRight = HomeShapes.dp(c, 50);              // sticks out 50dp on the right ...
            ringTop = HomeShapes.dp(c, 60);                // ... and 60dp above the top
            goldA = HomeShapes.token(c, R.color.home_gold_a);
            goldB = HomeShapes.token(c, R.color.home_gold_b);
            ring.setStyle(android.graphics.Paint.Style.STROKE);
            ring.setStrokeWidth(ringW);
            ring.setColor(HomeShapes.alpha(HomeShapes.token(c, R.color.home_on_gold), 0.07f));
        }

        @Override
        protected void onBoundsChange(@NonNull android.graphics.Rect b) {
            box.set(b);
            clip.reset();
            clip.addRoundRect(box, radius, radius, android.graphics.Path.Direction.CW);
            fill.setShader(new android.graphics.LinearGradient(b.left, b.top, b.right, b.bottom,
                    goldA, goldB, android.graphics.Shader.TileMode.CLAMP));
        }

        @Override
        public void draw(@NonNull android.graphics.Canvas canvas) {
            canvas.save();
            canvas.clipPath(clip);
            canvas.drawRect(box, fill);
            float cx = box.right + ringRight - (ringR + ringW / 2f);
            float cy = box.top - ringTop + (ringR + ringW / 2f);
            canvas.drawCircle(cx, cy, ringR, ring);
            canvas.restore();
        }

        @Override
        public void getOutline(@NonNull android.graphics.Outline outline) {
            outline.setRoundRect(getBounds(), radius);
        }

        @Override public void setAlpha(int alpha) { fill.setAlpha(alpha); }
        @Override public void setColorFilter(@Nullable android.graphics.ColorFilter cf) { fill.setColorFilter(cf); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }
}
