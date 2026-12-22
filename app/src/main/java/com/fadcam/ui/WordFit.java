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

    /** Leave a side note (a count, a status) out when it cannot be read whole; {@code with}, its icon, goes with it. */
    public static void hideWhenCut(@NonNull TextView tv, @Nullable View with) {
        watch(tv, () -> {
            float alpha = isCut(tv) ? 0f : 1f;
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

    /** Step a row's title down until {@code last}, the row's fixed-size last button, is wholly inside the row. */
    public static void shrinkToKeep(@NonNull TextView title, @NonNull View last, float minSp) {
        last.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (!(v.getParent() instanceof ViewGroup)) return;
            ViewGroup row = (ViewGroup) v.getParent();
            int want = v.getLayoutParams() == null ? 0 : v.getLayoutParams().width;
            boolean squeezed = want > 0 && r - l < want;
            if (squeezed || r > row.getWidth() - row.getPaddingRight()) stepDown(title, minSp);
        });
    }

    /**
     * Runs {@code check} just before drawing, once per new set of lines. A layout listener is not enough: new words in a
     * label of fixed width make new lines without a layout pass (Story Board's title stayed "Story B...").
     */
    private static void watch(@NonNull TextView tv, @NonNull Runnable check) {
        final Layout[] seen = {null};
        final int[] width = {-1};
        final ViewTreeObserver.OnPreDrawListener look = () -> {
            Layout now = tv.getLayout();
            if (now != null && (now != seen[0] || tv.getWidth() != width[0])) {
                seen[0] = now;
                width[0] = tv.getWidth();
                check.run();
            }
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
