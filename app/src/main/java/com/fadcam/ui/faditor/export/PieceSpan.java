package com.fadcam.ui.faditor.export;

import androidx.annotation.NonNull;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.SonicAudioProcessor;

import java.util.List;

/** The first steps of every piece of sound, in the export and in the preview: its speed, then its end ({@link SpanEnd}). */
public final class PieceSpan {
    private PieceSpan() {}

    /**
     * Puts them in front of {@code aps}.
     *
     * @param speed    the user's
     * @param fit      what takes the source's clock drift out (ClockFit), 1 for none
     * @param sourceMs how much of the source plays; 0 or less = to its end
     */
    public static void addTo(@NonNull List<AudioProcessor> aps, float speed, float fit, long sourceMs) {
        int at = 0;
        float s = speed * fit;
        if (Math.abs(s - 1f) >= 1e-5f) {
            SonicAudioProcessor sonic = new SonicAudioProcessor();
            sonic.setSpeed(s);   // pitch stays 1: time-stretch, not tape speed
            aps.add(at++, sonic);
        }
        if (sourceMs > 0) aps.add(at, new SpanEnd(Math.max(1L, (long) (sourceMs / Math.max(0.1f, speed))) * 1000L));
    }
}
