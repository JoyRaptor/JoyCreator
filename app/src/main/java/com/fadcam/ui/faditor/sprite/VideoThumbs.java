package com.fadcam.ui.faditor.sprite;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.IntSupplier;

/** P059: small pictures of moments of a clip, read one after another off the screen's thread and handed over on it. */
final class VideoThumbs {
    private final ExecutorService reader = Executors.newSingleThreadExecutor(r -> new Thread(r, "video-thumbs"));
    private final Handler main = new Handler(Looper.getMainLooper());
    private final MediaMetadataRetriever clip = new MediaMetadataRetriever();
    private volatile boolean closed;

    /** Opens the clip; {@code length} hears how long it is in milliseconds, 0 when it cannot be read. */
    VideoThumbs(@NonNull Context ctx, @NonNull Uri video, @NonNull Consumer<Long> length) {
        reader.execute(() -> {
            long ms = 0;
            try {
                clip.setDataSource(ctx, video);
                String d = clip.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                ms = d == null ? 0 : Long.parseLong(d);
            } catch (Exception | OutOfMemoryError ignored) {
                // (told as 0; making the sheet says it in words)
            }
            final long found = ms;
            main.post(() -> { if (!closed) length.accept(found); });
        });
    }

    /** {@code still}: the number the pictures are asked under; once it is another one, they are not wanted any more. */
    void read(long atUs, int edge, int asked, @NonNull IntSupplier still, @NonNull Consumer<Bitmap> done) {
        if (closed) return;
        reader.execute(() -> {
            if (closed || still.getAsInt() != asked) return;
            final Bitmap b = small(atUs, edge);
            if (b != null) main.post(() -> { if (!closed && still.getAsInt() == asked) done.accept(b); });
        });
    }

    @Nullable
    private Bitmap small(long atUs, int edge) {
        try {
            if (Build.VERSION.SDK_INT >= 27) return clip.getScaledFrameAtTime(atUs, MediaMetadataRetriever.OPTION_CLOSEST, edge, edge);
            Bitmap f = clip.getFrameAtTime(atUs, MediaMetadataRetriever.OPTION_CLOSEST);
            if (f == null) return null;
            float s = Math.min(1f, edge / (float) Math.max(f.getWidth(), f.getHeight()));
            return Bitmap.createScaledBitmap(f, Math.max(1, Math.round(f.getWidth() * s)), Math.max(1, Math.round(f.getHeight() * s)), true);
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }

    void close() {
        if (closed) return;
        closed = true;
        reader.execute(() -> {
            try { clip.release(); } catch (Exception ignored) { }
        });
        reader.shutdown();
    }
}
