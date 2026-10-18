package com.example.fitsync.ui.membership;

import android.content.Context;
import com.example.fitsync.theme.AppSkin;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.example.fitsync.R;
import com.example.fitsync.data.model.MembershipPlan;
import com.example.fitsync.ui.home.PlansViewModel;
import com.google.android.material.button.MaterialButton;

import java.util.List;

/**
 * Membership selection screen. Both the Home carousel / status card and the Gym Details screen open
 * this same screen. It lists the live plans and passes only the chosen plan id to confirmation.
 */
public class MembershipPurchaseActivity extends AppCompatActivity {

    private static final String EXTRA_PLAN_ID = "plan_id";
    private static final String STATE_SELECTED = "selected_plan_id";

    private PlansViewModel viewModel;
    private Views holder;
    private String selectedPlanId;

    /** planId may be null (nothing preselected). */
    public static Intent intent(Context context, String planId) {
        Intent intent = new Intent(context, MembershipPurchaseActivity.class);
        if (planId != null) intent.putExtra(EXTRA_PLAN_ID, planId);
        return intent;
    }

    /** Just groups the views so the fields above stay readable. */
    private static class Views {
        android.widget.LinearLayout container;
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
            if (selectedPlanId != null) {
                startActivity(MembershipConfirmActivity.intent(this, selectedPlanId));
            }
        });

        viewModel = new ViewModelProvider(this).get(PlansViewModel.class);
        holder.retryButton.setOnClickListener(v -> viewModel.retry());
        viewModel.getState().observe(this, state -> render());
        viewModel.getPlans().observe(this, plans -> render());
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_SELECTED, selectedPlanId);
    }

    private void render() {
        PlansViewModel.State state = viewModel.getState().getValue();
        List<MembershipPlan> plans = viewModel.getPlans().getValue();
        holder.container.removeAllViews();
        holder.retryButton.setVisibility(View.GONE);
        holder.stateText.setVisibility(View.VISIBLE);

        if (state == PlansViewModel.State.LOADING || state == null) {
            holder.stateText.setText(R.string.plans_loading);
        } else if (state == PlansViewModel.State.ERROR) {
            holder.stateText.setText(R.string.plans_error);
            holder.retryButton.setVisibility(View.VISIBLE);
        } else if (state == PlansViewModel.State.EMPTY || plans == null || plans.isEmpty()) {
            holder.stateText.setText(R.string.plans_empty);
        } else {
            holder.stateText.setVisibility(View.GONE);
            // A plan removed on the admin site while selected must not stay selected
            boolean stillThere = false;
            for (MembershipPlan plan : plans) {
                if (plan.getId().equals(selectedPlanId)) stillThere = true;
            }
            if (!stillThere) selectedPlanId = null;

            LayoutInflater inflater = LayoutInflater.from(this);
            for (MembershipPlan plan : plans) {
                View row = inflater.inflate(R.layout.item_plan, holder.container, false);
                PlanAdapter.bind(row, plan);
                boolean selected = plan.getId().equals(selectedPlanId);
                AppSkin.setBackground(row, selected ? R.drawable.bg_fs_card_selected : R.drawable.bg_fs_card);
                ((TextView) row.findViewById(R.id.planActionText))
                        .setText(selected ? R.string.buy_is_selected : R.string.buy_tap_to_select);
                android.widget.LinearLayout.LayoutParams lp =
                        (android.widget.LinearLayout.LayoutParams) row.getLayoutParams();
                lp.bottomMargin = (int) (12 * getResources().getDisplayMetrics().density);
                row.setOnClickListener(v -> {
                    selectedPlanId = plan.getId();
                    render();
                });
                holder.container.addView(row, lp);
            }
        }

        MembershipPlan chosen = null;
        if (plans != null) {
            for (MembershipPlan plan : plans) {
                if (plan.getId().equals(selectedPlanId)) chosen = plan;
            }
        }
        holder.selectedText.setText(chosen == null
                ? getString(R.string.buy_none_selected)
                : getString(R.string.buy_selected, chosen.getName(), chosen.getPriceLabel()));
        holder.continueButton.setEnabled(chosen != null);
    }
}
