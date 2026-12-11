package com.fadcam.fadrec.ui;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.TooltipCompat;

import com.fadcam.ui.capture.RecordButton;

/**
 * The screen-recorder helper's record control in the shared Capture look (owner 12-10, REM-overlay): the shared
 * {@link RecordButton} drawn inside an existing tile, so the tile keeps its click handler and the service keeps
 * its start/stop logic. The tile's old icon and label are hidden, its coloured background removed.
 */
final class OverlayRecord {

    private OverlayRecord() {}

    /** Puts a RecordButton in {@code tile} (hides what was in it) and returns it; taps still reach the tile. */
    @NonNull
    static RecordButton into(@NonNull ViewGroup tile, @NonNull CharSequence hover) {
        for (int i = 0; i < tile.getChildCount(); i++) tile.getChildAt(i).setVisibility(View.GONE);
        tile.setBackground(null);
        tile.setContentDescription(hover);
        TooltipCompat.setTooltipText(tile, hover);
        RecordButton rb = new RecordButton(tile.getContext());
        rb.setClickable(true);
        rb.setFocusable(true);
        rb.setOnClickListener(v -> tile.performClick());
        rb.setTag("overlay-record-button");
        int size = Math.round(52 * tile.getResources().getDisplayMetrics().density);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
        lp.gravity = Gravity.CENTER;
        tile.addView(rb, lp);
        return rb;
    }

    static void show(RecordButton rb, boolean recording, boolean paused) {
        if (rb == null) return;
        rb.setRecording(recording);
        rb.setPaused(paused);
    }
}
