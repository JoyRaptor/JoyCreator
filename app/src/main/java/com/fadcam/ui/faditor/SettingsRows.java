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
        row.setLongClickable(true);   // so a hold shows the words and does not also tap the row
        if (onTap != null) row.setOnClickListener(v -> onTap.run());
        return row;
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
