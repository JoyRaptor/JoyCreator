package com.fadcam.dualcam.ui;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;

/** "Save as: One picture / Two files" in the front-and-back camera settings (FOLD-1). */
final class DualFilesRow extends LinearLayout {

    private final SharedPreferencesManager prefs;
    private final TextView one;
    private final TextView two;

    private DualFilesRow(@NonNull Context c) {
        super(c);
        prefs = SharedPreferencesManager.getInstance(c);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER);
        int pad = Math.round(6 * getResources().getDisplayMetrics().density);
        setPadding(0, pad, 0, pad);
        setContentDescription(c.getString(R.string.dual_files_title));
        one = pill(R.string.dual_files_one, R.string.dual_files_one_hint, false);
        two = pill(R.string.dual_files_two, R.string.dual_files_two_hint, true);
        paint();
    }

    /** Adds the row under the preview helper text, once. */
    static void attach(@NonNull View screen) {
        View after = screen.findViewById(R.id.text_preview_helper);
        if (after == null || !(after.getParent() instanceof LinearLayout)) return;
        LinearLayout column = (LinearLayout) after.getParent();
        column.addView(new DualFilesRow(column.getContext()), column.indexOfChild(after) + 1,
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private TextView pill(int label, int hint, boolean twoFiles) {
        Context c = getContext();
        TextView pill = SheetKit.chip(c, c.getString(label));
        pill.setContentDescription(c.getString(hint));
        pill.setTooltipText(c.getString(hint));
        pill.setOnClickListener(v -> {
            prefs.setDualTwoFiles(twoFiles);
            paint();
        });
        addView(pill);
        return pill;
    }

    private void paint() {
        boolean split = prefs.isDualTwoFiles();
        paint(one, !split);
        paint(two, split);
    }

    private void paint(TextView pill, boolean on) {
        pill.setSelected(on);
        pill.setBackground(SheetKit.pillBackground(getContext(), on ? Studio.ARMED : Studio.RAISED));
        pill.setTextColor(on ? ContextCompat.getColor(getContext(), R.color.s_on_go) : Studio.INK_DIM);
    }
}
