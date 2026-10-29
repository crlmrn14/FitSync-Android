package com.example.fitsync.ui.equipment;

import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.fitsync.R;
import com.example.fitsync.data.EquipmentRepository;
import com.example.fitsync.data.EquipmentRepository.Item;
import com.example.fitsync.ui.home.MemberMainActivity;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.List;

/**
 * One machine (App-Detail design): category and name, availability card (status, return date, the front desk's
 * notice), "Tell me when it's back" while it is out, About + muscles, and machines that are free right now instead.
 * Opened from the Equipment tab and from an equipment notification. Live.
 */
public class EquipmentDetailActivity extends AppCompatActivity {

    public static final String EXTRA_ID = "com.example.fitsync.equipment.ID";
    private static final int MAX_ALTERNATIVES = 4;

    public static Intent intent(Context context, String equipmentId) {
        return new Intent(context, EquipmentDetailActivity.class).putExtra(EXTRA_ID, equipmentId);
    }

    private final EquipmentRepository repository = new EquipmentRepository();
    private ListenerRegistration itemsListener, prefsListener;

    private String id;
    private List<Item> items = new ArrayList<>();
    private boolean loaded;
    private boolean alertsOn = true;
    private boolean saving;
    /** True while the code (not the member) sets the switch. */
    private boolean binding;

