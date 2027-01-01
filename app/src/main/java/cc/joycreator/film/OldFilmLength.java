package cc.joycreator.film;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.InterruptedIOException;

/**
 * STU-1tl: the length Studio used to believe a film from ffmpeg or OBS had; and CAP-lengthback: the one it believed a take had
 * that stopped on the first picture of a piece. It cut clips to that length as they were
 * opened, so a clip whose saved source length is exactly this one was cut by the fault, not by the person.
 */
public final class OldFilmLength {
    final long oldMs, shortMs;      // 0 where that one was right, or too long
    public final long trueMs;

    private OldFilmLength(long oldMs, long shortMs, long trueMs) {
        this.oldMs = oldMs;
        this.shortMs = shortMs;
        this.trueMs = trueMs;
    }

    /** Null when the film is not one of those (not in fragments, or measured right all along). Reads the file: not on main. */
    @Nullable
    public static OldFilmLength of(@NonNull Context context, @Nullable File file, @NonNull Uri uri) throws InterruptedIOException {
        PieceShelf cache = PieceShelf.get(context);
        FilmPieces index = file != null ? cache.of(file) : cache.of(context, uri);
        return index == null ? null : from(index);
    }

    @Nullable
    static OldFilmLength from(@NonNull FilmPieces index) {
        if (index.count == 0 || !index.complete) return null;
        long real = index.durationUs / 1000, old = lost(index.oldDurationUs / 1000, real), one = lost(index.shortUs / 1000, real);
        return old > 0 || one > 0 ? new OldFilmLength(old, one, real) : null;
    }

    /** Studio let half a second pass. */
    private static long lost(long saidMs, long realMs) { return realMs - saidMs > 500 ? saidMs : 0; }

    /** Whether a clip's saved source length is one of the wrong ones (rounding aside). */
    public boolean cut(long savedSourceMs) {
        return oldMs > 0 && Math.abs(savedSourceMs - oldMs) <= 2 || shortMs > 0 && Math.abs(savedSourceMs - shortMs) <= 2;
    }
}
