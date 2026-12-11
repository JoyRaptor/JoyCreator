package com.fadcam.ui.faditor.ai.joybot;

import android.app.Activity;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.TooltipCompat;

import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.StudioDialog;
import com.fadcam.ui.dialogkit.DialogKind;

/**
 * "Models for each step" (BOT-4): choose a cheap model for quick steps, a seeing one for looking and
 * a strong one for planning. Each row opens the normal model picker; "Same as mine" clears it.
 */
public final class StepModelsDialog {

    private StepModelsDialog() {}

    public static void show(@NonNull Activity a) {
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(a, 16);
        root.setPadding(pad, dp(a, 8), pad, 0);
        TextView intro = new TextView(a);
        intro.setText(a.getString(com.fadcam.R.string.step_models_intro));

        intro.setTextColor(Studio.INK_DIM);
        intro.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        root.addView(intro);

        AlertDialog dialog = StudioDialog.builder(a).kind(DialogKind.PICKER_GRID)
                .setTitle(com.fadcam.R.string.step_models_title)
                .setView(root)
                .setNegativeButton(com.fadcam.R.string.btn_close, null)
                .create();
        build(a, root, intro, dialog);
        dialog.show();
    }

    private static void build(Activity a, LinearLayout root, TextView intro, AlertDialog dialog) {
        root.removeAllViews();
        root.addView(intro);
        for (StepRouter.Role r : StepRouter.Role.values()) {
            String id = ModelCatalog.stepModel(a, r);
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(a, 10), 0, dp(a, 10));

            LinearLayout words = new LinearLayout(a);
            words.setOrientation(LinearLayout.VERTICAL);
            TextView t = new TextView(a);
            t.setText(r.label);
            t.setTextColor(Studio.INK);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            words.addView(t);
            TextView m = new TextView(a);
            m.setText(id == null ? a.getString(com.fadcam.R.string.step_models_same) : ModelCatalog.nameOf(a, id));
            m.setTextColor(id == null ? Studio.INK_FAINT : Studio.ARMED);
            m.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            words.addView(m);
            row.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.setOnClickListener(v -> ModelPicker.show(a, false, new ModelPicker.OnPick() {
                @Override public void chat(@NonNull ModelCatalog.Model pick) {
                    ModelCatalog.setStepModel(a, r, pick.id);
                    ModelCatalog.rememberName(a, pick);
                    build(a, root, intro, dialog);
                }
                @Override public void pictures(@NonNull ModelCatalog.Model pick) { }
            }));
            TooltipCompat.setTooltipText(row, r.hint);
            root.addView(row);

            if (id != null) {
                TextView clear = new TextView(a);
                clear.setText(com.fadcam.R.string.step_models_same);
                clear.setTextColor(Studio.ARMED);
                clear.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                clear.setPadding(dp(a, 10), dp(a, 6), dp(a, 10), dp(a, 6));
                TooltipCompat.setTooltipText(clear, a.getString(com.fadcam.R.string.step_models_clear_hint, r.label.toLowerCase(java.util.Locale.ROOT)));
                clear.setOnClickListener(v -> {
                    ModelCatalog.setStepModel(a, r, null);
                    build(a, root, intro, dialog);
                });
                row.addView(clear);
            }
        }
        TextView sum = new TextView(a);
        sum.setText(StepRouter.summary(ModelCatalog.stepModel(a, StepRouter.Role.PLAN),
                ModelCatalog.stepModel(a, StepRouter.Role.QUICK), ModelCatalog.stepModel(a, StepRouter.Role.LOOK)));
        sum.setTextColor(Studio.INK_FAINT);
        sum.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        sum.setPadding(0, dp(a, 8), 0, 0);
        root.addView(sum);
    }

    private static int dp(@NonNull android.content.Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
