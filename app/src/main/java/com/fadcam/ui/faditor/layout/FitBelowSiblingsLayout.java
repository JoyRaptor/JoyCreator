package com.fadcam.ui.faditor.layout;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * STU-4e: the editor's controls (timeline + tool row) measured against the room that is really left for them.
 *
 * <p>The editor column is a vertical LinearLayout with one weighted child (the preview). LinearLayout then measures
 * every unweighted child against the WHOLE column, not what is left, so on a wide screen with many tracks the
 * controls asked for the full 1080 px under a 55 px grab bar: their bottom was off screen, and inside them the tool
 * row, measured last, got 0 px (emulator 12-09, stu4e_wide_tracks). This caps the height at the column minus the
 * unweighted, in-flow siblings measured before it; inside, the timeline carries layout_weight so it is the part
 * that gives way. Nothing changes when everything fits.</p>
 *
 * <p>Arithmetic: {@link #roomBelow}, tools/jvm-harness/WideToolsTest.</p>
 */
public class FitBelowSiblingsLayout extends LinearLayout {

    public FitBelowSiblingsLayout(@NonNull Context context) { super(context); }

    public FitBelowSiblingsLayout(@NonNull Context context, @Nullable AttributeSet attrs) { super(context, attrs); }

    public FitBelowSiblingsLayout(@NonNull Context context, @Nullable AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int mode = MeasureSpec.getMode(heightMeasureSpec);
        if (mode != MeasureSpec.UNSPECIFIED && getParent() instanceof LinearLayout) {
            LinearLayout column = (LinearLayout) getParent();
            int n = column.getChildCount();
            int[] heights = new int[n];
            boolean[] counted = new boolean[n];
            int self = -1;
            for (int i = 0; i < n; i++) {
                View c = column.getChildAt(i);
                if (c == this) { self = i; continue; }
                ViewGroup.LayoutParams lp = c.getLayoutParams();
                boolean weighted = lp instanceof LinearLayout.LayoutParams && ((LinearLayout.LayoutParams) lp).weight > 0f;
                boolean overlay = lp != null && lp.height == ViewGroup.LayoutParams.MATCH_PARENT;
                counted[i] = c.getVisibility() != View.GONE && !weighted && !overlay;
                if (counted[i]) {
                    heights[i] = c.getMeasuredHeight();
                    if (lp instanceof ViewGroup.MarginLayoutParams) {
                        heights[i] += ((ViewGroup.MarginLayoutParams) lp).topMargin
                                + ((ViewGroup.MarginLayoutParams) lp).bottomMargin;
                    }
                }
            }
            int room = roomBelow(MeasureSpec.getSize(heightMeasureSpec), heights, counted, self);
            heightMeasureSpec = MeasureSpec.makeMeasureSpec(room, MeasureSpec.AT_MOST);
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    /**
     * The height left for the child at {@code self}: {@code specSize} minus every counted sibling measured before it
     * (index lower than {@code self}). Never below zero.
     */
    public static int roomBelow(int specSize, @NonNull int[] heights, @NonNull boolean[] counted, int self) {
        int used = 0;
        for (int i = 0; i < self && i < heights.length; i++) if (counted[i]) used += heights[i];
        return Math.max(0, specSize - used);
    }
}
