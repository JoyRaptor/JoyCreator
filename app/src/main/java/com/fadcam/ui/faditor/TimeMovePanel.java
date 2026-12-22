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
import com.fadcam.ui.dialogkit.DialogKind;

/**
 * "Move in time" as a drawer tab: readout (tap to type a time), the springy shuttle, and a Snap
 * checkbox. For objects whose drawer has tabs instead of the object sheet (sound, picture-in-
 * picture). It speaks the same {@link ObjectMenuSheet.TimeScrubListener} as the sheet's own
 * section, so every object kind is driven by one listener shape.
 */
public final class TimeMovePanel extends LinearLayout {
    private final TextView readout;
    private final TextView snap;
    private final ObjectMenuSheet.TimeScrubListener listener;
    private boolean snapOn;
    private long shownMs;

    public TimeMovePanel(@NonNull Context ctx, @NonNull ObjectMenuSheet.TimeScrubListener l,
                         long startMs, boolean snapOn) {
        super(ctx);
        this.listener = l;
        this.snapOn = snapOn;
        setOrientation(VERTICAL);
        int p = Math.round(14 * ctx.getResources().getDisplayMetrics().density);
        setPadding(p, p, p, p);

        LinearLayout row = new LinearLayout(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView lbl = new TextView(ctx);
        lbl.setText(R.string.faditor_lc_sheet_move_to);
        lbl.setTextColor(Studio.LABEL);
        lbl.setTextSize(12);
        row.addView(lbl, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        readout = new TextView(ctx);
        readout.setTextColor(0xFFE4E4E7);
        readout.setTextSize(15);
        readout.setMinHeight(p * 3 / 2);
        readout.setGravity(Gravity.CENTER_VERTICAL);
        TextOverlayDrawer.Kit.describe(readout, ctx.getString(R.string.faditor_lc_sheet_jump));
        readout.setOnClickListener(v -> promptJump());
        row.addView(readout);
        addView(row);

        TimeShuttleView shuttle = new TimeShuttleView(ctx);
        shuttle.setListener(new TimeShuttleView.Listener() {
            @Override public void onScrubStart() { listener.onScrubStart(); }
            @Override public void onScrubTick(long d) { listener.onScrubTick(d); }
            @Override public void onScrubEnd() { listener.onScrubEnd(); }
        });
        LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, Math.round(44 * ctx.getResources().getDisplayMetrics().density));
        lp.topMargin = p / 3;
        addView(shuttle, lp);

        snap = new TextView(ctx);
        snap.setTextSize(12);
        snap.setMinHeight(p * 3);
        snap.setGravity(Gravity.CENTER_VERTICAL);
        snap.setOnClickListener(v -> {
            this.snapOn = !this.snapOn;
            renderSnap();
            listener.onIncrementToggled(this.snapOn);
        });
        renderSnap();
        addView(snap);
        setTimeMs(startMs);
    }

    private void renderSnap() {
        snap.setText((snapOn ? "☑ " : "☐ ") + getContext().getString(R.string.faditor_lc_sheet_snap));
        snap.setTextColor(snapOn ? 0xFFE4E4E7 : Studio.LABEL);
        snap.setContentDescription(getContext().getString(R.string.faditor_lc_sheet_snap));
    }

    /** Live readout: the object's current start. */
    public void setTimeMs(long ms) {
        shownMs = Math.max(0, ms);
        readout.setText(ObjectMenuSheet.fmtTime(shownMs));
    }

    private void promptJump() {
        final android.widget.EditText in = new android.widget.EditText(getContext());
        in.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        in.setText(ObjectMenuSheet.fmtTime(shownMs));
        in.setSelectAllOnFocus(true);
        StudioDialog.builder(getContext()).kind(DialogKind.NUMBER)
                .setTitle(R.string.studio_object_jump_to_time_title)
                .setView(in)
                .setPositiveButton(R.string.studio_object_jump_go, (d, w) -> {
                    long ms = ObjectMenuSheet.readTypedTime(getContext(), in.getText().toString());
                    if (ms >= 0) listener.onJumpTo(ms);
                })
                .setNegativeButton(R.string.studio_ui_cancel, null)
                .show();
    }
}
