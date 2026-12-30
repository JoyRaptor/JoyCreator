package com.fadcam.ui.faditor.ai.joybot;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;

/**
 * A card's row of buttons that goes on to the next line when it is full, and gives a long button ("Undo Joybot's 14 cuts
 * and the transcript") the whole line to wrap in: nothing runs off a narrow phone or big text. A plain LinearLayout when
 * set to VERTICAL.
 */
public final class FlowRow extends LinearLayout {
    private final int gap;

    public FlowRow(Context c, int lineGapPx) {
        super(c);
        gap = lineGapPx;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        if (getOrientation() == VERTICAL || MeasureSpec.getMode(wSpec) == MeasureSpec.UNSPECIFIED) {
            super.onMeasure(wSpec, hSpec);
            return;
        }
        int width = MeasureSpec.getSize(wSpec);
        for (int i = 0; i < getChildCount(); i++) {
            if (getChildAt(i).getVisibility() != GONE) measureChildWithMargins(getChildAt(i), wSpec, 0, hSpec, 0);
        }
        setMeasuredDimension(width, resolveSize(place(width, false), hSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        if (getOrientation() == VERTICAL) super.onLayout(changed, l, t, r, b);
        else place(r - l, true);
    }

    /** Lines the buttons up, returns the height it takes. */
    private int place(int width, boolean lay) {
        int right = width - getPaddingRight(), x = getPaddingLeft(), y = getPaddingTop(), line = 0;
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            LayoutParams lp = (LayoutParams) v.getLayoutParams();
            if (x > getPaddingLeft() && x + v.getMeasuredWidth() > right) {   // the space after the last one may hang over
                x = getPaddingLeft();
                y += line + gap;
                line = 0;
            }
            int left = rtl ? width - x - v.getMeasuredWidth() : x;
            if (lay) v.layout(left, y, left + v.getMeasuredWidth(), y + v.getMeasuredHeight());
            x += v.getMeasuredWidth() + lp.leftMargin + lp.rightMargin;
            line = Math.max(line, v.getMeasuredHeight());
        }
        return y + line + getPaddingBottom();
    }
}
