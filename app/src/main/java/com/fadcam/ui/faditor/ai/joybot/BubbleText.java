package com.fadcam.ui.faditor.ai.joybot;

import android.content.Context;
import android.text.Layout;
import android.widget.TextView;

import androidx.annotation.NonNull;

/**
 * A chat bubble's words. Copy (and Report, on Joybot's side) sit in the bubble's lower right corner; when the last line
 * runs that far, the bubble grows a little so the icons stand under the words instead of on them. Other bubbles are
 * measured exactly as before.
 */
@android.annotation.SuppressLint({"AppCompatCustomView", "ViewConstructor"})
public final class BubbleText extends TextView {
    private final int iconsPx, growPx;

    /** {@code iconsPx}: how far in from the right edge the icons reach; {@code growPx}: the room they need below. */
    public BubbleText(@NonNull Context c, int iconsPx, int growPx) {
        super(c);
        this.iconsPx = iconsPx;
        this.growPx = growPx;
    }

    /** An answer that grows along the same line asks for no new measure by itself, and its end slid under the icons. */
    @Override protected void onTextChanged(CharSequence t, int start, int before, int count) {
        super.onTextChanged(t, start, before, count);
        requestLayout();
    }

    @Override protected void onMeasure(int w, int h) {
        super.onMeasure(w, h);
        Layout l = getLayout();
        if (l == null || l.getLineCount() == 0 || MeasureSpec.getMode(h) == MeasureSpec.EXACTLY) return;
        float end = getTotalPaddingLeft() + l.getLineRight(l.getLineCount() - 1);
        if (end > getMeasuredWidth() - iconsPx) setMeasuredDimension(getMeasuredWidth(), getMeasuredHeight() + growPx);
    }
}
