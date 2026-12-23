package com.fadcam.ui.faditor.audio;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.ItemOpsBind;

import java.util.ArrayList;
import java.util.List;

/**
 * Clean (cut the silences) for an AUDIO clip: the clip becomes one piece per kept range, laid
 * back to back from where the clip started, so the gaps close up inside the clip's own span.
 * The video version splits a film clip the same way ({@code applySilenceCuts}); audio pieces
 * keep every setting of the original (volume, effects, bake) because each is a copy, and their curves are re-timed by
 * the one cut rule ({@link ItemOpsBind#cut}), so a fade or a dip stays on its sound instead of starting again in every
 * piece. What else is on the timeline follows through {@code model/SoundCutRipple}.
 *
 * <p>Pure: no timeline, no undo. The editor swaps the original for these pieces as one step.
 */
public final class AudioSilenceCut {

    private AudioSilenceCut() {}

    /**
     * @param keepRanges source-time ranges to keep, in order (SilenceDetector's answer).
     * @return the pieces, or an empty list when there is nothing to cut (one range or none).
     */
    @NonNull
    public static List<AudioClip> pieces(@NonNull AudioClip original,
                                         @NonNull List<long[]> keepRanges) {
        List<AudioClip> out = new ArrayList<>();
        if (keepRanges.size() <= 1) return out;
        long at = original.getOffsetMs();
        for (long[] r : keepRanges) {
            long in = Math.max(r[0], original.getInPointMs());
            long end = Math.min(r[1], original.getOutPointMs());
            AudioClip piece = piece(original, in, end, at);
            if (piece == null) continue;
            at += piece.getTrimmedDurationMs();
            out.add(piece);
        }
        if (out.size() <= 1) out.clear();
        return out;
    }

    /** One piece: {@code original}'s source from {@code in} to {@code end}, laid at {@code atMs}; null when empty. */
    @Nullable
    public static AudioClip piece(@NonNull AudioClip original, long in, long end, long atMs) {
        if (end <= in) return null;
        AudioClip[] halves = ItemOpsBind.cut(original, original.sourceToTimelineMs(in), 1);
        AudioClip piece = halves != null ? halves[1] : new AudioClip(original);
        piece.setInPointMs(in);
        piece.setOutPointMs(end);
        piece.setOffsetMs(atMs);
        return piece;
    }
}
