package com.example.fitsync.ui.membership;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.ColorRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.ImageViewCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.example.fitsync.R;
import com.example.fitsync.data.MembershipStatusRepository;
import com.example.fitsync.data.MembershipStatusRepository.Request;
import com.example.fitsync.data.model.GymInfo;
import com.example.fitsync.theme.AppSkin;
import com.example.fitsync.theme.AppTheme;
import com.example.fitsync.ui.attendance.AttendanceActivity;
import com.example.fitsync.ui.gym.GymViewModel;
import com.example.fitsync.util.Membership;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.firebase.firestore.ListenerRegistration;

import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * Membership tab ("My Plans"): the member's own membership status in three lists.
 *   ACTIVE    - the current membership (gold card), a "Renewal pending" shortcut when a request is waiting,
 *               and other approved payments whose period has not ended yet
 *   PENDING   - payment requests waiting for the admin's approval (tracker card + Request details sheet)
 *   COMPLETED - approved payments whose period has ended, requests the admin turned down, and an expired
 *               membership bought at the front desk, grouped by month
 * Read-only: nothing is written. Live, so an approval on the admin website shows up right away.
 *
 * Look: MyPlans design reference. Colours that follow the admin theme are read with AppSkin.color(...) and set here;
 * the gold Active card uses fixed colours.
 */
public class MembershipStatusFragment extends Fragment {

    private static final int TAB_ACTIVE = 0, TAB_PENDING = 1, TAB_DONE = 2;
    private static final int KIND_HERO = 0, KIND_PENDING = 1, KIND_ROW = 2;
    private static final String STATE_TAB = "tab";
    private static final String GYM_TZ = "Asia/Manila";
    private static final int DARK = 0xFF14181A;

    private final MembershipStatusRepository repository = new MembershipStatusRepository();
    private ListenerRegistration requestsListener, membershipListener;

    private View[] tabs, tabBars;
    private TextView[] tabTexts, tabCounts;
    private LinearLayout cardList;
    private View listScroll, emptyState, buyAgainButton, getPlanButton;
    private TextView emptyTitle, emptyBody, errorText;

    private int tab = TAB_ACTIVE;
    private List<Request> requests = new ArrayList<>();
    private String plan = "", exp = "", account = "active";
    private boolean requestsLoaded, membershipLoaded;
    @Nullable private GymInfo gym;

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
        tabCounts = new TextView[]{
                view.findViewById(R.id.tabActiveCount), view.findViewById(R.id.tabPendingCount),
                view.findViewById(R.id.tabCompletedCount)};
        tabBars = new View[]{
                view.findViewById(R.id.tabActiveBar), view.findViewById(R.id.tabPendingBar),
                view.findViewById(R.id.tabCompletedBar)};
        cardList = view.findViewById(R.id.cardList);
        listScroll = view.findViewById(R.id.listScroll);
        emptyState = view.findViewById(R.id.emptyState);
        emptyTitle = view.findViewById(R.id.emptyTitle);
        emptyBody = view.findViewById(R.id.emptyBody);
        errorText = view.findViewById(R.id.errorText);
        buyAgainButton = view.findViewById(R.id.buyAgainButton);
        getPlanButton = view.findViewById(R.id.getPlanButton);

        // "MY PLANS": second word in the accent colour
        ((TextView) view.findViewById(R.id.titleText)).setText(
                twoTone(getString(R.string.myplans_title_a), getString(R.string.myplans_title_b)));

        // Empty-state art: dashed square behind, solid square in front, card icon in the accent colour
        GradientDrawable back = round(s1(), 40);
        back.setStroke(dp(1.5f), c(R.color.fs_line), dp(6), dp(5));
        view.findViewById(R.id.emptyBack).setBackground(back);
        view.findViewById(R.id.emptyFront).setBackground(round(s1(), 40, c(R.color.fs_line), 1.5f));
        tint(view.findViewById(R.id.emptyIcon), c(R.color.fs_yellow));

