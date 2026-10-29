package com.example.fitsync.ui.equipment;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.widget.ImageView;

import androidx.core.widget.ImageViewCompat;

import com.example.fitsync.R;
import com.example.fitsync.data.EquipmentRepository;
import com.example.fitsync.data.EquipmentRepository.Item;
import com.example.fitsync.theme.AppSkin;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** Labels, colours, icons and dates shared by the Equipment tab and the details screen. */
final class EquipmentUi {

    /** The website saves backAt in the gym's time zone (config.php 'timezone'). */
    private static final String GYM_TZ = "Asia/Manila";

    private EquipmentUi() { }

    // ------------------------------------------------------------------ status

    static int statusColor(String status) {
        switch (status) {
            case EquipmentRepository.STATUS_MAINTENANCE: return R.color.eq_amber;
            case EquipmentRepository.STATUS_REPAIRING: return R.color.eq_info;
            case EquipmentRepository.STATUS_UNAVAILABLE: return R.color.eq_bad;
            default: return R.color.fs_ok;
        }
    }

    /** Detail card: {background, border, body text, small text}. */
    static int[] statusCardColors(String status) {
        switch (status) {
            case EquipmentRepository.STATUS_MAINTENANCE:
                return new int[]{R.color.eq_amber_bg, R.color.eq_amber_line, R.color.eq_amber_text, R.color.eq_amber_sub};
            case EquipmentRepository.STATUS_REPAIRING:
                return new int[]{R.color.eq_info_bg, R.color.eq_info_line, R.color.eq_info_text, R.color.eq_info_text};
            case EquipmentRepository.STATUS_UNAVAILABLE:
                return new int[]{R.color.eq_bad_bg, R.color.eq_bad_line, R.color.eq_bad_text, R.color.eq_bad_text};
            default:
                return new int[]{R.color.eq_ok_bg, R.color.eq_ok_line, R.color.eq_ok_text, R.color.eq_ok_text};
        }
    }

    static int statusIcon(String status) {
        switch (status) {
            case EquipmentRepository.STATUS_MAINTENANCE: return R.drawable.ic_eq_maintenance;
            case EquipmentRepository.STATUS_REPAIRING: return R.drawable.ic_eq_repairing;
            case EquipmentRepository.STATUS_UNAVAILABLE: return R.drawable.ic_eq_unavailable;
            default: return R.drawable.ic_eq_check;
        }
    }

    /** "Maintenance", "Repairing", "Not available", "Available". */
    static int shortLabel(String status) {
        switch (status) {
            case EquipmentRepository.STATUS_MAINTENANCE: return R.string.eq_st_maintenance;
            case EquipmentRepository.STATUS_REPAIRING: return R.string.eq_st_repairing;
            case EquipmentRepository.STATUS_UNAVAILABLE: return R.string.eq_st_unavailable;
            default: return R.string.eq_st_available;
        }
    }

    /** "Under maintenance", "Being repaired", "Not available", "Available". */
    static int longLabel(String status) {
        switch (status) {
            case EquipmentRepository.STATUS_MAINTENANCE: return R.string.eq_st_long_maintenance;
            case EquipmentRepository.STATUS_REPAIRING: return R.string.eq_st_long_repairing;
            case EquipmentRepository.STATUS_UNAVAILABLE: return R.string.eq_st_long_unavailable;
            default: return R.string.eq_st_long_available;
        }
    }

    // ------------------------------------------------------------------ category

    static int catIcon(String cat) {
        switch (cat) {
            case EquipmentRepository.CAT_CARDIO: return R.drawable.ic_eq_cardio;
            case EquipmentRepository.CAT_FREE: return R.drawable.ic_eq_free;
            default: return R.drawable.ic_eq_machine;
        }
    }

