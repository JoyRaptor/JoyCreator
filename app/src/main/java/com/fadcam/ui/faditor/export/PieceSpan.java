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

    /**
     * The same for a piece of a file whose sound pieces are known by their times: what is missing in it gets its silence where it is
     * missing, before its speed (STU-exportholes), and the clock drift is taken out of what is there.
     */
    static void addTo(@NonNull List<AudioProcessor> aps, float speed, @NonNull long[] pts, int rate, @NonNull SoundHoles holes, long inMs, long outMs) {
        SoundHoles.Fill fill = holes.of(inMs, outMs);
        // The silence before the film's very first sound is outside what ClockFit measures: counted in, it squeezed the clip (STU-latesound).
        long before = pts.length > 0 && pts[0] > inMs * 1000 ? fill.lead * 1_000_000L / rate : 0;
        addTo(aps, speed, ClockFit.of(pts, rate, inMs, outMs, fill.silenceUs() - before), outMs - inMs);
        if (!fill.none()) aps.add(0, new HoleFill(fill, speed));
    }

    /** For the first piece of a row, when it begins in a hole: Media3 starts that one later by itself ({@link HoleFill#firstOfRow}). */
    static void firstOfRow(@NonNull List<AudioProcessor> aps) {
        long later = 0;
        for (AudioProcessor ap : aps) {
            if (ap instanceof HoleFill) later = ((HoleFill) ap).firstOfRow();
            else if (ap instanceof SpanEnd) {
                if (later > 0) ((SpanEnd) ap).later(later);
                return;
            }
        }
    }
}