        View.OnClickListener purchase = v -> startActivity(MembershipPurchaseActivity.intent(requireContext(), null));
        view.findViewById(R.id.purchasePlanButton).setOnClickListener(purchase);
        getPlanButton.setOnClickListener(purchase);
        buyAgainButton.setOnClickListener(purchase);

        for (int i = 0; i < tabs.length; i++) {
            final int index = i;
            tabs[i].setOnClickListener(v -> selectTab(index));
        }

        // Front-desk phone number for "Call front desk"
        new ViewModelProvider(requireActivity()).get(GymViewModel.class).getInfo()
                .observe(getViewLifecycleOwner(), g -> gym = g);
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

    private void selectTab(int index) {
        tab = index;
        render();
        if (listScroll instanceof android.widget.ScrollView) ((android.widget.ScrollView) listScroll).scrollTo(0, 0);
    }

    // ------------------------------------------------------------------ sorting into the three tabs

    /** One card / row on screen. */
    private static final class Card {
        int kind = KIND_ROW;
        String title, price, pill, line1, line2, meta, code, submitted;
        @ColorRes int pillColor;
        int icon;                 // row icon (drawable)
        int days;                 // hero: days left
        float progress = -1f;     // hero: 0..1 of the plan already used; -1 = no bar
        long sortKey;
        long groupKey;            // completed: the month this row is listed under
    }

