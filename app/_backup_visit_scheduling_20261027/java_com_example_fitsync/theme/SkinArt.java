package com.example.fitsync.theme;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;

import androidx.annotation.NonNull;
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
            case "bg_upcoming":
                return withStartBar(t.card, t.acc, px(d, 6));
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
            // ----- visit scheduling redesign (res/drawable/bg_vs_*.xml) -----
            case "bg_vs_card":
                return round(t.card, px(d, 1), t.line, px(d, 16));
            case "bg_vs_hour":
                return round(t.card, px(d, 1), t.line, px(d, 12));
            case "bg_vs_band":
                return round(raised(t), 0, 0, px(d, 12));
            case "bg_vs_track":
                return round(raised(t), 0, 0, px(d, 9));
            case "bg_vs_grab":
                return round(t.line, 0, 0, px(d, 9));
            case "bg_vs_sheet": {
                GradientDrawable g = round(t.card, 0, 0, 0);
                float r = px(d, 24);
                g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
                return g;
            }
            case "bg_vs_day": {
                StateListDrawable s = new StateListDrawable();
                s.addState(new int[]{android.R.attr.state_selected}, round(t.acc, px(d, 1), t.acc, px(d, 14)));
                s.addState(new int[]{}, round(t.card, px(d, 1), t.line, px(d, 14)));
                return s;
            }
            case "bg_vs_dot": {
                StateListDrawable s = new StateListDrawable();
                s.addState(new int[]{android.R.attr.state_selected}, dot(t.onAcc));
                s.addState(new int[]{}, dot(t.acc));
                return s;
            }
            case "bg_tape_home":
                return new Tape(t.acc, t.btnt, px(d, 350), px(d, 66), 350, 66);
            default:
                return null;
        }
    }

    /** Hazard tape for an ImageView (res/drawable/bg_tape.xml, 800 x 66). */
    static Drawable tape(Context ctx, AppTheme t) {
        float d = ctx.getResources().getDisplayMetrics().density;
        return new Tape(t.acc, t.btnt, px(d, 800), px(d, 66), 800, 66);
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

    /** Rectangle with rounded corners (visit scheduling cards, tiles, bars). */
    static GradientDrawable round(int fill, int strokePx, int stroke, int radiusPx) {
        GradientDrawable g = rect(fill, strokePx, stroke);
        g.setCornerRadius(radiusPx);
        return g;
    }

    private static GradientDrawable dot(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        return g;
    }

    /** A surface a little lighter than the card (the wheel band and the empty part of fill bars). */
    private static int raised(AppTheme t) {
        float a = 0.08f;
        return Color.argb(255,
                Math.round(Color.red(t.card) + (Color.red(t.txt) - Color.red(t.card)) * a),
                Math.round(Color.green(t.card) + (Color.green(t.txt) - Color.green(t.card)) * a),
                Math.round(Color.blue(t.card) + (Color.blue(t.txt) - Color.blue(t.card)) * a));
    }

    private static Drawable withStartBar(int fill, int bar, int widthPx) {
        LayerDrawable l = new LayerDrawable(new Drawable[]{rect(fill, 0, 0), rect(bar, 0, 0)});
        l.setLayerGravity(1, Gravity.START);
        l.setLayerWidth(1, widthPx);
        return l;
    }

    /** Yellow tape with dark diagonal stripes, drawn like the vector in res/drawable/bg_tape.xml. */
    private static final class Tape extends Drawable {
        private final Paint base = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stripe = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int w, h;
        private final float vw, vh;
        private final Path path = new Path();

        Tape(int baseColor, int stripeColor, int w, int h, float vw, float vh) {
            base.setColor(baseColor);
            stripe.setColor(stripeColor);
            this.w = w;
            this.h = h;
            this.vw = vw;
            this.vh = vh;
        }

        @Override
        public void draw(@NonNull Canvas c) {
            android.graphics.Rect b = getBounds();
            c.save();
            c.translate(b.left, b.top);
            c.scale(b.width() / vw, b.height() / vh);
            c.drawRect(0, 0, vw, vh, base);
            for (float x0 = -66; x0 < vw; x0 += 34) {
                path.reset();
                path.moveTo(x0, vh);
                path.lineTo(x0 + 66, 0);
                path.lineTo(x0 + 83, 0);
                path.lineTo(x0 + 17, vh);
                path.close();
                c.drawPath(path, stripe);
            }
            c.restore();
        }

        @Override public int getIntrinsicWidth() { return w; }
        @Override public int getIntrinsicHeight() { return h; }
        @Override public void setAlpha(int alpha) { base.setAlpha(alpha); stripe.setAlpha(alpha); }
        @Override public void setColorFilter(@Nullable ColorFilter cf) { base.setColorFilter(cf); stripe.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }
}
