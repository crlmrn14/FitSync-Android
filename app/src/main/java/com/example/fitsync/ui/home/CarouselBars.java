package com.example.fitsync.ui.home;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.LinearInterpolator;

import androidx.annotation.Nullable;

import com.example.fitsync.R;

/**
 * Pager of a Home carousel (dashboard design): one short bar per card, the current one wider (22dp / 44dp).
 * While the carousel auto-slides, the current bar fills with yellow over the slide interval; while the member
 * holds the carousel it stays full. Tapping a bar asks to go to that card.
 */
public class CarouselBars extends View {

    public interface OnBarClick {
        void onBar(int index);
    }

    private static final long WIDEN_MS = 300;

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float barW, barOnW, barH, gap, radius, touchH;

    private int count;
    private int current;
    private int previous = -1;
    private float widen = 1f;          // 0..1: how far the current bar has grown to its full width
    private float progress = 1f;       // 0..1: yellow fill of the current bar
    private ValueAnimator fillAnim;
    private ValueAnimator widenAnim;
    @Nullable private OnBarClick listener;

    public CarouselBars(Context context) {
        this(context, null);
    }

    public CarouselBars(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        barW = HomeShapes.dp(context, 22);
        barOnW = HomeShapes.dp(context, 44);
        barH = HomeShapes.dp(context, 4);
        gap = HomeShapes.dp(context, 6);
        radius = HomeShapes.dp(context, 2);
        touchH = HomeShapes.dp(context, 20);
        track.setColor(HomeShapes.token(context, R.color.fs_line));
        fill.setColor(HomeShapes.token(context, R.color.fs_yellow));
        setClickable(true);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);   // the "1 / 3" text next to it says the same
    }

    public void setOnBarClick(@Nullable OnBarClick l) {
        listener = l;
    }

    public void setCount(int n) {
        if (n == count) return;
        count = Math.max(0, n);
        if (current >= count) current = Math.max(0, count - 1);
        requestLayout();
        invalidate();
    }

    public int getCount() {
        return count;
    }

    /** Moves to a card. animateFillMs > 0 fills the bar over that time (auto-slide); 0 shows it full (held). */
    public void show(int index, long animateFillMs) {
        index = Math.max(0, Math.min(index, Math.max(0, count - 1)));
        if (index != current) {
            previous = current;
            current = index;
            startWiden();
        }
        startFill(animateFillMs);
    }

    private void startWiden() {
        if (widenAnim != null) widenAnim.cancel();
        widen = 0f;
        widenAnim = ValueAnimator.ofFloat(0f, 1f).setDuration(WIDEN_MS);
        widenAnim.addUpdateListener(a -> {
            widen = (float) a.getAnimatedValue();
            invalidate();
        });
        widenAnim.start();
    }

    private void startFill(long ms) {
        if (fillAnim != null) fillAnim.cancel();
        if (ms <= 0) {
            progress = 1f;
            invalidate();
            return;
        }
        progress = 0f;
        fillAnim = ValueAnimator.ofFloat(0f, 1f).setDuration(ms);
        fillAnim.setInterpolator(new LinearInterpolator());
        fillAnim.addUpdateListener(a -> {
            progress = (float) a.getAnimatedValue();
            invalidate();
        });
        fillAnim.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (fillAnim != null) fillAnim.cancel();
        if (widenAnim != null) widenAnim.cancel();
        super.onDetachedFromWindow();
    }

    private float widthOf(int i) {
        if (i == current) return barW + (barOnW - barW) * widen;
        if (i == previous) return barOnW - (barOnW - barW) * widen;
        return barW;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        float w = count == 0 ? 0 : barOnW + barW * (count - 1) + gap * (count - 1);
        setMeasuredDimension(resolveSize(Math.round(w) + getPaddingLeft() + getPaddingRight(), widthMeasureSpec),
                resolveSize(Math.round(touchH) + getPaddingTop() + getPaddingBottom(), heightMeasureSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float x = getPaddingLeft();
        float top = getPaddingTop() + (touchH - barH) / 2f;
        for (int i = 0; i < count; i++) {
            float w = widthOf(i);
            rect.set(x, top, x + w, top + barH);
            canvas.drawRoundRect(rect, radius, radius, track);
            if (i == current) {
                rect.set(x, top, x + w * progress, top + barH);
                canvas.drawRoundRect(rect, radius, radius, fill);
            }
            x += w + gap;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_UP && listener != null && count > 0) {
            float x = getPaddingLeft();
            for (int i = 0; i < count; i++) {
                float w = widthOf(i);
                if (e.getX() >= x - gap / 2f && e.getX() <= x + w + gap / 2f) {
                    listener.onBar(i);
                    break;
                }
                x += w + gap;
            }
        }
        return super.onTouchEvent(e);
    }
}
