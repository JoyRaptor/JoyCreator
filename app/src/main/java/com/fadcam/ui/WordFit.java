package com.fadcam.ui;

import android.text.Layout;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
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
        tv.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            float alpha = isCut(tv) ? 0f : 1f;
            if (tv.getAlpha() != alpha) tv.setAlpha(alpha);
            if (with != null && with.getAlpha() != alpha) with.setAlpha(alpha);
        });
    }

    /** Step a label's size down, half a unit at a time, until it fits its own width or reaches {@code minSp}. */
    public static void shrinkWhenCut(@NonNull TextView tv, float minSp) {
        tv.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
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
