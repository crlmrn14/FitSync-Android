package com.example.fitsync.theme;

import android.graphics.Color;

import com.google.firebase.firestore.DocumentSnapshot;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * The member-app theme published by the admin website (Firestore document settings/appTheme).
 * Immutable. {@link #on} == false means "keep the app's built-in look".
 */
public final class AppTheme {

    public final boolean on;
    public final long version;
    public final String name;
    public final int page, card, btn, btnt, sec, acc, txt;
    public final String bg;        // color | gradient | stripes | image
    public final String gal;       // built-in picture key when bg = image, else ""
    public final boolean hasImage; // an uploaded picture is saved on this phone (skin_bg.jpg)
    public final int dim;          // 0..85
    public final int shape;        // button corner radius in dp (4, 10, 99 = pill)
    public final boolean outline;  // primary buttons drawn as outlines

    // derived
    public final int muted, line, onAcc;

    private AppTheme(boolean on, long version, String name, int page, int card, int btn, int btnt, int sec,
                     int acc, int txt, String bg, String gal, boolean hasImage, int dim, int shape,
                     boolean outline) {
        this.on = on;
        this.version = version;
        this.name = name;
        this.page = page;
        this.card = card;
        this.btn = btn;
        this.btnt = btnt;
        this.sec = sec;
        this.acc = acc;
        this.txt = txt;
        this.bg = bg;
        this.gal = gal;
        this.hasImage = hasImage;
        this.dim = dim;
        this.shape = shape;
        this.outline = outline;
        this.muted = mix(page, txt, 0.62f);
        this.line = mix(card, txt, 0.16f);
        this.onAcc = luminance(acc) > 0.4 ? 0xFF0A0A0A : 0xFFFFFFFF;
    }

    public static AppTheme off() {
        return new AppTheme(false, 0, "FitSync", 0, 0, 0, 0, 0, 0, 0, "color", "", false, 50, 10, false);
    }

    /** Reads the Firestore document. Anything missing or invalid falls back to a safe value. */
    public static AppTheme fromDoc(DocumentSnapshot d, boolean hasImage) {
        boolean on = Boolean.TRUE.equals(d.getBoolean("on"));
        if (!on) return off();
        Long v = d.getLong("v");
        Long dim = d.getLong("dim");
        Long shape = d.getLong("shape");
        String bg = str(d.getString("bg"), "color");
        String gal = str(d.getString("gal"), "");
        if ("image".equals(bg) && !hasImage && gal.isEmpty()) bg = "color";   // picture not available: use the page colour
        return new AppTheme(true, v == null ? 0 : v, str(d.getString("name"), "Theme"),
                color(d.getString("page"), 0xFF121212), color(d.getString("card"), 0xFF1C1C1C),
                color(d.getString("btn"), 0xFFFFE600), color(d.getString("btnt"), 0xFF0A0A0A),
                color(d.getString("sec"), 0xFFD8141B), color(d.getString("acc"), 0xFFFFE600),
                color(d.getString("txt"), 0xFFFFFFFF), bg, gal, hasImage,
                dim == null ? 50 : (int) Math.max(0, Math.min(85, dim)),
                shape == null ? 10 : (int) Math.max(0, Math.min(99, shape)),
                "outline".equals(d.getString("fill")));
    }

    /* ---------- cache on the phone (so the right look shows at once, before the network answers) ---------- */

    public String toJson() {
        try {
            return new JSONObject()
                    .put("on", on).put("v", version).put("name", name)
                    .put("page", page).put("card", card).put("btn", btn).put("btnt", btnt)
                    .put("sec", sec).put("acc", acc).put("txt", txt)
                    .put("bg", bg).put("gal", gal).put("img", hasImage)
                    .put("dim", dim).put("shape", shape).put("outline", outline)
                    .toString();
        } catch (JSONException e) {
            return "{}";
        }
    }

    public static AppTheme fromJson(String json) {
        if (json == null || json.isEmpty()) return off();
        try {
            JSONObject o = new JSONObject(json);
            if (!o.optBoolean("on", false)) return off();
            return new AppTheme(true, o.optLong("v"), o.optString("name", "Theme"),
                    o.optInt("page"), o.optInt("card"), o.optInt("btn"), o.optInt("btnt"),
                    o.optInt("sec"), o.optInt("acc"), o.optInt("txt"),
                    o.optString("bg", "color"), o.optString("gal", ""), o.optBoolean("img", false),
                    o.optInt("dim", 50), o.optInt("shape", 10), o.optBoolean("outline", false));
        } catch (JSONException e) {
            return off();
        }
    }

    /* ---------- helpers ---------- */

    private static String str(String s, String fallback) {
        return s == null || s.isEmpty() ? fallback : s;
    }

    private static int color(String s, int fallback) {
        if (s == null) return fallback;
        try {
            return Color.parseColor(s) | 0xFF000000;
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }

    public static int mix(int a, int b, float t) {
        int r = Math.round(Color.red(a) * (1 - t) + Color.red(b) * t);
        int g = Math.round(Color.green(a) * (1 - t) + Color.green(b) * t);
        int bl = Math.round(Color.blue(a) * (1 - t) + Color.blue(b) * t);
        return Color.rgb(r, g, bl);
    }

    public static double luminance(int c) {
        double[] v = {Color.red(c) / 255.0, Color.green(c) / 255.0, Color.blue(c) / 255.0};
        for (int i = 0; i < 3; i++) v[i] = v[i] <= 0.03928 ? v[i] / 12.92 : Math.pow((v[i] + 0.055) / 1.055, 2.4);
        return 0.2126 * v[0] + 0.7152 * v[1] + 0.0722 * v[2];
    }
}
