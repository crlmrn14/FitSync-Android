package com.example.fitsync.ui.membership;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.fitsync.R;
import com.example.fitsync.data.model.MembershipPlan;

import java.util.ArrayList;
import java.util.List;

/** Home carousel: one full-width page per membership plan. */
public class PlanAdapter extends RecyclerView.Adapter<PlanAdapter.Holder> {

    public interface OnPlanClick {
        void onPlanClick(MembershipPlan plan);
    }

    private final List<MembershipPlan> plans = new ArrayList<>();
    private final OnPlanClick listener;

    public PlanAdapter(OnPlanClick listener) {
        this.listener = listener;
    }

    public void setPlans(List<MembershipPlan> newPlans) {
        plans.clear();
        plans.addAll(newPlans);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_plan, parent, false);
        return new Holder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        MembershipPlan plan = plans.get(position);
        bind(holder.itemView, plan);
        ((TextView) holder.itemView.findViewById(R.id.planActionText))
                .setText(holder.itemView.getContext().getString(R.string.buy_tap_to_select));
        holder.itemView.setOnClickListener(v -> listener.onPlanClick(plan));
    }

    @Override
    public int getItemCount() {
        return plans.size();
    }

    /** Fills name, price, duration and benefits. Shared with the plan-selection screen. */
    public static void bind(View root, MembershipPlan plan) {
        ((TextView) root.findViewById(R.id.planDurationText)).setText(plan.getDurationLabel());
        ((TextView) root.findViewById(R.id.planNameText)).setText(plan.getName());
        ((TextView) root.findViewById(R.id.planPriceText)).setText(plan.getPriceLabel());
        String benefits = plan.getDescription();
        if (benefits == null || benefits.trim().isEmpty()) {
            benefits = root.getContext().getString(R.string.plan_no_details, plan.getDurationLabel());
        }
        ((TextView) root.findViewById(R.id.planBenefitsText)).setText("• " + benefits);
    }

    static class Holder extends RecyclerView.ViewHolder {
        Holder(@NonNull View itemView) {
            super(itemView);
        }
    }
}
