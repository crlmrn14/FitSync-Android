package com.example.fitsync.theme;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;

import androidx.annotation.Nullable;

/**
 * Themed copies of the app's drawable XML files (res/drawable/bg_*.xml), built in code from the current
 * {@link AppTheme}. Layout views opt in with android:tag="skin:&lt;drawable name&gt;".
 */
final class SkinArt {

    private SkinArt() {}

    /** The themed version of a bg_* drawable, or null when the name is not one of ours. */
    @Nullable
    static Drawable background(Context ctx, AppTheme t, String name) {
        float d = ctx.getResources().getDisplayMetrics().density;
        switch (name) {
            case "bg_fs_card":
            case "bg_ticket":
                return rect(t.card, px(d, 1), t.line);
            case "bg_dialog":
                return rect(t.card, px(d, 1.5f), t.line);
            case "bg_fs_card_selected":
                return rect(t.card, px(d, 2), t.acc);
            case "bg_field": {
                StateListDrawable s = new StateListDrawable();
                s.addState(new int[]{android.R.attr.state_focused}, rect(t.card, px(d, 1.5f), t.acc));
                s.addState(new int[]{}, rect(t.card, px(d, 1.5f), t.line));
                return s;
            }
            case "bg_mode_tab": {
                StateListDrawable s = new StateListDrawable();
                s.addState(new int[]{android.R.attr.state_selected}, rect(t.acc, px(d, 1.5f), t.acc));
                s.addState(new int[]{}, rect(t.card, px(d, 1.5f), t.line));
                return s;
            }
            case "bg_sticker":
                return rect(t.sec, 0, 0);
            case "bg_dot_red": {
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                g.setColor(t.sec);
                return g;
            }
            case "bg_notch": {
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                g.setColor(t.page);
                g.setSize(px(d, 16), px(d, 16));
                return g;
            }
            case "bg_stamp":
                return rect(Color.TRANSPARENT, px(d, 1.5f), t.acc);
            case "bg_stamp_red":
                return rect(Color.TRANSPARENT, px(d, 1.5f), t.sec);
            case "bg_qr_locked":
                return withStartBar(t.card, t.sec, px(d, 6));
            case "bg_note": {
                LayerDrawable l = new LayerDrawable(new Drawable[]{rect(t.acc, 0, 0)});
                l.setLayerGravity(0, Gravity.START);
                l.setLayerWidth(0, px(d, 6));
                return l;
            }
            case "bg_pass_card": {
                LayerDrawable l = new LayerDrawable(new Drawable[]{rect(t.sec, 0, 0), rect(t.acc, 0, 0)});
                l.setLayerInset(0, px(d, 8), px(d, 8), 0, 0);
                l.setLayerInset(1, 0, 0, px(d, 8), px(d, 8));
                return l;
            }
            case "bg_logo_plate": {
                LayerDrawable l = new LayerDrawable(new Drawable[]{rect(t.sec, 0, 0), rect(t.page, 0, 0)});
                l.setLayerInset(0, px(d, 10), px(d, 10), 0, 0);
                l.setLayerInset(1, 0, 0, px(d, 10), px(d, 10));
                return l;
            }
            case "bg_scan_fab": {
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                g.setColor(t.btn);
                return new RippleDrawable(ColorStateList.valueOf(t.btnt), g, null);
            }
            // Shared raised card used by membership and notification screens.
            case "bg_vs_card":
                return round(t.card, px(d, 1), t.line, px(d, 16));
            default:
                return null;
        }
    }

    /** Solid themed banner for the sign-up action. */
    static Drawable tape(Context ctx, AppTheme t) {
        float d = ctx.getResources().getDisplayMetrics().density;
        return rect(t.acc, 0, 0);
    }

    /** Bottom bar: card colour with a hairline on top (bg_nav_bar). */
    static Drawable navBar(Context ctx, AppTheme t) {
        float d = ctx.getResources().getDisplayMetrics().density;
        LayerDrawable l = new LayerDrawable(new Drawable[]{rect(t.card, 0, 0), rect(t.line, 0, 0)});
        l.setLayerGravity(1, Gravity.TOP);
        l.setLayerHeight(1, Math.max(1, px(d, 1)));
        return l;
    }

    /** Selected bottom-bar item: a 4dp accent bar on top (bg_nav_item). */
    static Drawable navItem(Context ctx, AppTheme t) {
        float d = ctx.getResources().getDisplayMetrics().density;
        LayerDrawable bar = new LayerDrawable(new Drawable[]{rect(t.acc, 0, 0)});
        bar.setLayerGravity(0, Gravity.TOP);
        bar.setLayerHeight(0, px(d, 4));
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_checked}, bar);
        s.addState(new int[]{}, rect(Color.TRANSPARENT, 0, 0));
        return s;
    }

    /* ---------- small builders ---------- */

    static int px(float density, float dp) {
        return Math.round(dp * density);
    }

    static GradientDrawable rect(int fill, int strokePx, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(fill);
        if (strokePx > 0) g.setStroke(strokePx, stroke);
        return g;
    }

    /** Rectangle with rounded corners for shared app surfaces. */
    static GradientDrawable round(int fill, int strokePx, int stroke, int radiusPx) {
        GradientDrawable g = rect(fill, strokePx, stroke);
        g.setCornerRadius(radiusPx);
        return g;
    }

    private static Drawable withStartBar(int fill, int bar, int widthPx) {
        LayerDrawable l = new LayerDrawable(new Drawable[]{rect(fill, 0, 0), rect(bar, 0, 0)});
        l.setLayerGravity(1, Gravity.START);
        l.setLayerWidth(1, widthPx);
        return l;
    }

}
