package com.fadcam.ui.faditor.export;

import android.content.Context;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.model.Clip;

/**
 * Looks into films while an export is put together. Every thread has a reader of its own, since Android's cannot be
 * shared, and it stays on the film it read last, since opening one is what takes long. {@link #close} on the same thread.
 */
final class FilmReader {

    private static final class Open {
        final MediaMetadataRetriever reader = new MediaMetadataRetriever();
        @Nullable String film;
    }

    @NonNull private final Context context;
    private final ThreadLocal<Open> mine = new ThreadLocal<>();

    FilmReader(@NonNull Context context) { this.context = context; }

    /** The reader, opened on {@code film}. @throws RuntimeException when the film cannot be read */
    @NonNull
    MediaMetadataRetriever on(@NonNull Uri film) {
        Open o = mine.get();
        if (o == null) mine.set(o = new Open());
        String name = film.toString();
        if (!name.equals(o.film)) {
            o.film = null;   // when it fails it is on no film, not on the one before
            o.reader.setDataSource(context, film);
            o.film = name;
        }
        return o.reader;
    }

    void close() {
        Open o = mine.get();
        if (o == null) return;
        mine.remove();
        try { o.reader.release(); } catch (Exception ignored) { }
    }

    /**
     * How wide and how high a clip's film is as it is SEEN; {0, 0} when it cannot be read. A phone held upright films
     * lying down and writes "turned by 90" beside it. Everything the export draws is in the turned shape, so numbers
     * without the turn gave an upright project a lying picture with black bars, and squashed its pictures (2026-08-13).
     */
    @NonNull
    int[] size(@NonNull Clip clip) {
        if (clip.getSourceUri() == null) return new int[]{0, 0};
        try {
            MediaMetadataRetriever r = on(clip.getSourceUri());
            String w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
            String h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
            if (w == null || h == null) return new int[]{0, 0};
            int wide = Integer.parseInt(w), high = Integer.parseInt(h);
            return lying(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION))
                    ? new int[]{high, wide} : new int[]{wide, high};
        } catch (Exception e) {
            FLog.w("FilmReader", "no size for " + clip.getSourceUri(), e);
            return new int[]{0, 0};
        }
    }

    /** Whether the turn written beside a film swaps its sides; one that cannot be read counts as none. */
    private static boolean lying(@Nullable String turn) {
        if (turn == null) return false;
        try {
            return Math.abs(Integer.parseInt(turn)) % 180 == 90;
        } catch (NumberFormatException e) {
            return false;
        }
    }
}
