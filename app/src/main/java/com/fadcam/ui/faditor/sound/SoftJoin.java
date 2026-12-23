package com.fadcam.ui.faditor.sound;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.model.AudioClip;

import java.util.List;

/**
 * Where two pieces of one recording meet with a stretch missing between them, the sound jumps, and a jump clicks.
 * The end of the first piece goes down and the start of the next comes up over a few thousandths of a second, too
 * short to hear as a fade. A plain split (nothing missing) plays straight on and is left alone.
 */
public final class SoftJoin {
    private SoftJoin() {}

    /** How long each side of a join takes, in timeline ms. */
    public static final long MS = 8L;

    /**
     * The soft start and end of one kept piece of {@code clip}: {in, out}, 0 where there is no join.
     *
     * @param first whether the piece starts where the clip starts (else a jump inside the clip is before it)
     * @param last  whether the piece ends where the clip ends (else a jump is after it)
     */
    @NonNull
    public static long[] of(@NonNull List<AudioClip> lane, @NonNull AudioClip clip, boolean first, boolean last) {
        boolean in = !first, out = !last;
        for (AudioClip o : lane) {
            if (o == clip) continue;
            if (first && Seams.isSeam(o, clip)) in = true;
            if (last && Seams.isSeam(clip, o)) out = true;
        }
        return new long[]{in ? MS : 0L, out ? MS : 0L};
    }
}
