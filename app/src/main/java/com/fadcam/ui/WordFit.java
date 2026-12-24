package com.fadcam.ui;

import android.text.Layout;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * One-line words on a small phone or at large text: no word is cut through the middle. A word that matters steps down
 * in size (it grows back when the screen is rebuilt, as a turn does); a side note that does not fit is left out whole.
 */
public final class WordFit {

    private WordFit() {}

    /** Words on a button that must leave room for something longer: they grow with the phone's text, up to {@code times}. */
    public static void capAt(@NonNull View label, float times) {
        if (!(label instanceof TextView)) return;
        float scale = label.getResources().getConfiguration().fontScale;
        if (scale > times) ((TextView) label).setTextSize(TypedValue.COMPLEX_UNIT_PX, ((TextView) label).getTextSize() * times / scale);
    }

    /** Leave a side note (a count, a status) out when it cannot be read whole; {@code with}, its icon, goes with it. */
    public static void hideWhenCut(@NonNull TextView tv, @Nullable View with) {
        watch(tv, () -> {
            boolean broken = tv.getMaxLines() == 1 && tv.getLayout() != null && tv.getLayout().getLineCount() > 1;   // the rest is below, unseen
            float alpha = broken || isCut(tv) ? 0f : 1f;
            if (tv.getAlpha() != alpha) tv.setAlpha(alpha);
            if (with != null && with.getAlpha() != alpha) with.setAlpha(alpha);
        });
    }

    /** Step a label's size down, half a unit at a time, until it fits its own width or reaches {@code minSp}. */
    public static void shrinkWhenCut(@NonNull TextView tv, float minSp) {
        watch(tv, () -> {
            if (isCut(tv)) stepDown(tv, minSp);
        });
    }

    /**
     * For someone who reads with bigger text: the label is as big as they asked for when it fits, else it steps down, but
     * never below {@code floorDp}. Give the size it is drawn at, and with the usual text nothing changes.
     */
    public static void bigWhenItFits(@NonNull TextView tv, float floorDp) {
        shrinkWhenCut(tv, floorDp / Math.max(1f, tv.getResources().getConfiguration().fontScale));
    }

    /** {@link #shrinkToKeep}, its smallest size given as drawn ({@code floorDp}): with the usual text nothing changes. */
    public static void bigWhileKeeping(@NonNull TextView title, @Nullable View last, float floorDp) {
        shrinkToKeep(title, last, floorDp / Math.max(1f, title.getResources().getConfiguration().fontScale));
    }

    /**
     * Words that may take several lines: they step down until none is broken in the middle ("Bri ng pict") and all of them
     * are there, never below {@code floorDp} (the size they are drawn at with the usual text).
     */
    public static void wholeWords(@NonNull TextView tv, float floorDp) {
        final float minSp = floorDp / Math.max(1f, tv.getResources().getConfiguration().fontScale);
        watch(tv, () -> { if (breaks(tv)) stepDown(tv, minSp); });
    }

    private static boolean breaks(@NonNull TextView tv) {
        Layout lay = tv.getLayout();
        int room = tv.getWidth() - tv.getPaddingLeft() - tv.getPaddingRight();
        if (lay == null || lay.getLineCount() == 0 || room <= 0) return false;
        for (String w : tv.getText().toString().split("\\s+")) if (tv.getPaint().measureText(w) > room + 1) return true;
        return tv.getMaxLines() > 0 && lay.getLineCount() > tv.getMaxLines()
                || lay.getHeight() > tv.getHeight() - tv.getPaddingTop() - tv.getPaddingBottom() + 1;
    }

    /** Step a row's title down until {@code last}, the row's fixed-size last button, is wholly inside the row. */
    public static void shrinkToKeep(@NonNull TextView title, @Nullable View last, float minSp) {
        if (last == null) return;
        watch(title, () -> {
            if (!(last.getParent() instanceof ViewGroup) || last.getVisibility() == View.GONE) return;
            ViewGroup row = (ViewGroup) last.getParent();
            if (row.getWidth() == 0) return;
            int want = last.getLayoutParams() == null ? 0 : last.getLayoutParams().width;
            boolean squeezed = want > 0 && last.getWidth() < want;
            if (squeezed || last.getRight() > row.getWidth() - row.getPaddingRight()) stepDown(title, minSp);
        });
    }

    /**
     * Runs {@code check} before each draw. A layout listener is not enough: new words in a label of fixed width make new
     * lines without a layout pass (Story Board's title stayed "Story B..."). Nor can a check be skipped while getLayout()
     * is the same object: TextView reuses its one-line layout, so the words stopped shrinking after one step.
     */
    private static void watch(@NonNull TextView tv, @NonNull Runnable check) {
        final ViewTreeObserver.OnPreDrawListener look = () -> {
            check.run();
            return true;
        };
        tv.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(@NonNull View v) { v.getViewTreeObserver().addOnPreDrawListener(look); }
            @Override public void onViewDetachedFromWindow(@NonNull View v) { v.getViewTreeObserver().removeOnPreDrawListener(look); }
        });
        if (tv.isAttachedToWindow()) tv.getViewTreeObserver().addOnPreDrawListener(look);
    }

    private static boolean isCut(@NonNull TextView tv) {
        Layout lay = tv.getLayout();
        if (lay == null || lay.getLineCount() == 0 || tv.getWidth() == 0) return false;
        if (lay.getEllipsisCount(0) > 0) return true;
        return lay.getLineWidth(0) > tv.getWidth() - tv.getPaddingLeft() - tv.getPaddingRight() + 1;
    }

    private static void stepDown(@NonNull TextView tv, float minSp) {
        float sp = tv.getTextSize() / tv.getResources().getDisplayMetrics().scaledDensity;
        if (sp > minSp + 0.05f) {
            tv.post(() -> tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(minSp, sp - 0.5f)));
        }
    }
}
