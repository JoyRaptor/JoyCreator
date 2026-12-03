package com.fadcam.ui.faditor;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.faditor.move.TimeShuttleView;
import com.fadcam.ui.faditor.tools.TextOverlayDrawer;

/**
 * "Move in time" as a drawer tab, for the objects whose drawer is an {@code ObjectDrawer}
 * (picture-in-picture, sound, visualizer). The same shuttle, tap-to-type readout and Snap box
 * the object sheet shows for text and sprites, wired to the same listener, so every object
 * moves the same way (audit 2026-12-03 #11).
 */
final class ObjectTimeTab {
    private final TextView readout;
    private final View root;

    ObjectTimeTab(@NonNull Context ctx, @NonNull ObjectMenuSheet.TimeScrubListener l,
                  long startMs, boolean snapOn) {
        float d = ctx.getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding((int) (16 * d), (int) (8 * d), (int) (16 * d), (int) (12 * d));

        LinearLayout row = new LinearLayout(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView lbl = new TextView(ctx);
        lbl.setText(R.string.faditor_lc_sheet_move_to);
        lbl.setTextColor(Studio.LABEL);
        lbl.setTextSize(12);
        row.addView(lbl, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        readout = new TextView(ctx);
        readout.setTextColor(Studio.INK);
        readout.setTextSize(15);
        com.fadcam.ui.type.Type.mono(readout, com.fadcam.ui.type.Type.SEMIBOLD);
        readout.setFontFeatureSettings("tnum");
        TextOverlayDrawer.Kit.describe(readout, ctx.getString(R.string.faditor_lc_sheet_jump));
        readout.setPadding((int) (10 * d), (int) (4 * d), (int) (10 * d), (int) (4 * d));
        android.util.TypedValue tv = new android.util.TypedValue();
        ctx.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
        readout.setBackgroundResource(tv.resourceId);
        setTimeMs(startMs);
        readout.setOnClickListener(v -> promptJump(ctx, l));
        row.addView(readout);
        box.addView(row);

        TimeShuttleView shuttle = new TimeShuttleView(ctx);
        shuttle.setListener(new TimeShuttleView.Listener() {
            @Override public void onScrubStart() { l.onScrubStart(); }
            @Override public void onScrubTick(long deltaMs) { l.onScrubTick(deltaMs); }
            @Override public void onScrubEnd() { l.onScrubEnd(); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, (int) (44 * d));
        lp.topMargin = (int) (4 * d);
        box.addView(shuttle, lp);

        TextView snap = new TextView(ctx);
        snap.setTextSize(12);
        snap.setMinHeight((int) (44 * d));
        snap.setGravity(Gravity.CENTER_VERTICAL);
        final boolean[] on = {snapOn};
        final String label = ctx.getString(R.string.faditor_lc_sheet_snap);
        Runnable paint = () -> {
            snap.setText(label);
            snap.setTextColor(on[0] ? Studio.INK : Studio.LABEL);
            snap.setCompoundDrawablesRelative(TextOverlayDrawer.Kit.checkbox(
                    ctx, on[0], Studio.ARMED, Studio.LABEL), null, null, null);
            snap.setCompoundDrawablePadding((int) (8 * d));
            snap.setContentDescription(label);
        };
        paint.run();
        snap.setOnClickListener(v -> { on[0] = !on[0]; paint.run(); l.onIncrementToggled(on[0]); });
        box.addView(snap);
        root = box;
    }

    @NonNull View view() { return root; }

    void setTimeMs(long ms) { readout.setText(ObjectMenuSheet.fmtTime(ms)); }

    private void promptJump(@NonNull Context ctx, @NonNull ObjectMenuSheet.TimeScrubListener l) {
        final android.widget.EditText in = new android.widget.EditText(ctx);
        in.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        in.setText(readout.getText());
        in.setSelectAllOnFocus(true);
        StudioDialog.builder(ctx)
                .setTitle(R.string.studio_object_jump_to_time_title)
                .setView(in)
                .setPositiveButton(R.string.studio_object_jump_go, (dd, w) -> {
                    long ms = ObjectMenuSheet.parseTime(in.getText().toString());
                    if (ms >= 0) l.onJumpTo(ms);
                })
                .setNegativeButton(R.string.studio_ui_cancel, null)
                .show();
    }
}
