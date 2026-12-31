package com.fadcam.ui.faditor.export;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.WaveformOverlayInstance;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;

/**
 * Whether something is on the film's picture at a moment. A picture stands from its moment until the next one, so what ends at
 * that very moment is not on it: ended on a cut, it would show on the next clip's first picture. (The paused preview counts the
 * end as inside, for a playhead that rests at the end of the project; a millisecond on, the two agree.)
 */
final class FilmMoment {
    private FilmMoment() {}

    static boolean shows(@NonNull TextOverlayItem o, long ms) {
        return o.isVisibleAt(ms) && within(ms, o.getStartMs(), o.getEndMs());
    }

    static boolean shows(@NonNull SpriteOverlayItem o, long ms) {
        return o.isVisibleAt(ms) && within(ms, o.getStartMs(), o.getEndMs());
    }

    static boolean shows(@NonNull WaveformOverlayInstance o, long ms) {
        return within(ms, o.getStartMs(), o.getEndMs());
    }

    /** A small film on a layer. */
    static boolean shows(@NonNull Clip pip, long ms) {
        long start = pip.getOverlayStartMs();
        return within(ms, start, start + Math.max(0L, pip.getTrimmedDurationMs()));
    }

    /** One without any length keeps the one picture it starts on. */
    static boolean within(long ms, long start, long end) {
        return ms >= start && (ms < end || end <= start && ms == start);
    }
}