    private void render() {
        if (getView() == null) return;
        String today = Membership.todayInGymTimezone();
        Membership.Status status = Membership.statusOf(account, exp, today);

        Card hero = null;
        List<Card> running = new ArrayList<>(), pending = new ArrayList<>(), done = new ArrayList<>();

        // The approved app payment that set the current expiry date (none if the plan was bought at the desk)
        Request current = null;
        for (Request r : requests) {
            if ("paid".equals(r.status) && !exp.isEmpty() && exp.equals(r.newExp)) current = r;
        }

        if (status == Membership.Status.ACTIVE) {
            Card c = new Card();
            c.kind = KIND_HERO;
            c.title = planName(plan.isEmpty() && current != null ? current.plan : plan);
            boolean soon = Membership.isExpiringSoon(exp);
            c.pill = getString(soon ? R.string.myplans_pill_ending : R.string.myplans_pill_active);
            c.pillColor = soon ? R.color.fs_yellow : R.color.fs_plan_ok;
            c.days = Math.max(0, Membership.daysUntil(exp));
            c.line1 = getString(R.string.myplans_until, date(exp));
            if (current != null && current.paidAt > 0) {
                c.progress = usedFraction(current.paidAt, exp);
                c.meta = getString(R.string.myplans_approved_short, date(current.paidAt));
            } else {
                c.meta = getString(R.string.myplans_desk);
            }
            hero = c;
        }

        for (Request r : requests) {
            if (status == Membership.Status.ACTIVE && r == current) continue;   // already the gold card
            Card c = new Card();
            c.title = planName(r.plan);
            c.price = r.amount > 0 ? peso(r.amount) : null;
            c.code = r.code;
            if (r.status.startsWith("pending")) {
                c.kind = KIND_PENDING;
                c.pill = getString(R.string.myplans_pill_pending);
                c.pillColor = R.color.fs_yellow;
                c.submitted = date(r.createdAt);
                c.line1 = getString(R.string.myplans_submitted, c.submitted);
                c.line2 = getString(R.string.myplans_waiting);
                c.sortKey = r.createdAt;
                pending.add(c);
            } else if ("paid".equals(r.status)) {
                long approved = r.paidAt > 0 ? r.paidAt : r.createdAt;
                boolean stillRunning = !r.newExp.isEmpty() && r.newExp.compareTo(today) >= 0
                        && status == Membership.Status.ACTIVE;
                c.icon = R.drawable.ic_mp_check;
                c.sortKey = approved;
                c.groupKey = approved;
                if (stillRunning) {                  // another approved payment for the current membership
                    c.pill = getString(R.string.myplans_pill_paid);
                    c.pillColor = R.color.fs_plan_ok;
                    c.line1 = getString(R.string.myplans_valid_until, date(r.newExp));
                    running.add(c);
                } else {
                    c.pill = getString(R.string.myplans_pill_completed);
                    c.pillColor = R.color.fs_plan_ok;
                    c.line1 = r.newExp.isEmpty() ? getString(R.string.myplans_approved_short, date(approved))
                            : range(approved, r.newExp);
                    done.add(c);
                }
            } else {                                 // cancelled = declined by the front desk
                long when = r.cancelledAt > 0 ? r.cancelledAt : r.createdAt;
                c.icon = R.drawable.ic_mp_x;
                c.pill = getString(R.string.myplans_pill_declined);
                c.pillColor = R.color.fs_plan_red;
                c.line1 = getString(R.string.myplans_declined_on, date(when));
                c.line2 = r.cancelReason.isEmpty() ? null : getString(R.string.myplans_reason, r.cancelReason);
                c.sortKey = when;
                c.groupKey = when;
                done.add(c);
            }
        }

        // A plan that ended and was bought at the front desk (no app request describes it)
        if (status == Membership.Status.EXPIRED && current == null) {
            Card c = new Card();
            c.title = planName(plan);
            c.icon = R.drawable.ic_mp_check;
            c.pill = getString(R.string.myplans_pill_completed);
            c.pillColor = R.color.fs_plan_ok;
            c.line1 = getString(R.string.myplans_ended_on, date(exp));
            c.meta = getString(R.string.myplans_desk);
            c.sortKey = Long.MAX_VALUE;
            c.groupKey = ymdToMs(exp);
            done.add(c);
        }

        Collections.sort(running, (a, b) -> Long.compare(b.sortKey, a.sortKey));
        Collections.sort(pending, (a, b) -> Long.compare(b.sortKey, a.sortKey));
        Collections.sort(done, (a, b) -> Long.compare(b.sortKey, a.sortKey));

        // ---- tabs: accent text + 3dp bar on the selected one, count badges on Active / Pending
        int accent = c(R.color.fs_yellow), muted = c(R.color.fs_muted), text = c(R.color.fs_text);
        int[] counts = {(hero != null ? 1 : 0) + running.size(), pending.size(), 0};
        for (int i = 0; i < tabs.length; i++) {
            boolean on = i == tab;
            tabs[i].setSelected(on);
            tabTexts[i].setTextColor(on ? accent : muted);
            tabBars[i].setBackgroundColor(on ? accent : Color.TRANSPARENT);
            TextView count = tabCounts[i];
            if (counts[i] > 0) {
                count.setText(String.valueOf(counts[i]));
                count.setTextColor(on ? c(R.color.fs_ink) : text);
                count.setBackground(round(on ? accent : s2(), 99));
                count.setVisibility(View.VISIBLE);
            } else {
                count.setVisibility(View.GONE);
            }
        }

        // ---- list or empty state
        boolean empty = tab == TAB_ACTIVE ? hero == null && running.isEmpty()
                : tab == TAB_PENDING ? pending.isEmpty() : done.isEmpty();
        cardList.removeAllViews();
        buyAgainButton.setVisibility(View.GONE);
        boolean loading = !requestsLoaded || !membershipLoaded;
        if (empty) {
            listScroll.setVisibility(View.GONE);
            emptyState.setVisibility(View.VISIBLE);
            getPlanButton.setVisibility(loading ? View.INVISIBLE : View.VISIBLE);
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

        if (tab == TAB_ACTIVE) {
            if (hero != null) {
                add(bindHero(inflater.inflate(R.layout.item_membership_active, cardList, false), hero));
                if (!pending.isEmpty()) add(shortcut(inflater, pending.get(0)));
            }
            if (!running.isEmpty()) add(section(inflater, getString(R.string.myplans_section_next), running));
        } else if (tab == TAB_PENDING) {
            for (Card c : pending) add(bindPending(inflater.inflate(R.layout.item_membership_pending, cardList, false), c));
        } else {
            // One heading + card per month, newest first
            Map<String, List<Card>> months = new LinkedHashMap<>();
            for (Card c : done) {
                String key = month(c.groupKey);
                List<Card> list = months.get(key);
                if (list == null) {
                    list = new ArrayList<>();
                    months.put(key, list);
                }
                list.add(c);
            }
            for (Map.Entry<String, List<Card>> e : months.entrySet()) add(section(inflater, e.getKey(), e.getValue()));
            buyAgainButton.setVisibility(View.VISIBLE);
        }
    }

    /** Adds a block to the list with the 20dp gap of the design between blocks. */
    private void add(View v) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = cardList.getChildCount() > 0 ? dp(20) : 0;
        cardList.addView(v, lp);
    }

