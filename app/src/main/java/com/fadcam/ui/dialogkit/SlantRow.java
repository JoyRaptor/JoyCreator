package com.fadcam.ui.dialogkit;

import android.content.Context;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;

import androidx.annotation.NonNull;

/**
 * A row of slanted buttons following the slant rule (UI-DIALOGS §K): a finished set is square, slant … slant,
 * square; a lone button is a pill. Neighbours slide under each other by {@link DialogGeometry#seamOverlap} so the
 * gap across every seam is 10 dp at any lean.
 *
 * <p>Long labels: the words shrink 14 → 12 sp; if they still do not fit, the buttons stack, each full width.
 * {@link #setStartInset} keeps the row clear of Joybot in the card's corner.</p>
 */
public final class SlantRow extends ViewGroup {

    /** What a stack of buttons must leave for the rest of the card. */
    private static final int LEFT_ABOVE_DP = 72;

    private final float d;
    private boolean centred;
    private int startInset;
    private boolean stacked;

    public SlantRow(@NonNull Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        setClipChildren(false);
        setClipToPadding(false);
    }

    /** Centre the set (yes/no, where Joybot points up at the joint) instead of keeping it to the end. */
    public void setCentred(boolean on) { centred = on; requestLayout(); }

    /** Space kept free at the start for Joybot's body, in pixels. */
    public void setStartInset(int px) { startInset = Math.max(0, px); requestLayout(); }

    public boolean isStacked() { return stacked; }

    private int h() { return Math.round(DialogGeometry.BUTTON_H * d); }

    private int overlap() {
        return Math.round(DialogGeometry.seamOverlap(DialogGeometry.BUTTON_H, DialogGeometry.LEAN, DialogGeometry.GAP) * d);
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int width = MeasureSpec.getSize(wSpec);
        int room = width - getPaddingLeft() - getPaddingRight() - startInset;
        int n = visibleCount();
        if (n == 0) { setMeasuredDimension(width, 0); return; }
        boolean pill = n == 1;
        shapeAll(pill, false);
        textSize(14f);
        int total = measureRow(pill);
        stacked = false;
        if (total > room) {
            textSize(12f);
            total = measureRow(pill);
            if (total > room) stacked = n > 1;
            // The biggest text on a small phone with the keyboard up: a stack left no height at all for the box being typed
            // in. The words then go to the size they are drawn at with the usual text, side by side.
            float scale = getResources().getConfiguration().fontScale;
            int whole = n * h() + (n - 1) * Math.round(DialogGeometry.GAP * d);
            if (stacked && scale > 1f && MeasureSpec.getMode(hSpec) != MeasureSpec.UNSPECIFIED
                    && MeasureSpec.getSize(hSpec) - whole < LEFT_ABOVE_DP * d) {
                for (float dp = 14f; stacked && dp >= 11f; dp--) {
                    textSize(dp / scale);
                    stacked = measureRow(pill) > room;
                }
                if (stacked) textSize(12f);
            }
        }
        int hp = h();
        if (stacked) {
            shapeAll(false, true);
            int gap = Math.round(DialogGeometry.GAP * d);
            for (int i = 0; i < getChildCount(); i++) {
                View c = getChildAt(i);
                if (c.getVisibility() == GONE) continue;
                c.measure(MeasureSpec.makeMeasureSpec(room, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(hp, MeasureSpec.EXACTLY));
            }
            setMeasuredDimension(width, n * hp + (n - 1) * gap + getPaddingTop() + getPaddingBottom());
        } else {
            setMeasuredDimension(width, hp + getPaddingTop() + getPaddingBottom());
        }
    }

    private int visibleCount() {
        int n = 0;
        for (int i = 0; i < getChildCount(); i++) if (getChildAt(i).getVisibility() != GONE) n++;
        return n;
    }

    private void textSize(float sp) {
        for (int i = 0; i < getChildCount(); i++) {
            View c = getChildAt(i);
            if (c instanceof Button) ((Button) c).setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        }
    }

    /** Measure each button at its natural width (never under the minimum) and return the row's width less the overlaps. */
    private int measureRow(boolean pill) {
        int hp = h(), min = Math.round(DialogGeometry.BUTTON_MIN_W * d), total = 0, n = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View c = getChildAt(i);
            if (c.getVisibility() == GONE) continue;
            int pad = Math.round((pill ? 18f : DialogGeometry.labelPad(DialogGeometry.LEAN)) * d);
            c.setPadding(pad, 0, pad, 0);
            c.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED), MeasureSpec.makeMeasureSpec(hp, MeasureSpec.EXACTLY));
            int w = Math.max(min, c.getMeasuredWidth());
            c.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(hp, MeasureSpec.EXACTLY));
            total += w;
            n++;
        }
        return total - Math.max(0, n - 1) * overlap();
    }

    /** Square start, slanted joints, square end; stacked rows read top to bottom the same way. */
    private void shapeAll(boolean pill, boolean column) {
        int n = visibleCount(), k = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View c = getChildAt(i);
            if (c.getVisibility() == GONE || !(c instanceof Button)) continue;
            KitButtons.shape((Button) c, k == 0, k == n - 1, pill);
            k++;
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int top = getPaddingTop();
        int left0 = getPaddingLeft() + startInset;
        if (stacked) {
            int gap = Math.round(DialogGeometry.GAP * d);
            for (int i = 0; i < getChildCount(); i++) {
                View c = getChildAt(i);
                if (c.getVisibility() == GONE) continue;
                c.layout(left0, top, left0 + c.getMeasuredWidth(), top + c.getMeasuredHeight());
                top += c.getMeasuredHeight() + gap;
            }
            return;
        }
        int total = 0, n = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View c = getChildAt(i);
            if (c.getVisibility() == GONE) continue;
            total += c.getMeasuredWidth();
            n++;
        }
        total -= Math.max(0, n - 1) * overlap();
        int room = (r - l) - getPaddingRight() - left0;
        int x = centred ? left0 + (room - total) / 2 : left0 + room - total;
        for (int i = 0; i < getChildCount(); i++) {
            View c = getChildAt(i);
            if (c.getVisibility() == GONE) continue;
            c.layout(x, top, x + c.getMeasuredWidth(), top + c.getMeasuredHeight());
            x += c.getMeasuredWidth() - overlap();
        }
    }
}
