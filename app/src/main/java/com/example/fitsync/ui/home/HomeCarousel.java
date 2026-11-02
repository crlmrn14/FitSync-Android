package com.example.fitsync.ui.home;

import android.content.Context;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.DisplayMetrics;
import android.view.MotionEvent;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.LinearSmoothScroller;
import androidx.recyclerview.widget.OrientationHelper;
import androidx.recyclerview.widget.PagerSnapHelper;
import androidx.recyclerview.widget.RecyclerView;

import com.example.fitsync.R;

/**
 * One Home carousel from the dashboard design: cards 318dp wide with the next card peeking in, 10dp apart,
 * 22dp from the screen edge, one card per swipe (snapped to the left edge), bars + "1 / 3" below,
 * auto-slide every intervalMs while Home is on screen, paused while the member touches it.
 */
public final class HomeCarousel {

    private final RecyclerView recycler;
    private final LinearLayoutManager layout;
    private final StartSnap snap;
    private final CarouselBars bars;
    private final TextView countText;
    private final long intervalMs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable next = this::slideToNext;
    private boolean resumed;
    private boolean holding;
    private boolean pending;           // an auto-slide is waiting on the handler
    private int shown = -1;

    public HomeCarousel(RecyclerView recycler, CarouselBars bars, TextView countText, long intervalMs) {
        this.recycler = recycler;
        this.bars = bars;
        this.countText = countText;
        this.intervalMs = intervalMs;
        Context c = recycler.getContext();
        layout = new LinearLayoutManager(c, LinearLayoutManager.HORIZONTAL, false);
        recycler.setLayoutManager(layout);
        recycler.setClipToPadding(false);
        int side = c.getResources().getDimensionPixelSize(R.dimen.home_side);
        recycler.setPadding(side, 0, side, 0);
        recycler.setOverScrollMode(View.OVER_SCROLL_NEVER);
        recycler.addItemDecoration(new Gap(c.getResources().getDimensionPixelSize(R.dimen.home_card_gap)));
        snap = new StartSnap();
        snap.attachToRecyclerView(recycler);

        recycler.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView rv, int state) {
                if (state == RecyclerView.SCROLL_STATE_DRAGGING) {
                    cancel();
                } else if (state == RecyclerView.SCROLL_STATE_IDLE) {
                    refresh();
                }
            }
        });
        // Pause while a finger is on the carousel, as in the design (even when it does not move)
        recycler.addOnItemTouchListener(new RecyclerView.SimpleOnItemTouchListener() {
            @Override
            public boolean onInterceptTouchEvent(@NonNull RecyclerView rv, @NonNull MotionEvent e) {
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) {
                    setHolding(true);
                } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    setHolding(false);
                }
                return false;
            }
        });
        bars.setOnBarClick(this::goTo);
    }

    /** Width of one card: 318dp, or less on a narrow phone so the next card still peeks in. */
    public static int cardWidth(Context c) {
        DisplayMetrics m = c.getResources().getDisplayMetrics();
        int max = c.getResources().getDimensionPixelSize(R.dimen.home_card_width);
        int peekRoom = c.getResources().getDimensionPixelSize(R.dimen.home_side)
                + c.getResources().getDimensionPixelSize(R.dimen.home_card_peek);
        return Math.max(1, Math.min(max, m.widthPixels - peekRoom));
    }

    public void setResumed(boolean on) {
        resumed = on;
        if (!on) cancel();
        refresh();
    }

    /** Call after the adapter's data changed. */
    public void onDataChanged() {
        recycler.post(this::refresh);
    }

    public int current() {
        View v = snap.findSnapView(layout);
        return v == null ? 0 : layout.getPosition(v);
    }

    public void goTo(int index) {
        int n = count();
        if (n == 0) return;
        index = Math.max(0, Math.min(index, n - 1));
        LinearSmoothScroller s = new LinearSmoothScroller(recycler.getContext()) {
            @Override
            protected int getHorizontalSnapPreference() {
                return SNAP_TO_START;
            }
        };
        s.setTargetPosition(index);
        layout.startSmoothScroll(s);
        showPage(index);
        schedule();
    }

    public void destroy() {
        cancel();
    }

    private void cancel() {
        handler.removeCallbacks(next);
        pending = false;
    }

    private int count() {
        RecyclerView.Adapter<?> a = recycler.getAdapter();
        return a == null ? 0 : a.getItemCount();
    }

    private void setHolding(boolean on) {
        if (holding == on) return;
        holding = on;
        if (on) cancel();
        refresh();
    }

    private void refresh() {
        int now = current();
        boolean changed = now != shown;
        showPage(now);
        if (changed || !pending) schedule();
    }

    private boolean autoRunning() {
        return resumed && !holding && count() > 1;
    }

    private void showPage(int index) {
        int n = count();
        bars.setCount(n);
        bars.setVisibility(n > 1 ? View.VISIBLE : View.INVISIBLE);
        shown = index;
        if (!autoRunning()) bars.show(index, 0);          // held / paused: the current bar stays full
        Context c = countText.getContext();
        String now = String.valueOf(n == 0 ? 0 : index + 1);
        SpannableStringBuilder sb = new SpannableStringBuilder(now);
        sb.setSpan(new StyleSpan(Typeface.BOLD), 0, now.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new ForegroundColorSpan(HomeShapes.token(c, R.color.fs_text)), 0, now.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.append(" / ").append(String.valueOf(n));
        countText.setText(sb);
        countText.setContentDescription(c.getString(R.string.plans_page, n == 0 ? 0 : index + 1, n));
    }

    private void schedule() {
        cancel();
        if (!autoRunning()) return;
        bars.show(shown < 0 ? 0 : shown, intervalMs);    // restart the yellow fill with the timer
        handler.postDelayed(next, intervalMs);
        pending = true;
    }

    private void slideToNext() {
        pending = false;
        if (!autoRunning()) return;
        goTo((current() + 1) % count());                   // wraps back to the first card
    }

    // ------------------------------------------------------------------ layout pieces

    /** 10dp between cards (none after the last one). */
    private static final class Gap extends RecyclerView.ItemDecoration {
        private final int gap;

        Gap(int gap) {
            this.gap = gap;
        }

        @Override
        public void getItemOffsets(@NonNull Rect out, @NonNull View view, @NonNull RecyclerView parent,
                                   @NonNull RecyclerView.State state) {
            int pos = parent.getChildAdapterPosition(view);
            RecyclerView.Adapter<?> a = parent.getAdapter();
            boolean last = a != null && pos == a.getItemCount() - 1;
            out.set(0, 0, last ? 0 : gap, 0);
        }
    }

    /** One card per swipe, lined up with the 22dp left edge (the design's scroll-snap-align: start). */
    private static final class StartSnap extends PagerSnapHelper {
        @Nullable private OrientationHelper helper;
        @Nullable private RecyclerView.LayoutManager helperFor;

        private OrientationHelper helper(RecyclerView.LayoutManager lm) {
            if (helper == null || helperFor != lm) {
                helper = OrientationHelper.createHorizontalHelper(lm);
                helperFor = lm;
            }
            return helper;
        }

        @Override
        public int[] calculateDistanceToFinalSnap(@NonNull RecyclerView.LayoutManager lm, @NonNull View target) {
            OrientationHelper h = helper(lm);
            return new int[]{h.getDecoratedStart(target) - h.getStartAfterPadding(), 0};
        }

        @Nullable
        @Override
        public View findSnapView(RecyclerView.LayoutManager lm) {
            if (!(lm instanceof LinearLayoutManager) || lm.getChildCount() == 0) return null;
            LinearLayoutManager llm = (LinearLayoutManager) lm;
            int lastFull = llm.findLastCompletelyVisibleItemPosition();
            if (lastFull != RecyclerView.NO_POSITION && lastFull == lm.getItemCount() - 1
                    && llm.findFirstCompletelyVisibleItemPosition() == lastFull) {
                return llm.findViewByPosition(lastFull);   // scrolled to the end: the last card is the page
            }
            OrientationHelper h = helper(lm);
            int start = h.getStartAfterPadding();
            View best = null;
            int bestDistance = Integer.MAX_VALUE;
            for (int i = 0; i < lm.getChildCount(); i++) {
                View child = lm.getChildAt(i);
                if (child == null) continue;
                int d = Math.abs(h.getDecoratedStart(child) - start);
                if (d < bestDistance) {
                    bestDistance = d;
                    best = child;
                }
            }
            return best;
        }

        @Override
        public int findTargetSnapPosition(RecyclerView.LayoutManager lm, int velocityX, int velocityY) {
            int n = lm.getItemCount();
            if (n == 0 || lm.getChildCount() == 0) return RecyclerView.NO_POSITION;
            OrientationHelper h = helper(lm);
            int start = h.getStartAfterPadding();
            int first = RecyclerView.NO_POSITION;
            int firstStart = Integer.MAX_VALUE;
            for (int i = 0; i < lm.getChildCount(); i++) {       // left-most card still showing past the edge
                View child = lm.getChildAt(i);
                if (child == null || h.getDecoratedEnd(child) <= start) continue;
                int s = h.getDecoratedStart(child);
                if (s < firstStart) {
                    firstStart = s;
                    first = lm.getPosition(child);
                }
            }
            if (first == RecyclerView.NO_POSITION) return RecyclerView.NO_POSITION;
            int target = velocityX > 0 ? first + 1 : first;
            return Math.max(0, Math.min(target, n - 1));
        }
    }
}
