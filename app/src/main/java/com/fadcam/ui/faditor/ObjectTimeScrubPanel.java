package com.fadcam.ui.faditor;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;

/**
 * The "Move in time" control (SPEC_OBJECT_TIME_SCRUBBER): a readout you can tap to type a time, a
 * variable-speed shuttle, and the Snap toggle. One widget, shared by the object menu sheet (text,
 * sprites) and the PiP and sound drawers, so every movable object moves the same way. It owns no
 * model: the host feeds it a {@link Listener} and it reports ticks.
 */
public final class ObjectTimeScrubPanel extends LinearLayout {

    public interface Listener {
        void onScrubStart();
        void onScrubTick(long deltaMs);
        void onScrubEnd();
        void onJumpTo(long targetMs);
        void onPushThroughToggled(boolean on);
        void onIncrementToggled(boolean on);
    }

    private static final int TXT_DIM = Studio.LABEL;
    private static final int TXT = Studio.INK;
    private static final int CHECKED = Studio.ARMED;

    private final com.fadcam.ui.faditor.move.TimeShuttleView shuttle;
    private final TextView readout;
    private final TextView pushToggle;
    private final TextView incrementToggle;
    @Nullable private Listener listener;
    private boolean pushThroughOn = true;
    private boolean incrementOn = false;
    private long displayMs = 0;
    private final float density;

