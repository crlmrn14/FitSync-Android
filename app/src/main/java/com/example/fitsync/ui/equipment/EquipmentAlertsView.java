package com.example.fitsync.ui.equipment;

import android.content.Context;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.annotation.Nullable;

import com.example.fitsync.R;
import com.example.fitsync.data.EquipmentRepository;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.google.firebase.firestore.ListenerRegistration;

/**
 * The two equipment switches in the notification settings dialog (dialog_notification_settings.xml):
 *   Equipment alerts        users/{uid}.notifPrefs.equipmentAlerts  (missing = on; off = no equipment notifications)
 *   Every equipment change  users/{uid}.notifPrefs.equipmentAll     (missing = off; on = every machine, not only followed)
 * Self-contained: it loads and saves its own switches, so the settings screen needs no code for it.
 * "Every equipment change" only works while Equipment alerts is on (the website checks both), so it is
 * greyed out when alerts are off.
 */
public class EquipmentAlertsView extends LinearLayout {

    private final EquipmentRepository repository = new EquipmentRepository();
    private ListenerRegistration listener;
    private SwitchMaterial alertsSwitch, allSwitch;
    private boolean binding;
    private boolean loaded;

    public EquipmentAlertsView(Context context) {
        this(context, null);
    }

    public EquipmentAlertsView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setOrientation(VERTICAL);
        LayoutInflater.from(context).inflate(R.layout.view_equipment_alerts, this, true);
        alertsSwitch = findViewById(R.id.eqPrefAlertsSwitch);
        allSwitch = findViewById(R.id.eqPrefAllSwitch);
        alertsSwitch.setOnCheckedChangeListener((b, on) -> save(b, EquipmentRepository.PREF_EQUIPMENT_ALERTS, on));
        allSwitch.setOnCheckedChangeListener((b, on) -> save(b, EquipmentRepository.PREF_EQUIPMENT_ALL, on));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (isInEditMode()) return;
        listener = repository.listenPrefs(new EquipmentRepository.PrefsCallback() {
            @Override
            public void onChanged(boolean equipmentAlerts, boolean equipmentAll) {
                loaded = true;
                binding = true;
                alertsSwitch.setChecked(equipmentAlerts);
                allSwitch.setChecked(equipmentAll);
                binding = false;
                alertsSwitch.setEnabled(true);
                allSwitch.setEnabled(equipmentAlerts);
            }

            @Override
            public void onError(String message) {
                Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
            }
        });
    }

    @Override
    protected void onDetachedFromWindow() {
        if (listener != null) listener.remove();
        listener = null;
        super.onDetachedFromWindow();
    }

    private void save(CompoundButton button, String key, boolean on) {
        if (binding || !loaded) return;
        if (button == alertsSwitch) allSwitch.setEnabled(on);
        button.setEnabled(false);
        repository.savePref(key, on, new EquipmentRepository.ResultCallback() {
            @Override
            public void onSuccess() {
                button.setEnabled(button != allSwitch || alertsSwitch.isChecked());
            }

            @Override
            public void onError(String message) {
                binding = true;
                button.setChecked(!on);
                binding = false;
                button.setEnabled(button != allSwitch || alertsSwitch.isChecked());
                if (button == alertsSwitch) allSwitch.setEnabled(!on);
                Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
            }
        });
    }
}
