package com.fadcam.ui.capture;

import android.content.Context;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.fadcam.ui.capture.voice.VoiceRecordView;
import com.fadcam.ui.faditor.Studio;

/**
 * Capture's Audio mode: the voice recorder (REB-CAM). The Capture screen puts this in its Audio
 * slot and calls {@link #onShown}, {@link #onHidden} and {@link #release}.
 *
 * <p>Step 4 (now): the recording view. Step 5 adds the saved view here (LIST / BOOKMARK toggle,
 * the player's waveform bar, bookmark pills, skip silences, A-B, speed, back/forward): a second
 * child shown after Stop, swapped with {@link VoiceRecordView} by this pane. Step 6 wires
 * {@code OverwriteGuard} to "record from this bookmark".</p>
 *
 * <p>Changing mode or leaving never stops a recording: the engine keeps recording in a microphone
 * service until Stop (in the room or the notification).</p>
 */
public class VoicePane extends FrameLayout {
    private final VoiceRecordView recordView;

    public VoicePane(Context c) {
        super(c);
        setBackgroundColor(Studio.GROUND);
        recordView = new VoiceRecordView(c);
        addView(recordView, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    public void onShown() { recordView.onShown(); }

    /** Stops the visualizer; a recording carries on. */
    public void onHidden() { recordView.onHidden(); }

    /** The screen is going away: let go of drawing. A recording carries on until Stop. */
    public void release() { recordView.release(); }
}
