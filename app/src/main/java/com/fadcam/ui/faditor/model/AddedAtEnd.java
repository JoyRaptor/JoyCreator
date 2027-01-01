package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;

/**
 * What is added at the film's very end (STU-endadd). A small video or a one-picture sprite put down there was seen on the
 * screen but lay past the film, so the exported film lacked it. Both now make the film grow: {@link SpineTail} lays black
 * under them, as it does under a title.
 *
 * <p>The small video carries a mark ({@link Clip#isHoldsFilm}), because only one added at the end does so: in a project
 * saved before this, one that runs past the film is cut there, on the screen and in the film alike, and stays so.
 */
public final class AddedAtEnd {
    /** This near the end is the end: a playhead on the film's last picture. */
    private static final long NEAR_MS = 100;

    private AddedAtEnd() { }

    /** Asked before the small video goes into the project: one that starts where the film ends makes it longer. */
    public static void video(@NonNull Timeline film, @NonNull Clip small) {
        if (small.getOverlayStartMs() >= SpineTail.filmEndMs(film) - NEAR_MS) small.setHoldsFilm(true);
    }

    /** Where a sprite without a length of its own ends: with the project, or at its very end after {@code pictureMs}. */
    public static long spriteEndMs(@NonNull Timeline film, long startMs, long pictureMs) {
        return startMs >= film.getTotalDurationMs() - NEAR_MS ? startMs + pictureMs : Long.MAX_VALUE;
    }

    /** The latest end of a small video the film has to hold; 0 when there is none. */
    static long videosEndMs(@NonNull Timeline film) {
        long end = 0;
        for (Clip c : film.getOverlayClips()) {
            if (!c.isHoldsFilm()) continue;
            long lasts = c.hasLoopExtension() ? c.getVisualDurationMs() : c.getTrimmedDurationMs();
            end = Math.max(end, c.getOverlayStartMs() + Math.max(0, lasts));
        }
        return end;
    }
}
