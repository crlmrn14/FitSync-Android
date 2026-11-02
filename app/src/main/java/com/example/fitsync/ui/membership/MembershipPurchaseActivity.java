package com.example.fitsync.ui.membership;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.res.ResourcesCompat;
import androidx.lifecycle.ViewModelProvider;

import com.example.fitsync.R;
import com.example.fitsync.data.model.MembershipPlan;
import com.example.fitsync.ui.home.HomeShapes;
import com.example.fitsync.ui.home.PlansViewModel;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.List;

/**
 * Plan selection screen, opened from the Home carousel ("Select plan" / "View all"), the membership card
 * and the Plans tab. It lists the live membership plans and, below them, the personal coach plans
 * (same cards as the Home carousel).
 *
 * Only a membership plan continues to confirmation / payment in the app. A personal coach plan can be picked
 * and is shown with its price, but it is paid at the front desk: the admin website only confirms app payments
 * for Gym rates (request_rate / app_payment_confirm), so a coach request sent from the app could not be
 * processed correctly there.
 */
public class MembershipPurchaseActivity extends AppCompatActivity {

    private static final String EXTRA_PLAN_ID = "plan_id";
    private static final String STATE_SELECTED = "selected_plan_id";

    private PlansViewModel viewModel;
    private Views holder;
    private String selectedPlanId;

    /** planId may be null (nothing preselected). It may be a membership plan or a personal coach plan. */
    public static Intent intent(Context context, String planId) {
        Intent intent = new Intent(context, MembershipPurchaseActivity.class);
        if (planId != null) intent.putExtra(EXTRA_PLAN_ID, planId);
        return intent;
    }

    /** Just groups the views so the fields above stay readable. */
    private static class Views {
        LinearLayout container;
        TextView stateText;
        MaterialButton retryButton;
        TextView selectedText;
        MaterialButton continueButton;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_membership_purchase);

        holder = new Views();
        holder.container = findViewById(R.id.buyPlansContainer);
        holder.stateText = findViewById(R.id.buyStateText);
        holder.retryButton = findViewById(R.id.buyRetryButton);
        holder.selectedText = findViewById(R.id.buySelectedText);
        holder.continueButton = findViewById(R.id.buyContinueButton);

        selectedPlanId = savedInstanceState != null
                ? savedInstanceState.getString(STATE_SELECTED)
                : getIntent().getStringExtra(EXTRA_PLAN_ID);

        findViewById(R.id.backButton).setOnClickListener(v -> finish());
        holder.continueButton.setOnClickListener(v -> {
            MembershipPlan chosen = find(viewModel.getPlans().getValue(), selectedPlanId);
            if (chosen != null && !chosen.isCoach()) {             // membership plans only
                startActivity(MembershipConfirmActivity.intent(this, chosen.getId()));
            }
        });

        viewModel = new ViewModelProvider(this).get(PlansViewModel.class);
        holder.retryButton.setOnClickListener(v -> viewModel.retry());
        viewModel.getState().observe(this, state -> render());
        viewModel.getPlans().observe(this, plans -> render());
        viewModel.getCoachPlans().observe(this, plans -> render());
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_SELECTED, selectedPlanId);
    }

    private static MembershipPlan find(List<MembershipPlan> plans, String id) {
        if (plans == null || id == null) return null;
        for (MembershipPlan plan : plans) {
            if (plan.getId().equals(id)) return plan;
        }
        return null;
    }

    private void render() {
        PlansViewModel.State state = viewModel.getState().getValue();
        List<MembershipPlan> gym = state == PlansViewModel.State.READY ? viewModel.getPlans().getValue() : null;
        List<MembershipPlan> coach = viewModel.getCoachPlans().getValue();
        if (gym == null) gym = new ArrayList<>();
        if (coach == null) coach = new ArrayList<>();
        holder.container.removeAllViews();
        holder.retryButton.setVisibility(View.GONE);
        holder.stateText.setVisibility(View.GONE);

        // Membership plans (or why they are missing)
        if (state == PlansViewModel.State.LOADING || state == null) {
            showState(R.string.plans_loading);
        } else if (state == PlansViewModel.State.ERROR) {
            showState(R.string.plans_error);
            holder.retryButton.setVisibility(View.VISIBLE);
        } else if (gym.isEmpty() && coach.isEmpty()) {
            showState(R.string.plans_empty);
        }

        // A plan removed on the admin site while selected must not stay selected
        MembershipPlan chosen = find(gym, selectedPlanId);
        if (chosen == null) chosen = find(coach, selectedPlanId);
        boolean listsKnown = state != null && state != PlansViewModel.State.LOADING;
        if (chosen == null && listsKnown) selectedPlanId = null;

        LayoutInflater inflater = LayoutInflater.from(this);
        if (!gym.isEmpty()) {
            section(R.string.home_buy_gym_section, null, holder.container.getChildCount() > 0);
            addCards(inflater, gym);
        }
        if (!coach.isEmpty()) {
            section(R.string.home_buy_coach_section, getString(R.string.home_buy_coach_note),
                    holder.container.getChildCount() > 0);
            addCards(inflater, coach);
        }

        if (chosen == null) {
            holder.selectedText.setText(R.string.buy_none_selected);
            holder.continueButton.setEnabled(false);
        } else if (chosen.isCoach()) {
            holder.selectedText.setText(getString(R.string.home_buy_coach_selected,
                    PlanCards.displayName(this, chosen), chosen.getPriceLabel()));
            holder.continueButton.setEnabled(false);               // paid at the front desk
        } else {
            holder.selectedText.setText(getString(R.string.buy_selected,
                    PlanCards.displayName(this, chosen), chosen.getPriceLabel()));
            holder.continueButton.setEnabled(true);
        }
    }

    private void showState(int text) {
        holder.stateText.setVisibility(View.VISIBLE);
        holder.stateText.setText(text);
    }

    private void addCards(LayoutInflater inflater, List<MembershipPlan> plans) {
        int gap = HomeShapes.px(this, 12);
        for (int i = 0; i < plans.size(); i++) {
            MembershipPlan plan = plans.get(i);
            View card = inflater.inflate(R.layout.item_home_plan, holder.container, false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = gap;
            PlanCards.bind(card, plan, i, plan.getId().equals(selectedPlanId));
            card.setOnClickListener(v -> {
                selectedPlanId = plan.getId();
                render();
            });
            holder.container.addView(card, lp);
        }
    }

    /** Eyebrow above a group of cards, with an optional note under it. */
    private void section(int title, String note, boolean gapAbove) {
        TextView t = new TextView(this);
        t.setText(title);
        t.setAllCaps(true);
        t.setLetterSpacing(0.16f);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11);
        t.setTypeface(ResourcesCompat.getFont(this, R.font.chivomono_regular));
        t.setTextColor(HomeShapes.token(this, R.color.fs_muted));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = HomeShapes.px(this, gapAbove ? 18 : 4);
        lp.bottomMargin = HomeShapes.px(this, note == null ? 10 : 4);
        holder.container.addView(t, lp);
        if (note == null) return;
        TextView n = new TextView(this);
        n.setText(note);
        n.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12);
        n.setLineSpacing(0, 1.2f);
        n.setTypeface(ResourcesCompat.getFont(this, R.font.chivomono_regular));
        n.setTextColor(HomeShapes.token(this, R.color.fs_yellow));
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        np.bottomMargin = HomeShapes.px(this, 12);
        holder.container.addView(n, np);
    }
}
