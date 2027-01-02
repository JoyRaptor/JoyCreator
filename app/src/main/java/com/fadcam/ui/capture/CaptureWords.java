package com.fadcam.ui.capture;

import android.content.Context;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** One line of words: one at each end, a group in the middle that gives way to them, and is made smaller before any word is cut. */
public final class CaptureWords extends FrameLayout {

    public CaptureWords(@NonNull Context c, @Nullable AttributeSet a) { super(c, a); }

    /** The words in the middle stay big enough for a thumb: where they would not, they get a line of their own. */
    private static final float LEAST = 0.8f;
    private boolean two;

    @Override
    protected void onMeasure(int w, int h) {
        super.onMeasure(w, h);
        int ends = 0, middle = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            if (((LayoutParams) v.getLayoutParams()).gravity == Gravity.CENTER) middle = v.getMeasuredWidth();
            else ends += v.getMeasuredWidth();
        }
        two = middle > 0 && getMeasuredWidth() - getPaddingLeft() - getPaddingRight() - ends < middle * LEAST;
        if (two) setMeasuredDimension(getMeasuredWidth(), Math.round(getMeasuredHeight() * 1.75f));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        float from = getPaddingLeft(), to = getWidth() - getPaddingRight();
        View middle = null;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            boolean mid = ((LayoutParams) v.getLayoutParams()).gravity == Gravity.CENTER;
            v.setTranslationY(two ? (mid ? 1 : -1) * getHeight() * 0.21f : 0f);
            if (mid) middle = v;
            else if (two) continue;
            else if (v.getLeft() + v.getRight() < getWidth()) from = Math.max(from, v.getRight());
            else to = Math.min(to, v.getLeft());
        }
        if (middle == null || middle.getWidth() == 0) return;
        float s = Math.min(1f, Math.max(0.3f, (to - from) / middle.getWidth())), half = middle.getWidth() * s / 2f;
        float at = Math.max(from + half, Math.min(to - half, getWidth() / 2f));
        middle.setScaleX(s);
        middle.setScaleY(s);
        middle.setTranslationX(at - (middle.getLeft() + middle.getRight()) / 2f);
    }

    /** It goes to stand somewhere else: whole again. */
    static void free(@NonNull View middle) {
        middle.setScaleX(1f);
        middle.setScaleY(1f);
        middle.setTranslationX(0f);
        middle.setTranslationY(0f);
    }
}
