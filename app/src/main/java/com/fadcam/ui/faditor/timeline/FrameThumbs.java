package com.fadcam.ui.faditor.timeline;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * STU-8c, frames by deep zoom: each frame's own picture on the film strip once a frame is wide enough
 * ({@link FrameGrid#PICTURES_DP}). Pictures are taken at the frame's exact time ({@link FilmstripSweepExtractor}: the
 * first decoded frame at or after the target), only for the frames on screen, one batch at a time; the newest request
 * wins when the timeline moves on before a batch is done. Until a frame's picture arrives the ordinary strip shows.
 */
final class FrameThumbs {

    /** Frames asked for in one batch: about a screen's width at the widest frames. */
    private static final int BATCH = 24;

    private final LruCache<String, Bitmap> cache = new LruCache<>(160);
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "frame-thumbs");
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });
    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean busy;
    /** Films whose pictures could not be taken: not asked again (each draw would ask). */
    private final java.util.Set<String> failed = new java.util.HashSet<>();
    @Nullable private Runnable next;

    private static String key(@NonNull Uri uri, long ptsUs, int size) { return uri + "|" + ptsUs + "|" + size; }

    /** The picture of the frame at {@code ptsUs}, or null while it is not taken yet. Main thread. */
    @Nullable
    Bitmap get(@NonNull Uri uri, long ptsUs, int size) {
        Bitmap b = cache.get(key(uri, ptsUs, size));
        return b != null && !b.isRecycled() ? b : null;
    }

    /**
     * Take the pictures of {@code ptsUs[from..to)} not taken yet (at most {@link #BATCH}); {@code onReady} runs on the
     * main thread when they are in. Main thread.
     */
    void want(@NonNull Context ctx, @NonNull Uri uri, @NonNull long[] ptsUs, int from, int to, int size,
              @NonNull Runnable onReady) {
        if (failed.contains(uri.toString())) return;
        long[] missing = new long[Math.min(BATCH, Math.max(0, to - from))];
        int n = 0;
        for (int i = Math.max(0, from); i < Math.min(to, ptsUs.length) && n < missing.length; i++) {
            if (get(uri, ptsUs[i], size) == null) missing[n++] = ptsUs[i];
        }
        if (n == 0) return;
        final long[] targets = java.util.Arrays.copyOf(missing, n);
        final Context app = ctx.getApplicationContext();
        Runnable job = () -> {
            long t0 = System.currentTimeMillis();
            List<Bitmap> got;
            try {
                got = FilmstripSweepExtractor.sweep(app, uri, targets, size);
            } catch (Throwable e) {   // a throw would leave this busy for good: nothing more would ever be asked
                com.fadcam.FLog.w("FrameThumbs", "frame pictures threw: " + e);
                got = null;
            }
            final List<Bitmap> result = got;
            com.fadcam.FLog.i("FrameThumbs", (result == null ? "could not take " : "took ") + targets.length
                    + " frame pictures (" + size + " px) in " + (System.currentTimeMillis() - t0) + " ms");
            main.post(() -> {
                if (result == null) failed.add(uri.toString());
                else {
                    for (int i = 0; i < targets.length && i < result.size(); i++) {
                        if (result.get(i) != null) cache.put(key(uri, targets[i], size), result.get(i));
                    }
                }
                busy = false;
                onReady.run();
                Runnable later = next;
                next = null;
                if (later != null) later.run();
            });
        };
        if (busy) {
            next = () -> want(ctx, uri, ptsUs, from, to, size, onReady);   // the newest request replaces an older one
            return;
        }
        busy = true;
        worker.execute(job);
    }

    void shutdown() { worker.shutdownNow(); }
}
