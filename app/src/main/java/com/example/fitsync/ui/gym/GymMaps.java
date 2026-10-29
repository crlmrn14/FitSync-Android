package com.example.fitsync.ui.gym;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import androidx.annotation.Nullable;

import com.example.fitsync.R;
import com.example.fitsync.data.model.GymInfo;

import java.util.Locale;

/** Google Maps links for the gym (Home carousel, map card). Uses only the location saved in settings/gymInfo. */
public final class GymMaps {

    /** Gym location supplied by the owner; used until its address / coordinates are added to Firestore. */
    static final String GYM_LOCATION_MAP_URL = "https://maps.app.goo.gl/VCg6RHMkP836gxxe7";
    private static final String GOOGLE_MAPS_PACKAGE = "com.google.android.apps.maps";

    private GymMaps() { }

    /** True when there is something to open (coordinates, an address, or the owner's map link). */
    static boolean canOpen(GymInfo info) {
        return info.hasCoordinates() || !info.address.isEmpty() || !GYM_LOCATION_MAP_URL.isEmpty();
    }

    /** The embeddable map for the preview, or null when the gym has no coordinates or address yet. */
    @Nullable
    static String embedUrl(GymInfo info) {
        String query;
        if (info.hasCoordinates()) {
            query = String.format(Locale.US, "%.6f,%.6f", info.latitude, info.longitude);
        } else if (!info.address.isEmpty()) {
            query = info.address;
        } else {
            return null;
        }
        return "https://maps.google.com/maps?q=" + Uri.encode(query) + "&z=16&hl=en&output=embed";
    }

    /** Opens the gym in the Google Maps app; falls back to any maps app, then to the browser. */
    static void open(Context context, GymInfo info, String label) {
        Uri geo;
        Uri web;
        if (info.hasCoordinates()) {
            String point = String.format(Locale.US, "%.6f,%.6f", info.latitude, info.longitude);
            geo = Uri.parse("geo:" + point + "?q=" + point + "(" + Uri.encode(label) + ")");
            web = Uri.parse("https://www.google.com/maps/search/?api=1&query=" + point);
        } else if (!info.address.isEmpty()) {
            geo = Uri.parse("geo:0,0?q=" + Uri.encode(info.address));
            web = Uri.parse("https://www.google.com/maps/search/?api=1&query=" + Uri.encode(info.address));
        } else if (!GYM_LOCATION_MAP_URL.isEmpty()) {
            geo = Uri.parse(GYM_LOCATION_MAP_URL);
            web = geo;
        } else {
            return;
        }
        Intent googleMaps = new Intent(Intent.ACTION_VIEW, geo).setPackage(GOOGLE_MAPS_PACKAGE);
        if (tryStart(context, googleMaps)) return;
        if (tryStart(context, new Intent(Intent.ACTION_VIEW, geo))) return;
        if (tryStart(context, new Intent(Intent.ACTION_VIEW, web))) return;
        Toast.makeText(context, R.string.gym_no_map_app, Toast.LENGTH_SHORT).show();
    }

    /** Opens the phone app with the gym's number. */
    static void dial(Context context, String phone) {
        if (phone == null || phone.isEmpty()) return;
        if (!tryStart(context, new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(phone))))) {
            Toast.makeText(context, R.string.gym_no_dialer, Toast.LENGTH_SHORT).show();
        }
    }

    private static boolean tryStart(Context context, Intent intent) {
        try {
            context.startActivity(intent);
            return true;
        } catch (ActivityNotFoundException e) {
            return false;
        }
    }
}
