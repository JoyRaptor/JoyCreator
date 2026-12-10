package com.fadcam.ui.capture.voice;

import android.content.Context;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.fadcam.ui.faditor.audio.PcmBlocks;

/**
 * The visualizer in front of the reels: hosts whichever look is chosen and hands it the
 * recorder's sound. Swapping the look swaps the child; the sound feed stays the same.
 */
final class VoiceVisualizer extends FrameLayout implements PcmBlocks.PcmListener {
    private volatile VoiceLookSurface look;
    private boolean running;

    VoiceVisualizer(Context c) {
        super(c);
        setLook(VoiceLooks.chosen(c));
    }

    void setLook(String key) {
        VoiceLookSurface old = look;
        VoiceLookSurface next = VoiceLooks.make(getContext(), key);
        look = next;
        if (old != null) {
            old.release();
            removeView(old.view());
        }
        addView(next.view(), new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        next.setRunning(running);
    }

    void setRunning(boolean on) {
        running = on;
        VoiceLookSurface l = look;
        if (l != null) l.setRunning(on);
    }

    void release() {
        running = false;
        VoiceLookSurface l = look;
        if (l != null) l.release();
    }

    @Override
    public void onPcm(short[] samples, int count, int rate) {
        VoiceLookSurface l = look;
        if (l != null) l.onPcm(samples, count, rate);
    }
}
