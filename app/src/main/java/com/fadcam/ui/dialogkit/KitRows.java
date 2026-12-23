package com.fadcam.ui.dialogkit;

import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.Nullable;

/** A sheet's list of choices: each one its own round-ended row, a small gap where a hairline was. Order stays. */
public final class KitRows {

    private KitRows() { }

    /** Call after the rows are in. Headings, sliders and grids are left as they are. */
    public static void pills(@Nullable ViewGroup list) {
        if (list == null) return;
        float d = list.getResources().getDisplayMetrics().density;
        for (int i = 0; i < list.getChildCount(); i++) {
            View child = list.getChildAt(i);
            ViewGroup.LayoutParams lp = child.getLayoutParams();
            if (!(child instanceof ViewGroup)) {
                if (lp != null && lp.height > 0 && lp.height <= Math.ceil(d)) {   // a hairline between rows
                    lp.height = Math.round(6 * d);
                    child.setLayoutParams(lp);
                    child.setBackground(null);
                }
                continue;
            }
            if (child.isClickable() || child.hasOnClickListeners()) pill(child);
        }
    }

    /** One row. */
    public static void pill(@Nullable View row) {
        if (row == null) return;
        float d = row.getResources().getDisplayMetrics().density;
        int side = Math.round(18 * d);
        row.setBackgroundResource(com.fadcam.R.drawable.kit_row_pill);
        row.setPaddingRelative(Math.max(side, row.getPaddingStart()), row.getPaddingTop(),
                Math.max(side, row.getPaddingEnd()), row.getPaddingBottom());
        row.setMinimumHeight(Math.round(48 * d));
    }
}
