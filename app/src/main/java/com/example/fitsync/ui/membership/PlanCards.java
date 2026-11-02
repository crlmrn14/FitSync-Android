package com.example.fitsync.ui.membership;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.fitsync.R;
import com.example.fitsync.data.model.MembershipPlan;
import com.example.fitsync.ui.home.HomeCarousel;
import com.example.fitsync.ui.home.HomeShapes;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Plan cards of the dashboard design (item_home_plan): used by the Home carousel and the plan-selection screen,
 * for gym membership plans and personal coach plans alike.
 */
public final class PlanCards {

    private PlanCards() { }

    /** "15 Days" -> "15 Days Plan" (gym) or "15 Days Coaching" (coach); left as is when it already says so. */
    public static String displayName(Context c, MembershipPlan plan) {
        String n = plan.getName() == null ? "" : plan.getName().trim();
        String low = n.toLowerCase(Locale.ROOT);
        if (plan.isCoach()) {
            return low.contains("coach") || low.contains("trainer") ? n : c.getString(R.string.home_plan_coach_name, n);
        }
        return low.endsWith("plan") ? n : c.getString(R.string.home_plan_gym_name, n);
    }

    /** The rate's description as a list (split on "\u00B7", ";", "," or new lines); a default line when empty. */
    public static List<String> perks(Context c, MembershipPlan plan) {
        List<String> out = new ArrayList<>();
        String d = plan.getDescription() == null ? "" : plan.getDescription().trim();
        if (!d.isEmpty()) {
            for (String part : d.split("\\s*(?:\u00B7|;|,|\\n|\\u2022)\\s*")) {
                String p = part.trim();
                if (p.isEmpty()) continue;
                out.add(Character.toUpperCase(p.charAt(0)) + p.substring(1));
            }
        }
        if (out.isEmpty()) {
            String span = plan.getDurationLabel();
            out.add(plan.isCoach() ? c.getString(R.string.home_plan_coach_default, span)
                    : c.getString(R.string.plan_no_details, span));
        }
        return out;
    }

    /**
     * Fills one card. index is 0-based (shown as "01"); selected changes the border and the button
     * (plan-selection screen only; the Home carousel passes false).
     */
    public static void bind(View card, MembershipPlan plan, int index, boolean selected) {
        Context c = card.getContext();
        int yellow = HomeShapes.token(c, R.color.fs_yellow);
        int line = HomeShapes.token(c, R.color.fs_line);
        card.setBackground(HomeShapes.round(c, HomeShapes.token(c, R.color.fs_surface), 24,
                selected ? 2 : 1, selected ? yellow : line));

        card.findViewById(R.id.planDurationChip).setBackground(HomeShapes.round(c, 0, 99, 1, line));
        ImageViewCompat.setImageTintList(card.findViewById(R.id.planDurationIcon),
                ColorStateList.valueOf(HomeShapes.token(c, R.color.fs_muted)));
        ((TextView) card.findViewById(R.id.planDurationText)).setText(plan.getDurationLabel());

        TextView tag = card.findViewById(R.id.planCoachTag);
        tag.setVisibility(plan.isCoach() ? View.VISIBLE : View.GONE);
        tag.setBackground(HomeShapes.round(c, HomeShapes.alpha(yellow, 0.14f), 99));

        ((TextView) card.findViewById(R.id.planIndexText))
                .setText(String.format(Locale.US, "%02d", index + 1));
        String name = displayName(c, plan);
        ((TextView) card.findViewById(R.id.planNameText)).setText(name);
        TextView price = card.findViewById(R.id.planPriceText);
        price.setText(plan.getPriceLabel());
        price.post(() -> {                                      // a long price gets smaller, never cut
            View row = (View) price.getParent();
            HomeShapes.fitTo(price, row.getWidth() - HomeShapes.px(c, 74), 58, 40);
        });

        LinearLayout perks = card.findViewById(R.id.planPerks);
        perks.removeAllViews();
        List<String> items = perks(c, plan);
        for (int i = 0; i < items.size(); i++) {
            perks.addView(perkRow(c, perks, items.get(i), i > 0));
        }

        View button = card.findViewById(R.id.planSelectButton);
        TextView buttonText = card.findViewById(R.id.planSelectText);
        ImageView buttonIcon = card.findViewById(R.id.planSelectIcon);
        button.setBackground(selected
                ? HomeShapes.round(c, HomeShapes.token(c, R.color.fs_surface2), 18, 1.5f, yellow)
                : HomeShapes.round(c, yellow, 18));
        buttonText.setText(selected ? R.string.home_plan_selected : R.string.home_plan_select);
        buttonText.setTextColor(selected ? yellow : HomeShapes.token(c, R.color.fs_ink));
        buttonIcon.setImageResource(selected ? R.drawable.ic_mp_check : R.drawable.ic_mp_chevron);
        ImageViewCompat.setImageTintList(buttonIcon,
                ColorStateList.valueOf(selected ? yellow : HomeShapes.token(c, R.color.fs_ink)));

        card.setContentDescription(c.getString(R.string.home_plan_desc, name, plan.getPriceLabel())
                + (plan.isCoach() ? ". " + c.getString(R.string.home_buy_coach_section) : "")
                + (selected ? ". " + c.getString(R.string.home_plan_selected) : ""));
    }

