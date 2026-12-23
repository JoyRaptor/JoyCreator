package com.fadcam.playback;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.InterruptedIOException;

/**
 * STU-1tl: the length Studio used to believe a film from ffmpeg or OBS had. It cut clips to that length as they were
 * opened, so a clip whose saved source length is exactly this one was cut by the fault, not by the person.
 */
public final class OldFilmLength {
    public final long oldMs;
    public final long trueMs;

    OldFilmLength(long oldMs, long trueMs) {
        this.oldMs = oldMs;
        this.trueMs = trueMs;
    }

    /** Null when the film is not one of those (not in fragments, or measured right all along). Reads the file: not on main. */
    @Nullable
    public static OldFilmLength of(@NonNull Context context, @Nullable File file, @NonNull Uri uri) throws InterruptedIOException {
        FragmentedMp4IndexCache cache = FragmentedMp4IndexCache.get(context);
        FragmentedMp4IndexBuilder.FragmentIndex index = file != null ? cache.of(file) : cache.of(context, uri);
        return index == null ? null : from(index);
    }

    @Nullable
    static OldFilmLength from(@NonNull FragmentedMp4IndexBuilder.FragmentIndex index) {
        if (!index.isSeekable || !index.complete) return null;
        long old = index.oldDurationUs / 1000, real = index.durationUs / 1000;
        return real - old > 500 ? new OldFilmLength(old, real) : null;   // Studio let half a second pass
    }

    /** Whether a clip's saved source length is the old one (rounding aside). */
    public boolean cut(long savedSourceMs) {
        return Math.abs(savedSourceMs - oldMs) <= 2;
    }
}
