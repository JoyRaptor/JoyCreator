package com.fadcam.ui.faditor.audio;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;

/**
 * PTK-1 "Clean my voice" from the player: the deluxe Clean-up "Do it all" bake (VOX-1/VOX-2: noise, room echo, hum
 * &amp; ring, good-mic polish, even loudness) over a whole file, written as AAC in an MP4 box. The same render Studio's
 * sound drawer runs ({@link VoiceCleanBake}), one at a time on the app's neural worker; no project is involved.
 */
public final class VoiceCleanFile {

    public interface Done {
        /** On the worker thread: null when {@code out} holds the cleaned sound. */
        void finished(@Nullable String error);

        /** Told just before {@link #finished}: the sound is cleaned, but its loudness could not be evened out. */
        default void notLevelled() { }
    }

    private VoiceCleanFile() {}

    /**
     * @param input FFmpeg's name for the source (a path, or a {@code saf:} link)
     * @param out   where the cleaned sound goes (AAC in MP4)
     * @return calls it off ({@code done} still comes, with an error)
     */
    @NonNull
    public static Runnable clean(@NonNull Context app, @NonNull Uri source, @NonNull String input, long durationMs,
                             @NonNull File out, @Nullable BakedAudioCache.ProgressListener progress,
                             @NonNull Done done) {
        BakedAudioCache.Request r = new BakedAudioCache.Request(source, 0L, Math.max(1L, durationMs), VoiceCleanChains.ALL);
        VoiceCleanBake.Job job = VoiceCleanBake.start(app.getApplicationContext(), input, r, out, progress, (error, found, levelled, workMs) -> {
            if (error == null && !levelled) done.notLevelled();
            done.finished(error);
        });
        return job::cancel;
    }
}