    private static View perkRow(Context c, ViewGroup parent, String text, boolean gapAbove) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (gapAbove) rp.topMargin = HomeShapes.px(c, 9);
        row.setLayoutParams(rp);

        ImageView check = new ImageView(c);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(HomeShapes.px(c, 16), HomeShapes.px(c, 16));
        ip.topMargin = HomeShapes.px(c, 1);
        check.setLayoutParams(ip);
        check.setImageResource(R.drawable.ic_mp_check);
        ImageViewCompat.setImageTintList(check, ColorStateList.valueOf(HomeShapes.token(c, R.color.fs_yellow)));
        check.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(check);

        TextView t = new TextView(c);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.setMarginStart(HomeShapes.px(c, 10));
        t.setLayoutParams(tp);
        t.setText(text);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13);
        t.setLineSpacing(0, 1.2f);
        t.setTextColor(HomeShapes.token(c, R.color.fs_text));
        t.setTypeface(ResourcesCompat.getFont(c, R.font.chivomono_regular));
        row.addView(t);
        return row;
    }

    /** Height of the tallest card at this width, so every card in a carousel can be given the same height. */
    public static int tallest(ViewGroup parent, List<MembershipPlan> plans, int widthPx) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        View probe = inflater.inflate(R.layout.item_home_plan, parent, false);
        int max = 0;
        for (int i = 0; i < plans.size(); i++) {
            bind(probe, plans.get(i), i, false);
            probe.measure(View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            max = Math.max(max, probe.getMeasuredHeight());
        }
        return max;
    }

    // ------------------------------------------------------------------ Home carousel adapter

    /** Home carousel: one card per plan (membership plans first, then personal coach plans). */
    public static final class Adapter extends RecyclerView.Adapter<Adapter.Holder> {

        public interface OnPlanClick {
            void onPlanClick(MembershipPlan plan);
        }

        private final List<MembershipPlan> plans = new ArrayList<>();
        private final OnPlanClick listener;
        private int cardHeight;    // 0 = wrap content

        public Adapter(OnPlanClick listener) {
            this.listener = listener;
        }

        public void setPlans(List<MembershipPlan> list, int heightPx) {
            plans.clear();
            plans.addAll(list);
            cardHeight = heightPx;
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_home_plan, parent, false);
            v.getLayoutParams().width = HomeCarousel.cardWidth(parent.getContext());
            return new Holder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            MembershipPlan plan = plans.get(position);
            ViewGroup.LayoutParams lp = h.itemView.getLayoutParams();
            int want = cardHeight > 0 ? cardHeight : ViewGroup.LayoutParams.WRAP_CONTENT;
            if (lp.height != want) {
                lp.height = want;
                h.itemView.setLayoutParams(lp);
            }
            bind(h.itemView, plan, position, false);
            h.itemView.setOnClickListener(v -> listener.onPlanClick(plan));
        }

        @Override
        public int getItemCount() {
            return plans.size();
        }

        static final class Holder extends RecyclerView.ViewHolder {
            Holder(@NonNull View itemView) {
                super(itemView);
            }
        }
    }
}
