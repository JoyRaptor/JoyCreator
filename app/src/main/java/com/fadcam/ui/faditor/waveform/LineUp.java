package com.fadcam.ui.faditor.waveform;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.SpeedSpan;

/**
 * Where a sound goes once {@link TrackAligner} has found the moment two sounds share: the one place this is worked out, for
 * the Studio's "Align by clap" and for Joybot's. The Studio's own used to add the lag instead of taking it away and knew
 * nothing of where the clips stood, so it moved a sound the wrong way.
 */
public final class LineUp {
    private LineUp() {}

    /**
     * Where {@code moves} has to begin on the timeline for the shared moment to be heard at once in both. Below 0 = before
     * the film: not possible, and for the caller to say.
     *
     * @param staysFromMs where in its FILE the first loudness list begins (its in point, unless the list was cut wider)
     * @param movesFromMs the same for the second
     * @param laterMs     {@link TrackAligner.Result#offsetMs}: how much later the moment comes in the second list
     */
    public static long startFor(@NonNull AudioClip stays, long staysFromMs, @NonNull AudioClip moves, long movesFromMs, long laterMs) {
        long intoIt = SpeedSpan.editorRound(moves.getSpeed(), movesFromMs + laterMs - moves.getInPointMs());
        return stays.sourceToTimelineMs(staysFromMs) - intoIt;
    }
}
