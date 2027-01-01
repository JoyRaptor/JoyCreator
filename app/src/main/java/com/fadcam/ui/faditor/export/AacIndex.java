package com.fadcam.ui.faditor.export;

import android.content.Context;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.FLog;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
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
                long[] pts = table(context, uri);
                int n = pts != null ? pts.length : 0;
                if (pts == null) {
                    ex.selectTrack(i);
                    pts = walk(ex);
                    n = pts.length;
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
        // Where the sample table and Android's reader disagree about the sound's start, the reader is right: the pieces come by its times.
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

    /** Every piece's time from the film's own table, a picked film's too; null when it has none that is understood. */
    @Nullable
    static long[] table(@NonNull Context context, @NonNull Uri uri) {
        if ("file".equals(uri.getScheme())) return uri.getPath() == null ? null : Mp4AudioTimes.read(new File(uri.getPath()));
        if (!"content".equals(uri.getScheme())) return null;
        try (ParcelFileDescriptor film = context.getContentResolver().openFileDescriptor(uri, "r")) {
            if (film == null) return null;
            try (FileInputStream in = new FileInputStream(film.getFileDescriptor())) { return Mp4AudioTimes.read(in.getChannel()); }
        } catch (IOException | RuntimeException e) {
            return null;    // Android's reader has its own way to it
        }
    }

    /** So many pieces at one and the same time, and the reader does not get on: no recorder gives a tenth of that at once. */
    private static final int STILL = 1000;

    /**
     * When each piece of the chosen track plays, by Android's reader. It says itself when there are no more: a time is no sign of that,
     * as in many films from elsewhere the first piece plays a little before 0, and up to 2027-01-01 such a film had no times at all
     * (STU-aacindex: its holes were closed and its clock not evened out, so the sound ran away from the picture).
     */
    @NonNull
    static long[] walk(@NonNull MediaExtractor ex) throws IOException {
        long[] pts = new long[4096];
        int n = 0, still = 0;
        while (ex.getSampleTrackIndex() >= 0) {
            long t = ex.getSampleTime();
            still = n > 0 && t == pts[n - 1] ? still + 1 : 0;
            if (still >= STILL) throw new IOException("the reader stands still at " + t + " us");
            if (n == pts.length) pts = Arrays.copyOf(pts, n * 2);
            pts[n++] = t;
            if (!ex.advance()) break;
        }
        return Arrays.copyOf(pts, n);
    }
}
