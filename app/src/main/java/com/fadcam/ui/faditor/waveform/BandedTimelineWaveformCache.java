package com.fadcam.ui.faditor.waveform;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.BandedWaveformData;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Feeds the timeline audio rows with shaped quad-band tape data: on first request for a clip it
 * kicks a span-limited {@link BandWaveformExtractor} pass (the "lazy" analysis mode), shapes the
 * result once via {@link BandEnvelopeShaper} using the shared {@link TapeWaveformStyle}, caches
 * it (in-memory LRU over the extractor's own disk cache), and invalidates the view so the tape
 * swaps in. Until then {@link #get} returns {@code null} and the renderer falls back to the
 * legacy/W2 bars.
 *
 * <p>Crossover changes force a re-extract (different filtered data, new cache key); the cheap
 * knobs (contrast/smooth/normalize/colors/lanes/FX) never reach here — those re-shape or
 * re-render from the same cached raw data. State is main-thread only; extractor callbacks hop
 * back via the handler.</p>
 */
public class BandedTimelineWaveformCache {

    private static final String TAG = "BandedTimelineWfCache";
    private static final long SPAN_QUANTUM_MS = 10_000L;
    private static final int MAX_ENTRIES = 32;

    /** Monotonic id source: every new {@link Shaped} instance gets a fresh serial. */
    private static long serialSeq = 0L;

    /**
     * Shaped result the renderer draws: raw (for frame timing) + the quantized mip pyramid
     * (A1/A2). Each instance carries a unique {@link #serial} — because a re-extract
     * ({@code onReady}) and a {@code reshapeAll()} are the ONLY ways shaped data ever changes,
     * and both replace the {@code Shaped} object, the serial is a complete invalidation token
     * for the tile cache (a new serial ⇒ stale tiles are unreachable).
     */
    public static final class Shaped {
        @NonNull public final BandedWaveformData raw;
        @NonNull public final ShapedTape tape;
        /** Unique per instance; changes iff the shaped data OR how it is painted changed (it keys the tile cache). */
        public final long serial;
        /** The shaping settings {@link #tape} was made with (see {@link #shapingOf}); equal means the tape is still right. */
        final String shapedWith;
        /** One that is worked out again elsewhere ({@link cc.joycreator.tape.HeardTapes}). */
        public Shaped(@NonNull BandedWaveformData raw, @NonNull ShapedTape tape) { this(raw, tape, ""); }

        Shaped(@NonNull BandedWaveformData raw, @NonNull ShapedTape tape, @NonNull String shapedWith) {
            this.raw = raw;
            this.tape = tape;
            this.shapedWith = shapedWith;
            this.serial = ++serialSeq;
        }
    }

    /** Only these knobs change the SHAPE of the envelope; colours, lanes, glow and the rest are painted on top. */
    @NonNull
    private static String shapingOf(@NonNull TapeWaveformStyle st) {
        return st.smooth + "|" + st.contrast + "|" + st.perBandNormalize;
    }

    /** How many envelope shapings were worked out (R3-STU-02), for the log line and the checks. */
    int shapings;

    public interface InvalidateListener { void onWaveformReady(); }

    private final BandWaveformExtractor extractor;
    private final TapeWaveformStyle style;
    private final InvalidateListener listener;
    private final Handler main = new Handler(Looper.getMainLooper());

    private final Map<String, Shaped> ready =
            new LinkedHashMap<String, Shaped>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Shaped> e) {
                    return size() > MAX_ENTRIES;
                }
            };
    private final Set<String> inFlight = new HashSet<>();
    private final Set<String> failed = new HashSet<>();
    /**
     * Quantized span behind each ready/in-flight key: two side maps
     * (key → quantized span, key → uri). Enables SUPERSET REUSE (2026-07-16): the raw data maps absolute source time
     * (startOffsetMs + envRate), so an extraction covering [A,B] serves ANY window inside it —
     * a full-source background prime then serves every trim window, and trimming a clip never
     * re-runs a minutes-long extraction that a covering entry already answers.
     */
    private final Map<String, long[]> spanByKey = new HashMap<>();
    private final Map<String, Uri> uriByKey = new HashMap<>();
    /** Live extraction progress (0..1) per in-flight key — feeds the minimap meters. */
    private final Map<String, Float> progressByKey = new HashMap<>();
    /**
     * F3c (PERF_SPEC_LONGFILE_20260718): while true, {@link #get} serves ready data but
     * does NOT kick new extractions — a minutes-long band decode racing live playback for
     * the codec/disk starved BOTH (playback dropped frames, the decode came back partial
     * → never cached → re-kicked → loop). In-flight jobs are left to finish. Set from the
     * editor's play/pause transitions.
     */
    private boolean suspended = false;

    /** F3c: gate NEW extraction kicks (in-flight ones keep running). */
    public void setSuspended(boolean s) {
        this.suspended = s;
        heard.setSuspended(s);
    }

    public BandedTimelineWaveformCache(@NonNull Context context, @NonNull TapeWaveformStyle style,
                                       @NonNull InvalidateListener listener) {
        this.extractor = new BandWaveformExtractor(context);
        this.extractor.wantPeaks();   // the red marks where a sound is over the ceiling need them
        this.style = style;
        this.listener = listener;
        this.heard = new cc.joycreator.tape.HeardTapes(context, style, listener::onWaveformReady);
    }

    private final cc.joycreator.tape.HeardTapes heard;

    /** What is drawn of a sound: {@code recording}, its own tape, or that of how it is heard through its cards once there is one. */
    @Nullable
    public Shaped heard(@NonNull com.fadcam.ui.faditor.model.AudioParams sound, @Nullable Shaped recording) {
        return heard.get(sound, recording);
    }

    /** {@link #look} for the recording and for how this sound is heard. */
    public void look(@NonNull com.fadcam.ui.faditor.model.AudioParams sound, long inMs, long spanMs, float left, float right, float visLeft, float visRight) {
        look(sound.getSourceUri(), inMs, spanMs, left, right, visLeft, visRight);
        float a = Math.max(left, visLeft), b = Math.min(right, visRight);
        double ms = spanMs / (double) (right - left);
        if (b > a) heard.look(sound.getId(), inMs + (long) ((a - left) * ms), inMs + (long) ((b - left) * ms));
    }

    /** Shaped tape for this clip, or {@code null} (kicking a lazy extraction) if not ready. */
    @Nullable
    public Shaped get(@NonNull AudioClip clip) {
        Uri uri = clip.getSourceUri();
        if (uri == null) return null;
        return get(uri, clip.getInPointMs(), clip.getOutPointMs(), clip.getSourceDurationMs());
    }

    /** Where one looks at each sound, {from, to} in ms of the source: a long one is read from there. */
    private final Map<Uri, long[]> looks = new java.util.concurrent.ConcurrentHashMap<>();

    /** A sound's bar is drawn from {@code left} to {@code right} and the screen shows {@code visLeft} to {@code visRight} of that. */
    public void look(@Nullable Uri uri, long inMs, long spanMs, float left, float right, float visLeft, float visRight) {
        float a = Math.max(left, visLeft), b = Math.min(right, visRight);
        if (uri == null || b <= a) return;
        double ms = spanMs / (double) (right - left);
        long from = inMs + (long) ((a - left) * ms), to = inMs + (long) ((b - left) * ms);
        long[] was = looks.get(uri);
        if (was == null || Math.abs(was[0] - from) > 500 || Math.abs(was[1] - to) > 500) looks.put(uri, new long[]{from, to});
    }

    /**
     * Source-span variant (clip-audio drawer): the drawer shows a MASTER {@code Clip}'s own
     * embedded audio, which is not an {@link AudioClip} — key directly off the source + span.
     * Spans quantize to the same {@link #SPAN_QUANTUM_MS} grid, so a master clip and an
     * "extract from video" AudioClip over the same source share one extraction.
     */
    @Nullable
    public Shaped get(@NonNull Uri uri, long inMs, long outMs, long srcDurMs) {
        String k = key(uri, inMs, outMs, srcDurMs);
        Shaped s = ready.get(k);
        if (s != null) return s;
        if (inFlight.contains(k) || failed.contains(k)) return null;

        long start = quantStart(inMs);
        long end = quantEnd(inMs, outMs, srcDurMs);

        // SUPERSET REUSE: a ready entry over the same source that COVERS [start,end] answers
        // this window directly (raw data is absolute-source-time mapped). Alias it under this
        // key so the next lookup is an exact hit.
        boolean coveringInFlight = false;
        for (Map.Entry<String, long[]> e : spanByKey.entrySet()) {
            long[] span = e.getValue();
            if (span[0] <= start && span[1] >= end && uri.equals(uriByKey.get(e.getKey()))) {
                Shaped covering = ready.get(e.getKey());
                if (covering != null) {
                    ready.put(k, covering);
                    spanByKey.put(k, span);
                    uriByKey.put(k, uri);
                    return covering;
                }
                // A covering extraction is IN FLIGHT — don't start a duplicate for it, but
                // keep scanning: another covering entry may already be ready (F9 fix —
                // returning null on the FIRST in-flight match short-circuited the loop and
                // could mask an already-ready covering entry later in iteration order,
                // leaving the placeholder stuck for the rest of the session).
                if (inFlight.contains(e.getKey())) coveringInFlight = true;
            }
        }
        if (coveringInFlight) return null;

        // F3c: no NEW kicks while playback owns the codec/disk — the next draw after
        // pause re-enters here and kicks then.
        if (suspended) return null;

        inFlight.add(k);
        spanByKey.put(k, new long[]{start, end});
        uriByKey.put(k, uri);
        extractor.growAsync(uri, start, end, style.lowHz, style.presHz, style.highHz,
                style.presenceOn, () -> looks.get(uri), style, new BandWaveformExtractor.Callback() {
                    @Override
                    public void onGrown(@NonNull cc.joycreator.tape.TapeGrowth so) {
                        final String with = shapingOf(style);
                        main.post(() -> {
                            if (!inFlight.contains(k)) return;   // dropped meanwhile
                            show(k, new Shaped(so.raw, so.tape, with));
                            listener.onWaveformReady();
                        });
                    }

                    @Override
                    public void onProgress(float fraction) {
                        // Extractor throttles to ~2% steps; surface for the minimap meters.
                        main.post(() -> {
                            progressByKey.put(k, fraction);
                            listener.onWaveformReady();
                        });
                    }

                    @Override
                    public void onReady(@NonNull BandedWaveformData data) {
                        // Worked out here, not on the screen's thread: for an hour of sound that takes a second or more.
                        final String with = shapingOf(style);
                        final ShapedTape made = BandEnvelopeShaper.shapeToTape(data, style.smooth,
                                style.contrast, style.perBandNormalize);
                        main.post(() -> {
                            progressByKey.remove(k);
                            inFlight.remove(k);
                            shapings++;
                            Shaped shaped = new Shaped(data, made, with);
                            show(k, shaped);
                            shapeBehind();   // a knob may have been moved in between
                            listener.onWaveformReady();
                            if (!data.complete) {
                                // Partial decode (stall under load): show what we have NOW,
                                // but evict after a cooldown so a later draw re-kicks the
                                // extraction — otherwise a 70%-covered tape sat frozen for
                                // the whole session (JoyRaptor 2026-07-16 round 3).
                                main.postDelayed(() -> {
                                    Shaped s = ready.get(k);
                                    if (s != null && s.raw == data) {
                                        ready.remove(k);
                                        spanByKey.remove(k);
                                        uriByKey.remove(k);
                                        listener.onWaveformReady();
                                    }
                                }, 60_000L);
                            }
                        });
                    }

                    @Override
                    public void onError(@NonNull String message) {
                        main.post(() -> {
                            progressByKey.remove(k);
                            inFlight.remove(k);
                            failed.add(k);
                            spanByKey.remove(k);
                            uriByKey.remove(k);
                            FLog.w(TAG, "Band tape extraction failed: " + message);
                        });
                    }
                });
        return null;
    }

    /** One kept from before the peaks were read comes twice, a long one many times: the windows that share the last get the new one. */
    private void show(@NonNull String k, @NonNull Shaped shaped) {
        Shaped last = ready.get(k);
        if (last != null) for (Map.Entry<String, Shaped> e : ready.entrySet()) if (e.getValue() == last) e.setValue(shaped);
        ready.put(k, shaped);
    }

    private static float part(@NonNull Shaped s) { return s.raw.growing == null ? 1f : s.raw.growing.part(); }

    /**
     * Analysis progress for a span: 1 when ready (exact or covering entry), the live
     * extraction fraction while in flight, 0 when not started. Feeds the minimap meters.
     */
    public float progressFor(@NonNull Uri uri, long inMs, long outMs, long srcDurMs) {
        String k = key(uri, inMs, outMs, srcDurMs);
        if (ready.containsKey(k)) return part(ready.get(k));
        Float p = progressByKey.get(k);
        if (p != null) return p;
        long start = quantStart(inMs);
        long end = quantEnd(inMs, outMs, srcDurMs);
        for (Map.Entry<String, long[]> e : spanByKey.entrySet()) {
            long[] span = e.getValue();
            if (span[0] <= start && span[1] >= end && uri.equals(uriByKey.get(e.getKey()))) {
                if (ready.containsKey(e.getKey())) return part(ready.get(e.getKey()));
                Float cp = progressByKey.get(e.getKey());
                if (cp != null) return cp;
            }
        }
        return 0f;
    }

    /** Re-shape every cached entry from its raw data (AV4: called when a cheap knob changes). */
    public void reshapeAll() {
        // R3-STU-02: only a change to the shaping knobs (smooth, contrast, per-band normalise) needs the envelope
        // worked out again; a colour, lane or glow change keeps every tape and only gets a new serial, which is what
        // makes the tile cache paint again. Windows that share one extraction (aliases) are shaped once.
        final String now = shapingOf(style);
        java.util.IdentityHashMap<Shaped, Shaped> done = new java.util.IdentityHashMap<>();
        int before = shapings;
        long frames = 0;
        for (Map.Entry<String, Shaped> e : ready.entrySet()) {
            Shaped old = e.getValue();
            Shaped fresh = done.get(old);
            if (fresh == null) {
                ShapedTape tape = old.tape;
                String with = old.shapedWith;
                // One still being read is worked out where it is read; a long one behind, so that the knob and the screen go on.
                if (stale(old) && (frames += old.raw.frameCount()) <= AT_ONCE) {
                    with = now;
                    tape = BandEnvelopeShaper.shapeToTape(old.raw, style.smooth, style.contrast,
                            style.perBandNormalize);
                    shapings++;
                }
                fresh = new Shaped(old.raw, tape, with);
                done.put(old, fresh);
            }
            e.setValue(fresh);
        }
        shapeBehind();
        heard.restyle();
        FLog.d(TAG, "waveform style change: " + (shapings - before) + " shapings for " + ready.size() + " entries");
        listener.onWaveformReady();
    }

    /** So many frames, about two minutes of sound, are worked out at once on the screen's thread; what is more, behind. */
    public static final int AT_ONCE = 40_000;
    private final java.util.concurrent.ExecutorService shaper = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "tape-shaper");
        t.setDaemon(true);
        return t;
    });
    private boolean shapes, closed;

    private boolean stale(@NonNull Shaped s) { return s.raw.growing == null && !shapingOf(style).equals(s.shapedWith); }

    /** The next tape that was made with other settings, one after the other; while a knob is moved it follows in steps. */
    private void shapeBehind() {
        if (shapes || closed) return;
        BandedWaveformData raw = null;
        for (Shaped s : ready.values()) if (stale(s)) raw = s.raw;   // the one that was drawn last
        if (raw == null) return;
        shapes = true;
        BandedWaveformData it = raw;
        float smooth = style.smooth, contrast = style.contrast;
        boolean perBand = style.perBandNormalize;
        String with = shapingOf(style);
        shaper.execute(() -> {
            ShapedTape tape = BandEnvelopeShaper.shapeToTape(it, smooth, contrast, perBand);
            main.post(() -> {
                shapes = false;
                if (closed) return;
                shapings++;
                Shaped fresh = new Shaped(it, tape, with);
                for (Map.Entry<String, Shaped> e : ready.entrySet()) if (e.getValue().raw == it) e.setValue(fresh);
                shapeBehind();
                listener.onWaveformReady();
            });
        });
    }

    /** Drop all cached shapes (AV4: called when crossovers change → forces re-extract). */
    public void clear() {
        extractor.forget();
        heard.clear();
        ready.clear();
        inFlight.clear();
        failed.clear();
        spanByKey.clear();
        uriByKey.clear();
        progressByKey.clear();
    }

    private static long quantStart(long inMs) {
        return (Math.max(0, inMs) / SPAN_QUANTUM_MS) * SPAN_QUANTUM_MS;
    }

    private static long quantEnd(long inMs, long outMs, long srcDurMs) {
        long end = ((outMs + SPAN_QUANTUM_MS - 1) / SPAN_QUANTUM_MS) * SPAN_QUANTUM_MS;
        if (srcDurMs > 0) end = Math.min(end, srcDurMs);
        return Math.max(end, quantStart(inMs) + 1);
    }

    @NonNull
    private String key(@NonNull Uri uri, long inMs, long outMs, long srcDurMs) {
        return uri + "|" + quantStart(inMs) + "-" + quantEnd(inMs, outMs, srcDurMs)
                + "|" + style.lowHz + "-" + style.presHz + "-" + style.highHz
                + (style.presenceOn ? "p" : "");
    }

    public void shutdown() {
        closed = true;
        shaper.shutdownNow();
        extractor.shutdown();
        heard.shutdown();
    }
}
