package com.example.fitsync.theme;

import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.InsetDrawable;
import android.os.Bundle;
import android.util.Base64;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.ColorRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.core.widget.ImageViewCompat;

import com.example.fitsync.R;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.progressindicator.CircularProgressIndicator;
import com.google.android.material.shape.MaterialShapeDrawable;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.firestore.FirebaseFirestore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Member-app theme engine (the app side of admin website > Appearance > Member app).
 *
 * The website publishes ONE small public document, settings/appTheme. This class
 *  - keeps a live listener on it and a copy on the phone, so the right look shows at once on start;
 *  - recolours every screen with that theme (colours, buttons, background, status bar);
 *  - re-creates the open screen the moment the admin applies a different theme.
 *
 * When the document says "on = false" (the default FitSync look) nothing is touched and the app looks exactly as
 * designed in the XML files.
 *
 * How the recolouring works: the layouts keep their original colours (res/values/colors.xml). After a screen is
 * inflated, each view's original colour is swapped for the theme's matching colour (see {@link #map}). Drawables that
 * are made of several colours are rebuilt in code ({@link SkinArt}); layouts opt in with android:tag="skin:NAME".
 */
public final class AppSkin {

    private static final String TAG = "FitSyncSkin";
    private static final String PREFS = "fs_skin";

    // The original design colours (RGB only).
    private static final int BG = 0x050507, INK = 0x0D0E12, SURFACE = 0x171920, LINE = 0x2B2E39,
            TEXT = 0xF4F1E8, MUTED = 0x9A9CA6, YELLOW = 0xFFD60A, RED = 0xE8322B;

    // Screens that must not be rebuilt under the user's hands (camera / payment); they pick the theme up next time.
    private static final Set<String> NO_LIVE_RECREATE = new HashSet<>(Arrays.asList(
            "FaceScanLoginActivity", "MockPaymentActivity", "AttendanceActivity"));

    private static AppTheme theme = AppTheme.off();
    private static int version = 0;
    private static Application app;
    private static SharedPreferences prefs;
    private static WeakReference<Activity> resumed = new WeakReference<>(null);
    private static final WeakHashMap<Activity, Integer> applied = new WeakHashMap<>();

    private AppSkin() {}

    /* =====================================================================
     * Start-up
     * ===================================================================== */

    /** Call once from Application.onCreate. */
    public static void init(Application application) {
        app = application;
        prefs = application.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        theme = AppTheme.fromJson(prefs.getString("theme", ""));
        if (theme.on && theme.hasImage && !new File(application.getFilesDir(), SkinBackground.IMAGE_FILE).isFile()) {
            theme = AppTheme.off();   // picture file is gone: wait for the next update instead of showing a wrong look
        }
        application.registerActivityLifecycleCallbacks(new Lifecycle());
        listen();
    }

    public static boolean isActive() {
        return theme.on;
    }

    /** The colour for a design token, themed. Use instead of ContextCompat.getColor(ctx, R.color.fs_*). */
    public static int color(Context ctx, @ColorRes int res) {
        return map(ContextCompat.getColor(ctx, res));
    }

    /** setBackgroundResource that keeps the theme: use for backgrounds that change while the screen is open. */
    public static void setBackground(View v, @androidx.annotation.DrawableRes int res) {
        v.setBackgroundResource(res);
        if (!theme.on) return;
        try {
            skinNamed(v, v.getResources().getResourceEntryName(res));
        } catch (RuntimeException e) {
            Log.w(TAG, "background not themed", e);
        }
    }

    /** Swaps an original design colour for the theme's colour. Any other colour is returned unchanged. */
    public static int map(int c) {
        if (!theme.on) return c;
        int to;
        switch (c & 0xFFFFFF) {
            case BG: to = theme.page; break;
            case INK: to = theme.onAcc; break;
            case SURFACE: to = theme.card; break;
            case LINE: to = theme.line; break;
            case TEXT: to = theme.txt; break;
            case MUTED: to = theme.muted; break;
            case YELLOW: to = theme.acc; break;
            case RED: to = theme.sec; break;
            default: return c;
        }
        return (c & 0xFF000000) | (to & 0x00FFFFFF);
    }

    /* =====================================================================
     * Live document
     * ===================================================================== */

    private static void listen() {
        FirebaseFirestore.getInstance().collection("settings").document("appTheme")
                .addSnapshotListener((doc, error) -> {
                    if (error != null) {                           // offline / not allowed: keep the last known look
                        Log.w(TAG, "appTheme listener failed: " + error.getMessage());
                        return;
                    }
                    if (doc == null) return;
                    AppTheme next;
                    if (!doc.exists()) {
                        next = AppTheme.off();
                    } else {
                        boolean hasImage = false;
                        if ("image".equals(doc.getString("bg"))) {
                            hasImage = saveImage(doc.getString("img"), doc.getLong("v"));
                        }
                        next = AppTheme.fromDoc(doc, hasImage);
                    }
                    update(next);
                });
    }

    /** Saves the uploaded picture (data URL in the document) as a file. True when a picture is available. */
    private static boolean saveImage(@Nullable String dataUrl, @Nullable Long v) {
        File f = new File(app.getFilesDir(), SkinBackground.IMAGE_FILE);
        if (dataUrl == null || dataUrl.isEmpty()) return false;       // built-in picture or none
        long stamp = v == null ? 0 : v;
        if (f.isFile() && prefs.getLong("img_v", -1) == stamp) return true;
        int comma = dataUrl.indexOf(',');
        if (comma < 0) return f.isFile();
        try {
            byte[] bytes = Base64.decode(dataUrl.substring(comma + 1), Base64.DEFAULT);
            try (FileOutputStream out = new FileOutputStream(f)) {
                out.write(bytes);
            }
            prefs.edit().putLong("img_v", stamp).apply();
            return true;
        } catch (IllegalArgumentException | IOException e) {
            Log.w(TAG, "could not save the theme picture", e);
            return f.isFile();
        }
    }

    private static void update(AppTheme next) {
        if (next.toJson().equals(theme.toJson())) return;
        theme = next;
        version++;
        prefs.edit().putString("theme", next.toJson()).apply();
        Activity cur = resumed.get();
        if (cur != null) recreateIfStale(cur);
    }

    private static void recreateIfStale(Activity a) {
        Integer v = applied.get(a);
        if (v == null || v == version || a.isFinishing() || a.isDestroyed()) return;
        if (NO_LIVE_RECREATE.contains(a.getClass().getSimpleName())) return;
        a.recreate();
    }

    /* =====================================================================
     * Screens
     * ===================================================================== */

    private static final class Lifecycle implements Application.ActivityLifecycleCallbacks {
        @Override public void onActivityStarted(@NonNull Activity a) {
            applied.put(a, version);
            if (theme.on) skinActivity(a);
        }
        @Override public void onActivityResumed(@NonNull Activity a) {
            resumed = new WeakReference<>(a);
            recreateIfStale(a);
        }
        @Override public void onActivityPaused(@NonNull Activity a) {
            if (resumed.get() == a) resumed = new WeakReference<>(null);
        }
        @Override public void onActivityCreated(@NonNull Activity a, @Nullable Bundle b) {}
        @Override public void onActivityStopped(@NonNull Activity a) {}
        @Override public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle b) {}
        @Override public void onActivityDestroyed(@NonNull Activity a) {}
    }

    private static void skinActivity(Activity a) {
        Window w = a.getWindow();
        w.setBackgroundDrawable(new SkinBackground(a, theme));
        w.setStatusBarColor(theme.page);
        w.setNavigationBarColor(theme.page);
        boolean light = AppTheme.luminance(theme.page) > 0.5;
        WindowInsetsControllerCompat c = WindowCompat.getInsetsController(w, w.getDecorView());
        if (c != null) {
            c.setAppearanceLightStatusBars(light);
            c.setAppearanceLightNavigationBars(light);
        }
        apply(w.getDecorView());
    }

    /** Shows a dialog in the theme's colours (dialogs are separate windows, so they need their own pass). */
    public static void show(Dialog d) {
        d.show();
        if (!theme.on) return;
        try {
            Window w = d.getWindow();
            if (w == null) return;
            Drawable bg = w.getDecorView().getBackground();
            if (bg instanceof InsetDrawable) {                      // a plain dialog card (not a custom one)
                Drawable inner = ((InsetDrawable) bg).getDrawable();
                if (inner instanceof MaterialShapeDrawable) {
                    ((MaterialShapeDrawable) inner).setFillColor(ColorStateList.valueOf(theme.card));
                } else {
                    int inset = Math.round(16 * app.getResources().getDisplayMetrics().density);
                    w.setBackgroundDrawable(new InsetDrawable(SkinArt.rect(theme.card, 0, 0), inset));
                }
            }
            apply(w.getDecorView());
            View msg = d.findViewById(android.R.id.message);
            if (msg instanceof TextView) ((TextView) msg).setTextColor(theme.txt);
            View title = d.findViewById(androidx.appcompat.R.id.alertTitle);
            if (title instanceof TextView) ((TextView) title).setTextColor(theme.txt);
        } catch (RuntimeException e) {
            Log.w(TAG, "dialog not themed", e);
        }
    }

    /* =====================================================================
     * The view walk
     * ===================================================================== */

    private static final ViewGroup.OnHierarchyChangeListener GROW = new ViewGroup.OnHierarchyChangeListener() {
        @Override public void onChildViewAdded(View parent, View child) {
            if (theme.on) walk(child);          // rows, list items and fragments that appear later
        }
        @Override public void onChildViewRemoved(View parent, View child) {}
    };

    /** Themes a view and everything below it, now and whenever more views are added. Safe to call twice. */
    public static void apply(@Nullable View root) {
        if (root != null && theme.on) walk(root);
    }

    private static void walk(View v) {
        if (v.getTag(R.id.fs_skinned) == null) {
            v.setTag(R.id.fs_skinned, Boolean.TRUE);
            try {
                skinOne(v);
            } catch (RuntimeException e) {
                Log.w(TAG, "view not themed: " + v.getClass().getSimpleName(), e);
            }
        }
        if (v instanceof BottomNavigationView) return;   // the bar colours its own items
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            g.setOnHierarchyChangeListener(GROW);
            for (int i = 0; i < g.getChildCount(); i++) walk(g.getChildAt(i));
        }
    }

    private static void skinOne(View v) {
        String key = skinKey(v);
        boolean handled = key != null && skinNamed(v, key);
        if (!handled) skinBackgroundColor(v);

        if (v instanceof TextView) skinText((TextView) v);
        if (v instanceof ProgressBar) {
            ProgressBar p = (ProgressBar) v;
            if (p.getIndeterminateTintList() != null) p.setIndeterminateTintList(mapCsl(p.getIndeterminateTintList()));
        }
        if (v instanceof CircularProgressIndicator) {
            CircularProgressIndicator ind = (CircularProgressIndicator) v;
            int[] cols = ind.getIndicatorColor();
            int[] mapped = new int[cols.length];
            for (int i = 0; i < cols.length; i++) mapped[i] = map(cols[i]);
            ind.setIndicatorColor(mapped);
            ind.setTrackColor(map(ind.getTrackColor()));
        }
        if (v instanceof MaterialButton) skinButton((MaterialButton) v);
        if (v instanceof TextInputLayout) skinField((TextInputLayout) v, key);
        if (v instanceof BottomNavigationView) skinNav((BottomNavigationView) v);
        if (v instanceof SwitchMaterial) skinSwitch((SwitchMaterial) v);
    }

    @Nullable
    private static String skinKey(View v) {
        Object t = v.getTag();
        if (t instanceof String && ((String) t).startsWith("skin:")) return ((String) t).substring(5);
        return null;
    }

    /** Views tagged skin:NAME get a themed copy of that drawable (see SkinArt). True when something was set. */
    private static boolean skinNamed(View v, String key) {
        Context ctx = v.getContext();
        if (v instanceof ImageView && key.equals("bg_tape")) {
            ((ImageView) v).setImageDrawable(SkinArt.tape(ctx, theme));
            return true;
        }
        if (v instanceof ImageView && (key.equals("bg_barcode") || key.startsWith("ic_"))) {
            int c = key.equals("ic_bell") ? theme.txt : key.equals("ic_scan") ? theme.btnt : theme.onAcc;
            ImageViewCompat.setImageTintList((ImageView) v, ColorStateList.valueOf(c));
            return true;
        }
        if (key.equals("bg_login_header") || key.equals("bg_dash_v")) {     // one-colour vectors: tint them
            ViewCompat.setBackgroundTintList(v, ColorStateList.valueOf(key.equals("bg_dash_v") ? theme.line : theme.acc));
            return true;
        }
        Drawable d = SkinArt.background(ctx, theme, key);
        if (d != null) {
            v.setBackground(d);
            if (v instanceof ImageView && key.equals("bg_scan_fab")) {          // the scan icon sits on the button colour
                ImageViewCompat.setImageTintList((ImageView) v, ColorStateList.valueOf(theme.btnt));
            }
            return true;
        }
        return false;
    }

    /** A plain colour used as a background (android:background="@color/fs_*"). */
    private static void skinBackgroundColor(View v) {
        Drawable b = v.getBackground();
        if (!(b instanceof ColorDrawable)) return;
        int c = ((ColorDrawable) b).getColor();
        int rgb = c & 0xFFFFFF;
        if (rgb == BG) {
            // The page itself is drawn once, as the window background. Full-screen layers show it through;
            // smaller bars keep a solid page colour so content scrolling under them stays hidden.
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            boolean full = lp != null && lp.width == ViewGroup.LayoutParams.MATCH_PARENT
                    && lp.height == ViewGroup.LayoutParams.MATCH_PARENT;
            v.setBackgroundColor(full && !"color".equals(theme.bg) ? Color.TRANSPARENT : theme.page);
        } else if (rgb == INK) {
            v.setBackgroundColor(theme.page);                  // dark footer bars
        } else {
            int m = map(c);
            if (m != c) v.setBackgroundColor(m);
        }
    }

    private static void skinText(TextView tv) {
        ColorStateList c = tv.getTextColors();
        if (c != null) tv.setTextColor(mapCsl(c));
        ColorStateList h = tv.getHintTextColors();
        if (h != null) tv.setHintTextColor(mapCsl(h));
    }

    private static void skinButton(MaterialButton b) {
        ColorStateList tint = b.getBackgroundTintList();
        boolean primary = tint != null && (sample(tint, ENABLED) & 0xFFFFFF) == YELLOW;
        if (primary) {
            if (theme.outline) {
                b.setBackgroundTintList(ColorStateList.valueOf(Color.TRANSPARENT));
                b.setStrokeColor(states(theme.line, theme.btn, theme.btn, theme.btn));
                b.setStrokeWidth(Math.round(2 * b.getResources().getDisplayMetrics().density));
                b.setTextColor(states(theme.muted, theme.btn, theme.btn, theme.btn));
            } else {
                b.setBackgroundTintList(states(theme.line, theme.btn, theme.btn, theme.btn));
                b.setTextColor(states(theme.muted, theme.btnt, theme.btnt, theme.btnt));
            }
            b.setRippleColor(ColorStateList.valueOf(theme.outline ? theme.btn : theme.btnt));
        } else {
            if (tint != null) b.setBackgroundTintList(mapCsl(tint));
            ColorStateList stroke = b.getStrokeColor();
            if (stroke != null) b.setStrokeColor(mapCsl(stroke));
            ColorStateList ripple = b.getRippleColor();
            if (ripple != null) b.setRippleColor(mapCsl(ripple));
        }
        ColorStateList icon = b.getIconTint();
        if (icon != null) b.setIconTint(primary && !theme.outline ? ColorStateList.valueOf(theme.btnt) : mapCsl(icon));
        b.setCornerRadius(Math.round(theme.shape * b.getResources().getDisplayMetrics().density));
    }

    /** Text fields. The two field styles are told apart by android:tag in styles (skin:til / skin:til_edit). */
    private static void skinField(TextInputLayout f, @Nullable String key) {
        boolean edit = "til_edit".equals(key);
        f.setBoxBackgroundColor(theme.card);
        f.setBoxStrokeColorStateList(edit
                ? states(theme.line, theme.acc, theme.acc, theme.acc)
                : states(theme.line, theme.line, theme.line, theme.acc));
        f.setHintTextColor(ColorStateList.valueOf(theme.acc));
        f.setDefaultHintTextColor(ColorStateList.valueOf(theme.muted));
        f.setErrorTextColor(ColorStateList.valueOf(theme.sec));
        f.setEndIconTintList(ColorStateList.valueOf(theme.acc));
        f.setPlaceholderTextColor(ColorStateList.valueOf(theme.muted));
    }

    private static void skinNav(BottomNavigationView n) {
        Context ctx = n.getContext();
        n.setBackground(SkinArt.navBar(ctx, theme));
        n.setItemBackground(SkinArt.navItem(ctx, theme));
        ColorStateList item = new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}}, new int[]{theme.acc, theme.muted});
        n.setItemIconTintList(item);
        n.setItemTextColor(item);
    }

    private static void skinSwitch(SwitchMaterial s) {
        int[][] st = {{android.R.attr.state_checked}, {}};
        s.setThumbTintList(new ColorStateList(st, new int[]{theme.acc, theme.muted}));
        s.setTrackTintList(new ColorStateList(st, new int[]{AppTheme.mix(theme.page, theme.acc, 0.5f), theme.line}));
    }

    /* =====================================================================
     * Colour state lists
     * ===================================================================== */

    private static final int[] ENABLED = {android.R.attr.state_enabled};

    /** disabled, normal, selected/checked, focused. */
    private static ColorStateList states(int disabled, int normal, int selected, int focused) {
        return new ColorStateList(new int[][]{
                {-android.R.attr.state_enabled},
                {android.R.attr.state_checked},
                {android.R.attr.state_selected},
                {android.R.attr.state_focused},
                {}
        }, new int[]{disabled, selected, selected, focused, normal});
    }

    private static int sample(ColorStateList l, int[] state) {
        return l.getColorForState(state, l.getDefaultColor());
    }

    /**
     * The same state list with every original design colour replaced by the theme colour. The app's lists only use
     * the enabled / selected / checked / focused states, so those are read back one by one and rebuilt.
     */
    private static ColorStateList mapCsl(ColorStateList l) {
        if (!l.isStateful()) return ColorStateList.valueOf(map(l.getDefaultColor()));
        int[][] specs = {
                {-android.R.attr.state_enabled},
                {android.R.attr.state_checked},
                {android.R.attr.state_selected},
                {android.R.attr.state_focused},
                {}
        };
        int[] colors = {
                map(sample(l, new int[]{})),
                map(sample(l, new int[]{android.R.attr.state_enabled, android.R.attr.state_checked})),
                map(sample(l, new int[]{android.R.attr.state_enabled, android.R.attr.state_selected})),
                map(sample(l, new int[]{android.R.attr.state_enabled, android.R.attr.state_focused})),
                map(sample(l, ENABLED))
        };
        return new ColorStateList(specs, colors);
    }
}