    private ImageView heroIcon, statusIcon;
    private TextView catText, nameText, statusTitle, statusWhen, statusNotice, statusUpdated;
    private TextView aboutTitle, aboutText, insteadTitle, followAlertsOff, stateText;
    private LinearLayout statusCard, insteadList;
    private View followRow;
    private SwitchMaterial followSwitch;
    private ChipGroup muscleChips;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_equipment_detail);
        id = getIntent().getStringExtra(EXTRA_ID);

        heroIcon = findViewById(R.id.eqHeroIcon);
        statusIcon = findViewById(R.id.eqStatusIcon);
        catText = findViewById(R.id.eqCatText);
        nameText = findViewById(R.id.eqNameText);
        statusCard = findViewById(R.id.eqStatusCard);
        statusTitle = findViewById(R.id.eqStatusTitle);
        statusWhen = findViewById(R.id.eqStatusWhen);
        statusNotice = findViewById(R.id.eqStatusNotice);
        statusUpdated = findViewById(R.id.eqStatusUpdated);
        followRow = findViewById(R.id.eqFollowRow);
        followSwitch = findViewById(R.id.eqFollowSwitch);
        followAlertsOff = findViewById(R.id.eqFollowAlertsOff);
        aboutTitle = findViewById(R.id.eqAboutTitle);
        aboutText = findViewById(R.id.eqAboutText);
        muscleChips = findViewById(R.id.eqMuscleChips);
        insteadTitle = findViewById(R.id.eqInsteadTitle);
        insteadList = findViewById(R.id.eqInsteadList);
        stateText = findViewById(R.id.eqDetailState);

        // Hero: soft radial glow, back button on a dark rounded square
        GradientDrawable glow = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{EquipmentUi.color(this, R.color.fs_surface2), EquipmentUi.color(this, R.color.fs_bg)});
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glow.setGradientRadius(EquipmentUi.dp(this, 260));
        glow.setGradientCenter(0.5f, 0.6f);
        findViewById(R.id.eqHero).setBackground(glow);
        ImageView back = findViewById(R.id.eqBackButton);
        back.setBackground(EquipmentUi.round((EquipmentUi.color(this, R.color.fs_bg) & 0x00FFFFFF) | 0xBF000000,
                EquipmentUi.dp(this, 12)));
        EquipmentUi.tint(back, EquipmentUi.color(this, R.color.fs_text));
        back.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        EquipmentUi.tint(findViewById(R.id.eqFollowIcon), EquipmentUi.color(this, R.color.fs_yellow));

        // Opened from a notification with no app behind it: go back to the app, not out of it
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (isTaskRoot()) {
                    startActivity(new Intent(EquipmentDetailActivity.this, MemberMainActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
                }
                finish();
            }
        });

        followSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (binding || saving) return;   // only the member's own changes
            Item item = find(id);
            if (item == null) return;
            saving = true;
            followSwitch.setEnabled(false);
            repository.setFollowing(item.id, checked, new EquipmentRepository.ResultCallback() {
                @Override
                public void onSuccess() {
                    saving = false;
                    followSwitch.setEnabled(true);
                    Toast.makeText(EquipmentDetailActivity.this,
                            checked ? R.string.eq_follow_on : R.string.eq_follow_off, Toast.LENGTH_SHORT).show();
                }

                @Override
                public void onError(String message) {
                    saving = false;
                    followSwitch.setEnabled(true);
                    binding = true;
                    followSwitch.setChecked(!checked);
                    binding = false;
                    Toast.makeText(EquipmentDetailActivity.this, message, Toast.LENGTH_LONG).show();
                }
            });
        });

        // A second equipment notification tapped while this screen is open: show that machine instead
        addOnNewIntentListener(intent -> {
            setIntent(intent);
            String next = intent.getStringExtra(EXTRA_ID);
            if (next != null) {
                id = next;
                render();
            }
        });

        render();
    }

    @Override
    protected void onStart() {
        super.onStart();
        itemsListener = repository.listenAll(new EquipmentRepository.ListCallback() {
            @Override
            public void onChanged(List<Item> list) {
                items = list;
                loaded = true;
                render();
            }

            @Override
            public void onError(String message) {
                loaded = true;
                stateText.setText(message);
                stateText.setVisibility(View.VISIBLE);
            }
        });
        prefsListener = repository.listenPrefs(new EquipmentRepository.PrefsCallback() {
            @Override
            public void onChanged(boolean equipmentAlerts, boolean equipmentAll) {
                alertsOn = equipmentAlerts;
                render();
            }

            @Override
            public void onError(String message) {
                // keep the default (alerts on); the switch itself still works
            }
        });
    }

    @Override
    protected void onStop() {
        if (itemsListener != null) itemsListener.remove();
        if (prefsListener != null) prefsListener.remove();
        itemsListener = null;
        prefsListener = null;
        super.onStop();
    }

    @Nullable
    private Item find(@Nullable String equipmentId) {
        if (equipmentId == null) return null;
        for (Item i : items) if (equipmentId.equals(i.id)) return i;
        return null;
    }

    private void render() {
        Item item = find(id);
        boolean missing = item == null;
        int content = missing ? View.GONE : View.VISIBLE;
        for (View v : new View[]{statusCard, aboutTitle, aboutText, muscleChips}) v.setVisibility(content);
        if (missing) {
            followRow.setVisibility(View.GONE);
            followAlertsOff.setVisibility(View.GONE);
            insteadTitle.setVisibility(View.GONE);
            insteadList.setVisibility(View.GONE);
            catText.setText("");
            nameText.setText("");
            heroIcon.setImageDrawable(null);
            stateText.setText(loaded ? R.string.eq_not_found : R.string.eq_loading);
            stateText.setVisibility(View.VISIBLE);
            return;
        }
        stateText.setVisibility(View.GONE);

        heroIcon.setImageResource(EquipmentUi.catIcon(item.cat));
        EquipmentUi.tint(heroIcon, EquipmentUi.color(this, R.color.fs_muted));
        catText.setText(EquipmentUi.catOne(item.cat));
        nameText.setText(item.name);
        setTitle(item.name);

        // ---- availability card
        int[] tones = EquipmentUi.statusCardColors(item.status);
        int accent = EquipmentUi.color(this, EquipmentUi.statusColor(item.status));
        GradientDrawable card = EquipmentUi.round(EquipmentUi.color(this, tones[0]), EquipmentUi.dp(this, 16));
        card.setStroke(Math.round(EquipmentUi.dp(this, 1)), EquipmentUi.color(this, tones[1]));
        statusCard.setBackground(card);
        statusIcon.setImageResource(EquipmentUi.statusIcon(item.status));
        EquipmentUi.tint(statusIcon, accent);
        statusTitle.setText(EquipmentUi.longLabel(item.status));
        statusTitle.setTextColor(accent);

        String when;
        String back = EquipmentUi.backLong(item.backAt);
        if (item.isAvailable()) {
            when = getString(R.string.eq_detail_ready);
        } else if (back.isEmpty()) {
            when = getString(R.string.eq_detail_no_date);
        } else if (EquipmentRepository.STATUS_REPAIRING.equals(item.status)) {
            when = getString(R.string.eq_detail_est, back);
        } else {
            when = getString(R.string.eq_detail_back, back);
        }
        statusWhen.setText(when);
        statusWhen.setTextColor(EquipmentUi.color(this, R.color.fs_text));
        statusNotice.setText(item.notice);
        statusNotice.setTextColor(EquipmentUi.color(this, tones[2]));
        statusNotice.setVisibility(item.notice.isEmpty() ? View.GONE : View.VISIBLE);
        String updated = EquipmentUi.updated(item.updatedAt);
        statusUpdated.setText(updated.isEmpty() ? "" : getString(R.string.eq_detail_updated, updated));
        statusUpdated.setTextColor(EquipmentUi.color(this, tones[3]));
        statusUpdated.setVisibility(updated.isEmpty() ? View.GONE : View.VISIBLE);

        // ---- tell me when it's back (the website clears followers once the machine is available)
        boolean out = !item.isAvailable();
        followRow.setVisibility(out ? View.VISIBLE : View.GONE);
        if (out && !saving) {
            boolean following = item.isFollowedBy(EquipmentRepository.currentUid());
            if (followSwitch.isChecked() != following) {
                binding = true;
                followSwitch.setChecked(following);
                binding = false;
            }
        }
        followAlertsOff.setVisibility(out && !alertsOn ? View.VISIBLE : View.GONE);

        // ---- about
        aboutText.setText(item.about);
        aboutText.setVisibility(item.about.isEmpty() ? View.GONE : View.VISIBLE);
        muscleChips.removeAllViews();
        for (String m : item.muscles) muscleChips.addView(muscleChip(m));
        muscleChips.setVisibility(item.muscles.isEmpty() ? View.GONE : View.VISIBLE);
        aboutTitle.setVisibility(item.about.isEmpty() && item.muscles.isEmpty() ? View.GONE : View.VISIBLE);

        // ---- free right now instead (only while this one is out)
        insteadList.removeAllViews();
        List<Item> alts = out ? alternatives(item) : new ArrayList<>();
        LayoutInflater inflater = LayoutInflater.from(this);
        for (int i = 0; i < alts.size(); i += 2) {
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.topMargin = Math.round(EquipmentUi.dp(this, 8));
            line.setLayoutParams(lp);
            line.addView(altTile(inflater, line, alts.get(i), false));
            if (i + 1 < alts.size()) {
                line.addView(altTile(inflater, line, alts.get(i + 1), true));
            } else {
                View spacer = new View(this);      // keep the single tile half-width, like the 2-column grid
                LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, 1, 1f);
                sp.setMarginStart(Math.round(EquipmentUi.dp(this, 8)));
                line.addView(spacer, sp);
            }
            insteadList.addView(line);
        }
        boolean hasAlts = !alts.isEmpty();
        insteadTitle.setVisibility(hasAlts ? View.VISIBLE : View.GONE);
        insteadList.setVisibility(hasAlts ? View.VISIBLE : View.GONE);
    }

    /** Available machines of the same category, those working the same muscles first. */
    private List<Item> alternatives(Item item) {
        List<Item> same = new ArrayList<>(), other = new ArrayList<>();
        for (Item i : items) {
            if (i.id.equals(item.id) || !i.isAvailable() || !i.cat.equals(item.cat)) continue;
            boolean shared = false;
            for (String m : i.muscles) shared |= item.muscles.contains(m);
            (shared ? same : other).add(i);
        }
        List<Item> out = new ArrayList<>(same);
        if (out.isEmpty()) out.addAll(other);   // nothing for the same muscles: any free machine of this kind
        return out.size() > MAX_ALTERNATIVES ? out.subList(0, MAX_ALTERNATIVES) : out;
    }

    private View altTile(LayoutInflater inflater, ViewGroup parent, Item alt, boolean second) {
        View tile = inflater.inflate(R.layout.item_equipment_alt, parent, false);
        ((TextView) tile.findViewById(R.id.eqAltName)).setText(alt.name);
        int green = EquipmentUi.color(this, R.color.fs_ok);
        tile.findViewById(R.id.eqAltDot).setBackground(EquipmentUi.dot(green));
        ((TextView) tile.findViewById(R.id.eqAltStatus)).setTextColor(green);
        if (second) {
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) tile.getLayoutParams();
            lp.setMarginStart(Math.round(EquipmentUi.dp(this, 8)));
            tile.setLayoutParams(lp);
        }
        tile.setOnClickListener(v -> {
            id = alt.id;          // show the alternative in place; Back returns to the list
            getIntent().putExtra(EXTRA_ID, alt.id);
            findViewById(R.id.eqDetailScroll).scrollTo(0, 0);
            render();
        });
        return tile;
    }

    private Chip muscleChip(String text) {
        Chip chip = new Chip(this);
        chip.setText(text);
        chip.setClickable(false);
        chip.setCheckable(false);
        chip.setEnsureMinTouchTargetSize(false);
        chip.setChipMinHeight(EquipmentUi.dp(this, 28));
        chip.setChipStrokeWidth(0f);
        chip.setChipBackgroundColor(android.content.res.ColorStateList.valueOf(
                EquipmentUi.color(this, R.color.fs_surface2)));
        chip.setTextColor(EquipmentUi.color(this, R.color.fs_text));
        chip.setTextSize(12);
        chip.setTypeface(androidx.core.content.res.ResourcesCompat.getFont(this, R.font.chivomono_semibold));
        chip.setChipCornerRadius(EquipmentUi.dp(this, 99));
        return chip;
    }
}
