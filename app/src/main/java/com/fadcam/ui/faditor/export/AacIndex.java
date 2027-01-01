package com.fadcam.ui.faditor.export;

import android.content.Context;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.FLog;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** When each packet of a file's AAC sound plays, from its index (no decoding), read once for each file; what {@link ClockFit} needs. */
public final class AacIndex {
    private static final ConcurrentHashMap<String, AacIndex> READ = new ConcurrentHashMap<>();
    private static final AacIndex NONE = new AacIndex(new long[0], 1);

    final long[] pts;
    final int sampleRate;
    /** Where sound is missing; reckoned at the first asking, from the times alone. */
    @Nullable private SoundHoles holes;
    /** The sound is stamped in bunches ({@link SoundStamps}): the file's times and the right ones. The export alone goes by these so far. */
    @Nullable final BunchReader.Times bunch;
    @Nullable private SoundHoles rightHoles;

    private AacIndex(long[] pts, int sampleRate) { this(pts, sampleRate, null); }

    private AacIndex(long[] pts, int sampleRate, @Nullable BunchReader.Times bunch) {
        this.pts = pts;
        this.sampleRate = sampleRate;
        this.bunch = bunch;
    }

    /** When each piece is heard: {@link #pts}, but for a bunched file. */
    @NonNull
    long[] right() { return bunch == null ? pts : bunch.right; }

    /** {@link #holes} by {@link #right}. */
    @NonNull
    synchronized SoundHoles rightHoles() {
        if (bunch == null) return holes();
        if (rightHoles == null) rightHoles = SoundHoles.in(bunch.right, sampleRate);
        return rightHoles;
    }

    /** What {@link #of} found for this file, or null. Never reads. */
    @Nullable
    static AacIndex known(@NonNull Uri uri) {
        AacIndex ix = READ.get(uri.toString());
        return ix == NONE ? null : ix;
    }

    @NonNull
    synchronized SoundHoles holes() {
        if (holes == null) holes = SoundHoles.in(pts, sampleRate);
        return holes;
    }

    /** What takes the clock drift out of a piece (1: none, or nothing known). Reads the file's index if nobody has. */
    @WorkerThread
    public static float fit(@NonNull Context context, @NonNull Uri uri, long inMs, long outMs) {
        AacIndex ix = of(context, uri, s -> FLog.d("AacIndex", s));
        return ix == null ? 1f : ClockFit.of(ix.pts, ix.sampleRate, inMs, outMs);
    }

    /** {@link #fit} when the index has been read, or NaN. Never reads. */
    public static float fitIfKnown(@NonNull Uri uri, long inMs, long outMs) {
        AacIndex ix = READ.get(uri.toString());
        return ix == null ? Float.NaN : ix == NONE ? 1f : ClockFit.of(ix.pts, ix.sampleRate, inMs, outMs);
    }

    /** Where the sound of a file has holes, or null when it has none or its index cannot be read. Reads the index if nobody has. */
    @Nullable
    @WorkerThread
    public static SoundHoles holes(@NonNull Context context, @NonNull Uri uri) {
        AacIndex ix = of(context, uri, s -> FLog.d("AacIndex", s));
        return ix == null || ix.holes().none() ? null : ix.holes();
    }

    @Nullable
    @WorkerThread
    static AacIndex of(@NonNull Context context, @NonNull Uri uri, @NonNull Consumer<String> trace) {
        String key = uri.toString();
        AacIndex cached = READ.get(key);
        if (cached != null) return cached == NONE ? null : cached;
        long t0 = System.currentTimeMillis();
        AacIndex result = NONE;
        MediaExtractor ex = new MediaExtractor();
        try {
            ex.setDataSource(context, uri, null);
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                if (!MediaFormat.MIMETYPE_AUDIO_AAC.equals(f.getString(MediaFormat.KEY_MIME))) continue;
                // 1024 samples a frame holds for AAC Main/LC/LTP only; HE-AAC (SBR) doubles it.
                ByteBuffer csd = f.getByteBuffer("csd-0");
                int aot = csd != null && csd.remaining() > 0 ? (csd.get(csd.position()) & 0xFF) >> 3 : 0;
                if ((aot != 1 && aot != 2 && aot != 4) || !f.containsKey(MediaFormat.KEY_SAMPLE_RATE)) break;
                int rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                // The sample table first (milliseconds); walking the extractor reads every frame's bytes (18 s for the
                // 48-min lecture).
                long[] pts = "file".equals(uri.getScheme()) && uri.getPath() != null ? Mp4AudioTimes.read(new File(uri.getPath())) : null;
                int n = pts != null ? pts.length : 0;
                if (pts == null) {
                    ex.selectTrack(i);
                    pts = new long[4096];
                    long t;
                    while ((t = ex.getSampleTime()) >= 0) {
                        if (n == pts.length) pts = Arrays.copyOf(pts, n * 2);
                        pts[n++] = t;
                        if (!ex.advance()) break;
                    }
                }
                if (n >= 2 && rate > 0) {
                    pts = Arrays.copyOf(pts, n);
                    Arrays.sort(pts);
                    result = new AacIndex(pts, rate, bunch(ex, i, pts, rate));
                    if (result.bunch != null) trace.accept("AUDIO_CLOCK " + uri.getLastPathSegment() + ": stamped in bunches, a piece up to " + result.bunch.most / 1000 + " ms before it is heard");
                    double heldS = n * 1024.0 / rate, spanS = (pts[n - 1] - pts[0]) / 1e6 + 1024.0 / rate;
                    trace.accept(String.format(Locale.US, "AUDIO_CLOCK %s: %d frames = %.3f s of sound over %.3f s of timestamps (%+.4f%%), read in %d ms",
                            uri.getLastPathSegment(), n, heldS, spanS, (heldS / spanS - 1) * 100, System.currentTimeMillis() - t0));
                }
                break;
            }
        } catch (Exception e) {
            FLog.w("AacIndex", "cannot read " + uri + " - no clock fit", e);
        } finally {
            ex.release();
        }
        READ.put(key, result);
        return result == NONE ? null : result;
    }

    @Nullable
    private static BunchReader.Times bunch(MediaExtractor ex, int track, long[] pts, int rate) {
        long[] right = SoundStamps.right(pts, rate);
        if (right == pts) return null;
        // The sample table does not say when the sound begins later than the picture; Android's reader does.
        ex.selectTrack(track);
        ex.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
        long first = ex.getSampleTime(), late = first < 0 ? 0 : first - pts[0];
        if (late == 0) return new BunchReader.Times(pts, right);
        long[] file = pts.clone();
        for (int k = 0; k < file.length; k++) {
            file[k] += late;
            right[k] += late;
        }
        return new BunchReader.Times(file, right);
    }
}
