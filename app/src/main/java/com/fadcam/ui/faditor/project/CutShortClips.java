package com.fadcam.ui.faditor.project;

import androidx.annotation.NonNull;

import com.fadcam.playback.OldFilmLength;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.Timeline;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * STU-1tl: clips an older build cut short as it opened them, found by the wrong length it saved with them
 * ({@link OldFilmLength}), and put back. A clip the person trimmed to end earlier keeps that end.
 */
public final class CutShortClips {
    private CutShortClips() {}

    /** The clips whose end the fault cut off. {@code films}: each source with an old length, by its address. */
    @NonNull
    public static List<Clip> find(@NonNull Timeline tl, @NonNull Map<String, OldFilmLength> films) {
        List<Clip> out = new ArrayList<>();
        for (int i = 0; i < tl.getClipCount(); i++) {
            Clip c = tl.getClip(i);
            if (film(c, films) != null && Math.abs(c.getOutPointMs() - c.getSourceDurationMs()) <= 2) out.add(c);
        }
        return out;
    }

    /** How much film {@link #putBack} would bring back. */
    public static long missingMs(@NonNull Timeline tl, @NonNull Map<String, OldFilmLength> films) {
        long ms = 0;
        for (Clip c : find(tl, films)) ms += films.get(c.getSourceUri().toString()).trueMs - c.getOutPointMs();
        return ms;
    }

    /** Keeps every clip's end as it is and only corrects the film's length, so the clips are not found again. */
    public static void leave(@NonNull Timeline tl, @NonNull Map<String, OldFilmLength> films) {
        for (int i = 0; i < tl.getClipCount(); i++) {
            OldFilmLength film = film(tl.getClip(i), films);
            if (film != null) tl.getClip(i).setSourceDurationMs(film.trueMs);
        }
    }

    /** Ends each of them at the film's real end, and lets every clip of those films reach it. Returns the time put back. */
    public static long putBack(@NonNull Timeline tl, @NonNull Map<String, OldFilmLength> films) {
        long ms = 0;
        List<Clip> cut = find(tl, films);
        for (int i = 0; i < tl.getClipCount(); i++) {
            Clip c = tl.getClip(i);
            OldFilmLength film = film(c, films);
            if (film == null) continue;
            c.setSourceDurationMs(film.trueMs);
            if (!cut.contains(c)) continue;
            ms += film.trueMs - c.getOutPointMs();
            c.setOutPointMs(film.trueMs);
        }
        return ms;
    }

    private static OldFilmLength film(Clip c, Map<String, OldFilmLength> films) {
        if (c == null || c.isImageClip() || c.isGeneratedSlide() || c.getSourceUri() == null) return null;
        OldFilmLength f = films.get(c.getSourceUri().toString());
        return f != null && f.cut(c.getSourceDurationMs()) ? f : null;
    }
}
