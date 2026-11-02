package com.example.fitsync.ui.home;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.Nullable;

import com.example.fitsync.R;
import com.example.fitsync.data.model.Occupancy;

/**
 * Segmented occupancy meter of the dashboard design: Low (green, 50%) | Moderate (yellow, 30%) | Crowded (red, 20%).
 * The segment of the current level is solid, the others faded; a white marker sits at the current percent.
 * The split follows Occupancy.LOW_BELOW / CROWDED_FROM, the same thresholds the level name uses.
 */
public class OccupancyMeter extends View {

    private final Paint seg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint marker = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outline = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float barH, gap, radius, markW, markH, ring;
    private final int ok, yellow, red;
    private float percent;
    private Occupancy.Level level = Occupancy.Level.LOW;
    @Nullable private ValueAnimator anim;

    public OccupancyMeter(Context context) {
        this(context, null);
    }

    public OccupancyMeter(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        barH = HomeShapes.dp(context, 6);
        gap = HomeShapes.dp(context, 3);
        radius = HomeShapes.dp(context, 3);
        markW = HomeShapes.dp(context, 3);
        markH = HomeShapes.dp(context, 14);
        ring = HomeShapes.dp(context, 2);
        ok = HomeShapes.token(context, R.color.fs_ok);
        yellow = HomeShapes.token(context, R.color.fs_yellow);
        red = HomeShapes.token(context, R.color.fs_red);
        marker.setColor(HomeShapes.token(context, R.color.fs_text));
        outline.setColor(HomeShapes.token(context, R.color.fs_surface));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);   // the ring already says "8 of 40 ... Low"
    }

    public void set(int pct, Occupancy.Level lvl, boolean animate) {
        level = lvl;
        float to = Math.max(0, Math.min(100, pct));
        if (anim != null) anim.cancel();
        if (!animate || !isLaidOut()) {
            percent = to;
            invalidate();
            return;
        }
        anim = ValueAnimator.ofFloat(percent, to).setDuration(800);
        anim.setInterpolator(new DecelerateInterpolator(2f));
        anim.addUpdateListener(a -> {
            percent = (float) a.getAnimatedValue();
            invalidate();
        });
        anim.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (anim != null) anim.cancel();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int h = Math.round(markH) + getPaddingTop() + getPaddingBottom();
        setMeasuredDimension(getDefaultSize(getSuggestedMinimumWidth(), widthMeasureSpec),
                resolveSize(h, heightMeasureSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float left = getPaddingLeft() + ring;
        float right = getWidth() - getPaddingRight() - ring;
        float width = right - left - gap * 2;
        if (width <= 0) return;
        float mid = getPaddingTop() + markH / 2f;
        float top = mid - barH / 2f;
        float[] share = {Occupancy.LOW_BELOW, Occupancy.CROWDED_FROM - Occupancy.LOW_BELOW, 100 - Occupancy.CROWDED_FROM};
        int[] colors = {ok, yellow, red};
        Occupancy.Level[] levels = {Occupancy.Level.LOW, Occupancy.Level.MODERATE, Occupancy.Level.CROWDED};
        float x = left;
        for (int i = 0; i < 3; i++) {
            float w = width * share[i] / 100f;
            seg.setColor(colors[i]);
            seg.setAlpha(levels[i] == level ? 255 : Math.round(255 * 0.28f));
            rect.set(x, top, x + w, top + barH);
            canvas.drawRoundRect(rect, radius, radius, seg);
            x += w + gap;
        }
        // Marker at the percent along the whole bar, with a thin card-coloured outline (design: 2px ring)
        float mx = left + (right - left) * percent / 100f;
        float mTop = getPaddingTop();
        rect.set(mx - markW / 2f - ring, mTop - ring, mx + markW / 2f + ring, mTop + markH + ring);
        canvas.drawRoundRect(rect, ring * 2, ring * 2, outline);
        rect.set(mx - markW / 2f, mTop, mx + markW / 2f, mTop + markH);
        canvas.drawRoundRect(rect, ring, ring, marker);
    }
}
