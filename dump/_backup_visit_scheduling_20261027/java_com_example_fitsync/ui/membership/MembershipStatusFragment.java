package com.example.fitsync.ui.membership;

import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.example.fitsync.R;
import com.example.fitsync.data.MembershipStatusRepository;
import com.example.fitsync.data.MembershipStatusRepository.Request;
import com.example.fitsync.theme.AppSkin;
import com.example.fitsync.util.Membership;
import com.google.firebase.firestore.ListenerRegistration;

import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Membership tab: the member's own membership status in three lists.
 *   ACTIVE    - the current membership (users/{uid}.membershipExp not passed) and the approved payments
 *               whose period has not ended yet
 *   PENDING   - payment requests waiting for the admin's approval
 *   COMPLETED - approved payments whose period has ended, requests the admin turned down, and an
 *               expired membership bought at the front desk (no app request)
 * Read-only: nothing is written. Live, so an approval on the admin website shows up right away.
 */
public class MembershipStatusFragment extends Fragment {

    private static final int TAB_ACTIVE = 0, TAB_PENDING = 1, TAB_DONE = 2;
    private static final String STATE_TAB = "tab";
    private static final String GYM_TZ = "Asia/Manila";

    private final MembershipStatusRepository repository = new MembershipStatusRepository();
    private ListenerRegistration requestsListener, membershipListener;

    private View[] tabs, tabBars;
    private TextView[] tabTexts;
    private LinearLayout cardList;
    private View listScroll, emptyState;
    private TextView emptyTitle, emptyBody, errorText;

    private int tab = TAB_ACTIVE;
    private List<Request> requests = new ArrayList<>();
    private String plan = "", exp = "", account = "active";
    private boolean requestsLoaded, membershipLoaded;

    public MembershipStatusFragment() {
        super(R.layout.fragment_membership_status);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if (savedInstanceState != null) tab = savedInstanceState.getInt(STATE_TAB, TAB_ACTIVE);

        tabs = new View[]{
                view.findViewById(R.id.tabActive), view.findViewById(R.id.tabPending), view.findViewById(R.id.tabCompleted)};
        tabTexts = new TextView[]{
                view.findViewById(R.id.tabActiveText), view.findViewById(R.id.tabPendingText),
                view.findViewById(R.id.tabCompletedText)};
        tabBars = new View[]{
                view.findViewById(R.id.tabActiveBar), view.findViewById(R.id.tabPendingBar),
                view.findViewById(R.id.tabCompletedBar)};
        cardList = view.findViewById(R.id.cardList);
        listScroll = view.findViewById(R.id.listScroll);
        emptyState = view.findViewById(R.id.emptyState);
        emptyTitle = view.findViewById(R.id.emptyTitle);
        emptyBody = view.findViewById(R.id.emptyBody);
        errorText = view.findViewById(R.id.errorText);

        for (int i = 0; i < tabs.length; i++) {
            final int index = i;
            tabs[i].setOnClickListener(v -> {
                tab = index;
                render();
            });
        }
        view.findViewById(R.id.getPlanButton).setOnClickListener(v ->
                startActivity(MembershipPurchaseActivity.intent(requireContext(), null)));
        render();
    }

    @Override
    public void onStart() {
        super.onStart();
        requestsListener = repository.listenRequests(new MembershipStatusRepository.RequestsCallback() {
            @Override
            public void onRequests(List<Request> list) {
                requests = list;
                requestsLoaded = true;
                showError(null);
                render();
            }

            @Override
            public void onError(String message) {
                requestsLoaded = true;          // stop "Loading", show what we have plus the error
                showError(message);
                render();
            }
        });
        membershipListener = repository.listenMembership(new MembershipStatusRepository.MembershipCallback() {
            @Override
            public void onMembership(String p, String e, String a) {
                plan = p;
                exp = e;
                account = a;
                membershipLoaded = true;
                render();
            }

            @Override
            public void onError(String message) {
                membershipLoaded = true;
                showError(message);
                render();
            }
        });
    }

