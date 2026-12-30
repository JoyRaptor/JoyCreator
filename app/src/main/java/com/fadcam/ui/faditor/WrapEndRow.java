package com.fadcam.ui.faditor;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;

/**
 * A sheet's row of buttons, standing at the end of its line as in a plain row. When they do not all fit (the phone's
 * largest letters, a narrow phone, a longer language) the row goes on to a next line instead of squeezing its last
 * button away, each line at the end. With room for all it is one line and looks as the plain row did.
 */
final class WrapEndRow extends ViewGroup {

    private final int lineGap;

    WrapEndRow(@NonNull Context c, int lineGapPx) {
        super(c);
        lineGap = lineGapPx;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        boolean free = MeasureSpec.getMode(wSpec) == MeasureSpec.UNSPECIFIED;
        int inner = free ? Integer.MAX_VALUE : Math.max(0, MeasureSpec.getSize(wSpec) - getPaddingLeft() - getPaddingRight());
        int child = free ? MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED) : MeasureSpec.makeMeasureSpec(inner, MeasureSpec.AT_MOST);
        int tall = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() != GONE) v.measure(child, tall);
        }
        int[] size = place(inner, 0, false);
        int w = free ? size[0] + getPaddingLeft() + getPaddingRight() : MeasureSpec.getSize(wSpec);
        setMeasuredDimension(w, resolveSize(size[1] + getPaddingTop() + getPaddingBottom(), hSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        place(Math.max(0, r - l - getPaddingLeft() - getPaddingRight()), r - l, true);
    }

    /** Puts the buttons into lines no wider than {@code inner}; returns the widest line and the height of them all. */
    private int[] place(int inner, int width, boolean lay) {
        int n = getChildCount(), y = getPaddingTop(), widest = 0, first = 0, lines = 0;
        while (first < n) {
            int used = 0, last = first, high = 0;
            boolean any = false;
            for (int i = first; i < n; i++) {
                View v = getChildAt(i);
                if (v.getVisibility() == GONE) { last = i + 1; continue; }
                int add = v.getMeasuredWidth() + (any ? gap(v) : 0);
                if (any && used + add > inner) break;
                used += add;
                high = Math.max(high, v.getMeasuredHeight());
                any = true;
                last = i + 1;
            }
            if (!any) break;
            if (lines++ > 0) y += lineGap;
            if (lay) line(first, last, used, width, y);
            widest = Math.max(widest, used);
            y += high;
            first = last;
        }
        return new int[]{widest, y - getPaddingTop()};
    }

    /** The children from {@code first} to before {@code last}, {@code used} wide together, against the end of the row. */
    private void line(int first, int last, int used, int width, int y) {
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        // how far from the row's start side the line begins
        int at = Math.max(0, width - getPaddingLeft() - getPaddingRight() - used);
        boolean any = false;
        for (int i = first; i < last; i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            if (any) at += gap(v);
            int w = v.getMeasuredWidth();
            int left = rtl ? width - getPaddingRight() - at - w : getPaddingLeft() + at;
            v.layout(left, y, left + w, y + v.getMeasuredHeight());
            at += w;
            any = true;
        }
    }

    /** The space a button asks for before itself; the first of a line needs none. */
    private static int gap(@NonNull View v) {
        ViewGroup.LayoutParams p = v.getLayoutParams();
        return p instanceof MarginLayoutParams ? Math.max(0, ((MarginLayoutParams) p).getMarginStart()) : 0;
    }

    @Override
    protected boolean checkLayoutParams(ViewGroup.LayoutParams p) {
        return p instanceof MarginLayoutParams;
    }

    @Override
    protected LayoutParams generateDefaultLayoutParams() {
        return new MarginLayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
    }

    @Override
    protected LayoutParams generateLayoutParams(ViewGroup.LayoutParams p) {
        return p instanceof MarginLayoutParams ? new MarginLayoutParams((MarginLayoutParams) p) : new MarginLayoutParams(p);
    }
}
