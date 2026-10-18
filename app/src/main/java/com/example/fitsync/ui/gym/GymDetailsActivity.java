package com.example.fitsync.ui.gym;

import android.content.ActivityNotFoundException;
import com.example.fitsync.theme.AppSkin;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.example.fitsync.R;
import com.example.fitsync.data.model.GymInfo;
import com.example.fitsync.ui.membership.MembershipPurchaseActivity;
import com.example.fitsync.util.ImageLoader;
import com.google.android.material.button.MaterialButton;

import java.util.List;
import java.util.Locale;

/**
 * Gym Details. All content except the two default opening-hours lines comes from Firestore
 * (settings/gymInfo). Anything missing shows a clearly labelled placeholder, never invented data.
 */
public class GymDetailsActivity extends AppCompatActivity {

    private GymViewModel viewModel;
    private GymInfo current = new GymInfo();

    private TextView gymNameText;
    private LinearLayout photosContainer;
    private View photosScroll;
    private TextView photosEmptyText;
    private TextView hoursWeekdaysText;
    private TextView hoursWeekendText;
    private TextView phoneText;
    private TextView equipmentText;
    private TextView amenitiesText;
    private TextView coachesText;
    private TextView addressText;
    private MaterialButton openMapButton;
    private TextView mapMissingText;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_gym_details);

        gymNameText = findViewById(R.id.gymNameText);
        photosContainer = findViewById(R.id.photosContainer);
        photosScroll = findViewById(R.id.photosScroll);
        photosEmptyText = findViewById(R.id.photosEmptyText);
        hoursWeekdaysText = findViewById(R.id.hoursWeekdaysText);
        hoursWeekendText = findViewById(R.id.hoursWeekendText);
        phoneText = findViewById(R.id.phoneText);
        equipmentText = findViewById(R.id.equipmentText);
        amenitiesText = findViewById(R.id.amenitiesText);
        coachesText = findViewById(R.id.coachesText);
        addressText = findViewById(R.id.addressText);
        openMapButton = findViewById(R.id.openMapButton);
        mapMissingText = findViewById(R.id.mapMissingText);

        findViewById(R.id.backButton).setOnClickListener(v -> finish());
        // Same purchase flow as the Home carousel
        findViewById(R.id.purchaseButton).setOnClickListener(v ->
                startActivity(MembershipPurchaseActivity.intent(this, null)));
        openMapButton.setOnClickListener(v -> openMap());
        phoneText.setOnClickListener(v -> dial());

        viewModel = new ViewModelProvider(this).get(GymViewModel.class);
        viewModel.getInfo().observe(this, info -> {
            current = info;
            render(info);
        });
        viewModel.getError().observe(this, message -> {
            if (message != null) Toast.makeText(this, R.string.gym_load_error, Toast.LENGTH_LONG).show();
        });
        render(current);   // defaults until Firestore answers
    }

    private void render(GymInfo info) {
        gymNameText.setText(info.name.isEmpty() ? getString(R.string.gym_card_title) : info.name);

        // Opening hours: Firestore value if set, otherwise the example values from the task
        hoursWeekdaysText.setText(getString(R.string.gym_hours_weekdays) + ": "
                + (info.hoursWeekdays.isEmpty() ? getString(R.string.gym_default_weekdays) : info.hoursWeekdays));
        hoursWeekendText.setText(getString(R.string.gym_hours_weekend) + ": "
                + (info.hoursWeekend.isEmpty() ? getString(R.string.gym_default_weekend) : info.hoursWeekend));

        boolean hasPhone = !info.phone.isEmpty();
        phoneText.setText(hasPhone ? info.phone : getString(R.string.gym_contact_missing));
        phoneText.setClickable(hasPhone);
        phoneText.setTextColor(AppSkin.color(this, hasPhone ? R.color.fs_yellow : R.color.fs_muted));

        setList(equipmentText, info.equipment, R.string.gym_equipment_missing);
        setList(amenitiesText, info.amenities, R.string.gym_amenities_missing);
        setList(coachesText, info.coaches, R.string.gym_coaches_missing);

        boolean hasAddress = !info.address.isEmpty();
        addressText.setText(hasAddress ? info.address : getString(R.string.gym_address_missing));
        addressText.setTextColor(AppSkin.color(this, hasAddress ? R.color.fs_text : R.color.fs_muted));
        boolean canMap = info.hasCoordinates() || hasAddress;
        openMapButton.setVisibility(canMap ? View.VISIBLE : View.GONE);
        mapMissingText.setVisibility(canMap ? View.GONE : View.VISIBLE);

        photosContainer.removeAllViews();
        boolean hasPhotos = !info.photos.isEmpty();
        photosScroll.setVisibility(hasPhotos ? View.VISIBLE : View.GONE);
        photosEmptyText.setVisibility(hasPhotos ? View.GONE : View.VISIBLE);
        LayoutInflater inflater = LayoutInflater.from(this);
        for (String url : info.photos) {
            ImageView image = (ImageView) inflater.inflate(R.layout.item_gym_photo, photosContainer, false);
            photosContainer.addView(image);
            ImageLoader.load(image, url);
        }
    }

    private void setList(TextView view, List<String> items, int missingRes) {
        boolean has = !items.isEmpty();
        StringBuilder text = new StringBuilder();
        for (String item : items) {
            if (text.length() > 0) text.append('\n');
            text.append("• ").append(item);
        }
        view.setText(has ? text.toString() : getString(missingRes));
        view.setTextColor(AppSkin.color(this, has ? R.color.fs_text : R.color.fs_muted));
    }

    private void dial() {
        if (current.phone.isEmpty()) return;
        try {
            startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(current.phone))));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.gym_no_dialer, Toast.LENGTH_SHORT).show();
        }
    }

    /** Opens a maps app with the saved coordinates (or the address text). Falls back to the browser. */
    private void openMap() {
        String label = current.name.isEmpty() ? getString(R.string.gym_card_title) : current.name;
        Uri geo;
        Uri web;
        if (current.hasCoordinates()) {
            String point = String.format(Locale.US, "%.6f,%.6f", current.latitude, current.longitude);
            geo = Uri.parse("geo:" + point + "?q=" + point + "(" + Uri.encode(label) + ")");
            web = Uri.parse("https://www.google.com/maps/search/?api=1&query=" + point);
        } else if (!current.address.isEmpty()) {
            geo = Uri.parse("geo:0,0?q=" + Uri.encode(current.address));
            web = Uri.parse("https://www.google.com/maps/search/?api=1&query=" + Uri.encode(current.address));
        } else {
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, geo));
        } catch (ActivityNotFoundException e) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, web));
            } catch (ActivityNotFoundException e2) {
                Toast.makeText(this, R.string.gym_no_map_app, Toast.LENGTH_SHORT).show();
            }
        }
    }
}
