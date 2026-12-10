package com.fadcam.ui.capture.voice;

import android.view.View;

/** One visualizer look hosted in the recorder: built-in bars, a Studio style or a VisLab look. */
interface VoiceLookSurface {
    View view();

    /** A block of 16-bit mono samples, on the recorder's thread. */
    void onPcm(short[] samples, int count, int rate);

    /** Animating while the recorder is on screen; still and free while hidden. */
    void setRunning(boolean on);

    void release();
}