    /** Section / chip label: "Cardio", "Strength machines", "Free weights". */
    static int catLabel(String cat) {
        switch (cat) {
            case EquipmentRepository.CAT_CARDIO: return R.string.eq_cat_cardio;
            case EquipmentRepository.CAT_FREE: return R.string.eq_cat_free;
            default: return R.string.eq_cat_machine;
        }
    }

    /** Detail eyebrow for one item: "Cardio", "Strength machine", "Free weights". */
    static int catOne(String cat) {
        switch (cat) {
            case EquipmentRepository.CAT_CARDIO: return R.string.eq_cat_one_cardio;
            case EquipmentRepository.CAT_FREE: return R.string.eq_cat_one_free;
            default: return R.string.eq_cat_one_machine;
        }
    }

    // ------------------------------------------------------------------ text

    /** Second line of a row: "2 units" / "Quads \u00B7 Glutes" when available, "Maintenance \u00B7 back Oct 29" when out. */
    static String rowSub(Context ctx, Item item) {
        if (item.isAvailable()) {
            if (item.units > 1) return ctx.getResources().getQuantityString(R.plurals.eq_units, item.units, item.units);
            if (!item.muscles.isEmpty()) {
                return item.muscles.size() > 1 ? item.muscles.get(0) + " \u00B7 " + item.muscles.get(1) : item.muscles.get(0);
            }
            return "";
        }
        String label = ctx.getString(shortLabel(item.status));
        String when = backShort(item.backAt);
        if (when.isEmpty() || EquipmentRepository.STATUS_UNAVAILABLE.equals(item.status)) return label;
        return EquipmentRepository.STATUS_REPAIRING.equals(item.status)
                ? ctx.getString(R.string.eq_row_est, label, when)
                : ctx.getString(R.string.eq_row_back, label, when);
    }

    /** "Oct 29" (website eq_back_text short form, without the hour). "" when there is no date. */
    static String backShort(String backAt) {
        Date d = parseBack(backAt);
        return d == null ? "" : format("MMM d", d);
    }

    /** "Thu, Oct 29 \u00B7 about 2:00 PM", or "Thu, Oct 29" when no time was given. "" when there is no date. */
    static String backLong(String backAt) {
        Date d = parseBack(backAt);
        if (d == null) return "";
        String day = format("EEE, MMM d", d);
        return backAt.trim().length() > 10 ? day + " \u00B7 about " + format("h:mm a", d) : day;
    }

    /** "Oct 27, 9:10 AM" in the gym time zone. */
    static String updated(long ms) {
        return ms <= 0 ? "" : format("MMM d, h:mm a", new Date(ms));
    }

    private static Date parseBack(String backAt) {
        String s = backAt == null ? "" : backAt.trim();
        if (s.isEmpty()) return null;
        String pattern = s.length() > 10 ? "yyyy-MM-dd HH:mm" : "yyyy-MM-dd";
        try {
            SimpleDateFormat f = new SimpleDateFormat(pattern, Locale.US);
            f.setTimeZone(TimeZone.getTimeZone(GYM_TZ));
            f.setLenient(false);
            return f.parse(s.length() > 16 ? s.substring(0, 16) : s);
        } catch (Exception e) {
            return null;
        }
    }

    private static String format(String pattern, Date d) {
        SimpleDateFormat f = new SimpleDateFormat(pattern, Locale.US);
        f.setTimeZone(TimeZone.getTimeZone(GYM_TZ));
        return f.format(d);
    }

    // ------------------------------------------------------------------ drawing helpers

    /** Theme colour of a design token (the admin website's Appearance theme, when one is on). */
    static int color(Context ctx, int res) {
        return AppSkin.color(ctx, res);
    }

    static void tint(ImageView view, int color) {
        ImageViewCompat.setImageTintList(view, ColorStateList.valueOf(color));
    }

    static GradientDrawable round(int fill, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(radiusPx);
        return d;
    }

    static GradientDrawable dot(int fill) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(fill);
        return d;
    }

    static float dp(Context ctx, float v) {
        return v * ctx.getResources().getDisplayMetrics().density;
    }
}
