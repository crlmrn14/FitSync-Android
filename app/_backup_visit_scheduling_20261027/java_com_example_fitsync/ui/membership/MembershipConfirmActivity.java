package com.example.fitsync.ui.membership;

import android.app.Activity;
import com.example.fitsync.theme.AppSkin;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.example.fitsync.R;
import com.example.fitsync.data.model.MembershipPlan;
import com.example.fitsync.data.model.PaymentReceipt;
import com.example.fitsync.data.model.User;
import com.example.fitsync.ui.home.PlansViewModel;
import com.example.fitsync.util.Membership;
import com.google.android.material.button.MaterialButton;

import java.util.List;

public class MembershipConfirmActivity extends AppCompatActivity {

    private static final String EXTRA_PLAN_ID = "plan_id";
    private static final String CHANNEL_GCASH = "GCash";
    private static final String CHANNEL_MAYA = "Maya";

    private PlansViewModel plansViewModel;
    private MembershipConfirmViewModel confirmViewModel;
    private ActivityResultLauncher<Intent> paymentLauncher;
    private Views holder;
    private String planId;
    private MembershipPlan selectedPlan;

    public static Intent intent(Context context, String planId) {
        Intent intent = new Intent(context, MembershipConfirmActivity.class);
        intent.putExtra(EXTRA_PLAN_ID, planId);
        return intent;
    }

    private static class Views {
        android.widget.LinearLayout planContainer;
        TextView stateText;
        TextView summaryPlan;
        TextView summaryDuration;
        TextView summaryAmount;
        TextView summaryValidUntil;
        TextView errorText;
        View gcashCard;
        View mayaCard;
        MaterialButton payButton;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_membership_confirm);

        planId = getIntent().getStringExtra(EXTRA_PLAN_ID);
        holder = new Views();
        holder.planContainer = findViewById(R.id.confirmPlanContainer);
        holder.stateText = findViewById(R.id.confirmStateText);
        holder.summaryPlan = findViewById(R.id.confirmSummaryPlan);
        holder.summaryDuration = findViewById(R.id.confirmSummaryDuration);
        holder.summaryAmount = findViewById(R.id.confirmSummaryAmount);
        holder.summaryValidUntil = findViewById(R.id.confirmSummaryValidUntil);
        holder.errorText = findViewById(R.id.confirmErrorText);
        holder.gcashCard = findViewById(R.id.confirmGcashCard);
        holder.mayaCard = findViewById(R.id.confirmMayaCard);
        holder.payButton = findViewById(R.id.confirmPayButton);

        findViewById(R.id.backButton).setOnClickListener(v -> finish());
        holder.gcashCard.setOnClickListener(v -> {
            confirmViewModel.selectChannel(CHANNEL_GCASH);
            render();
        });
        holder.mayaCard.setOnClickListener(v -> {
            confirmViewModel.selectChannel(CHANNEL_MAYA);
            render();
        });
        holder.payButton.setOnClickListener(v -> openPayment());

        paymentLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    confirmViewModel.onPaymentReturned();
                    if (result.getResultCode() == Activity.RESULT_OK) {
                        if (selectedPlan != null) confirmViewModel.submitApprovedPayment(selectedPlan);
                    } else if (result.getResultCode() == Activity.RESULT_FIRST_USER) {
                        confirmViewModel.showMessage(getString(R.string.pay_declined));
                    }
                });

        plansViewModel = new ViewModelProvider(this).get(PlansViewModel.class);
        confirmViewModel = new ViewModelProvider(this).get(MembershipConfirmViewModel.class);

        plansViewModel.getState().observe(this, state -> render());
        plansViewModel.getPlans().observe(this, plans -> render());
        confirmViewModel.getUserState().observe(this, state -> render());
        confirmViewModel.getUser().observe(this, user -> render());
        confirmViewModel.getError().observe(this, error -> render());
        confirmViewModel.isPaymentOpen().observe(this, open -> render());
        confirmViewModel.isSubmitting().observe(this, submitting -> render());
        confirmViewModel.getReceipt().observe(this, this::openResult);
        confirmViewModel.loadUser();
    }

    private void openPayment() {
        if (selectedPlan == null) return;
        if (!confirmViewModel.beginPayment()) return;
        Intent intent = MockPaymentActivity.intent(
                this,
                confirmViewModel.getSelectedChannel(),
                selectedPlan.getName(),
                selectedPlan.getPrice(),
                selectedPlan.getPriceLabel());
        paymentLauncher.launch(intent);
    }

    private void openResult(PaymentReceipt receipt) {
        if (receipt == null) return;
        startActivity(MembershipResultActivity.intent(
                this,
                receipt.getPlanName(),
                formatPeso(receipt.getAmount()),
                receipt.getMethod(),
                receipt.getChannel(),
                receipt.getReference(),
                receipt.getCode(),
                receipt.isConfirmed(),
                receipt.getNewExp()));
        finish();
    }

    private void render() {
        selectedPlan = findPlan();
        User user = confirmViewModel.getUser().getValue();
        PlansViewModel.State plansState = plansViewModel.getState().getValue();
        MembershipConfirmViewModel.UserState userState = confirmViewModel.getUserState().getValue();
        boolean submitting = Boolean.TRUE.equals(confirmViewModel.isSubmitting().getValue());
        boolean paymentOpen = Boolean.TRUE.equals(confirmViewModel.isPaymentOpen().getValue());

        holder.planContainer.removeAllViews();
        holder.stateText.setVisibility(View.GONE);
        if (plansState == PlansViewModel.State.LOADING || plansState == null) {
            holder.stateText.setVisibility(View.VISIBLE);
            holder.stateText.setText(R.string.plans_loading);
        } else if (plansState == PlansViewModel.State.ERROR) {
            holder.stateText.setVisibility(View.VISIBLE);
            holder.stateText.setText(R.string.plans_error);
        } else if (selectedPlan == null) {
            holder.stateText.setVisibility(View.VISIBLE);
            holder.stateText.setText(R.string.pay_plan_missing);
        } else {
            View row = LayoutInflater.from(this).inflate(R.layout.item_plan, holder.planContainer, false);
            PlanAdapter.bind(row, selectedPlan);
            row.setClickable(false);
            row.setFocusable(false);
            ((TextView) row.findViewById(R.id.planActionText)).setText(R.string.pay_selected_plan);
            holder.planContainer.addView(row);
        }

        if (selectedPlan != null) {
            holder.summaryPlan.setText(selectedPlan.getName());
            holder.summaryDuration.setText(selectedPlan.getDurationLabel());
            holder.summaryAmount.setText(selectedPlan.getPriceLabel());
            String expiry = Membership.estimateNewExpiry(
                    user == null ? null : user.getMembershipExp(),
                    selectedPlan.getDays());
            holder.summaryValidUntil.setText(expiry);
        }

        String channel = confirmViewModel.getSelectedChannel();
        AppSkin.setBackground(holder.gcashCard, CHANNEL_GCASH.equals(channel)
                ? R.drawable.bg_fs_card_selected : R.drawable.bg_fs_card);
        AppSkin.setBackground(holder.mayaCard, CHANNEL_MAYA.equals(channel)
                ? R.drawable.bg_fs_card_selected : R.drawable.bg_fs_card);

        String block = blockingMessage(userState, user);
        String inline = confirmViewModel.getError().getValue();
        if (block != null) {
            holder.errorText.setVisibility(View.VISIBLE);
            holder.errorText.setText(block);
        } else if (inline != null && !inline.trim().isEmpty()) {
            holder.errorText.setVisibility(View.VISIBLE);
            holder.errorText.setText(inline);
        } else if (submitting) {
            holder.errorText.setVisibility(View.VISIBLE);
            holder.errorText.setText(R.string.pay_submitting);
        } else {
            holder.errorText.setVisibility(View.GONE);
        }

        holder.payButton.setText(submitting ? R.string.pay_submitting_button : R.string.pay_button);
        holder.payButton.setEnabled(selectedPlan != null && block == null && !submitting && !paymentOpen);
    }

    private String blockingMessage(MembershipConfirmViewModel.UserState userState, User user) {
        if (userState == MembershipConfirmViewModel.UserState.LOADING || userState == null) {
            return getString(R.string.pay_loading_user);
        }
        if (userState == MembershipConfirmViewModel.UserState.ERROR) {
            return getString(R.string.pay_user_error);
        }
        if (user == null) {
            return getString(R.string.pay_user_error);
        }
        if (user.getAccountStatus() != null && !"active".equals(user.getAccountStatus())) {
            return getString(R.string.pay_inactive_error);
        }
        if (Membership.isRequestPending(user.getMembershipRequestStatus())) {
            return getString(R.string.pay_pending_error);
        }
        return null;
    }

    private MembershipPlan findPlan() {
        List<MembershipPlan> plans = plansViewModel.getPlans().getValue();
        if (plans == null || planId == null) return null;
        for (MembershipPlan plan : plans) {
            if (planId.equals(plan.getId())) return plan;
        }
        return null;
    }

    private static String formatPeso(long amount) {
        return String.format(java.util.Locale.US, "PHP %,d", amount);
    }
}
