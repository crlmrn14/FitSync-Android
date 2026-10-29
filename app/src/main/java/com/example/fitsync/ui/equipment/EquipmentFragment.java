package com.example.fitsync.ui.equipment;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;
import androidx.fragment.app.Fragment;

import com.example.fitsync.R;
import com.example.fitsync.data.EquipmentRepository;
import com.example.fitsync.data.EquipmentRepository.Item;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Equipment tab (App-Browse design): what is ready to use right now, a search box, category chips,
 * an "Out of action" card and one section per category. Live: a status change on the admin website
 * shows up right away. Tapping a machine opens EquipmentDetailActivity. Read-only.
 */
public class EquipmentFragment extends Fragment {

    private static final String STATE_CAT = "cat";
    private static final String STATE_QUERY = "query";

    private final EquipmentRepository repository = new EquipmentRepository();
    private ListenerRegistration listener;

    private TextView readyText, stateText;
    private EditText searchInput;
    private LinearLayout chipRow, outCard, outList, sectionList;

    private List<Item> items = new ArrayList<>();
    private boolean loaded;
    private String error;
    /** Selected category chip; "" = All. */
    private String cat = "";

    public EquipmentFragment() {
        super(R.layout.fragment_equipment);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        readyText = view.findViewById(R.id.eqReadyText);
        stateText = view.findViewById(R.id.eqStateText);
        searchInput = view.findViewById(R.id.eqSearchInput);
        chipRow = view.findViewById(R.id.eqChipRow);
        outCard = view.findViewById(R.id.eqOutCard);
        outList = view.findViewById(R.id.eqOutList);
        sectionList = view.findViewById(R.id.eqSectionList);
        EquipmentUi.tint(view.findViewById(R.id.eqSearchIcon), EquipmentUi.color(requireContext(), R.color.fs_muted));

        if (savedInstanceState != null) {
            cat = savedInstanceState.getString(STATE_CAT, "");
            searchInput.setText(savedInstanceState.getString(STATE_QUERY, ""));
        }
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                render();
            }
        });
        render();
    }

    @Override
    public void onStart() {
        super.onStart();
        listener = repository.listenAll(new EquipmentRepository.ListCallback() {
            @Override
            public void onChanged(List<Item> list) {
                items = list;
                loaded = true;
                error = null;
                render();
            }

            @Override
            public void onError(String message) {
                loaded = true;
                error = message;
                render();
            }
        });
    }

    @Override
    public void onStop() {
        if (listener != null) listener.remove();
        listener = null;
        super.onStop();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_CAT, cat);
        if (searchInput != null) outState.putString(STATE_QUERY, searchInput.getText().toString());
    }

    // ------------------------------------------------------------------ drawing

    private void render() {
        if (getView() == null) return;
        Context ctx = requireContext();

        // ---- "13 of 16 ready to use right now" (all equipment, not only the filtered list)
        int ready = 0;
        for (Item i : items) if (i.isAvailable()) ready++;
        if (loaded && error == null && !items.isEmpty()) {
            String count = getString(R.string.eq_ready_count, ready, items.size());
            SpannableStringBuilder line = new SpannableStringBuilder(count).append(getString(R.string.eq_ready_rest));
            line.setSpan(new ForegroundColorSpan(EquipmentUi.color(ctx, R.color.fs_ok)), 0, count.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            line.setSpan(new StyleSpan(Typeface.BOLD), 0, count.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            readyText.setText(line);
            readyText.setVisibility(View.VISIBLE);
        } else {
            readyText.setVisibility(View.GONE);
        }

        renderChips();

        // ---- filter: chip + search (name, description or muscles)
        String query = searchInput.getText().toString().trim().toLowerCase(Locale.ROOT);
        List<Item> shown = new ArrayList<>();
        for (Item i : items) {
            if (!cat.isEmpty() && !cat.equals(i.cat)) continue;
            if (!query.isEmpty() && !matches(i, query)) continue;
            shown.add(i);
        }

        // ---- out of action
        outList.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(ctx);
        for (Item i : shown) {
            if (i.isAvailable()) continue;
            View row = inflater.inflate(R.layout.item_equipment_out, outList, false);
            int c = EquipmentUi.color(ctx, EquipmentUi.statusColor(i.status));
            ImageView icon = row.findViewById(R.id.eqOutIcon);
            icon.setImageResource(EquipmentUi.statusIcon(i.status));
            EquipmentUi.tint(icon, c);
            ((TextView) row.findViewById(R.id.eqOutName)).setText(i.name);
            TextView st = row.findViewById(R.id.eqOutStatus);
            st.setText(EquipmentUi.shortLabel(i.status));
            st.setTextColor(c);
            row.setOnClickListener(v -> open(i));
            outList.addView(row);
        }
        outCard.setVisibility(outList.getChildCount() > 0 ? View.VISIBLE : View.GONE);

        // ---- sections
        sectionList.removeAllViews();
        for (String c : EquipmentRepository.CATEGORIES) {
            List<Item> inCat = new ArrayList<>();
            int readyInCat = 0;
            for (Item i : shown) {
                if (!c.equals(i.cat)) continue;
                inCat.add(i);
                if (i.isAvailable()) readyInCat++;
            }
            if (inCat.isEmpty()) continue;
            sectionList.addView(sectionHeader(getString(EquipmentUi.catLabel(c)),
                    getString(R.string.eq_section_ready, readyInCat, inCat.size())));
            for (Item i : inCat) sectionList.addView(row(inflater, i));
        }

        // ---- loading / error / empty
        String state = null;
        if (!loaded) state = getString(R.string.eq_loading);
        else if (error != null) state = error;
        else if (items.isEmpty()) state = getString(R.string.eq_empty);
        else if (shown.isEmpty()) state = getString(R.string.eq_no_match, searchInput.getText().toString().trim());
        stateText.setText(state == null ? "" : state);
        stateText.setVisibility(state == null ? View.GONE : View.VISIBLE);
    }

    private void renderChips() {
        Context ctx = requireContext();
        chipRow.removeAllViews();
        addChip(getString(R.string.eq_chip_all), "");
        for (String c : EquipmentRepository.CATEGORIES) {
            int n = 0;
            for (Item i : items) if (c.equals(i.cat)) n++;
            if (n == 0) continue;
            addChip(getString(R.string.eq_chip_count, getString(EquipmentUi.catLabel(c)), n), c);
        }
        if (!cat.isEmpty()) {   // the selected category disappeared: back to All
            boolean exists = false;
            for (Item i : items) exists |= cat.equals(i.cat);
            if (!exists && loaded) {
                cat = "";
                renderChips();
            }
        }
    }

    private void addChip(String label, String value) {
        Context ctx = requireContext();
        boolean on = cat.equals(value);
        TextView chip = new TextView(ctx);
        chip.setText(label);
        chip.setGravity(Gravity.CENTER);
        chip.setTextSize(13);
        chip.setTypeface(ResourcesCompat.getFont(ctx, R.font.chivomono_semibold));
        chip.setPadding(px(14), 0, px(14), 0);
        chip.setTextColor(EquipmentUi.color(ctx, on ? R.color.fs_ink : R.color.fs_text));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(px(99));
        if (on) {
            bg.setColor(EquipmentUi.color(ctx, R.color.fs_yellow));
        } else {
            bg.setColor(0x00000000);
            bg.setStroke(Math.round(EquipmentUi.dp(ctx, 1.5f)), EquipmentUi.color(ctx, R.color.fs_line));
        }
        chip.setBackground(bg);
        chip.setSelected(on);
        chip.setClickable(true);
        chip.setFocusable(true);
        chip.setOnClickListener(v -> {
            cat = value;
            render();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
        if (chipRow.getChildCount() > 0) lp.setMarginStart(px(8));
        chipRow.addView(chip, lp);
    }

    private View sectionHeader(String title, String count) {
        Context ctx = requireContext();
        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.BOTTOM);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(22);
        head.setLayoutParams(lp);

        TextView name = new TextView(ctx, null, 0, R.style.Eq_Section);
        name.setText(title);
        head.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView n = new TextView(ctx, null, 0, R.style.Eq_Sub);
        n.setText(count);
        head.addView(n, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return head;
    }

    private View row(LayoutInflater inflater, Item item) {
        Context ctx = requireContext();
        View row = inflater.inflate(R.layout.item_equipment_row, sectionList, false);
        boolean ok = item.isAvailable();

        row.findViewById(R.id.eqRowTile).setBackground(
                EquipmentUi.round(EquipmentUi.color(ctx, R.color.fs_surface2), EquipmentUi.dp(ctx, 12)));
        ImageView icon = row.findViewById(R.id.eqRowIcon);
        icon.setImageResource(EquipmentUi.catIcon(item.cat));
        // Accent icon when ready, dimmed when out of action
        int iconColor = EquipmentUi.color(ctx, ok ? R.color.fs_yellow : R.color.fs_muted);
        EquipmentUi.tint(icon, ok ? iconColor : (iconColor & 0x00FFFFFF) | 0x80000000);

        ((TextView) row.findViewById(R.id.eqRowName)).setText(item.name);
        TextView sub = row.findViewById(R.id.eqRowSub);
        String subText = EquipmentUi.rowSub(ctx, item);
        sub.setText(subText);
        sub.setVisibility(subText.isEmpty() ? View.GONE : View.VISIBLE);
        if (!ok) sub.setTextColor(EquipmentUi.color(ctx, EquipmentUi.statusColor(item.status)));

        int green = EquipmentUi.color(ctx, R.color.fs_ok);
        row.findViewById(R.id.eqRowAvailable).setVisibility(ok ? View.VISIBLE : View.GONE);
        row.findViewById(R.id.eqRowDot).setBackground(EquipmentUi.dot(green));
        ((TextView) row.findViewById(R.id.eqRowAvailableText)).setTextColor(green);
        ImageView chevron = row.findViewById(R.id.eqRowChevron);
        chevron.setVisibility(ok ? View.GONE : View.VISIBLE);
        EquipmentUi.tint(chevron, EquipmentUi.color(ctx, R.color.fs_muted));

        row.setContentDescription(item.name + ", " + getString(EquipmentUi.longLabel(item.status)));
        row.setOnClickListener(v -> open(item));
        return row;
    }

    private void open(Item item) {
        startActivity(EquipmentDetailActivity.intent(requireContext(), item.id));
    }

    private static boolean matches(Item i, String q) {
        if (i.name.toLowerCase(Locale.ROOT).contains(q)) return true;
        if (i.about.toLowerCase(Locale.ROOT).contains(q)) return true;
        for (String m : i.muscles) if (m.toLowerCase(Locale.ROOT).contains(q)) return true;
        return false;
    }

    private int px(float dp) {
        return Math.round(EquipmentUi.dp(requireContext(), dp));
    }
}