    // ------------------------------------------------------------------ cards

    /** Gold Active card. */
    private View bindHero(View item, Card c) {
        item.setClipToOutline(true);
        TextView pill = item.findViewById(R.id.statusPill);
        pill.setText(c.pill);
        pill.setTextColor(c(c.pillColor));
        ((TextView) item.findViewById(R.id.metaText)).setText(c.meta);
        ((TextView) item.findViewById(R.id.planText)).setText(stackedTitle(c.title));

        // "18 DAYS LEFT": number 44sp, words 20sp on the same baseline
        String words = getResources().getQuantityString(R.plurals.myplans_days_word, c.days).toUpperCase(Locale.ROOT);
        SpannableStringBuilder days = new SpannableStringBuilder(String.valueOf(c.days)).append(' ');
        int start = days.length();
        days.append(words);
        days.setSpan(new AbsoluteSizeSpan(20, true), start, days.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        ((TextView) item.findViewById(R.id.daysText)).setText(days);
        ((TextView) item.findViewById(R.id.untilText)).setText(c.line1);

        View track = item.findViewById(R.id.progressTrack);
        if (c.progress >= 0f) {
            float used = Math.max(0f, Math.min(1f, c.progress));
            ((LinearLayout.LayoutParams) item.findViewById(R.id.progressFill).getLayoutParams()).weight = used;
            ((LinearLayout.LayoutParams) item.findViewById(R.id.progressRest).getLayoutParams()).weight = 1f - used;
            track.setClipToOutline(true);
            track.setVisibility(View.VISIBLE);
        } else {
            track.setVisibility(View.GONE);
        }
        item.findViewById(R.id.showQrButton).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), AttendanceActivity.class)));
        return item;
    }

    /** "Renewal pending" row under the gold card. */
    private View shortcut(LayoutInflater inflater, Card p) {
        View v = inflater.inflate(R.layout.item_myplans_shortcut, cardList, false);
        v.setBackground(card());
        int accent = c(R.color.fs_yellow);
        v.findViewById(R.id.iconBox).setBackground(round(alpha(accent, 0.16f), 14));
        tint(v.findViewById(R.id.iconImg), accent);
        tint(v.findViewById(R.id.chevron), c(R.color.fs_muted));
        ((TextView) v.findViewById(R.id.line1Text)).setText(getString(R.string.myplans_renewal_sub, p.title));
        v.setOnClickListener(x -> selectTab(TAB_PENDING));
        return v;
    }

    /** Pending request card + "Request details" button. */
    private View bindPending(View item, Card c) {
        int accent = c(R.color.fs_yellow), line = c(R.color.fs_line), text = c(R.color.fs_text),
                muted = c(R.color.fs_muted);
        item.findViewById(R.id.pendingCard).setBackground(card());
        pill(item.findViewById(R.id.statusPill), c.pill, accent);
        ((TextView) item.findViewById(R.id.line1Text)).setText(c.line1);
        ((TextView) item.findViewById(R.id.planText)).setText(c.title);
        setOrHide(item.findViewById(R.id.priceText), c.price);

        // Tracker: Submitted (done) -> Front desk review (current) -> Plan active (next)
        item.findViewById(R.id.stepLine1).setBackgroundColor(accent);
        item.findViewById(R.id.stepLine2).setBackgroundColor(line);
        item.findViewById(R.id.stepDot1).setBackground(oval(accent, accent));
        tint(item.findViewById(R.id.stepIcon1), DARK);
        item.findViewById(R.id.stepHalo2).setBackground(oval(alpha(accent, 0.18f), 0));
        item.findViewById(R.id.stepDot2).setBackground(oval(s1(), accent));
        tint(item.findViewById(R.id.stepIcon2), accent);
        item.findViewById(R.id.stepDot3).setBackground(oval(s2(), line));
        tint(item.findViewById(R.id.stepIcon3), muted);
        ((TextView) item.findViewById(R.id.stepLabel1)).setTextColor(text);
        ((TextView) item.findViewById(R.id.stepLabel2)).setTextColor(text);
        ((TextView) item.findViewById(R.id.stepLabel3)).setTextColor(muted);

        TextView note = item.findViewById(R.id.line2Text);
        note.setText(c.line2);
        note.setBackground(round(alpha(DARK, 0.35f), 14));

        ((TextView) item.findViewById(R.id.metaText)).setText(c.code);
        ImageView copy = item.findViewById(R.id.copyButton);
        copy.setBackground(round(s2(), 14));
        tint(copy, text);
        copy.setOnClickListener(v -> copy(c.code));
        item.findViewById(R.id.requestDetailsButton).setOnClickListener(v -> showDetails(c));
        return item;
    }

    /** Eyebrow heading + one card holding the rows. */
    private View section(LayoutInflater inflater, String title, List<Card> rows) {
        View s = inflater.inflate(R.layout.item_myplans_section, cardList, false);
        ((TextView) s.findViewById(R.id.sectionTitle)).setText(title);
        LinearLayout holder = s.findViewById(R.id.sectionCard);
        holder.setBackground(card());
        for (int i = 0; i < rows.size(); i++) {
            View row = inflater.inflate(R.layout.item_myplans_row, holder, false);
            bindRow(row, rows.get(i), i == 0);
            holder.addView(row);
        }
        return s;
    }

    private void bindRow(View row, Card c, boolean first) {
        int color = c(c.pillColor);
        row.findViewById(R.id.rowDivider).setVisibility(first ? View.GONE : View.VISIBLE);
        row.findViewById(R.id.iconBox).setBackground(round(alpha(color, 0.14f), 14));
        ImageView icon = row.findViewById(R.id.iconImg);
        icon.setImageResource(c.icon);
        tint(icon, color);
        ((TextView) row.findViewById(R.id.planText)).setText(c.title);
        setOrHide(row.findViewById(R.id.line1Text), c.line1);
        setOrHide(row.findViewById(R.id.line2Text), c.line2);
        setOrHide(row.findViewById(R.id.metaText), c.meta);
        setOrHide(row.findViewById(R.id.priceText), c.price);
        pill(row.findViewById(R.id.statusPill), c.pill, color);
        // Rows with a decline reason line up at the top, the others in the middle
        ((LinearLayout) row.findViewById(R.id.rowBody)).setGravity(c.line2 != null ? Gravity.TOP : Gravity.CENTER_VERTICAL);
    }

    // ------------------------------------------------------------------ Request details sheet

    private void showDetails(Card c) {
        View v = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_request_details, null, false);
        int accent = c(R.color.fs_yellow), line = c(R.color.fs_line), text = c(R.color.fs_text);

        GradientDrawable bg = new GradientDrawable();
        float r = dp(32);
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        bg.setColor(AppTheme.mix(s1(), c(R.color.fs_bg), 0.3f));
        bg.setStroke(dp(1), line);
        v.setBackground(bg);
        v.findViewById(R.id.sheetHandle).setBackground(round(line, 9));
        ((TextView) v.findViewById(R.id.sheetTitle)).setText(
                twoTone(getString(R.string.myplans_sheet_title_a), getString(R.string.myplans_sheet_title_b)));
        ImageView close = v.findViewById(R.id.closeButton);
        close.setBackground(round(s2(), 14));
        tint(close, text);

        v.findViewById(R.id.kvCard).setBackground(round(s1(), 22, line, 1));
        ((TextView) v.findViewById(R.id.kvPlan)).setText(c.title);
        boolean hasPrice = c.price != null;
        ((TextView) v.findViewById(R.id.kvAmount)).setText(hasPrice ? c.price : "");
        v.findViewById(R.id.kvAmountRow).setVisibility(hasPrice ? View.VISIBLE : View.GONE);
        v.findViewById(R.id.kvAmountLine).setVisibility(hasPrice ? View.VISIBLE : View.GONE);
        ((TextView) v.findViewById(R.id.kvSubmitted)).setText(c.submitted);
        pill(v.findViewById(R.id.kvStatus), c.pill, accent);
        ((TextView) v.findViewById(R.id.kvCode)).setText(c.code);
        tint(v.findViewById(R.id.kvCopyIcon), accent);
        v.findViewById(R.id.kvCodeRow).setOnClickListener(x -> copy(c.code));
        v.findViewById(R.id.callButton).setOnClickListener(x -> callFrontDesk());

        BottomSheetDialog d = new BottomSheetDialog(requireContext());
        d.setContentView(v);
        v.findViewById(R.id.closeButton).setOnClickListener(x -> d.dismiss());
        d.setOnShowListener(x -> {
            View sheet = d.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet == null) return;
            sheet.setBackgroundColor(Color.TRANSPARENT);          // our own rounded background shows instead
            BottomSheetBehavior<View> behavior = BottomSheetBehavior.from(sheet);
            behavior.setSkipCollapsed(true);
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        });
        AppSkin.show(d);
        if (d.getWindow() != null) d.getWindow().setDimAmount(0.72f);
    }

    private void callFrontDesk() {
        String phone = gym == null || gym.phone == null ? "" : gym.phone.replaceAll("[^0-9+]", "");
        try {
            startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + phone)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(requireContext(), R.string.myplans_no_dialer, Toast.LENGTH_SHORT).show();
        }
    }

    private void copy(String code) {
        if (code == null || code.isEmpty()) return;
        ClipboardManager cm = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(getString(R.string.myplans_request_id), code));
        Toast.makeText(requireContext(), R.string.myplans_copied, Toast.LENGTH_SHORT).show();
    }

    // ------------------------------------------------------------------ look helpers

    /** Theme colour for a design token. */
    private int c(@ColorRes int res) {
        return AppSkin.color(requireContext(), res);
    }

    /** Card surface. */
    private int s1() {
        return c(R.color.fs_surface);
    }

    /** Raised surface (icon buttons, inactive badges): the card colour lifted slightly toward the text colour. */
    private int s2() {
        return AppTheme.mix(s1(), c(R.color.fs_text), 0.06f);
    }

    /** Standard card: surface, 1dp line border, 22dp corners. */
    private GradientDrawable card() {
        return round(s1(), 22, c(R.color.fs_line), 1);
    }

    private GradientDrawable round(int fill, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private GradientDrawable round(int fill, float radiusDp, int stroke, float strokeDp) {
        GradientDrawable g = round(fill, radiusDp);
        g.setStroke(dp(strokeDp), stroke);
        return g;
    }

    /** Circle; a 2dp border when {@code stroke} is not 0. */
    private GradientDrawable oval(int fill, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(fill);
        if (stroke != 0) g.setStroke(dp(2), stroke);
        return g;
    }

    /** Pill: tinted background (16% of the colour), coloured text. */
    private void pill(TextView v, String text, int color) {
        v.setText(text);
        v.setTextColor(color);
        v.setBackground(round(alpha(color, 0.16f), 99));
    }

    private static int alpha(int color, float a) {
        return (color & 0x00FFFFFF) | (Math.round(a * 255) << 24);
    }

    private static void tint(View v, int color) {
        if (v instanceof ImageView) ImageViewCompat.setImageTintList((ImageView) v, ColorStateList.valueOf(color));
    }

    /** "MY " + accent "PLANS". */
    private CharSequence twoTone(String a, String b) {
        SpannableStringBuilder s = new SpannableStringBuilder(a.toUpperCase(Locale.ROOT)).append(' ');
        int start = s.length();
        s.append(b.toUpperCase(Locale.ROOT));
        s.setSpan(new ForegroundColorSpan(c(R.color.fs_yellow)), start, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }

    /** "Monthly Plan" -> "MONTHLY\nPLAN" (last word on its own line, like the design). */
    private static String stackedTitle(String title) {
        String t = title.trim().toUpperCase(Locale.ROOT);
        int cut = t.lastIndexOf(' ');
        return cut > 0 ? t.substring(0, cut) + "\n" + t.substring(cut + 1) : t;
    }

    // ------------------------------------------------------------------ helpers

    /** "Monthly" -> "Monthly Plan" (left as is when it already ends with "plan"). */
    private String planName(String name) {
        if (name == null || name.trim().isEmpty()) return getString(R.string.myplans_membership);
        String n = name.trim();
        return n.toLowerCase(Locale.ROOT).endsWith("plan") ? n : n + " Plan";
    }

    /** Share of the plan already used: from the approval day to the end of the expiry day (gym time zone). */
    private static float usedFraction(long startMs, String endYmd) {
        try {
            SimpleDateFormat f = fmt("yyyy-MM-dd");
            long start = f.parse(f.format(new Date(startMs))).getTime();
            long end = f.parse(endYmd).getTime() + 86400000L;
            if (end <= start) return -1f;
            return (System.currentTimeMillis() - start) / (float) (end - start);
        } catch (Exception e) {
            return -1f;
        }
    }

    private void showError(String message) {
        if (errorText == null) return;
        errorText.setText(message == null ? "" : message);
        errorText.setVisibility(message == null ? View.GONE : View.VISIBLE);
    }

    private static void setOrHide(View v, String text) {
        if (!(v instanceof TextView)) return;
        boolean has = text != null && !text.isEmpty();
        ((TextView) v).setText(has ? text : "");
        v.setVisibility(has ? View.VISIBLE : View.GONE);
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private static String peso(long amount) {
        return "₱" + NumberFormat.getIntegerInstance(Locale.US).format(amount);
    }

    private static SimpleDateFormat fmt(String pattern) {
        SimpleDateFormat f = new SimpleDateFormat(pattern, Locale.US);
        f.setTimeZone(TimeZone.getTimeZone(GYM_TZ));
        return f;
    }

    private static long ymdToMs(String ymd) {
        try {
            return fmt("yyyy-MM-dd").parse(ymd).getTime();
        } catch (Exception e) {
            return System.currentTimeMillis();
        }
    }

    /** "yyyy-MM-dd" -> "Nov 30, 2026". */
    private static String date(String ymd) {
        try {
            return fmt("MMM d, yyyy").format(fmt("yyyy-MM-dd").parse(ymd));
        } catch (Exception e) {
            return ymd;
        }
    }

    /** ms -> "Oct 27, 2026" in the gym time zone. */
    private static String date(long ms) {
        if (ms <= 0) return "-";
        return fmt("MMM d, yyyy").format(new Date(ms));
    }

    /** "Sep 15 – Oct 14, 2026" (year written once when both dates share it). */
    private static String range(long startMs, String endYmd) {
        Date start = new Date(startMs), end;
        try {
            end = fmt("yyyy-MM-dd").parse(endYmd);
        } catch (Exception e) {
            return date(startMs);
        }
        SimpleDateFormat y = fmt("yyyy");
        if (y.format(start).equals(y.format(end))) {
            return fmt("MMM d").format(start) + " – " + fmt("MMM d, yyyy").format(end);
        }
        return date(startMs) + " – " + fmt("MMM d, yyyy").format(end);
    }

    /** ms -> "September 2026" (gym time zone). */
    private static String month(long ms) {
        return fmt("MMMM yyyy").format(new Date(ms > 0 ? ms : System.currentTimeMillis()));
    }
}