    @Override
    public void onStop() {
        if (requestsListener != null) requestsListener.remove();
        if (membershipListener != null) membershipListener.remove();
        requestsListener = null;
        membershipListener = null;
        super.onStop();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_TAB, tab);
    }

    // ------------------------------------------------------------------ sorting into the three tabs

    /** One card on screen. */
    private static final class Card {
        String title, price, pill, line1, line2, meta;
        int pillColor;            // colour resource
        boolean priceMuted;
        float progress = -1f;     // 0..1 of the plan already used; -1 = no bar
        long sortKey;
    }

    private void render() {
        if (getView() == null) return;
        String today = Membership.todayInGymTimezone();
        Membership.Status status = Membership.statusOf(account, exp, today);

        List<Card> active = new ArrayList<>(), pending = new ArrayList<>(), done = new ArrayList<>();

        // The approved app payment that set the current expiry date (none if the plan was bought at the desk)
        Request current = null;
        for (Request r : requests) {
            if ("paid".equals(r.status) && !exp.isEmpty() && exp.equals(r.newExp)) current = r;
        }

        if (status == Membership.Status.ACTIVE) {
            Card c = new Card();
            int days = Membership.daysUntil(exp);
            c.title = planName(plan.isEmpty() && current != null ? current.plan : plan);
            boolean soon = Membership.isExpiringSoon(exp);
            c.pill = getString(soon ? R.string.myplans_pill_ending : R.string.myplans_pill_active);
            c.pillColor = soon ? R.color.fs_yellow : R.color.fs_ok;
            c.price = current != null && current.amount > 0 ? peso(current.amount) : null;
            c.line1 = getString(R.string.myplans_valid_until, date(exp));
            c.line2 = days == 0 ? getString(R.string.myplans_ends_today)
                    : getResources().getQuantityString(R.plurals.myplans_days_left, days, days);
            if (current != null && current.paidAt > 0) {
                c.progress = usedFraction(current.paidAt, exp);
                c.meta = getString(R.string.myplans_code, current.code) + "\n"
                        + getString(R.string.myplans_approved_short, date(current.paidAt));
            } else {
                c.meta = getString(R.string.myplans_desk);
            }
            c.sortKey = Long.MAX_VALUE;
            active.add(c);
        }

        for (Request r : requests) {
            if (status == Membership.Status.ACTIVE && r == current) continue;   // already the Active card
            Card c = new Card();
            c.title = planName(r.plan);
            c.price = r.amount > 0 ? peso(r.amount) : null;
            if (r.status.startsWith("pending")) {
                c.pill = getString(R.string.myplans_pill_pending);
                c.pillColor = R.color.fs_yellow;
                c.line1 = getString(R.string.myplans_submitted, date(r.createdAt));
                c.line2 = getString(R.string.myplans_waiting);
                c.meta = getString(R.string.myplans_code, r.code);
                c.sortKey = r.createdAt;
                pending.add(c);
            } else if ("paid".equals(r.status)) {
                long approved = r.paidAt > 0 ? r.paidAt : r.createdAt;
                boolean running = !r.newExp.isEmpty() && r.newExp.compareTo(today) >= 0
                        && status == Membership.Status.ACTIVE;
                c.meta = getString(R.string.myplans_code, r.code) + "\n" + getString(R.string.myplans_approved_short, date(approved));
                c.sortKey = approved;
                if (running) {                       // another approved payment for the current membership
                    c.pill = getString(R.string.myplans_pill_paid);
                    c.pillColor = R.color.fs_ok;
                    c.line1 = getString(R.string.myplans_valid_until, date(r.newExp));
                    active.add(c);
                } else {
                    c.pill = getString(R.string.myplans_pill_completed);
                    c.pillColor = R.color.fs_muted;
                    c.priceMuted = true;
                    c.line1 = r.newExp.isEmpty() ? getString(R.string.myplans_approved_short, date(approved))
                            : getString(R.string.myplans_ended_on, date(r.newExp));
                    done.add(c);
                }
            } else {                                 // cancelled = declined by the front desk
                long when = r.cancelledAt > 0 ? r.cancelledAt : r.createdAt;
                c.pill = getString(R.string.myplans_pill_declined);
                c.pillColor = R.color.fs_red;
                c.priceMuted = true;
                c.line1 = getString(R.string.myplans_declined_on, date(when));
                c.line2 = r.cancelReason.isEmpty() ? null : getString(R.string.myplans_reason, r.cancelReason);
                c.meta = getString(R.string.myplans_code, r.code);
                c.sortKey = when;
                done.add(c);
            }
        }

        // A plan that ended and was bought at the front desk (no app request describes it)
        if (status == Membership.Status.EXPIRED && current == null) {
            Card c = new Card();
            c.title = planName(plan);
            c.pill = getString(R.string.myplans_pill_completed);
            c.pillColor = R.color.fs_muted;
            c.line1 = getString(R.string.myplans_ended_on, date(exp));
            c.meta = getString(R.string.myplans_desk);
            c.sortKey = Long.MAX_VALUE;
            done.add(c);
        }

        Collections.sort(active, (a, b) -> Long.compare(b.sortKey, a.sortKey));
        Collections.sort(pending, (a, b) -> Long.compare(b.sortKey, a.sortKey));
        Collections.sort(done, (a, b) -> Long.compare(b.sortKey, a.sortKey));

        // ---- tabs
        int[] labels = {R.string.myplans_tab_active, R.string.myplans_tab_pending, R.string.myplans_tab_completed};
        int accent = AppSkin.color(requireContext(), R.color.fs_yellow);
        int muted = AppSkin.color(requireContext(), R.color.fs_muted);
        int line = AppSkin.color(requireContext(), R.color.fs_line);
        for (int i = 0; i < tabs.length; i++) {
            boolean on = i == tab;
            tabs[i].setSelected(on);
            tabTexts[i].setText(labels[i]);
            tabTexts[i].setTextColor(on ? accent : muted);
            // selected: thick accent bar; others: thin line, so the three make one continuous underline
            tabBars[i].setBackgroundColor(on ? accent : line);
            ViewGroup.LayoutParams lp = tabBars[i].getLayoutParams();
            lp.height = dp(on ? 3 : 1);
            tabBars[i].setLayoutParams(lp);
        }

        // ---- list or empty state
        List<Card> shown = tab == TAB_ACTIVE ? active : tab == TAB_PENDING ? pending : done;
        cardList.removeAllViews();
        boolean loading = !requestsLoaded || !membershipLoaded;
        if (shown.isEmpty()) {
            listScroll.setVisibility(View.GONE);
            emptyState.setVisibility(View.VISIBLE);
            View button = emptyState.findViewById(R.id.getPlanButton);
            button.setVisibility(loading ? View.INVISIBLE : View.VISIBLE);
            if (loading) {
                emptyTitle.setText(R.string.myplans_loading);
                emptyBody.setText("");
            } else if (tab == TAB_ACTIVE && status == Membership.Status.INACTIVE) {
                emptyTitle.setText(R.string.myplans_inactive_title);
                emptyBody.setText(R.string.myplans_inactive_body);
            } else if (tab == TAB_ACTIVE) {
                emptyTitle.setText(R.string.myplans_empty_active_title);
                emptyBody.setText(R.string.myplans_empty_active_body);
            } else if (tab == TAB_PENDING) {
                emptyTitle.setText(R.string.myplans_empty_pending_title);
                emptyBody.setText(R.string.myplans_empty_pending_body);
            } else {
                emptyTitle.setText(R.string.myplans_empty_done_title);
                emptyBody.setText(R.string.myplans_empty_done_body);
            }
            return;
        }
        emptyState.setVisibility(View.GONE);
        listScroll.setVisibility(View.VISIBLE);
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (Card c : shown) {
            cardList.addView(bind(inflater.inflate(R.layout.item_membership_status, cardList, false), c));
        }
    }

    /** Fills one card. Colours set here are the raw design tokens; the theme maps them when the card is added. */
    private View bind(View item, Card c) {
        ((TextView) item.findViewById(R.id.planText)).setText(c.title);
        TextView price = item.findViewById(R.id.priceText);
        setOrHide(price, c.price);
        if (c.priceMuted) price.setTextColor(ContextCompat.getColor(requireContext(), R.color.fs_muted));

        TextView pill = item.findViewById(R.id.statusPill);
        pill.setText(c.pill);
        pill.setTextColor(ContextCompat.getColor(requireContext(), c.pillColor));
        int tinted = AppSkin.color(requireContext(), c.pillColor);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(999));
        bg.setColor((tinted & 0x00FFFFFF) | 0x26000000);           // the status colour at 15%
        pill.setBackground(bg);

        setOrHide(item.findViewById(R.id.line1Text), c.line1);
        setOrHide(item.findViewById(R.id.line2Text), c.line2);
        setOrHide(item.findViewById(R.id.metaText), c.meta);

        View track = item.findViewById(R.id.progressTrack);
        if (c.progress >= 0f) {
            float used = Math.max(0f, Math.min(1f, c.progress));
            ((LinearLayout.LayoutParams) item.findViewById(R.id.progressFill).getLayoutParams()).weight = used;
            ((LinearLayout.LayoutParams) item.findViewById(R.id.progressRest).getLayoutParams()).weight = 1f - used;
            track.setVisibility(View.VISIBLE);
        } else {
            track.setVisibility(View.GONE);
        }
        return item;
    }

    /** "Monthly" -> "Monthly Plan" (left as is when it already ends with "plan"). */
    private String planName(String name) {
        if (name == null || name.trim().isEmpty()) return getString(R.string.myplans_membership);
        String n = name.trim();
        return n.toLowerCase(Locale.ROOT).endsWith("plan") ? n : n + " Plan";
    }

    /** Share of the plan already used: from the approval day to the end of the expiry day (gym time zone). */
    private static float usedFraction(long startMs, String endYmd) {
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            f.setTimeZone(TimeZone.getTimeZone(GYM_TZ));
            long start = f.parse(f.format(new Date(startMs))).getTime();
            long end = f.parse(endYmd).getTime() + 86400000L;
            if (end <= start) return -1f;
            return (System.currentTimeMillis() - start) / (float) (end - start);
        } catch (Exception e) {
            return -1f;
        }
    }

    // ------------------------------------------------------------------ helpers

    private void showError(String message) {
        if (errorText == null) return;
        errorText.setText(message == null ? "" : message);
        errorText.setVisibility(message == null ? View.GONE : View.VISIBLE);
    }

    private static void setOrHide(TextView view, String text) {
        boolean has = text != null && !text.isEmpty();
        view.setText(has ? text : "");
        view.setVisibility(has ? View.VISIBLE : View.GONE);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private static String peso(long amount) {
        NumberFormat f = NumberFormat.getIntegerInstance(Locale.US);
        return "\u20B1" + f.format(amount);
    }

    /** "yyyy-MM-dd" -> "Nov 30, 2026". */
    private static String date(String ymd) {
        try {
            SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            in.setTimeZone(TimeZone.getTimeZone(GYM_TZ));
            SimpleDateFormat out = new SimpleDateFormat("MMM d, yyyy", Locale.US);
            out.setTimeZone(TimeZone.getTimeZone(GYM_TZ));
            return out.format(in.parse(ymd));
        } catch (Exception e) {
            return ymd;
        }
    }

    /** ms -> "Oct 27, 2026" in the gym time zone. */
    private static String date(long ms) {
        if (ms <= 0) return "-";
        SimpleDateFormat out = new SimpleDateFormat("MMM d, yyyy", Locale.US);
        out.setTimeZone(TimeZone.getTimeZone(GYM_TZ));
        return out.format(new Date(ms));
    }
}
