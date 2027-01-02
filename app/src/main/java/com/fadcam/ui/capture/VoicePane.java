package com.fadcam.ui.capture;

import androidx.annotation.Nullable;
import androidx.annotation.NonNull;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.fadcam.ui.capture.voice.VoiceEngine;
import com.fadcam.ui.capture.voice.VoicePlayView;
import com.fadcam.ui.capture.voice.VoiceRecordView;
import com.fadcam.ui.capture.voice.VoiceRecording;

/**
 * Capture's Audio mode: the voice recorder (REB-CAM). The Capture screen puts this in its Audio
 * slot and calls {@link #onShown}, {@link #onHidden} and {@link #release}.
 *
 * <p>Two children, one shown at a time: {@link VoiceRecordView} while recording, paused, or with
 * nothing recorded yet; {@link VoicePlayView} (the saved view, step 5) once a recording is stopped
 * and saved, or reopened. Record more in the saved view switches to the recording view and
 * appends; its Play back pill comes back. "Record from here" (a bookmark's row, or the play
 * line) records over the rest behind a confirm card ({@code VoiceOverwriteCard}, {@code OverwriteGuard}); one Undo
 * brings the old sound back.</p>
 *
 * <p>Changing mode or leaving never stops a recording: the engine keeps recording in a microphone
 * service until Stop (in the room or the notification).</p>
 */
public class VoicePane extends FrameLayout implements VoiceEngine.Listener {
    private final VoiceEngine engine;
    private final VoiceRecordView recordView;
    private final VoicePlayView playView;
    private final android.widget.ScrollView plays;
    private boolean shown;
    /** Record more was pressed: stay on the recording view until a Stop (or Play back). */
    private boolean recordAsked;
    private boolean wasActive;

    public VoicePane(Context c) {
        super(c);
        engine = VoiceEngine.get(c);
        recordView = new VoiceRecordView(c);
        playView = new VoicePlayView(c);
        LayoutParams full = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        addView(recordView, full);
        // large letters on a small phone: what does not fit is scrolled to, never cut
        plays = new android.widget.ScrollView(c);
        plays.setFillViewport(true);
        plays.setVerticalScrollBarEnabled(false);
        plays.addView(playView, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(plays, new LayoutParams(full));
        playView.setOnRecordMore(() -> {
            recordAsked = true;
            pick();
            recordView.recordMore();
        });
        recordView.setOnPlayback(() -> {
            recordAsked = false;
            pick();
        });
        wasActive = engine.isActive();
        pick();
    }

    /** Capture's wall glows round this while a voice is recorded, and is told the moment it begins, rests or ends. */
    View recordButton() { return recordView.recordButton(); }

    void setOnChange(@NonNull Runnable told) { onChange = told; }

    @Nullable private Runnable onChange;

    public void onShown() {
        if (shown) return;
        shown = true;
        engine.addListener(this);
        pick();
    }

    /** Stops the visualizer and pauses playback; a recording carries on. */
    public void onHidden() {
        if (!shown) return;
        shown = false;
        engine.removeListener(this);
        recordView.onHidden();
        playView.onHidden();
    }

    /** The screen is going away: let go of drawing and the player. A recording carries on until Stop. */
    public void release() {
        onHidden();
        recordView.release();
        playView.release();
    }

    @Override
    public void onVoiceChanged() {
        if (onChange != null) onChange.run();
        boolean active = engine.isActive();
        if (wasActive && !active) recordAsked = false;   // Stop: show what was saved
        wasActive = active;
        pick();
    }

    /** Shows the saved view when stopped with something recorded, else the recording view. */
    private void pick() {
        VoiceRecording r = engine.recording();
        boolean saved = !engine.isActive() && !recordAsked && r != null && r.lengthMs() > 0;
        recordView.setVisibility(saved ? View.GONE : View.VISIBLE);
        plays.setVisibility(saved ? View.VISIBLE : View.GONE);
        if (!shown) return;
        if (saved) {
            recordView.onHidden();
            playView.onShown();
        } else {
            playView.onHidden();
            recordView.onShown();
        }
    }
}