    public ObjectTimeScrubPanel(@NonNull Context ctx) {
        super(ctx);
        density = ctx.getResources().getDisplayMetrics().density;
        setOrientation(VERTICAL);
        setPadding(0, dp(2), 0, dp(8));

        LinearLayout readRow = new LinearLayout(ctx);
        readRow.setOrientation(HORIZONTAL);
        readRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView moveLbl = new TextView(ctx);
        moveLbl.setText(R.string.faditor_lc_sheet_move_to);
        moveLbl.setTextColor(TXT_DIM);
        moveLbl.setTextSize(12);
        readRow.addView(moveLbl, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        readout = new TextView(ctx);
        readout.setTextColor(TXT);
        readout.setTextSize(15);
        // A timecode: mono with tabular figures, so it does not shimmer sideways while the
        // shuttle streams new values into it (record 06 `.dscrub b`).
        com.fadcam.ui.type.Type.mono(readout, com.fadcam.ui.type.Type.SEMIBOLD);
        readout.setFontFeatureSettings("tnum");
        com.fadcam.ui.faditor.tools.TextOverlayDrawer.Kit.describe(readout, ctx.getString(R.string.faditor_lc_sheet_jump));
        readout.setPadding(dp(10), dp(4), dp(10), dp(4));
        readout.setBackgroundResource(selectableBg());
        readout.setText(fmtTime(0));
        readout.setOnClickListener(v -> promptJumpToTime());
        readRow.addView(readout);
        addView(readRow);

        shuttle = new com.fadcam.ui.faditor.move.TimeShuttleView(ctx);
        shuttle.setListener(new com.fadcam.ui.faditor.move.TimeShuttleView.Listener() {
            @Override public void onScrubStart() { if (listener != null) listener.onScrubStart(); }
            @Override public void onScrubTick(long deltaMs) { if (listener != null) listener.onScrubTick(deltaMs); }
            @Override public void onScrubEnd() { if (listener != null) listener.onScrubEnd(); }
        });
        LayoutParams shuttleLp = new LayoutParams(LayoutParams.MATCH_PARENT, dp(44));
        shuttleLp.topMargin = dp(4);
        addView(shuttle, shuttleLp);

        LinearLayout togRow = new LinearLayout(ctx);
        togRow.setOrientation(HORIZONTAL);
        togRow.setPadding(0, dp(6), 0, 0);
        pushToggle = new TextView(ctx);
        pushToggle.setTextSize(12);
        pushToggle.setPadding(dp(4), dp(6), dp(10), dp(6));
        pushToggle.setOnClickListener(v -> {
            pushThroughOn = !pushThroughOn;
            renderToggle(pushToggle, pushLabel(), pushThroughOn);
            if (listener != null) listener.onPushThroughToggled(pushThroughOn);
        });
        renderToggle(pushToggle, pushLabel(), pushThroughOn);
        togRow.addView(pushToggle);
        incrementToggle = new TextView(ctx);
        incrementToggle.setTextSize(12);
        incrementToggle.setPadding(dp(4), dp(6), dp(10), dp(6));
        incrementToggle.setOnClickListener(v -> {
            incrementOn = !incrementOn;
            renderToggle(incrementToggle, snapLabel(), incrementOn);
            if (listener != null) listener.onIncrementToggled(incrementOn);
        });
        renderToggle(incrementToggle, snapLabel(), incrementOn);
        LayoutParams incLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        incLp.leftMargin = dp(12);
        incrementToggle.setLayoutParams(incLp);
        togRow.addView(incrementToggle);
        addView(togRow);
    }

    /** Point the panel at an object ({@code l == null} just detaches). Does not change visibility. */
    public void configure(@Nullable Listener l, long startMs, boolean pushThrough,
                          boolean increment, boolean showPushThrough) {
        this.listener = l;
        if (l == null) return;
        this.pushThroughOn = pushThrough;
        this.incrementOn = increment;
        // The push-through toggle stays hidden until the relayer slice ships (lock-only today).
        pushToggle.setVisibility(showPushThrough ? VISIBLE : GONE);
        renderToggle(pushToggle, pushLabel(), pushThroughOn);
        renderToggle(incrementToggle, snapLabel(), incrementOn);
        setScrubTimeMs(startMs);
    }

    /** Update the live readout (the object's current start). */
    public void setScrubTimeMs(long ms) {
        displayMs = Math.max(0, ms);
        readout.setText(fmtTime(displayMs));
    }

    @NonNull private String pushLabel() { return getContext().getString(R.string.faditor_lc_sheet_push); }
    @NonNull private String snapLabel() { return getContext().getString(R.string.faditor_lc_sheet_snap); }

    /** A checkbox row: a drawn box beside the label, the label brightening when checked. */
    private void renderToggle(@NonNull TextView t, @NonNull String label, boolean on) {
        t.setText(label);
        t.setTextColor(on ? TXT : TXT_DIM);
        t.setCompoundDrawablesRelative(com.fadcam.ui.faditor.tools.TextOverlayDrawer.Kit.checkbox(getContext(), on, CHECKED, TXT_DIM),
                null, null, null);
        t.setCompoundDrawablePadding(dp(8));
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMinHeight(dp(44));
        // The row is the target and the box is only its picture, so the state has to be SPOKEN.
        t.setContentDescription(label);
        t.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(
                    @NonNull View host, @NonNull android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setCheckable(true);
                info.setChecked(on);
            }
        });
    }

    private void promptJumpToTime() {
        if (listener == null) return;
        final android.widget.EditText in = new android.widget.EditText(getContext());
        in.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        in.setText(fmtTime(displayMs));
        in.setSelectAllOnFocus(true);
        StudioDialog.builder(getContext())
                .setTitle(R.string.studio_object_jump_to_time_title)
                .setView(in)
                .setPositiveButton(R.string.studio_object_jump_go, (d, w) -> {
                    long ms = parseTime(in.getText().toString());
                    if (ms >= 0 && listener != null) listener.onJumpTo(ms);
                })
                .setNegativeButton(R.string.studio_ui_cancel, null)
                .show();
    }

    /** {@code m:ss.mmm}. */
    static String fmtTime(long ms) {
        if (ms < 0) ms = 0;
        long totalSec = ms / 1000;
        long m = totalSec / 60, s = totalSec % 60, millis = ms % 1000;
        return String.format(java.util.Locale.US, "%d:%02d.%03d", m, s, millis);
    }

    /** Parse {@code m:ss.mmm} / {@code ss.mmm} / {@code ss}; -1 if unparseable. */
    static long parseTime(@Nullable String s) {
        if (s == null) return -1;
        s = s.trim();
        if (s.isEmpty()) return -1;
        try {
            long minutes = 0;
            String rest = s;
            int colon = s.indexOf(':');
            if (colon >= 0) {
                minutes = Long.parseLong(s.substring(0, colon).trim());
                rest = s.substring(colon + 1).trim();
            }
            double seconds = Double.parseDouble(rest);
            return Math.max(0, Math.round((minutes * 60 + seconds) * 1000.0));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private int selectableBg() {
        android.util.TypedValue tv = new android.util.TypedValue();
        getContext().getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
        return tv.resourceId;
    }

    private int dp(int v) { return (int) (v * density + 0.5f); }
}
