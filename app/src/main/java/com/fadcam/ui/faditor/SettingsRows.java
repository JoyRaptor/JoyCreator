package com.fadcam.ui.faditor;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.type.Type;

/**
 * Editor settings as one line each (the owner's pick A, 12-23): the name, its control at the end, ends that are whole
 * half circles. What a setting does is said on hover (pen, mouse) and on a hold (finger), in the same words.
 */
final class SettingsRows {

    private SettingsRows() {}

    static final int ROW_DP = 42;
    /** Half a one-line row, and kept when a row grows: the ends never square off. */
    private static final int END_DP = ROW_DP / 2;

    @NonNull
    static LinearLayout row(@NonNull Context c, @NonNull CharSequence name, @NonNull CharSequence what,
                            @Nullable View trailing, @Nullable Runnable onTap) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(SheetKit.dp(c, ROW_DP));
        row.setPadding(SheetKit.dp(c, 18), 0, SheetKit.dp(c, 12), 0);
        GradientDrawable face = new GradientDrawable();
        face.setColor(Studio.RAISED);
        face.setCornerRadius(SheetKit.dp(c, END_DP));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(Studio.PRESSED), face, null));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(SheetKit.dp(c, 12), SheetKit.dp(c, 2), SheetKit.dp(c, 12), SheetKit.dp(c, 2));
        row.setLayoutParams(lp);

        TextView t = new TextView(c);
        t.setText(name);
        t.setTextColor(Studio.INK);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        Type.body(t, Type.SEMIBOLD);
        t.setMaxLines(2);
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (trailing != null) row.addView(trailing);

        row.setContentDescription(name + ". " + what);
        androidx.appcompat.widget.TooltipCompat.setTooltipText(row, what);
        explainOnHold(row, row, what);
        if (onTap != null) row.setOnClickListener(v -> onTap.run());
        return row;
    }

    /** A finger's hold on {@code held} says {@code what} above {@code row}, and does not also tap it. */
    static void explainOnHold(@NonNull View held, @NonNull View row, @NonNull CharSequence what) {
        held.setOnLongClickListener(v -> {
            Context c = v.getContext();
            TextView words = new TextView(c);
            words.setText(what);
            words.setTextColor(Studio.INK);
            words.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            words.setPadding(SheetKit.dp(c, 18), SheetKit.dp(c, 12), SheetKit.dp(c, 18), SheetKit.dp(c, 12));
            GradientDrawable face = new GradientDrawable();
            face.setColor(Studio.PRESSED);
            face.setStroke(SheetKit.dp(c, 1), Studio.LINE);
            face.setCornerRadius(SheetKit.dp(c, END_DP));
            words.setBackground(face);
            int width = row.getWidth();
            words.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            android.widget.PopupWindow pop = new android.widget.PopupWindow(words, width, words.getMeasuredHeight());
            pop.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
            pop.setOutsideTouchable(true);   // the next touch anywhere puts it away
            int[] at = new int[2];
            row.getLocationInWindow(at);
            pop.showAtLocation(row, Gravity.NO_GRAVITY, at[0], Math.max(0, at[1] - words.getMeasuredHeight() - SheetKit.dp(c, 4)));
            words.postDelayed(pop::dismiss, 5000L);
            return true;
        });
    }

    /** The word at a row's end: what the setting is now, with the arrow that says it opens or turns. */
    @NonNull
    static TextView value(@NonNull Context c, @NonNull CharSequence now) {
        TextView v = new TextView(c);
        v.setText(now.length() == 0 ? "›" : now + "  ›");
        v.setTextColor(Studio.INK_DIM);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        v.setPadding(SheetKit.dp(c, 8), 0, SheetKit.dp(c, 6), 0);
        return v;
    }
}
