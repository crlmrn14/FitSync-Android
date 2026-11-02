package com.example.fitsync.ui.home;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.ColorRes;

import com.example.fitsync.theme.AppSkin;

/**
 * Rounded backgrounds for the Home dashboard, built in code so they follow the admin theme
 * (colours come from AppSkin.color) and keep the radii of the dashboard design.
 */
public final class HomeShapes {

    private HomeShapes() { }

    public static float dp(Context c, float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }

    public static int px(Context c, float v) {
        return Math.round(dp(c, v));
    }

    /** Design token, themed. */
    public static int token(Context c, @ColorRes int res) {
        return AppSkin.color(c, res);
    }

    /** Same colour with a new alpha (0..1). */
    public static int alpha(int color, float a) {
        int al = Math.max(0, Math.min(255, Math.round(255 * a)));
        return (color & 0x00FFFFFF) | (al << 24);
    }

    /** Mix of two colours: t = 0 gives a, t = 1 gives b (alpha is taken from b). */
    public static int blend(int a, int b, float t) {
        float s = 1f - t;
        return Color.argb(Color.alpha(b),
                Math.round(Color.red(a) * s + Color.red(b) * t),
                Math.round(Color.green(a) * s + Color.green(b) * t),
                Math.round(Color.blue(a) * s + Color.blue(b) * t));
    }

    public static GradientDrawable round(Context c, int fill, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(dp(c, radiusDp));
        d.setColor(fill);
        return d;
    }

    public static GradientDrawable round(Context c, int fill, float radiusDp, float strokeDp, int stroke) {
        GradientDrawable d = round(c, fill, radiusDp);
        d.setStroke(Math.max(1, px(c, strokeDp)), stroke);
        return d;
    }

    public static GradientDrawable oval(int fill) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(fill);
        return d;
    }

    /**
     * Card of the dashboard: surface colour, rounded corners, clips its children (photo / map), and a 1dp line
     * border drawn on top of them, as in the design.
     */
    public static void card(View v, float radiusDp) {
        Context c = v.getContext();
        v.setBackground(round(c, token(c, com.example.fitsync.R.color.fs_surface), radiusDp));
        v.setForeground(round(c, Color.TRANSPARENT, radiusDp, 1, token(c, com.example.fitsync.R.color.fs_line)));
        v.setClipToOutline(true);
    }

    /**
     * Shrinks a one-line text until it fits its own width (never below minSp), so a long word never runs
     * into the view next to it. Sizes are in dp, like the display type of the design. Call after the view has
     * been laid out (use post()).
     */
    public static void fitWidth(TextView tv, float maxDp, float minDp) {
        fitTo(tv, tv.getWidth() - tv.getPaddingLeft() - tv.getPaddingRight(), maxDp, minDp);
    }

    /** Like fitWidth, for a wrap_content text: shrinks it until it is no wider than roomPx. */
    public static void fitTo(TextView tv, int roomPx, float maxDp, float minDp) {
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, maxDp);
        if (roomPx <= 0) return;
        float size = maxDp;
        while (size > minDp && shownWidth(tv) > roomPx) {
            size -= 1f;
            tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, size);
        }
    }

    /** Width of the text as drawn (after ALL CAPS), letter spacing included. */
    public static float shownWidth(TextView tv) {
        CharSequence text = tv.getText();
        if (TextUtils.isEmpty(text)) return 0;
        CharSequence shown = tv.getTransformationMethod() != null
                ? tv.getTransformationMethod().getTransformation(text, tv) : text;
        return tv.getPaint().measureText(shown == null ? text.toString() : shown.toString());
    }
}
