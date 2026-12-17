package com.fadcam.ui.faditor.tools.sound;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/**
 * VOX-1: a row of chips that wraps onto the next line instead of running off the drawer's edge, so every
 * clean-up button is in sight on an upright phone (the six Clean up names no longer fit one line). Child
 * margins are kept (the drawer's {@code chipLp} gap); lines are {@code lineGap} apart.
 */
final class ChipFlow extends ViewGroup {
    private final int lineGap;

    ChipFlow(Context c, int lineGapPx) {
        super(c);
        lineGap = lineGapPx;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int width = MeasureSpec.getSize(wSpec);
        int right = width - getPaddingRight();
        int x = getPaddingLeft(), y = getPaddingTop(), lineH = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View ch = getChildAt(i);
            if (ch.getVisibility() == GONE) continue;
            measureChildWithMargins(ch, MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST), 0, hSpec, 0);
            MarginLayoutParams lp = (MarginLayoutParams) ch.getLayoutParams();
            int w = ch.getMeasuredWidth() + lp.leftMargin + lp.rightMargin;
            if (x + w - lp.rightMargin > right && x > getPaddingLeft()) {
                x = getPaddingLeft();
                y += lineH + lineGap;
                lineH = 0;
            }
            x += w;
            lineH = Math.max(lineH, ch.getMeasuredHeight() + lp.topMargin + lp.bottomMargin);
        }
        setMeasuredDimension(width, y + lineH + getPaddingBottom());
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int right = (r - l) - getPaddingRight();
        int x = getPaddingLeft(), y = getPaddingTop(), lineH = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View ch = getChildAt(i);
            if (ch.getVisibility() == GONE) continue;
            MarginLayoutParams lp = (MarginLayoutParams) ch.getLayoutParams();
            int w = ch.getMeasuredWidth() + lp.leftMargin + lp.rightMargin;
            if (x + w - lp.rightMargin > right && x > getPaddingLeft()) {
                x = getPaddingLeft();
                y += lineH + lineGap;
                lineH = 0;
            }
            int cx = x + lp.leftMargin, cy = y + lp.topMargin;
            ch.layout(cx, cy, cx + ch.getMeasuredWidth(), cy + ch.getMeasuredHeight());
            x += w;
            lineH = Math.max(lineH, ch.getMeasuredHeight() + lp.topMargin + lp.bottomMargin);
        }
    }

    @Override
    protected boolean checkLayoutParams(ViewGroup.LayoutParams p) { return p instanceof MarginLayoutParams; }

    @Override
    protected LayoutParams generateDefaultLayoutParams() {
        return new MarginLayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
    }

    @Override
    protected LayoutParams generateLayoutParams(ViewGroup.LayoutParams p) { return new MarginLayoutParams(p); }

    @Override
    public LayoutParams generateLayoutParams(android.util.AttributeSet attrs) {
        return new MarginLayoutParams(getContext(), attrs);
    }
}
