package com.fadcam.ui.library;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

/** Buttons side by side; one above the other when they don't fit (a small screen, large text), so none is off the edge. */
public final class PillRow extends LinearLayout {

    private final int gap;

    public PillRow(@NonNull Context c) {
        super(c);
        gap = LibraryViews.dp(c, 8);
        setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
    }

    /** The button grows with its words; {@code minHeightDp} is its usual height. */
    public void add(@NonNull TextView pill, int minHeightDp) {
        pill.setMinHeight(LibraryViews.dp(getContext(), minHeightDp));
        LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(gap);
        addView(pill, lp);
    }

    @Override
    protected void onMeasure(int w, int h) {
        int any = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED), wide = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            v.measure(any, any);
            wide += v.getMeasuredWidth() + gap;
        }
        boolean fits = MeasureSpec.getMode(w) == MeasureSpec.UNSPECIFIED || wide <= MeasureSpec.getSize(w);
        setOrientation(fits ? HORIZONTAL : VERTICAL);
        for (int i = 0; i < getChildCount(); i++) {
            LayoutParams lp = (LayoutParams) getChildAt(i).getLayoutParams();
            lp.topMargin = fits || i == 0 ? 0 : gap;
        }
        super.onMeasure(w, h);
    }
}
