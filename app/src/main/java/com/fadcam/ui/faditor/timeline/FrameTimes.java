package com.fadcam.ui.faditor.timeline;

import android.content.Context;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * STU-8c, frames by deep zoom: a film's real frame times, read once per file in the background from its index (every
 * video sample's time, nothing decoded), for {@link FrameGrid}. Phone films change frame rate as they record, so the
 * lines and the playhead's landing places come from these, never from a guessed rate.
 *
 * <p>Also says whether the file can be jumped into ({@link Info#seekable}): a seek to a late frame lands on the
 * keyframe before it. FadCam's own fragmented recordings often cannot; there the per-frame pictures are left out (they
 * would decode from the start of the file), and the lines still show.</p>
 */
final class FrameTimes {

    /** What is known of one film. */
    static final class Info {
        /** Every video frame's presentation time, source microseconds, ascending. */
        final long[] ptsUs;
        final boolean seekable;
        /** About how many frames a second (for the zoom at which lines appear). */
        final float fps;

        Info(long[] ptsUs, boolean seekable) {
            this.ptsUs = ptsUs;
            this.seekable = seekable;
            float f = 30f;
            if (ptsUs.length > 1) {
                long span = ptsUs[ptsUs.length - 1] - ptsUs[0];
                if (span > 0) f = (ptsUs.length - 1) * 1_000_000f / span;
            }
            this.fps = f;
        }
    }

    private static final String TAG = "FrameTimes";
    /** Past this many frames (about two hours at 60 a second) the file is not read: the index alone would be too big. */
    private static final int MAX_FRAMES = 450_000;

    private final Map<String, Info> known = new HashMap<>();
    private final Set<String> reading = new HashSet<>();
    private final Set<String> failed = new HashSet<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "frame-times");
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });
    private final Handler main = new Handler(Looper.getMainLooper());

    /** The film's frames, or null while they are read (then {@code onReady} runs on the main thread once). Main thread. */
    @Nullable
    Info get(@NonNull Context ctx, @NonNull Uri uri, @NonNull Runnable onReady) {
        String key = uri.toString();
        Info i = known.get(key);
        if (i != null || failed.contains(key) || !reading.add(key)) return i;
        final Context app = ctx.getApplicationContext();
        worker.execute(() -> {
            Info read = read(app, uri);
            main.post(() -> {
                reading.remove(key);
                if (read == null) failed.add(key); else known.put(key, read);
                onReady.run();
            });
        });
        return null;
    }

    void shutdown() { worker.shutdownNow(); }

    @Nullable
    private static Info read(@NonNull Context ctx, @NonNull Uri uri) {
        MediaExtractor ex = new MediaExtractor();
        long t0 = System.currentTimeMillis();
        try {
            ex.setDataSource(ctx, uri, null);
            int track = -1;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                String mime = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("video/")) { track = i; break; }
            }
            if (track < 0) return null;
            ex.selectTrack(track);
            long[] buf = new long[4096];
            long[] syncs = new long[256];
            int n = 0, ns = 0;
            while (true) {
                long t = ex.getSampleTime();
                if (t < 0) break;
                if (n == buf.length) {
                    if (n >= MAX_FRAMES) { FLog.w(TAG, "too many frames, not read: " + uri); return null; }
                    buf = java.util.Arrays.copyOf(buf, n * 2);
                }
                buf[n++] = t;
                if ((ex.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                    if (ns == syncs.length) syncs = java.util.Arrays.copyOf(syncs, ns * 2);
                    syncs[ns++] = t;
                }
                if (!ex.advance()) break;
            }
            if (n == 0) return null;
            long[] pts = FrameGrid.sortedUnique(buf, n);
            boolean seekable = seeks(ex, syncs, ns);
            FLog.i(TAG, "read " + pts.length + " frames (" + ns + " keyframes, seekable " + seekable + ") in "
                    + (System.currentTimeMillis() - t0) + " ms");
            return new Info(pts, seekable);
        } catch (Throwable e) {   // an Error too: else the film would stay "being read" for good
            FLog.w(TAG, "could not read the frames of " + uri + ": " + e.getMessage());
            return null;
        } finally {
            ex.release();
        }
    }

    /** Whether a seek to the last keyframe's neighbourhood lands on that keyframe (not on 0, not after it). */
    private static boolean seeks(@NonNull MediaExtractor ex, long[] syncs, int ns) {
        if (ns < 2) return ns == 1;
        long last = syncs[ns - 1];
        ex.seekTo(last + 1, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
        long at = ex.getSampleTime();
        return at == last;
    }
}
