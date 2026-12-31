package com.fadcam.ui.faditor.waveform;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.model.BandedWaveformData;

import cc.joycreator.tape.HalfTape;
import cc.joycreator.tape.SightFirst;
import cc.joycreator.tape.TapeGrowth;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Decodes an audio (or video's-audio) source to PCM via MediaCodec and splits it into the four
 * tape bands with cascaded {@link Biquad} IIR filters, reducing each band to a per-hop RMS
 * envelope ({@link BandedWaveformData}). This is the Android port of the prototype's WebAudio
 * {@code renderBand} + {@code rmsEnvelope}; it stays O(n) and flat in memory.
 *
 * <p>PERF (F9, PERF_SPEC_LONGFILE_20260718 — a 45-min source took minutes single-threaded):
 * <ul>
 *   <li><b>Chunked mode</b> — when the container seeks reliably (verified by a probe seek),
 *   the span splits into up to {@link #PARALLELISM} ranges, each decoded + filtered on its own
 *   worker with its own codec; a {@link #PREROLL_MS} pre-roll warms the IIR state at each
 *   boundary so the stitched envelope is visually identical to a serial pass.</li>
 *   <li><b>Pipelined mode</b> — raw FadCam fMP4 has no index, so the platform extractor can't
 *   seek it: one sequential decode, but the band DSP runs on the worker pool in double-buffered
 *   batches so filtering overlaps decoding instead of serializing with it.</li>
 *   <li>If a validated <b>remuxed copy</b> of a file source exists (FlatCopies output
 *   is atomically renamed only after validation), decode THAT — same audio stream, but seekable,
 *   which upgrades raw recordings to chunked mode. Cache keys stay on the ORIGINAL uri.</li>
 *   <li>Inner loop: bulk {@code ShortBuffer.get(short[])} instead of per-sample gets, and
 *   primitive growable arrays instead of boxed {@code ArrayList<Float>} (a 45-min run boxed
 *   ~4M Floats — a measurable slice of the editor's GC churn).</li>
 * </ul></p>
 *
 * <p>Results are disk-cached keyed by source + span + crossovers, so a project reopens
 * instantly. The decode skeleton intentionally mirrors {@link WaveformExtractor} (a later
 * cleanup could share a common PCM streamer); kept separate here so the visualizer's FFT path
 * stays untouched.</p>
 */
public class BandWaveformExtractor {

    private static final String TAG = "BandWaveformExtractor";
    private static final int HOP = 128;          // samples per envelope frame (~345 fps @ 44.1k)
    private static final int CACHE_VERSION = 2;   // 2: songs once misread are read again (DecodedSound.stillHolds)

    /** endMs sentinel meaning "to the end of the source". */
    public static final long FULL_END = Long.MAX_VALUE;

    /** Default crossover frequencies (Hz): bass|voice|upper-voice|highs = 110 / 950 / 6300. */
    public static final int DEFAULT_LOW = 110;
    public static final int DEFAULT_PRES = 950;
    public static final int DEFAULT_HIGH = 6300;

    /** Pre-roll decoded through the filters before a chunk's first accumulated sample so the
     *  IIR state is warm at the boundary. The lowest corner (110Hz) settles in ~10ms; 300ms is
     *  deliberate overkill and still costs <1% of a chunk. */
    private static final int PREROLL_MS = 300;
    /** Minimum span worth one parallel chunk — below ~45s the extra codec setup (~100-300ms
     *  per instance) eats the win, and short spans are fast anyway. */
    private static final long PARALLEL_MIN_SPAN_MS = 45_000L;
    /** Mono samples per DSP batch handed to band workers in pipelined mode (~1.4s @ 48k). */
    private static final int BATCH_SAMPLES = 1 << 16;

    private static final int PARALLELISM =
            Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors() - 2));

    /** Shared workers: chunk decodes in chunked mode, band DSP in pipelined mode. One
     *  extraction runs at a time (the outer per-instance executor is single-threaded), so the
     *  two uses never compete. Daemon threads — app-lifetime pool. */
    private static final ExecutorService WORKERS = Executors.newFixedThreadPool(PARALLELISM, r -> {
        Thread t = new Thread(r, "band-wave-worker");
        t.setDaemon(true);
        return t;
    });

    public interface Callback {
        void onReady(@NonNull BandedWaveformData data);
        void onError(@NonNull String message);
        default void onProgress(float fraction) {}
        /** A stretch more of a long sound can be drawn ({@link #growAsync}); {@code onReady} follows with the whole. */
        default void onGrown(@NonNull TapeGrowth so) {}
    }

    private final Context context;
    private final java.util.concurrent.ThreadPoolExecutor executor = new java.util.concurrent.ThreadPoolExecutor(1, 1, 0,
            java.util.concurrent.TimeUnit.SECONDS, new java.util.concurrent.LinkedBlockingQueue<>());
    /** What is being read now is not wanted any more: it stops and nobody is told. */
    private volatile boolean dropped;
    /** Another number since something was dropped: what began before that is not wanted, whatever was asked for since. */
    private volatile int round;
    /** A sound that is read from its start stands still while another one gets what is in sight, and no more. */
    private volatile boolean aside;

    public BandWaveformExtractor(@NonNull Context context) {
        this.context = context.getApplicationContext();
    }

    public void shutdown() {
        for (Runnable r : executor.shutdownNow()) if (r instanceof Growing) ((Growing) r).half.close();
    }

    /** Nothing asked for up to now is wanted any more (the bands are split elsewhere): what waits goes, what runs stops. */
    public void forget() {
        dropped = true;
        round++;
        List<Runnable> waited = new ArrayList<>();
        executor.getQueue().drainTo(waited);
        for (Runnable r : waited) if (r instanceof Growing) ((Growing) r).half.close();
    }

    private volatile boolean peaksToo;

    /** What was kept before the peaks were read is shown at once, then the sound is read once more for them ({@code onReady} twice). */
    public void wantPeaks() { peaksToo = true; }

    /**
     * Extract (or load from cache) on a background thread; callback fires on that thread.
     *
     * @param startMs/endMs span to analyze (use {@link #FULL_END} for whole source).
     * @param lowHz/presHz/highHz crossovers; {@code presenceOn=false} skips the presence band.
     */
    public void extractAsync(@NonNull Uri uri, long startMs, long endMs,
                             int lowHz, int presHz, int highHz, boolean presenceOn,
                             @NonNull Callback callback) {
        growAsync(uri, startMs, endMs, lowHz, presHz, highHz, presenceOn, null, null, callback);
    }

    /**
     * As above, and a long sound is shown while it is read: first where {@code look} says one looks, then outwards from there.
     * A second sound does not wait for the whole of the first: they take turns once each has what is in sight.
     */
    public void growAsync(@NonNull Uri uri, long startMs, long endMs,
                          int lowHz, int presHz, int highHz, boolean presenceOn,
                          @Nullable TapeGrowth.Look look, @Nullable TapeWaveformStyle style, @NonNull Callback callback) {
        executor.execute(() -> {
            dropped = false;
            int mine = round;
            try {
                BandedWaveformData cached = readCache(uri, startMs, endMs, lowHz, presHz, highHz,
                        presenceOn);
                if (cached != null) {
                    callback.onReady(cached);
                    if (cached.peaks != null || !peaksToo) return;
                    try {
                        BandedWaveformData again = extract(uri, startMs, endMs, lowHz, presHz, highHz, presenceOn, null);
                        if (dropped || !again.complete) return;   // what is shown stays
                        callback.onReady(again);
                        writeCache(uri, startMs, endMs, lowHz, presHz, highHz, presenceOn, again);
                    } catch (Exception e) {
                        FLog.w(TAG, "the peaks cannot be read now; the tape stays without them", e);
                    }
                    return;
                }
                Growing g = look == null || style == null ? null
                        : growing(uri, startMs, endMs, lowHz, presHz, highHz, presenceOn, look, style, callback);
                if (g != null) {
                    g.run();
                    return;
                }
                BandedWaveformData data = extract(uri, startMs, endMs, lowHz, presHz, highHz,
                        presenceOn, callback::onProgress, look == null || style == null ? null : new Straight(endMs, lowHz, presHz, highHz, presenceOn, style, callback));
                if (dropped || mine != round) return;
                finish(uri, startMs, endMs, lowHz, presHz, highHz, presenceOn, callback, data);
            } catch (Exception e) {
                if (dropped) return;
                FLog.e(TAG, "Band waveform extraction failed", e);
                callback.onError(e.getMessage() != null ? e.getMessage() : "extraction failed");
            }
        });
    }

    private void finish(@NonNull Uri uri, long startMs, long endMs, int lowHz, int presHz, int highHz, boolean presenceOn,
                        @NonNull Callback callback, @NonNull BandedWaveformData data) {
        callback.onReady(data);   // on screen first: keeping it for next time can wait
        if (data.complete) {
            writeCache(uri, startMs, endMs, lowHz, presHz, highHz, presenceOn, data);
        } else {
            // Show what we have, but never persist a partial extraction — a cached
            // prefix renders as flat stripes forever (2026-07-16). Next open re-tries.
            FLog.w(TAG, "Band waveform extraction incomplete — displayed but NOT cached");
        }
    }

    // ── A long sound, shown while it is read ─────────────────────────

    /** Null when the sound is short, or cannot be entered in the middle: then it is read in one go, as before. */
    @Nullable
    private Growing growing(@NonNull Uri uri, long startMs, long endMs, int lowHz, int presHz, int highHz, boolean presenceOn,
                            @NonNull TapeGrowth.Look look, @NonNull TapeWaveformStyle style, @NonNull Callback callback) throws Exception {
        Uri from = resolveDecodeUri(context, uri);
        Probe probe = probe(from);
        long start = Math.max(0, startMs), end = endMs >= FULL_END / 2 ? probe.durationUs / 1000 : endMs;
        if (!probe.seekable || end - start < PARALLEL_MIN_SPAN_MS) return null;
        return new Growing(uri, from, probe, startMs, endMs, start, end, lowHz, presHz, highHz, presenceOn, look, style, callback);
    }

    private final class Growing implements Runnable {
        final Uri uri, from;
        final long startMs, endMs, firstSample;
        final int lowHz, presHz, highHz, rate;
        final boolean presenceOn;
        final TapeGrowth.Look look;
        final TapeWaveformStyle style;
        final Callback callback;
        final TapeGrowth growth;
        final HalfTape half;
        final long begun = System.nanoTime();
        private boolean opened;
        private long shownAt;

        Growing(Uri uri, Uri from, Probe probe, long startMs, long endMs, long start, long end, int lowHz, int presHz, int highHz,
                boolean presenceOn, TapeGrowth.Look look, TapeWaveformStyle style, Callback callback) throws java.io.IOException {
            this.uri = uri;
            this.from = from;
            this.startMs = startMs;
            this.endMs = endMs;
            this.lowHz = lowHz;
            this.presHz = presHz;
            this.highHz = highHz;
            this.presenceOn = presenceOn;
            this.look = look;
            this.style = style;
            this.callback = callback;
            rate = probe.sampleRate;
            firstSample = Math.round(start * (double) rate / 1000);
            int frames = (int) Math.ceil((end - start) * (double) rate / 1000 / HOP);
            growth = new TapeGrowth(frames, rate / (float) HOP, start, probe.durationUs / 1000, new int[]{lowHz, presHz, highHz}, presenceOn);
            File kept = cacheFile(uri, startMs, endMs, lowHz, presHz, highHz, presenceOn), is = "file".equals(uri.getScheme()) && uri.getPath() != null ? new File(uri.getPath()) : null;
            half = new HalfTape(new File(kept.getPath() + HalfTape.END), CACHE_VERSION + "|" + kept.getName() + "|" + rate + "|" + start + "|" + probe.durationUs
                    + "|" + (is == null ? "" : is.length() + "|" + is.lastModified()), frames);
        }

        /** Reads on, on the one reading thread, until all is read or another sound's turn has come. */
        @Override public void run() {
            dropped = false;
            List<Future<?>> all = new ArrayList<>();
            boolean turn = false;
            try {
                if (!opened) {
                    opened = true;
                    int kept = half.open(growth);
                    if (kept > 0) FLog.d(TAG, "Band extraction goes on where it was left: " + Math.round(growth.part() * 100) + " % is there");
                    if (kept > 0) show(true);
                }
                for (int i = 0; i < PARALLELISM; i++) all.add(WORKERS.submit(() -> { some(); return null; }));
                for (Future<?> f : all) f.get();
                if (dropped) return;
                if (!growth.whole()) {
                    executor.execute(this);   // behind the ones that wait
                    turn = true;
                    return;
                }
                FLog.d(TAG, "Band extraction by stretches took " + (System.nanoTime() - begun) / 1_000_000 + "ms complete=" + growth.sound());
                finish(uri, startMs, endMs, lowHz, presHz, highHz, presenceOn, callback, growth.done());
                half.drop();
            } catch (Exception e) {
                for (Future<?> f : all) f.cancel(true);
                if (dropped || executor.isShutdown()) return;
                FLog.w(TAG, "Reading by stretches failed; the sound is read in one go", e);
                try {
                    BandedWaveformData data = extract(uri, startMs, endMs, lowHz, presHz, highHz, presenceOn, callback::onProgress);
                    if (!dropped) {
                        finish(uri, startMs, endMs, lowHz, presHz, highHz, presenceOn, callback, data);
                        half.drop();
                    }
                } catch (Exception x) {
                    if (dropped) return;
                    FLog.e(TAG, "Band waveform extraction failed", x);
                    callback.onError(x.getMessage() != null ? x.getMessage() : "extraction failed");
                }
            } finally {
                if (!turn) half.close();
            }
        }

        private void some() throws Exception {
            for (boolean read = false; !dropped && !Thread.currentThread().isInterrupted(); read = true) {
                if (read && (aside || !executor.getQueue().isEmpty()) && growth.has(look.at())) return;
                int[] s = growth.next(look.at());
                if (s == null) return;
                long a = firstSample + s[0] * (long) HOP, b = firstSample + s[1] * (long) HOP;
                boolean sight = growth.seen(look.at(), s[0], s[1]);
                Range r;
                long t0 = System.nanoTime(), cpu = android.os.Debug.threadCpuTimeNanos();
                if (sight) SightFirst.begin();
                try {
                    r = extractRange(from, a, b, true, lowHz, presHz, highHz, presenceOn, null, n -> !growth.seen(look.at(), s[0], s[1])
                            && (growth.wants(look.at()) || n >= growth.per && (aside || othersWant())));
                } finally {
                    if (sight) SightFirst.end();
                }
                FLog.d(TAG, "TIMED stretch " + (s[1] - s[0]) * 1000L / Math.round(growth.raw.envRate) + " ms at " + s[0] * 1000L / Math.round(growth.raw.envRate) + (sight ? " in sight" : " behind")
                        + ": " + (System.nanoTime() - t0) / 1_000_000 + " ms, this thread busy " + (android.os.Debug.threadCpuTimeNanos() - cpu) / 1_000_000 + " ms" + (r.stopped ? ", stopped at " + r.env[0].n : ""));
                if (dropped) return;
                float[][] env = new float[r.env.length][];
                for (int i = 0; i < env.length; i++) env[i] = r.env[i] == null ? null : r.env[i].a;
                long late = r.firstSampleUs < 0 ? 0 : Math.round(r.firstSampleUs * (double) rate / 1_000_000) - a;
                int after = (int) Math.max(0, late / HOP), to = s[1];
                if (r.stopped) {   // something is wanted sooner: what is whole of this is kept, the rest is for later
                    to = Math.min(to, s[0] + (after + r.env[0].n) / growth.per * growth.per);
                    growth.back(to, s[1]);
                    if (to == s[0]) continue;
                }
                if (r.stopped || r.complete) half.add(s[0], to, env, r.peak.a, r.env[0].n, after);   // first, or closing now would lose what is shown
                growth.put(s[0], to, env, r.peak.a, r.env[0].n, after, r.stopped || r.complete);
                show(growth.seen(look.at(), s[0], s[1]));
            }
        }

        /** What is in sight is shown sooner than what is not: each time costs the screen a drawing. */
        private void show(boolean inSight) {
            long now = System.nanoTime() / 1_000_000;
            synchronized (this) {
                if (shownAt != 0 && now - shownAt < (inSight ? 250 : 700)) return;
                shownAt = now;
            }
            long t0 = System.nanoTime();
            if (growth.shape(style.smooth, style.contrast, style.perBandNormalize)) callback.onGrown(growth);
            FLog.d(TAG, "TIMED shaping " + (System.nanoTime() - t0) / 1_000_000 + " ms");
        }
    }

    /** Whether a sound that waits has something in sight that is not read; one that was only just asked for counts as such. */
    private boolean othersWant() {
        for (Runnable w : executor.getQueue()) if (!(w instanceof Growing) || ((Growing) w).growth.wants(((Growing) w).look.at())) return true;
        return false;
    }

    /** A long recording that cannot be entered in the middle is read from its start; what is read of it so far is shown on the way. */
    private final class Straight {
        final long endMs;
        final int[] splits;
        final boolean presenceOn;
        final TapeWaveformStyle style;
        final Callback callback;
        private TapeGrowth growth;
        private int told;
        private long shownAt;

        Straight(long endMs, int lowHz, int presHz, int highHz, boolean presenceOn, TapeWaveformStyle style, Callback callback) {
            this.endMs = endMs;
            this.splits = new int[]{lowHz, presHz, highHz};
            this.presenceOn = presenceOn;
            this.style = style;
            this.callback = callback;
        }

        /** So much is through the filters, and nothing is at them now. */
        void at(BandCtx[] bands, FloatList peak, long firstUs, int rate, long durationUs) {
            // A raw recording does not say how long it is; the one who asks for a stretch of it does.
            long start = Math.max(0, firstUs / 1000), end = durationUs > 0 ? Math.min(durationUs / 1000, endMs) : endMs;
            if (end >= FULL_END / 2 || end - start < PARALLEL_MIN_SPAN_MS) return;
            if (growth == null) growth = new TapeGrowth((int) Math.ceil((end - start) * (double) rate / 1000 / HOP), rate / (float) HOP, start, durationUs > 0 ? durationUs / 1000 : end, splits, presenceOn);
            int to = Math.min(growth.frames(), Math.min(bands[0].env.n, peak.n)) / growth.per * growth.per;
            if (to > told) {
                float[][] env = new float[bands.length][];
                for (int b = 0; b < env.length; b++) env[b] = bands[b] == null ? null : java.util.Arrays.copyOfRange(bands[b].env.a, told, to);
                growth.put(told, to, env, java.util.Arrays.copyOfRange(peak.a, told, to), to - told, 0, true);
                told = to;
                long now = System.nanoTime() / 1_000_000;
                if (shownAt == 0 || now - shownAt >= 700) {
                    shownAt = now;
                    if (growth.shape(style.smooth, style.contrast, style.perBandNormalize)) callback.onGrown(growth);
                }
            }
            Runnable w = othersWant() ? executor.getQueue().poll() : null;
            if (w == null) return;
            aside = true;
            try {
                w.run();
            } finally {
                aside = false;
            }
        }
    }

    /** Synchronous extraction. Call off the main thread. */
    @NonNull
    public BandedWaveformData extract(@NonNull Uri uri, long startMs, long endMs,
                                      int lowHz, int presHz, int highHz, boolean presenceOn,
                                      @Nullable WaveformExtractor.ProgressListener progress)
            throws Exception {
        return extract(uri, startMs, endMs, lowHz, presHz, highHz, presenceOn, progress, null);
    }

    @NonNull
    private BandedWaveformData extract(@NonNull Uri uri, long startMs, long endMs, int lowHz, int presHz, int highHz, boolean presenceOn,
                                       @Nullable WaveformExtractor.ProgressListener progress, @Nullable Straight way) throws Exception {
        long t0 = System.nanoTime();
        Uri decodeUri = resolveDecodeUri(context, uri);
        Probe probe = probe(decodeUri);
        long clampedStartMs = Math.max(0, startMs);
        long spanEndMs = endMs >= FULL_END / 2
                ? (probe.durationUs > 0 ? probe.durationUs / 1000 : -1) : endMs;
        long spanMs = spanEndMs - clampedStartMs;
        int chunks = (int) Math.max(1, Math.min(PARALLELISM, spanMs / PARALLEL_MIN_SPAN_MS));

        BandedWaveformData out = null;
        String mode = "pipelined";
        if (probe.seekable && spanEndMs > 0 && chunks >= 2) {
            try {
                out = extractChunked(decodeUri, probe, clampedStartMs, spanEndMs, chunks,
                        lowHz, presHz, highHz, presenceOn, progress);
                mode = "chunked×" + chunks;
            } catch (Exception e) {
                FLog.w(TAG, "Chunked band extraction failed — falling back to pipelined", e);
            }
        }
        if (out == null) {
            out = extractPipelined(decodeUri, clampedStartMs, endMs,
                    lowHz, presHz, highHz, presenceOn, progress, way);
        }
        FLog.d(TAG, "Band extraction " + mode + " span=" + spanMs + "ms took "
                + ((System.nanoTime() - t0) / 1_000_000) + "ms complete=" + out.complete);
        return out;
    }

    /**
     * Decode-side substitution ONLY (never a cache key): if a validated remuxed copy of a
     * file source exists, use it — identical audio stream, but indexed, so chunked mode works
     * on raw FadCam recordings once the background remux has landed. Shared with
     * {@link WaveformExtractor}, whose mid-file span extractions otherwise decode a raw fMP4
     * from byte 0 because its seek lands at the start.
     */
    @NonNull
    public static Uri resolveDecodeUri(@NonNull Context context, @NonNull Uri uri) {
        try {
            if ("file".equals(uri.getScheme()) && uri.getPath() != null) {
                File src = new File(uri.getPath());
                if (src.isFile()) {
                    File remuxed = new cc.joycreator.film.FlatCopies(context)
                            .place(src);
                    if (remuxed.isFile() && remuxed.length() > 0) {
                        FLog.d(TAG, "Band extraction decoding from remuxed copy: "
                                + remuxed.getName());
                        return Uri.fromFile(remuxed);
                    }
                }
            }
        } catch (Exception ignored) {
            // Any surprise (no extension, etc.) just means: decode the original.
        }
        return uri;
    }

    // ── Probe ────────────────────────────────────────────────────────

    private static final class Probe {
        long durationUs;
        int sampleRate = 44100;
        boolean seekable;
    }

    /** One cheap open: duration + sample rate + a VERIFIED mid-file seek. A raw FadCam fMP4
     *  has no index — the platform extractor lands at/near 0, and a "chunk" there would decode
     *  from the file start (O(n²) across workers) — so chunked mode requires proof. */
    @NonNull
    private Probe probe(@NonNull Uri uri) throws Exception {
        Probe p = new Probe();
        MediaExtractor mx = new MediaExtractor();
        try {
            mx.setDataSource(context, uri, null);
            int track = selectAudioTrack(mx);
            if (track < 0) throw new IllegalStateException("no audio track");
            mx.selectTrack(track);
            MediaFormat fmt = mx.getTrackFormat(track);
            p.sampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            p.durationUs = fmt.containsKey(MediaFormat.KEY_DURATION)
                    ? fmt.getLong(MediaFormat.KEY_DURATION) : 0;
            if (p.durationUs > 0) {
                long mid = p.durationUs / 2;
                mx.seekTo(mid, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
                long got = mx.getSampleTime();
                p.seekable = got >= 0 && Math.abs(got - mid) < 10_000_000L;
            }
        } finally {
            try { mx.release(); } catch (Exception ignored) { }
        }
        return p;
    }

    // ── Chunked mode (seekable sources) ──────────────────────────────

    private interface SampleProgress {
        void accumulated(int samples);
    }

    /** One worker's stitched-range result. */
    private static final class Range {
        FloatList[] env;
        FloatList peak;
        long firstSampleUs = -1;
        boolean complete, stopped;
    }

    @NonNull
    private BandedWaveformData extractChunked(@NonNull Uri uri, @NonNull Probe probe,
                                              long startMs, long spanEndMs, int chunks,
                                              int lowHz, int presHz, int highHz,
                                              boolean presenceOn,
                                              @Nullable WaveformExtractor.ProgressListener progress)
            throws Exception {
        final int rate = probe.sampleRate;
        final long baseSample = Math.round(startMs * (double) rate / 1000.0);
        final long totalSamples = Math.round((spanEndMs - startMs) * (double) rate / 1000.0);
        // HOP-aligned chunk grid so every interior boundary lands exactly on a hop boundary.
        final long perChunk = ((totalSamples / chunks) / HOP + 1) * HOP;

        final AtomicLong accumulated = new AtomicLong();
        final float[] lastReported = {0f};
        List<Future<Range>> futures = new ArrayList<>();
        for (int i = 0; i < chunks; i++) {
            final long gs = baseSample + i * perChunk;
            final long ge = Math.min(baseSample + totalSamples, gs + perChunk);
            if (gs >= ge) break;
            final boolean isLast = ge == baseSample + totalSamples;
            futures.add(WORKERS.submit(() -> extractRange(uri, gs, ge, isLast,
                    lowHz, presHz, highHz, presenceOn, n -> {
                        if (progress == null) return;
                        float f = Math.min(1f, accumulated.addAndGet(n) / (float) totalSamples);
                        synchronized (lastReported) {
                            if (f - lastReported[0] >= 0.02f) {
                                lastReported[0] = f;
                                progress.onProgress(f);
                            }
                        }
                    }, null)));
        }
        List<Range> parts = new ArrayList<>();
        try {
            for (Future<Range> f : futures) parts.add(f.get());
        } catch (Exception e) {
            for (Future<Range> f : futures) f.cancel(true);
            throw e;
        }

        boolean complete = true;
        for (Range r : parts) complete &= r.complete;
        float[][] rms = new float[BandedWaveformData.BAND_COUNT][];
        for (int b = 0; b < BandedWaveformData.BAND_COUNT; b++) {
            if (parts.get(0).env[b] == null) continue;
            int len = 0;
            for (Range r : parts) len += r.env[b].n;
            float[] band = new float[len];
            int off = 0;
            for (Range r : parts) {
                System.arraycopy(r.env[b].a, 0, band, off, r.env[b].n);
                off += r.env[b].n;
            }
            rms[b] = band;
        }
        int all = 0, at = 0;
        for (Range r : parts) all += r.peak.n;
        float[] peak = new float[all];
        for (Range r : parts) {
            System.arraycopy(r.peak.a, 0, peak, at, r.peak.n);
            at += r.peak.n;
        }
        float envRate = rate / (float) HOP;
        long firstUs = parts.get(0).firstSampleUs;
        long startOffsetMs = firstUs >= 0 ? firstUs / 1000 : startMs;
        long durationMs = probe.durationUs / 1000;
        int frames = rms[0] != null ? rms[0].length : 0;
        float coveredUs = frames / envRate * 1_000_000f;
        boolean coversSpan = coveredUs >= (spanEndMs - startMs) * 1000f * 0.95f;
        return new BandedWaveformData(rms, envRate, durationMs, startOffsetMs,
                new int[]{lowHz, presHz, highHz}, presenceOn, complete && coversSpan, new cc.joycreator.tape.PeakLine(peak));
    }

    /**
     * Decode + filter one sample range [gateStartSample, gateEndSample) with its own
     * extractor/codec. Seeks {@link #PREROLL_MS} early and runs pre-gate samples through the
     * filters WITHOUT accumulating, so the IIR history is warm when accumulation starts.
     * Interior ranges drop a trailing partial hop (<2.9ms) — the next range starts its own
     * hop exactly at the boundary, so the stitch drift is bounded at one sub-frame per seam.
     */
    @NonNull
    private Range extractRange(@NonNull Uri uri, long gateStartSample, long gateEndSample,
                               boolean isLast, int lowHz, int presHz, int highHz,
                               boolean presenceOn, @Nullable SampleProgress progress,
                               @Nullable java.util.function.IntPredicate stop)
            throws Exception {
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec codec = null;
        try {
            extractor.setDataSource(context, uri, null);
            int track = selectAudioTrack(extractor);
            if (track < 0) throw new IllegalStateException("no audio track");
            extractor.selectTrack(track);
            MediaFormat fmt = extractor.getTrackFormat(track);
            String mime = fmt.getString(MediaFormat.KEY_MIME);
            int sampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            DecodedSound sound = new DecodedSound(fmt);
            long gateStartUs = Math.round(gateStartSample * 1_000_000.0 / sampleRate);
            if (gateStartUs > 0) {
                extractor.seekTo(Math.max(0, gateStartUs - PREROLL_MS * 1000L),
                        MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            }
            codec = MediaCodec.createDecoderByType(mime);
            codec.configure(fmt, null, null, 0);
            codec.start();

            double midTop = presenceOn ? presHz : highHz;
            Biquad[][] chains = new Biquad[BandedWaveformData.BAND_COUNT][];
            chains[0] = Biquad.bandChain(0, sampleRate, lowHz, presHz, highHz, midTop);
            chains[1] = Biquad.bandChain(1, sampleRate, lowHz, presHz, highHz, midTop);
            chains[2] = presenceOn
                    ? Biquad.bandChain(2, sampleRate, lowHz, presHz, highHz, midTop) : null;
            chains[3] = Biquad.bandChain(3, sampleRate, lowHz, presHz, highHz, midTop);

            Range out = new Range();
            out.env = new FloatList[BandedWaveformData.BAND_COUNT];
            int sizeHint = (int) Math.min(1 << 22, (gateEndSample - gateStartSample) / HOP + 8);
            for (int b = 0; b < BandedWaveformData.BAND_COUNT; b++) {
                if (chains[b] != null) out.env[b] = new FloatList(sizeHint);
            }
            out.peak = new FloatList(sizeHint);
            int top = 0;
            double[] sumSq = new double[BandedWaveformData.BAND_COUNT];
            int hopFill = 0;
            final double samplesPerUs = sampleRate / 1_000_000.0;

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputDone = false, outputDone = false;
            boolean endedEarly = false, reachedEnd = false, eos = false;
            int drainStalls = 0;
            while (!outputDone) {
                if (dropped || Thread.currentThread().isInterrupted()) {
                    endedEarly = true;
                    break;
                }
                if (!inputDone) {
                    int inIdx = codec.dequeueInputBuffer(10000);
                    if (inIdx >= 0) {
                        ByteBuffer ib = codec.getInputBuffer(inIdx);
                        int sz = ib != null ? extractor.readSampleData(ib, 0) : -1;
                        if (sz < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            codec.queueInputBuffer(inIdx, 0, sz, extractor.getSampleTime(), 0);
                            extractor.advance();
                        }
                    }
                }
                int outIdx = codec.dequeueOutputBuffer(info, 10000);
                if (outIdx >= 0) {
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true;
                        eos = true;
                    }
                    if (out.firstSampleUs < 0 && info.size > 0) {
                        out.firstSampleUs = info.presentationTimeUs;
                    }
                    ByteBuffer ob = codec.getOutputBuffer(outIdx);
                    if (ob != null && info.size > 0) {
                        int shorts = sound.read(ob, info), ch = sound.channels;
                        short[] pcm = sound.pcm;
                        int frames = shorts / ch;
                        long bufStart = Math.round(info.presentationTimeUs * samplesPerUs);
                        int accFrom = (int) Math.max(0, Math.min(frames,
                                gateStartSample - bufStart));
                        int accTo = (int) Math.max(0, Math.min(frames,
                                gateEndSample - bufStart));
                        float invCh = 1f / (ch * 32768f);
                        int idx = 0;
                        for (int i = 0; i < accFrom; i++) {  // pre-roll: warm filters, no emit
                            float s = 0f;
                            for (int c = 0; c < ch; c++) s += pcm[idx++];
                            float mono = s * invCh;
                            for (Biquad[] chain : chains) {
                                if (chain != null) Biquad.processChain(chain, mono);
                            }
                        }
                        for (int i = accFrom; i < accTo; i++) {
                            float s = 0f;
                            for (int c = 0; c < ch; c++) {
                                int q = pcm[idx++];
                                s += q;
                                top = Math.max(top, Math.abs(q));
                            }
                            float mono = s * invCh;
                            for (int b = 0; b < chains.length; b++) {
                                if (chains[b] == null) continue;
                                float v = Biquad.processChain(chains[b], mono);
                                sumSq[b] += (double) v * v;
                            }
                            if (++hopFill >= HOP) {
                                for (int b = 0; b < chains.length; b++) {
                                    if (chains[b] == null) continue;
                                    out.env[b].add((float) Math.sqrt(sumSq[b] / HOP));
                                    sumSq[b] = 0;
                                }
                                out.peak.add(top / 32768f);
                                top = 0;
                                hopFill = 0;
                            }
                        }
                        if (progress != null && accTo > accFrom) {
                            progress.accumulated(accTo - accFrom);
                        }
                        if (bufStart + frames >= gateEndSample) reachedEnd = true;
                    }
                    codec.releaseOutputBuffer(outIdx, false);
                    drainStalls = 0;
                    if (reachedEnd) outputDone = true;
                    else if (stop != null && stop.test(out.env[0].n)) {
                        out.stopped = true;
                        break;
                    }
                } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    if (sound.changed(codec.getOutputFormat())) {   // (the pipelined way takes it from here)
                        throw new IllegalStateException("decodes at " + sound.rate + ", not " + sampleRate);
                    }
                } else if (inputDone) {
                    // ~15s of patience at the 10ms dequeue timeout — see pipelined-mode note.
                    if (++drainStalls > 1500) {
                        FLog.w(TAG, "Band decode: no EOS after input end; range stopped early");
                        endedEarly = true;
                        break;
                    }
                }
            }
            if (isLast && hopFill > 0) {  // interior seams drop the partial hop by design
                for (int b = 0; b < chains.length; b++) {
                    if (chains[b] == null) continue;
                    out.env[b].add((float) Math.sqrt(sumSq[b] / hopFill));
                }
                out.peak.add(top / 32768f);
            }
            out.complete = !endedEarly && (reachedEnd || eos);
            return out;
        } finally {
            if (codec != null) {
                try { codec.stop(); } catch (Exception ignored) { }
                try { codec.release(); } catch (Exception ignored) { }
            }
            try { extractor.release(); } catch (Exception ignored) { }
        }
    }

    // ── Pipelined mode (unseekable sources) ──────────────────────────

    /**
     * Sequential decode (the only option without an index), but the band DSP runs on
     * {@link #WORKERS} in double-buffered batches: while the four band tasks chew batch N,
     * the decode thread is already filling batch N+1. Envelope semantics are identical to
     * the original serial loop (accumulation starts at the first decoded sample).
     */
    @NonNull
    private BandedWaveformData extractPipelined(@NonNull Uri uri, long startMs, long endMs,
                                                int lowHz, int presHz, int highHz,
                                                boolean presenceOn,
                                                @Nullable WaveformExtractor.ProgressListener progress, @Nullable Straight way)
            throws Exception {
        int mine = round;
        long startUs = Math.max(0, startMs) * 1000L;
        long endUs = endMs >= FULL_END / 2 ? FULL_END : Math.max(startMs + 1, endMs) * 1000L;
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec codec = null;
        try {
            extractor.setDataSource(context, uri, null);
            int track = selectAudioTrack(extractor);
            if (track < 0) throw new IllegalStateException("no audio track");
            extractor.selectTrack(track);
            MediaFormat fmt = extractor.getTrackFormat(track);
            String mime = fmt.getString(MediaFormat.KEY_MIME);
            int sampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            DecodedSound sound = new DecodedSound(fmt);
            long durationUs = fmt.containsKey(MediaFormat.KEY_DURATION)
                    ? fmt.getLong(MediaFormat.KEY_DURATION) : 0;
            if (startUs > 0) {
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            }

            codec = MediaCodec.createDecoderByType(mime);
            codec.configure(fmt, null, null, 0);
            codec.start();

            // midTop crossover: voice band ends at presence-start when presence is on, else high.
            double midTop = presenceOn ? presHz : highHz;
            int sizeHint = durationUs > 0
                    ? (int) Math.min(1 << 22, durationUs / 1_000_000L * sampleRate / HOP + 64)
                    : 1 << 14;
            BandCtx[] ctxs = new BandCtx[BandedWaveformData.BAND_COUNT];
            ctxs[0] = new BandCtx(Biquad.bandChain(0, sampleRate, lowHz, presHz, highHz, midTop), sizeHint);
            ctxs[1] = new BandCtx(Biquad.bandChain(1, sampleRate, lowHz, presHz, highHz, midTop), sizeHint);
            ctxs[2] = presenceOn
                    ? new BandCtx(Biquad.bandChain(2, sampleRate, lowHz, presHz, highHz, midTop), sizeHint)
                    : null;
            ctxs[3] = new BandCtx(Biquad.bandChain(3, sampleRate, lowHz, presHz, highHz, midTop), sizeHint);

            float[] filling = new float[BATCH_SAMPLES];
            float[] busy = new float[BATCH_SAMPLES];
            int fillN = 0;
            FloatList peak = new FloatList(sizeHint);
            int top = 0, topN = 0;
            List<Future<?>> inflight = new ArrayList<>();
            long firstSampleUs = -1;
            long progSpanUs = (endUs != FULL_END ? endUs : durationUs) - startUs;

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputDone = false, outputDone = false;
            boolean endedEarly = false;
            float lastReported = 0f;
            int drainStalls = 0;
            while (!outputDone) {
                if (dropped || mine != round || Thread.currentThread().isInterrupted()) {
                    endedEarly = true;
                    break;
                }
                if (!inputDone) {
                    int inIdx = codec.dequeueInputBuffer(10000);
                    if (inIdx >= 0) {
                        ByteBuffer ib = codec.getInputBuffer(inIdx);
                        int sz = ib != null ? extractor.readSampleData(ib, 0) : -1;
                        if (sz < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            codec.queueInputBuffer(inIdx, 0, sz, extractor.getSampleTime(), 0);
                            extractor.advance();
                        }
                    }
                }
                int outIdx = codec.dequeueOutputBuffer(info, 10000);
                if (outIdx >= 0) {
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true;
                    if (firstSampleUs < 0 && info.size > 0) firstSampleUs = info.presentationTimeUs;
                    if (progress != null && progSpanUs > 0) {
                        float f = Math.min(1f, (info.presentationTimeUs - startUs) / (float) progSpanUs);
                        if (f - lastReported >= 0.02f) {
                            lastReported = f;
                            progress.onProgress(Math.max(0f, f));
                        }
                    }
                    ByteBuffer ob = codec.getOutputBuffer(outIdx);
                    if (ob != null && info.size > 0) {
                        int shorts = sound.read(ob, info), ch = sound.channels;
                        short[] pcm = sound.pcm;
                        int frames = shorts / ch;
                        float invCh = 1f / (ch * 32768f);
                        int idx = 0;
                        for (int i = 0; i < frames; i++) {
                            float s = 0f;
                            for (int c = 0; c < ch; c++) {
                                int q = pcm[idx++];
                                s += q;
                                top = Math.max(top, Math.abs(q));
                            }
                            if (++topN == HOP) {   // the same pieces as the bands have
                                peak.add(top / 32768f);
                                top = topN = 0;
                            }
                            filling[fillN++] = s * invCh;
                            if (fillN == BATCH_SAMPLES) {
                                for (Future<?> f : inflight) f.get();
                                inflight.clear();
                                if (way != null) way.at(ctxs, peak, firstSampleUs, sampleRate, durationUs);
                                float[] tmp = busy;
                                busy = filling;
                                filling = tmp;
                                final float[] batch = busy;
                                final int n = fillN;
                                for (BandCtx c : ctxs) {
                                    if (c == null) continue;
                                    final BandCtx cc = c;
                                    inflight.add(WORKERS.submit(() -> cc.process(batch, n)));
                                }
                                fillN = 0;
                            }
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false);
                    drainStalls = 0;
                    if (endUs != FULL_END && info.presentationTimeUs > endUs) outputDone = true;
                } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    if (sound.changed(codec.getOutputFormat()) && fillN == 0 && inflight.isEmpty()) {
                        sampleRate = sound.rate;
                        peak = new FloatList(sizeHint);
                        top = topN = 0;
                        for (int b = 0; b < ctxs.length; b++) {
                            if (ctxs[b] != null) ctxs[b] = new BandCtx(Biquad.bandChain(b, sampleRate, lowHz, presHz, highHz, midTop), sizeHint);
                        }
                    }
                } else if (inputDone) {
                    // 200→1500 (~15s at the 10ms dequeue timeout): under editor load a long
                    // decode legitimately stalls >2s; bailing early is what left tapes 70%
                    // covered. Background thread — patience is free here.
                    if (++drainStalls > 1500) {
                        FLog.w(TAG, "Band decode: no EOS after input end; stopping at "
                                + (ctxs[0].env.n) + " frames");
                        endedEarly = true;
                        break;
                    }
                }
            }
            // Drain the pipeline: last in-flight batch, then the partial fill, then tail hops.
            for (Future<?> f : inflight) f.get();
            inflight.clear();
            if (fillN > 0) {
                for (BandCtx c : ctxs) {
                    if (c != null) c.process(filling, fillN);
                }
            }
            for (BandCtx c : ctxs) {
                if (c != null) c.flushTail();
            }
            if (topN > 0) peak.add(top / 32768f);

            float[][] rms = new float[BandedWaveformData.BAND_COUNT][];
            for (int b = 0; b < BandedWaveformData.BAND_COUNT; b++) {
                rms[b] = ctxs[b] == null ? null : ctxs[b].env.toArray();
            }
            float envRate = sampleRate / (float) HOP;
            long startOffsetMs = firstSampleUs >= 0 ? firstSampleUs / 1000 : Math.max(0, startMs);
            long durationMs = durationUs > 0 ? durationUs / 1000
                    : (long) (ctxs[0].env.n / envRate * 1000);
            // Completeness sanity: envelopes covering meaningfully less than the requested
            // span (< 95%) mean the decode fell short.
            boolean coversSpan = true;
            if (progSpanUs > 0) {
                float coveredUs = ctxs[0].env.n / envRate * 1_000_000f;
                coversSpan = coveredUs >= progSpanUs * 0.95f;
            }
            return new BandedWaveformData(rms, envRate, durationMs, startOffsetMs,
                    new int[]{lowHz, presHz, highHz}, presenceOn,
                    !endedEarly && coversSpan, new cc.joycreator.tape.PeakLine(peak.toArray()));
        } finally {
            if (codec != null) {
                try { codec.stop(); } catch (Exception ignored) { }
                try { codec.release(); } catch (Exception ignored) { }
            }
            try { extractor.release(); } catch (Exception ignored) { }
        }
    }

    // ── DSP plumbing ─────────────────────────────────────────────────

    /** One band's filter chain + envelope accumulator. In pipelined mode exactly one worker
     *  task touches an instance at a time (batches are strictly ordered by the decode thread),
     *  so the mutable hop state needs no synchronization. */
    private static final class BandCtx {
        final Biquad[] chain;
        final FloatList env;
        double sumSq;
        int hopFill;

        BandCtx(Biquad[] chain, int sizeHint) {
            this.chain = chain;
            this.env = new FloatList(sizeHint);
        }

        void process(float[] batch, int n) {
            double ss = sumSq;
            int hf = hopFill;
            for (int i = 0; i < n; i++) {
                float v = Biquad.processChain(chain, batch[i]);
                ss += (double) v * v;
                if (++hf >= HOP) {
                    env.add((float) Math.sqrt(ss / HOP));
                    ss = 0;
                    hf = 0;
                }
            }
            sumSq = ss;
            hopFill = hf;
        }

        void flushTail() {
            if (hopFill > 0) env.add((float) Math.sqrt(sumSq / hopFill));
        }
    }

    /** Growable primitive float list — the boxed ArrayList&lt;Float&gt; this replaces allocated
     *  ~4M Floats on a 45-min extraction. */
    private static final class FloatList {
        float[] a;
        int n;

        FloatList(int cap) {
            a = new float[Math.max(16, cap)];
        }

        void add(float v) {
            if (n == a.length) a = java.util.Arrays.copyOf(a, n + (n >> 1) + 16);
            a[n++] = v;
        }

        float[] toArray() {
            return java.util.Arrays.copyOf(a, n);
        }
    }

    private static int selectAudioTrack(@NonNull MediaExtractor extractor) {
        for (int i = 0; i < extractor.getTrackCount(); i++) {
            MediaFormat f = extractor.getTrackFormat(i);
            String mime = f.getString(MediaFormat.KEY_MIME);
            if (mime != null && mime.startsWith("audio/")) return i;
        }
        return -1;
    }

    // ── Disk cache ───────────────────────────────────────────────────

    @NonNull
    private File cacheFile(@NonNull Uri uri, long startMs, long endMs,
                           int lowHz, int presHz, int highHz, boolean presenceOn) {
        File dir = com.fadcam.ui.faditor.util.DurableCache.dir(context, "waveform_bands");
        String span = (startMs <= 0 && endMs >= FULL_END / 2)
                ? "full" : (Math.max(0, startMs) + "-" + endMs);
        String key = Integer.toHexString(uri.toString().hashCode()) + "_" + span
                + "_" + lowHz + "-" + presHz + "-" + highHz + (presenceOn ? "p" : "");
        return new File(dir, key + ".bin");
    }

    @Nullable
    private BandedWaveformData readCache(@NonNull Uri uri, long startMs, long endMs,
                                         int lowHz, int presHz, int highHz, boolean presenceOn) {
        File f = cacheFile(uri, startMs, endMs, lowHz, presHz, highHz, presenceOn);
        if (!f.exists()) return null;
        try (DataInputStream in = new DataInputStream(
                new java.io.BufferedInputStream(new FileInputStream(f)))) {
            if (!DecodedSound.stillHolds(context, uri, f, in.readInt(), CACHE_VERSION, 1)) return null;
            long durationMs = in.readLong();
            long startOffsetMs = in.readLong();
            float envRate = in.readFloat();
            int low = in.readInt(), pres = in.readInt(), high = in.readInt();
            boolean pOn = in.readBoolean();
            float[][] rms = new float[BandedWaveformData.BAND_COUNT][];
            for (int b = 0; b < BandedWaveformData.BAND_COUNT; b++) {
                int len = in.readInt(); // -1 == null band
                if (len < 0) { rms[b] = null; continue; }
                float[] band = new float[len];
                for (int i = 0; i < len; i++) band[i] = in.readFloat();
                rms[b] = band;
            }
            // Coverage self-heal (round 2, 2026-07-16): entries written BEFORE the
            // incomplete-extraction guard may hold only a prefix of the span. If the
            // envelopes cover <95% of the requested range, discard so it re-extracts —
            // otherwise the tape flatlines forever with no analyzing indicator.
            int frames = 0;
            for (float[] band : rms) { if (band != null) { frames = band.length; break; } }
            long spanMs = (endMs >= FULL_END / 2 ? Math.max(1, durationMs) : endMs) - startMs;
            if (spanMs > 0 && envRate > 0) {
                float coveredMs = frames / envRate * 1000f;
                if (coveredMs < spanMs * 0.95f) {
                    FLog.w(TAG, "Band cache covers " + (int) coveredMs + "/" + spanMs
                            + "ms — stale partial entry, deleting for re-extract");
                    try { in.close(); } catch (Exception ignored) { }
                    f.delete();
                    return null;
                }
            }
            // The peaks stand after the bands since 12-30; an older entry ends here and is still good without them.
            float[] peak = null;
            try {
                int n = in.readInt();
                if (n == frames) {
                    float[] p = new float[n];
                    for (int i = 0; i < n; i++) p[i] = in.readFloat();
                    peak = p;
                }
            } catch (java.io.EOFException ignored) { }
            return new BandedWaveformData(rms, envRate, durationMs, startOffsetMs,
                    new int[]{low, pres, high}, pOn, true, peak == null ? null : new cc.joycreator.tape.PeakLine(peak));
        } catch (Exception e) {
            FLog.w(TAG, "Band cache read failed; will re-extract", e);
            return null;
        }
    }

    private void writeCache(@NonNull Uri uri, long startMs, long endMs,
                            int lowHz, int presHz, int highHz, boolean presenceOn,
                            @NonNull BandedWaveformData data) {
        File f = cacheFile(uri, startMs, endMs, lowHz, presHz, highHz, presenceOn);
        // Buffered: a 20 minute talk is 1.6 million numbers, and one write to the disk for each byte took 35 s (Note 9).
        try (DataOutputStream out = new DataOutputStream(new java.io.BufferedOutputStream(new FileOutputStream(f), 1 << 16))) {
            out.writeInt(CACHE_VERSION);
            out.writeLong(data.durationMs);
            out.writeLong(data.startOffsetMs);
            out.writeFloat(data.envRate);
            out.writeInt(data.crossoversHz[0]);
            out.writeInt(data.crossoversHz[1]);
            out.writeInt(data.crossoversHz[2]);
            out.writeBoolean(data.presenceOn);
            for (int b = 0; b < BandedWaveformData.BAND_COUNT; b++) {
                float[] band = data.band(b);
                if (band == null) { out.writeInt(-1); continue; }
                out.writeInt(band.length);
                for (float v : band) out.writeFloat(v);
            }
            if (data.peaks != null) {
                out.writeInt(data.peaks.pieces().length);
                for (float v : data.peaks.pieces()) out.writeFloat(v);
            }
        } catch (Exception e) {
            FLog.w(TAG, "Band cache write failed", e);
        }
    }
}
