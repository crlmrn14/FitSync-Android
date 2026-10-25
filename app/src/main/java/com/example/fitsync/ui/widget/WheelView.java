package com.example.fitsync.ui.widget;

import android.content.Context;
import android.graphics.Color;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.res.ResourcesCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.LinearSnapHelper;
import androidx.recyclerview.widget.RecyclerView;

import com.example.fitsync.R;
import com.example.fitsync.theme.AppSkin;

import java.util.ArrayList;
import java.util.List;

/**
 * A small scroll wheel (like a clock picker) that shows three rows: the row in the middle is the
 * selected one, drawn in the main text colour; the rows above and below are muted and fade out.
 * Used for the hour, minute and AM/PM of the visit time.
 *
 * Put a highlight box behind it (the layout does) - this view only draws the numbers.
 * The three rows are 3 x ROW_DP tall.
 */
public class WheelView extends RecyclerView {

    public interface OnSelectedListener {
        void onSelected(int position);
    }

    private static final int ROW_DP = 44;
    private static final float TEXT_SP = 20f;
    private static final float SELECTED_SCALE = 1f;

    private final LinearLayoutManager layoutManager;
    private final LinearSnapHelper snapHelper = new LinearSnapHelper();
    private final int rowHeight;
    private final int mutedColor;
    private final int accentColor;
    private final List<String> items = new ArrayList<>();
    private int selected = 0;
    private boolean programmatic;
    private OnSelectedListener listener;

    public WheelView(@NonNull Context context) {
        this(context, null);
    }

    public WheelView(@NonNull Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public WheelView(@NonNull Context context, AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
        rowHeight = Math.round(ROW_DP * context.getResources().getDisplayMetrics().density);
        mutedColor = AppSkin.color(context, R.color.fs_muted);
        accentColor = AppSkin.color(context, R.color.fs_text);

        layoutManager = new LinearLayoutManager(context);
        setLayoutManager(layoutManager);
        setClipToPadding(false);
        setPadding(0, rowHeight, 0, rowHeight);         // lets the first and last row reach the middle
        setOverScrollMode(OVER_SCROLL_NEVER);
        setVerticalFadingEdgeEnabled(true);             // rows fade out towards the top and bottom
        setFadingEdgeLength(rowHeight);
        setItemAnimator(null);
        setNestedScrollingEnabled(false);
        snapHelper.attachToRecyclerView(this);
        setAdapter(new WheelAdapter());

        addOnScrollListener(new OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                styleRows();
                reportSelection();
            }
        });
    }

    public void setOnSelectedListener(OnSelectedListener listener) {
        this.listener = listener;
    }

    public void setItems(List<String> newItems) {
        items.clear();
        items.addAll(newItems);
        selected = Math.min(selected, Math.max(0, items.size() - 1));
        getAdapter().notifyDataSetChanged();
    }

    public int getSelectedPosition() {
        return selected;
    }

    /** Moves the wheel to a row without calling the listener. */
    public void setSelection(int position) {
        if (items.isEmpty()) return;
        int target = Math.max(0, Math.min(items.size() - 1, position));
        selected = target;
        programmatic = true;
        stopScroll();
        layoutManager.scrollToPositionWithOffset(target, 0);
        requestLayout();
    }

    /** Fixed height: exactly three rows. */
    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(rowHeight * 3, MeasureSpec.EXACTLY));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        programmatic = false;
        styleRows();
    }

    /** Keeps the page behind from stealing the drag (the wheel sits inside a ScrollView). */
    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN && getParent() != null) {
            getParent().requestDisallowInterceptTouchEvent(true);
        }
        return super.dispatchTouchEvent(e);
    }

    private void reportSelection() {
        if (programmatic) return;
        View centre = snapHelper.findSnapView(layoutManager);
        if (centre == null) return;
        int position = getChildAdapterPosition(centre);
        if (position == NO_POSITION || position == selected) return;
        selected = position;
        if (listener != null) listener.onSelected(position);
    }

    /** Size and colour of every visible row from its distance to the middle line (no relayout needed). */
    private void styleRows() {
        float middle = getPaddingTop() + rowHeight / 2f;
        for (int i = 0; i < getChildCount(); i++) {
            View row = getChildAt(i);
            float distance = Math.abs((row.getTop() + row.getBottom()) / 2f - middle);
            float near = 1f - Math.min(1f, distance / rowHeight);      // 1 in the middle, 0 one row away
            row.setScaleX(1f + (SELECTED_SCALE - 1f) * near);
            row.setScaleY(1f + (SELECTED_SCALE - 1f) * near);
            ((TextView) row).setTextColor(blend(mutedColor, accentColor, near));
        }
    }

    private static int blend(int from, int to, float amount) {
        return Color.argb(
                Math.round(Color.alpha(from) + (Color.alpha(to) - Color.alpha(from)) * amount),
                Math.round(Color.red(from) + (Color.red(to) - Color.red(from)) * amount),
                Math.round(Color.green(from) + (Color.green(to) - Color.green(from)) * amount),
                Math.round(Color.blue(from) + (Color.blue(to) - Color.blue(from)) * amount));
    }

    private final class WheelAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            TextView row = new TextView(parent.getContext());
            row.setLayoutParams(new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rowHeight));
            row.setGravity(Gravity.CENTER);
            row.setTextSize(TypedValue.COMPLEX_UNIT_SP, TEXT_SP);
            row.setTypeface(ResourcesCompat.getFont(parent.getContext(), R.font.chivomono_semibold));
            row.setTextColor(mutedColor);
            row.setIncludeFontPadding(false);
            return new RecyclerView.ViewHolder(row) { };
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            ((TextView) holder.itemView).setText(items.get(position));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }
}
