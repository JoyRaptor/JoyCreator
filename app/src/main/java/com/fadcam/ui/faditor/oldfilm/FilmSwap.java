package com.fadcam.ui.faditor.oldfilm;

import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.Timeline;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Every piece of one film plays another file from now on, however often it was cut, and as a picture in picture too: what was
 * done to the pieces, their names, words, clean sound and places stay ({@link Clip#relinked}). {@link #back} gives the very
 * pieces back that were there, so older steps of Undo still find them.
 */
public final class FilmSwap {
    private final Timeline film;
    private final Map<Clip, Clip> pieces = new LinkedHashMap<>(), pips = new LinkedHashMap<>();

    private FilmSwap(Timeline film) { this.film = film; }

    /** Null when nothing plays {@code was}. */
    @Nullable
    public static FilmSwap of(@NonNull Timeline film, @NonNull Uri was, @NonNull Uri now) {
        FilmSwap s = new FilmSwap(film);
        for (Clip c : film.getClips()) if (was.equals(c.getSourceUri())) s.pieces.put(c, c.relinked(now));
        for (Clip c : film.getOverlayClips()) if (was.equals(c.getSourceUri())) s.pips.put(c, c.relinked(now));
        return s.pieces.isEmpty() && s.pips.isEmpty() ? null : s;
    }

    public void apply() {
        for (Map.Entry<Clip, Clip> e : pieces.entrySet()) spine(e.getKey(), e.getValue());
        for (Map.Entry<Clip, Clip> e : pips.entrySet()) film.replaceOverlayClip(e.getKey(), e.getValue());
    }

    public void back() {
        for (Map.Entry<Clip, Clip> e : pieces.entrySet()) spine(e.getValue(), e.getKey());
        for (Map.Entry<Clip, Clip> e : pips.entrySet()) film.replaceOverlayClip(e.getValue(), e.getKey());
    }

    private void spine(Clip out, Clip in) {
        for (int i = 0; i < film.getClipCount(); i++) {
            if (film.getClip(i) != out) continue;
            film.removeClip(i);
            film.addClip(i, in);
            return;
        }
    }
}
