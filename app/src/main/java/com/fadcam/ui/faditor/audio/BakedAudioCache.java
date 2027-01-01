package com.fadcam.ui.faditor.audio;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.FFmpegKitConfig;
import com.arthenica.ffmpegkit.FFmpegSession;
import com.arthenica.ffmpegkit.ReturnCode;
import com.arthenica.ffmpegkit.Statistics;
import com.fadcam.FLog;

import java.io.File;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * C2.E — the BAKED half of the audio effects split (SPEC_AUDIO_UX_V1 §6.2): effects that
 * cannot run per-sample in a live preview are rendered OFFLINE through ffmpeg into a cached
 * file the clip POINTS AT, always revertible because the original source is never modified
 * or deleted — the bake is an addition, never a replacement.
 *
 * <h3>Storage — NOT getCacheDir()</h3>
 * The {@code faditor_audio} cache-in-getCacheDir incident (road_map.md: "OS can wipe,
 * borderline P0") is the reason this class refuses the app cache. A baked file the OS
 * deletes would make the user's cleaned audio silently revert to noisy. Bakes live under
 * {@code <projectDir>/audio_baked/} — the same durable project directory as every other
 * asset. <b>The caller supplies {@code projectDir}</b> ({@code ProjectStorage.projectDir(id)});
 * this engine never touches ProjectStorage itself.
 *
 * <h3>Key</h3>
 * {@code (sourceUri, [startMs,endMs], chain)} → one stable filename ({@link #keyFor},
 * {@link #bakedFileFor}). Re-baking the same request is free, and re-opening a project does
 * not re-run ffmpeg — {@link #isCached} answers from the filesystem. Like
 * {@code ReversedSegmentCache}, the source's mtime is deliberately NOT part of the key: an
 * imported recording is immutable once imported, and a re-trim changes the key, not the
 * file. {@link #KEY_VERSION} folds the chain definition into the identity so any DSP change
 * invalidates prior artifacts instead of being mistaken for them.
 *
 * <h3>Timing: a bake is a drop-in for its source</h3>
 * Only {@code [startMs,endMs]} is processed, but the file keeps the SOURCE's clock: it opens
 * with {@code startMs} of silence, so source time T is file time T. The clip that switches to
 * the bake keeps its in/out points, cut spans, envelope and waveform keys, and all of them stay
 * true. Until 2026-11-10 the bake started at 0, so on any trimmed or split clip (in-point &gt; 0)
 * the fixed audio played early by the in-point, ran out before the out-point, and the
 * waveform lookups asked for a span past the end of the file and fell back to the old
 * (unfixed) picture. {@link #KEY_VERSION} was bumped so no old-style bake is reused.
 *
 * <h3>Chains</h3>
 * <ul>
 *   <li>{@link #CHAIN_DENOISE} — {@code afftdn} FFT denoise (single pass).</li>
 *   <li>{@link VoiceCleanChains} (VOX-1) — DeepFilterNet3, the hum/ring finder, the mic polish
 *       and Do it all, rendered by {@link VoiceCleanBake} and committed here like the rest.</li>
 *   <li>{@link #CHAIN_LOUDNORM} — TWO-PASS EBU R128 loudnorm: pass 1 measures
 *       ({@code print_format=json}), pass 2 applies the measured values with
 *       {@code linear=true}. Targets I=-16 LUFS / TP=-1.5 dBTP / LRA=11 (§3.3's podcast
 *       destination). Two passes are why {@link ProgressListener} exists.</li>
 * </ul>
 *
 * <p><b>UNTESTED ASSUMPTION (flagged per lane instructions):</b> §6.2 assumes ffmpeg-kit's
 * bundled full build ships {@code afftdn} and {@code loudnorm} and that pass-1's JSON block
 * lands in the session LOGS (it is printed by the filter, not stdout). Both match ffmpeg
 * documentation but neither has been exercised on device; if either fails, the failure
 * surfaces as a logged rc + log tail, never as silent success.</p>
 *
 * <h3>Threading</h3>
 * Blocking work never happens implicitly: {@link #bakeSync} BLOCKS on ffmpeg and must be
 * called off the main thread; {@link #bakeAsync} runs on ffmpeg-kit's worker and fires BOTH
 * callbacks there — post to main before touching UI or players.
 */
public class BakedAudioCache {

    private static final String TAG = "BakedAudioCache";

    /** Sub-directory under the PROJECT dir holding bakes (durable, never app-cache). */
    public static final String BAKE_DIR = "audio_baked";

    /**
     * Chain-identity version tag. BUMP when a chain's filters/targets change so an old
     * artifact can never be served as if it were made by the new DSP (same reasoning as
     * ReversedSegmentCache.KEY_VERSION).
     */
    private static final String KEY_VERSION = "v3-denoise-aligned"; // v2 denoise/fix bakes played 25 ms late

    /** Single-pass FFT denoise. The value is the filter name passed after {@code -af}. */
    public static final String CHAIN_DENOISE = "afftdn";

    /** Two-pass loudnorm (measure, then apply). */
    public static final String CHAIN_LOUDNORM = "loudnorm2";

    /** C3 — one-tap "Fix audio" chain: highpass → afftdn → acompressor → loudnorm (baked, §6.2). */
    public static final String CHAIN_FIX = "fix";

    /** loudnorm targets: §3.3's podcast destination. */
    private static final double TARGET_I = -16.0;
    private static final double TARGET_TP = -1.5;
    private static final double TARGET_LRA = 11.0;

    /** afftdn noise floor (dB). ffmpeg's default is -97; speech sits well above -25. */
    private static final double DENOISE_FLOOR_DB = -25.0;

    /**
     * Coarse pre-seek safety margin, seconds — fragmented-MP4 input seeks land on fragment
     * boundaries, so we seek BEFORE the target and finish exactly (TranscriptionEngine's
     * device-proven pattern).
     */
    private static final double SEEK_SAFETY_S = 5.0;

    /** A bake smaller than this is a truncated failure, not a result. */
    private static final long MIN_VALID_BAKE_BYTES = 1024;

    @NonNull
    private final Context context;

    public BakedAudioCache(@NonNull Context context) {
        this.context = context.getApplicationContext();
    }

    // ── Requests ──────────────────────────────────────────────────────────

    /** One bake request: WHAT source, WHICH span, WITH which chain. */
    public static final class Request {
        @NonNull public final Uri sourceUri;
        /** Span within the SOURCE, ms. */
        public final long startMs;
        public final long endMs;
        /** {@link #CHAIN_DENOISE}, {@link #CHAIN_LOUDNORM}, {@link #CHAIN_FIX} or a {@link VoiceCleanChains} bake. */
        @NonNull public final String chain;
        /**
         * VOX-3b: a preview, -1 for a real bake. The span starts {@link #PREVIEW_WARM_MS} before this source time so
         * the voice model has settled (a cold start sounds different for its first seconds), and the written file is
         * only {@code [previewFromMs, endMs]}, starting at 0: no alignment silence.
         */
        public final long previewFromMs;
        /** W1-P014: only a stretch of the recording, as plain samples ({@code CleanPatchProcessor} lays it in its place). */
        public final boolean stretch;
        /** Where the film's sound has holes (STU-cleanholes), known once the bake runs; null = none, and every command is as it was. */
        @Nullable volatile com.fadcam.ui.faditor.export.SoundHoles holes;

        public Request(@NonNull Uri sourceUri, long startMs, long endMs,
                       @NonNull String chain) {
            this(sourceUri, startMs, endMs, chain, -1, false);
        }

        private Request(@NonNull Uri sourceUri, long startMs, long endMs, @NonNull String chain, long previewFromMs, boolean stretch) {
            this.sourceUri = sourceUri;
            this.startMs = startMs;
            this.endMs = endMs;
            this.chain = chain;
            this.previewFromMs = previewFromMs;
            this.stretch = stretch;
            if (endMs <= startMs) {
                throw new IllegalArgumentException("empty range: " + startMs + ".." + endMs);
            }
            if (!CHAIN_DENOISE.equals(chain) && !CHAIN_LOUDNORM.equals(chain) && !CHAIN_FIX.equals(chain)
                    && !VoiceCleanChains.handles(chain)) {
                throw new IllegalArgumentException("unknown chain: " + chain);
            }
        }
    }

    /** A cleaned stretch reaches this much past both its ends, for the melt ({@code CleanPatchProcessor}). */
    private static final long STRETCH_SPARE_MS = 100;
    /** How long a preview plays (VOX-3b). */
    public static final long PREVIEW_MS = 5000;
    /** How much sound before the preview the voice model hears first, so it starts settled. */
    public static final long PREVIEW_WARM_MS = Long.getLong("voice.preview.warm", 10000L);

    /** VOX-3d: how long {@code chain} will take for {@code clipMs} of sound on this phone; -1 when that cannot be said. */
    public static long takesMs(@NonNull Context ctx, @NonNull String chain, long clipMs) {
        return VoiceCleanChains.handles(chain) ? VoiceCleanBake.costs(ctx.getApplicationContext()).wholeMs(chain, clipMs) : -1;
    }

    /**
     * VOX-3b: about {@link #PREVIEW_MS} of a voice clean-up from source time {@code fromMs}, through the same code as the
     * full bake. The caller keeps {@code fromMs} inside the clip; the preview is cut short at {@code sourceEndMs}.
     */
    @NonNull
    public static Request preview(@NonNull Uri sourceUri, long fromMs, long sourceEndMs, @NonNull String chain) {
        if (!VoiceCleanChains.handles(chain)) throw new IllegalArgumentException("no preview for " + chain);
        long from = Math.max(0, fromMs);
        long end = Math.min(from + PREVIEW_MS, sourceEndMs > from ? sourceEndMs : from + PREVIEW_MS);
        return new Request(sourceUri, Math.max(0, from - PREVIEW_WARM_MS), end, chain, from, false);
    }

    /**
     * W1-P014: {@code [fromMs, toMs]} of the recording cleaned, with a little to spare at both ends. Noise only: loudness
     * and tone stay as they are around it, so the stretch does not stand out.
     */
    @NonNull
    public static Request stretch(@NonNull Uri sourceUri, long fromMs, long toMs) {
        long from = Math.max(0, fromMs - STRETCH_SPARE_MS);
        return new Request(sourceUri, Math.max(0, from - PREVIEW_WARM_MS), toMs + STRETCH_SPARE_MS,
                VoiceCleanChains.NOISE, from, true);
    }

    /** The untouched "before" of a preview, beside its cleaned file (VOX-3b). */
    @NonNull
    public static File previewBefore(@NonNull File previewFile) {
        return new File(previewFile.getParentFile(), previewFile.getName() + ".before.m4a");
    }

    @NonNull
    static File beforeTmp(@NonNull File tmp) {
        return new File(tmp.getParentFile(), tmp.getName() + ".before");
    }

    /** Where the written file ends on its own clock: endMs for a bake (source clock), the preview's length for a preview. */
    static long writtenEndMs(@NonNull Request r) {
        return r.previewFromMs >= 0 ? r.endMs - r.previewFromMs : r.endMs;
    }

    /** The bake handle: where the processed file lives, and what it came from. */
    public static final class Result {
        /** The ORIGINAL source uri — unchanged on disk, still the revert target. */
        @NonNull public final Uri originalSourceUri;
        /** The processed file inside {@code <projectDir>/audio_baked/}. */
        @NonNull public final File bakedFile;
        /** Stable cache key (also the baked filename stem). */
        @NonNull public final String key;
        /** Which chain produced this. */
        @NonNull public final String chain;
        /** How long a voice clean-up took to make, without waiting its turn; 0 when it was already there. */
        public long workMs;
        /** False when its loudness could not be measured: cleaned, but at the level it was. */
        public boolean levelled = true;

        Result(@NonNull Uri originalSourceUri, @NonNull File bakedFile,
               @NonNull String key, @NonNull String chain) {
            this.originalSourceUri = originalSourceUri;
            this.bakedFile = bakedFile;
            this.key = key;
            this.chain = chain;
        }
    }

    /** Bake-progress callback. Fires on the ffmpeg worker thread (async path). */
    public interface ProgressListener {
        /**
         * @param fraction 0..1 across the WHOLE bake (two-pass loudnorm spends its first
         *                 half measuring); -1 while indeterminate.
         */
        void onProgress(float fraction);
    }

    /** Completion callback for {@link #bakeAsync}. */
    public interface BakeCallback {
        /** @param error human-readable reason when {@code result == null}. */
        void onComplete(@Nullable Result result, @Nullable String error);
    }

    // ── Key / paths ───────────────────────────────────────────────────────

    /** Stable cache key: source identity + range + chain + chain version. */
    @NonNull
    public static String keyFor(@NonNull Uri sourceUri, long startMs, long endMs,
                                @NonNull String chain) {
        return sourceUri.toString() + "|" + startMs + "|" + endMs + "|" + chain
                + "|" + KEY_VERSION
                + (VoiceCleanChains.handles(chain) ? "|" + VoiceCleanChains.VERSION : "");
    }

    /** The bake location for a request (may not exist yet). Caller owns projectDir. */
    @NonNull
    public File bakedFileFor(@NonNull File projectDir, @NonNull Uri sourceUri,
                             long startMs, long endMs, @NonNull String chain) {
        // The key is an identity, not a file name: a source's URI has '/' and ':' in it, so the
        // raw key named a file inside folders that do not exist and every bake failed with
        // "Invalid argument" (a song picked from Downloads, Note 9, 10-28). Name it by a digest.
        return new File(bakeDir(projectDir), chain + "-" + startMs + "-" + endMs + "-"
                + digest(keyFor(sourceUri, startMs, endMs, chain)) + ".m4a");
    }

    /**
     * The file a request writes. Two previews near a short clip's end cover the same span but start at different
     * spots, so a preview's file also carries where it starts (VOX-3b).
     */
    @NonNull
    public File fileFor(@NonNull File projectDir, @NonNull Request r) {
        File f = bakedFileFor(projectDir, r.sourceUri, r.startMs, r.endMs, r.chain);
        // Made in seconds, so none from before the holes were kept is used again, whether its film has any or not.
        if (r.stretch || r.previewFromMs >= 0) f = filled(f, r);
        if (r.stretch) return new File(f.getParentFile(), "s" + r.previewFromMs + "-" + f.getName().replace(".m4a", ".wav"));
        return r.previewFromMs < 0 ? f : new File(f.getParentFile(), "p" + r.previewFromMs + "-" + f.getName());
    }

    /** Where the copy goes when the film's sound has holes in this stretch: a name that says so, as one from before has them closed. */
    @NonNull
    static File filled(@NonNull File out, @NonNull Request r) {
        return new File(out.getParentFile(), CleanSpan.IN_TIME + out.getName());
    }

    /** The one or the other, once it is known whether there are holes. */
    @NonNull
    private static File target(@NonNull File out, @NonNull Request r) {
        com.fadcam.ui.faditor.export.SoundHoles h = r.holes;
        if (r.stretch || r.previewFromMs >= 0) return out;
        // cleaned once more from a copy that has them kept: that one has no holes left, and the new one is right as well
        return CleanSpan.inTime(r.sourceUri.getPath()) || h != null && !h.of(r.startMs, r.endMs).none() ? filled(out, r) : out;
    }

    /** 16 hex characters of the key's SHA-1: stable, file-safe, and unique enough per project. */
    @NonNull
    private static String digest(@NonNull String key) {
        try {
            byte[] h = java.security.MessageDigest.getInstance("SHA-1")
                    .digest(key.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 8; i++) sb.append(String.format(Locale.US, "%02x", h[i]));
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            return Integer.toHexString(key.hashCode());
        }
    }

    /**
     * Whether a VALID bake already exists for this request. A truncated/partial artifact is
     * deleted and reported missing rather than served.
     */
    public boolean isCached(@NonNull File projectDir, @NonNull Uri sourceUri,
                            long startMs, long endMs, @NonNull String chain) {
        return whole(bakedFileFor(projectDir, sourceUri, startMs, endMs, chain));
    }

    private static boolean whole(@NonNull File f) {
        if (!f.exists()) return false;
        if (f.length() < MIN_VALID_BAKE_BYTES) {
            FLog.w(TAG, "Discarding undersized bake (" + f.length() + "B): " + f.getName());
            return false;
        }
        return true;
    }

    @NonNull
    private static File bakeDir(@NonNull File projectDir) {
        File d = new File(projectDir, BAKE_DIR);
        if (!d.exists() && !d.mkdirs()) {
            FLog.e(TAG, "Failed to create bake dir: " + d);
        }
        return d;
    }

    /** This class's first use in this run of the app: a working file older than that belongs to a run that is over. */
    private static final long FIRST_USED_MS = System.currentTimeMillis() - 5000;   // file times can be rounded down

    /** A bake being written: "<name>.m4a.<uuid>.tmp" (a preview's "before" adds ".before"). */
    private static final Pattern WORKING = Pattern.compile(".*\\.(m4a|wav)\\.[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}\\.tmp(\\.before)?");

    /**
     * Clears what bakes left behind when the app was closed or killed half-way: raw sound in the cache (hundreds of MB
     * for a long clip, every time) and half-written copies in the project. Never a finished copy. Off the main thread.
     */
    public static void sweepLeftovers(@NonNull Context context, @NonNull File projectDir) {
        VoiceCleanBake.sweepLeftovers(context, FIRST_USED_MS);
        File[] left = new File(projectDir, BAKE_DIR).listFiles((d, n) -> WORKING.matcher(n).matches());
        if (left == null) return;
        for (File f : left) if (f.lastModified() < FIRST_USED_MS && f.delete()) FLog.i(TAG, "cleared half-written " + f.getName());
    }

    // ── Bake ──────────────────────────────────────────────────────────────

    private static final class Outcome {
        final Result result;
        final String error;
        Outcome(Result result, String error) { this.result = result; this.error = error; }
    }

    private static final class Flight {
        final java.util.concurrent.CompletableFuture<Outcome> done = new java.util.concurrent.CompletableFuture<>();
        final java.util.concurrent.CopyOnWriteArrayList<ProgressListener> listeners = new java.util.concurrent.CopyOnWriteArrayList<>();
        /** Who still wants it, and how to stop it (null: this chain cannot be stopped). */
        int wanted;
        volatile VoiceCleanBake.Job job;
        void report(float value) {
            for (ProgressListener listener : listeners) {
                try { listener.onProgress(value); }
                catch (RuntimeException ignored) { /* A closed UI cannot cancel another caller's render. */ }
            }
        }
    }

    // Shared across drawer, AI and repair cache instances. Project directory is part of the key.
    private static final java.util.concurrent.ConcurrentHashMap<File, Flight> flights = new java.util.concurrent.ConcurrentHashMap<>();

    private Flight acquire(File projectDir, Request request, ProgressListener progress) {
        File key = fileFor(projectDir, request);
        Flight mine = new Flight();
        Flight owner, flight;
        synchronized (flights) {
            owner = flights.putIfAbsent(key, mine);
            flight = owner == null ? mine : owner;
            flight.wanted++;
        }
        if (progress != null) flight.listeners.add(progress);
        if (owner == null) {
            BakeCallback finish = (result, error) -> {
                flights.remove(key, mine);
                mine.done.complete(new Outcome(result, error));
                mine.listeners.clear();
            };
            try { mine.job = startBake(projectDir, request, mine::report, finish); }
            catch (RuntimeException e) { finish.onComplete(null, "could not start audio bake: " + e.getMessage()); }
        }
        return flight;
    }

    /**
     * Asynchronously bake (or reuse) the processed render of {@code [startMs,endMs]} of
     * {@code request.sourceUri} into the caller's project directory. Never blocks the
     * caller; both callbacks fire on ffmpeg-kit's worker thread. The ticket stops it for this caller.
     */
    public Ticket bakeAsync(@NonNull File projectDir, @NonNull Request request,
                          @Nullable ProgressListener progress,
                          @NonNull BakeCallback callback) {
        Flight flight = acquire(projectDir, request, progress);
        Ticket ticket = new Ticket(fileFor(projectDir, request), flight, progress, callback);
        flight.done.thenAccept(o -> ticket.answer(o.result, o.error));
        return ticket;
    }

    /** One caller's hold on a bake. Two pieces of one recording can share a bake: it stops when the last lets go. */
    public static final class Ticket {
        private final File key;
        private final Flight flight;
        private final ProgressListener progress;
        private final BakeCallback callback;
        private final java.util.concurrent.atomic.AtomicBoolean answered = new java.util.concurrent.atomic.AtomicBoolean();

        private Ticket(File key, Flight flight, ProgressListener progress, BakeCallback callback) {
            this.key = key; this.flight = flight; this.progress = progress; this.callback = callback;
        }

        private void answer(@Nullable Result result, @Nullable String error) {
            if (answered.compareAndSet(false, true)) callback.onComplete(result, error);
        }

        /** Stop it for this caller, who is told at once; the clip is left as it was. Nothing happens once it has ended. */
        public void cancel() {
            if (answered.get() || flight.done.isDone()) return;
            boolean last;
            synchronized (flights) {
                last = --flight.wanted <= 0;
                if (last) flights.remove(key, flight);   // asked for again, it starts anew instead of joining this one
            }
            if (progress != null) flight.listeners.remove(progress);
            VoiceCleanBake.Job job = flight.job;
            if (last && job != null) job.cancel();
            answer(null, plainVoiceError("Cancelled"));
        }
    }

    /** @return what can stop it, or null when it cannot be stopped (or is over already). */
    @Nullable
    private VoiceCleanBake.Job startBake(File projectDir, Request request, ProgressListener progress, BakeCallback callback) {
        File out = fileFor(projectDir, request), filled = filled(out, request);
        boolean whole = request.previewFromMs < 0 && !request.stretch;
        File kept = whole && whole(filled) ? filled : out;
        if (whole(kept)) {
            FLog.d(TAG, "Cache HIT: " + kept.getName());
            if (!whole || kept == filled) {
                callback.onComplete(result(request, kept), null);
                return null;
            }
            new Thread(() -> {      // of a film with holes it is one from before, and they were closed: they are filled, in seconds
                com.fadcam.ui.faditor.export.SoundHoles holes = com.fadcam.ui.faditor.export.AacIndex.holes(context, request.sourceUri);
                request.holes = holes;
                File to = target(out, request);
                ClosedCopy.End end = to.equals(out) ? ClosedCopy.End.MADE : ClosedCopy.fill(out, to, holes, request.startMs, request.endMs);
                if (end == ClosedCopy.End.MADE) callback.onComplete(result(request, to), null);
                else callback.onComplete(null, plainVoiceError(end == ClosedCopy.End.NO_ROOM ? "Not enough free space" : "the kept copy could not be filled"));
            }, "kept-copy").start();
            return null;
        }
        String input = resolveInput(request.sourceUri);
        if (input == null) {
            FLog.w(TAG, "source unreadable: " + request.sourceUri);
            callback.onComplete(null, GONE);
            return null;
        }
        FLog.i(TAG, "Baking [" + request.startMs + "," + request.endMs + "]ms "
                + request.chain + " -> " + out.getName());
        File tmp = outTmp(out);
        long spanMs = request.endMs - request.startMs;
        // The written file runs to endMs on the source's clock (see "Timing"), so a pass that
        // writes it reports progress against endMs, not the span.
        long writtenMs = request.endMs;
        if (VoiceCleanChains.handles(request.chain) && request.previewFromMs >= 0) {
            // VOX-3b: a preview is seconds long; no foreground service, no "stopped" note.
            return VoiceCleanBake.start(context, input, request, tmp, progress, (error, found, levelled, workMs) -> {
                File before = beforeTmp(tmp);
                boolean good = request.stretch ? tmp.length() >= writtenEndMs(request) * 96 - 9600   // 48 kHz, one channel
                        : validAudio(tmp, writtenEndMs(request)) && before.isFile() && before.renameTo(previewBefore(out));
                if (error == null && good && commit(tmp, out)) {
                    Result made = result(request, out);
                    made.levelled = levelled;
                    made.workMs = workMs;
                    callback.onComplete(made, null);
                } else {
                    before.delete();
                    FLog.e(TAG, "voice preview failed: " + (error != null ? error : "no valid file"));
                    fail(callback, tmp, plainVoiceError(error));
                }
            });
        } else if (VoiceCleanChains.handles(request.chain)) {
            File running = runningMarker(projectDir);
            RUNNING_IN.merge(running, 1, Integer::sum);
            try {
                java.nio.file.Files.write(running.toPath(), request.chain.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            } catch (Exception e) {
                FLog.w(TAG, "could not note the running clean-up: " + e);
            }
            final VoiceCleanHooks hooks = voiceHooks;
            if (hooks != null) hooks.begin();
            ProgressListener shown = f -> {
                if (hooks != null) hooks.progress(f);
                if (progress != null) progress.onProgress(f);
            };
            return VoiceCleanBake.start(context, input, request, tmp, shown, (error, found, levelled, workMs) -> {
                // the note goes with the last one: killed during a second clean-up, the person is still told
                RUNNING_IN.compute(running, (f, n) -> {
                    if (n != null && n > 1) return n - 1;
                    f.delete();
                    return null;
                });
                if (hooks != null) hooks.end();
                // One that could not be levelled is kept under a name of its own, so asking again measures again
                // instead of being handed this one as if it were done.
                File named = target(out, request), made = levelled ? named : new File(out.getParentFile(), "unlevelled-" + named.getName());
                if (error == null && tmp.exists() && tmp.length() >= MIN_VALID_BAKE_BYTES
                        && validAudio(tmp, request.endMs) && commit(tmp, made)) {
                    FLog.i(TAG, "Bake OK: " + made.getName() + (found != null ? " (" + found + ")" : ""));
                    Result r = result(request, made);
                    r.levelled = levelled;
                    callback.onComplete(r, null);
                } else {
                    FLog.e(TAG, "voice clean-up failed: " + (error != null ? error : "no valid file"));
                    fail(callback, tmp, plainVoiceError(error));
                }
            });
        }
        new Thread(() -> filter(out, request, input, tmp, progress, callback, spanMs, writtenMs), "bake-start").start();
        return null;
    }

    /** The clean-ups FFmpeg does alone. Reads the film's index first, so off the main thread. */
    private void filter(File plain, Request request, String input, File tmp, ProgressListener progress, BakeCallback callback, long spanMs, long writtenMs) {
        request.holes = com.fadcam.ui.faditor.export.AacIndex.holes(context, request.sourceUri);
        final File out = target(plain, request);
        if (CHAIN_LOUDNORM.equals(request.chain)) {
            String measureCmd = measureCommand(input, request);
            FLog.d(TAG, "async loudnorm pass1: ffmpeg " + measureCmd);
            FFmpegKit.executeAsync(measureCmd, s1 -> {
                if (!ReturnCode.isSuccess(s1.getReturnCode())) {
                    failPlain(callback, tmp, "loudnorm measure pass failed rc="
                            + s1.getReturnCode() + "; tail: " + tail(s1.getAllLogsAsString()));
                    return;
                }
                // the session's own text: it waits for what FFmpeg's thread is still handing over (12-22)
                Measured m = parseMeasured(s1.getAllLogsAsString());
                if (m == null || !m.usable()) {
                    FLog.w(TAG, "loudnorm pass1: " + (m == null ? "no measurement" : m.asApplyParams()));
                    fail(callback, tmp, m == null ? "its loudness could not be measured, so the clip was left as it was. Try again."
                            : "there is no sound in it to even out, so the clip was left as it was.");
                    return;
                }
                String applyInput = inputForAnotherPass(input, request.sourceUri);
                if (applyInput == null) {
                    FLog.w(TAG, "source unreadable for pass 2: " + request.sourceUri);
                    fail(callback, tmp, GONE);
                    return;
                }
                String applyCmd = bakeCommand(applyInput, request,
                        "loudnorm=" + m.asApplyParams(), tmp);
                FLog.d(TAG, "async loudnorm pass2: ffmpeg " + applyCmd);
                runPassAsync(request, out, tmp, applyCmd, progress, callback, 0.5f, writtenMs);
            }, null, stats -> report(progress, stats, 0f, 0.5f, spanMs));
        } else {
            String cmd = bakeCommand(input, request, singlePassChain(request.chain), tmp);
            runPassAsync(request, out, tmp, cmd, progress, callback, 0f, writtenMs);
        }
    }

    /**
     * Synchronous twin of {@link #bakeAsync} — BLOCKS on ffmpeg, call OFF the main thread.
     *
     * @param error optional 1-element array receiving the failure reason.
     * @return the bake handle, or null on failure.
     */
    @Nullable
    public Result bakeSync(@NonNull File projectDir, @NonNull Request request,
                           @Nullable ProgressListener progress,
                           @Nullable String[] error) {
        Flight flight = acquire(projectDir, request, progress);
        try {
            Outcome outcome = flight.done.get();
            if (error != null && error.length > 0) error[0] = outcome.error;
            return outcome.result;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return failSync(error, "audio bake wait interrupted");
        } catch (java.util.concurrent.ExecutionException e) {
            return failSync(error, "audio bake failed: " + e.getCause());
        } finally {
            if (progress != null) flight.listeners.remove(progress);
        }
    }

    // ── internals ─────────────────────────────────────────────────────────

    private void runPassAsync(@NonNull Request request, @NonNull File out, @NonNull File tmp,
                              @NonNull String cmd, @Nullable ProgressListener progress,
                              @NonNull BakeCallback callback,
                              float progressBase, long spanMs) {
        FFmpegKit.executeAsync(cmd, session -> {
            if (ReturnCode.isSuccess(session.getReturnCode())
                    && tmp.exists() && tmp.length() >= MIN_VALID_BAKE_BYTES
                    && validAudio(tmp, request.endMs) && commit(tmp, out)) {
                FLog.i(TAG, "Bake OK: " + out.getName() + " (" + out.length() / 1024 + " KB)");
                callback.onComplete(result(request, out), null);
            } else {
                failPlain(callback, tmp, "bake failed rc=" + session.getReturnCode()
                        + "; tail: " + tail(session.getAllLogsAsString()));
            }
        }, log -> { /* muted — the loudnorm measure pass collects its own logs */ },
                stats -> report(progress, stats, progressBase,
                        progressBase > 0.49f ? 0.5f : 1f, spanMs));
    }

    @NonNull
    private static Result result(@NonNull Request request, @NonNull File out) {
        return new Result(request.sourceUri, out,
                keyFor(request.sourceUri, request.startMs, request.endMs, request.chain),
                request.chain);
    }

    /** The reason goes to the log; the person reads plain words. */
    private void failPlain(@NonNull BakeCallback cb, @NonNull File tmp, @NonNull String reason) {
        FLog.e(TAG, reason);
        fail(cb, tmp, plainVoiceError("FFmpeg step failed: " + reason));
    }

    private void fail(@NonNull BakeCallback cb, @NonNull File tmp, @NonNull String msg) {
        tmp.delete();
        FLog.e(TAG, msg);
        cb.onComplete(null, msg);
    }

    @Nullable
    private static Result failSync(@Nullable String[] error, @NonNull String msg) {
        FLog.e(TAG, msg);
        if (error != null && error.length > 0) error[0] = msg;
        return null;
    }

    /** The filters of a one-pass chain ({@link #CHAIN_DENOISE} or {@link #CHAIN_FIX}). */
    @NonNull
    private static String singlePassChain(@NonNull String chain) {
        if (CHAIN_FIX.equals(chain)) {
            return "highpass=f=80," + alignedDenoise()
                    + ",acompressor=threshold=-18dB:ratio=3:attack=20:release=250"
                    + ",loudnorm=I=-16:TP=-1.5:LRA=11";
        }
        return alignedDenoise();
    }

    /**
     * afftdn outputs its input {@link #AFFTDN_LATENCY_SAMPLES} late (25 ms at 48 kHz, measured
     * with desktop FFmpeg 7.0.2: every word and cut heard 25.1 ms after its place on the
     * timeline, CleanAudioAlignTest). Fixed rate so the delay is a known sample count; pad the
     * end by it and drop it from the start, so the length and the source clock stay exact.
     */
    @NonNull
    private static String alignedDenoise() {
        return "aresample=" + AFFTDN_RATE + ",apad=pad_len=" + AFFTDN_LATENCY_SAMPLES
                + ",afftdn=nf=" + fmt(DENOISE_FLOOR_DB)
                + ",atrim=start_sample=" + AFFTDN_LATENCY_SAMPLES + ",asetpts=PTS-STARTPTS";
    }

    /** The rate afftdn runs at, so its delay below is an exact sample count. */
    private static final int AFFTDN_RATE = 48000;
    /** afftdn's output delay at {@link #AFFTDN_RATE} (StudioVoiceRecipe trims the same 1200). */
    private static final int AFFTDN_LATENCY_SAMPLES = 1200;

    /** Loudnorm pass 1: measure the span only, write nothing. */
    @NonNull
    static String measureCommand(@NonNull String input, @NonNull Request request) {
        return spanInput(input, request) + " -af \"" + spanTrim(request)
                + ",loudnorm=" + loudnormTargets() + ":print_format=json\" " + NULL_OUTPUT;
    }

    /**
     * A writing pass: the span through {@code chain}, then {@code startMs} of silence in
     * front so the file keeps the source's clock (class doc, "Timing").
     */
    @NonNull
    static String bakeCommand(@NonNull String input, @NonNull Request request,
                              @NonNull String chain, @NonNull File tmp) {
        return spanInput(input, request) + " -af \"" + spanTrim(request) + "," + chain + sourceClock(request.startMs)
                + "\" " + encodeOutput(tmp.getAbsolutePath());
    }

    /**
     * The last filters of every bake: {@code startMs} of silence in front (the file keeps the source's clock), at 48 kHz
     * and with its times counted from its samples. After loudnorm, which works at 192 kHz, a copy was saved at 96 kHz and
     * adelay gave all its silence nearly the same time, then a jump of the whole in-point (12-22, FFmpeg 7.0.2).
     */
    @NonNull
    static String sourceClock(long startMs) {
        return ",aresample=48000" + (startMs > 0 ? ",adelay=delays=" + startMs + ":all=1" : "") + ",asetpts=N/SR/TB";
    }

    /**
     * Input with the device-proven coarse seek (TranscriptionEngine): seek to a safe margin
     * BEFORE the span, since fragmented-MP4 input lands on fragment boundaries. Audio only.
     */
    @NonNull
    private static String spanInput(@NonNull String input, @NonNull Request request) {
        return "-y -ss " + seek(request) + " -i \"" + input + "\" -vn";
    }

    /** Where a bake starts reading. */
    @NonNull
    static String seek(@NonNull Request request) {
        com.fadcam.ui.faditor.export.SoundHoles holes = request.holes;
        return holes == null ? String.format(Locale.US, "%.3f", coarseSeekS(request))
                : String.format(Locale.US, "%.6f", holes.read(request.startMs, request.endMs, (long) (SEEK_SAFETY_S * 1000)).fromS);
    }

    /**
     * The exact cut, as a FILTER rather than output {@code -ss/-t}: output options act on
     * the output clock, which the alignment silence moves, so the cut has to happen before it.
     */
    @NonNull
    static String spanTrim(@NonNull Request request) {
        com.fadcam.ui.faditor.export.SoundHoles holes = request.holes;
        // FFmpeg lays what is there end to end, and all that was missing came at the end: a film's voice ran earlier and earlier.
        com.fadcam.ui.faditor.export.SoundHoles.Read read = holes == null ? null
                : holes.read(request.startMs, request.endMs, (long) (SEEK_SAFETY_S * 1000));
        double fine = request.startMs / 1000.0 - (read == null ? coarseSeekS(request) : read.fromS);
        double durSec = Math.max(0.1, (request.endMs - request.startMs) / 1000.0);
        // apad: a source whose sound ends before the span does (a screen recording's audio track often stops ~20 s
        // before its picture) is filled to the span with silence, so the bake always runs to endMs on the source clock.
        // Without it the file came out short and validAudio threw away a finished bake (owner's Note 20, 12-21:
        // 3201 s of sound in a 3220.4 s clip, "voice clean-up failed: no valid file" after ten minutes).
        return (read == null ? "" : read.filters + ",") + String.format(Locale.US, "atrim=start=%.3f:duration=%.3f,asetpts=PTS-STARTPTS,apad=whole_dur=%.3f",
                fine, durSec, durSec);
    }

    static double coarseSeekS(@NonNull Request request) {
        return Math.max(0.0, request.startMs / 1000.0 - SEEK_SAFETY_S);
    }

    @NonNull
    private static String encodeOutput(@NonNull String path) {
        // The bake writes to "<name>.m4a.tmp" and renames on success, and ffmpeg picks the
        // container from the extension: ".tmp" gave "Unable to find a suitable output format"
        // (Note 9, 10-28). Say it outright.
        return "-c:a aac -b:a 192k -f mp4 \"" + path + "\"";
    }

    /** Pass-1 measurement invocation of loudnorm (targets only, no measured_* params). */
    @NonNull
    private static String loudnormTargets() {
        return "I=" + fmt(TARGET_I) + ":TP=" + fmt(TARGET_TP) + ":LRA=" + fmt(TARGET_LRA);
    }

    /** Input path for ffmpeg: direct file path when possible, else a SAF read parameter. */
    @Nullable
    private String resolveInput(@NonNull Uri sourceUri) {
        if ("file".equals(sourceUri.getScheme())) {
            String path = sourceUri.getPath();
            if (path != null && new File(path).canRead()) return path;
        }
        // A file picked through the folder picker, read by its path when the app may: a "saf:" read holds the system
        // storage provider for the whole decode, and when that provider is killed Android kills every app holding it
        // (owner's Note 20, 12-21: "depends on provider ExternalStorageProvider in dying proc", four times).
        File direct = com.fadcam.utils.SafPaths.fileOf(sourceUri);
        if (direct != null && direct.canRead()) return direct.getPath();
        try {
            return FFmpegKitConfig.getSafParameterForRead(context, sourceUri);
        } catch (Exception e) {
            FLog.w(TAG, "SAF parameter failed for " + sourceUri + ": " + e.getMessage());
            return null;
        }
    }

    /**
     * The input for a second FFmpeg run over the same source. A "saf:" parameter wraps a file
     * descriptor that FFmpegKit closes when the first session ends, so loudnorm's apply pass got
     * "Invalid argument" on any picked file (content://, e.g. a song from Downloads; Note 9, 10-28).
     * A plain path can be reused as it is.
     */
    @Nullable
    private String inputForAnotherPass(@NonNull String input, @NonNull Uri sourceUri) {
        return input.startsWith("saf:") ? resolveInput(sourceUri) : input;
    }

    /** A picked file that was moved, deleted, or taken back by the app it came from. */
    private static final String GONE = "the file this clip plays can't be found or opened, so the clip was left as it was.";

    /** How many voice clean-ups are running or waiting, by their project's running note. */
    private static final java.util.concurrent.ConcurrentHashMap<File, Integer> RUNNING_IN = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * What the person reads when a voice clean-up fails (the toast "Failed: ..."): plain words, never FFmpeg's tail or
     * a file check's name. The full reason is in the log. Owner's Note 20, 12-21: "no valid file" after ten minutes.
     */
    @NonNull
    static String plainVoiceError(@Nullable String error) {
        if (error == null) return "the cleaned sound came out empty, so the clip was left as it was. Try again.";
        if (error.startsWith("Not enough free space") || error.contains("No space left on device") || error.contains("ENOSPC"))
            return "the phone ran short of free space for the clean-up. Free some space and try again.";
        // FFmpeg's words for a file with no soundtrack at all
        if (error.startsWith("No audio in this span") || error.contains("does not contain any stream")) return "this clip has no sound to clean up.";
        if (error.startsWith("Cancelled") || error.startsWith("cancelled")) return "the clean-up was cancelled, so the clip was left as it was.";
        if (error.startsWith("FFmpeg step failed"))
            return "the clip's sound could not be read or saved, so the clip was left as it was.";
        return "the clean-up stopped part-way, so the clip was left as it was. Try again.";
    }

    /**
     * What keeps a running voice clean-up alive (VoiceCleanService: the app in the foreground, progress, Cancel).
     * Installed by the app at start; the cache itself stays free of Android services (the PC tests compile it).
     */
    public interface VoiceCleanHooks {
        void begin();
        void progress(float fraction);
        void end();
        boolean running();
    }

    private static volatile VoiceCleanHooks voiceHooks;

    public static void setVoiceCleanHooks(@Nullable VoiceCleanHooks hooks) { voiceHooks = hooks; }

    /** Written when a voice clean-up starts, removed when it ends in any way: left behind = the app was stopped mid-way. */
    @NonNull
    static File runningMarker(@NonNull File projectDir) {
        return new File(projectDir, "voice-clean.running");
    }

    /**
     * True once, when a voice clean-up in this project was stopped before it finished (the app was closed or killed
     * mid-way): the editor says so when the project opens, and the person can start it again. Removes the note.
     */
    public static boolean takeStoppedCleanUp(@NonNull File projectDir) {
        File f = runningMarker(projectDir);
        VoiceCleanHooks hooks = voiceHooks;
        if (!f.isFile() || (hooks != null && hooks.running())) return false;
        return f.delete();
    }

    /** Temp sibling of the final bake — committed by rename only on success. */
    @NonNull
    static File outTmp(@NonNull File out) {
        return new File(out.getParentFile(), out.getName() + "." + java.util.UUID.randomUUID() + ".tmp");
    }

    /**
     * A finished bake is kept unless it has no sound at all. The span is padded with silence (spanTrim), so a file
     * shorter than endMs means something cut it off: that is logged with both lengths and the file is kept (the rest
     * plays as silence), never thrown away after minutes of work on a length check alone (owner's Note 20, 12-21).
     */
    static boolean validAudio(File file, long expectedMs) {
        android.media.MediaMetadataRetriever metadata = new android.media.MediaMetadataRetriever();
        try {
            metadata.setDataSource(file.getPath());
            String duration = metadata.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION);
            String audio = metadata.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO);
            if (!"yes".equalsIgnoreCase(audio) || duration == null) {
                FLog.e(TAG, "bake has no sound: " + file.getName() + " (audio=" + audio + ", duration=" + duration + ")");
                return false;
            }
            long got = Long.parseLong(duration);
            if (got < expectedMs - 500) {
                FLog.w(TAG, "bake shorter than its span: " + got + " ms of " + expectedMs + " ms ("
                        + file.getName() + "); kept, the rest plays as silence");
            }
            return got > 0;
        } catch (RuntimeException e) {
            FLog.e(TAG, "bake could not be read: " + file.getName() + ": " + e);
            return false;
        } finally {
            try { metadata.release(); } catch (Exception ignored) { }
        }
    }

    /** Atomic commit: rename the validated temp over the final name. */
    private static boolean commit(@NonNull File tmp, @NonNull File out) {
        return tmp.renameTo(out);
    }

    /**
     * Map one pass's statistics clock into whole-bake progress: the pass covers
     * {@code weight} starting at {@code base}.
     */
    private static void report(@Nullable ProgressListener l, @Nullable Statistics stats,
                               float base, float weight, long spanMs) {
        if (l == null || stats == null) return;
        float passFraction = spanMs <= 0 ? -1f
                : Math.max(0f, Math.min(1f, (float) (stats.getTime() / spanMs)));
        l.onProgress(passFraction < 0 ? -1f
                : Math.min(1f, base + passFraction * weight));
    }

    @NonNull
    private static String tail(@Nullable String s) {
        if (s == null) return "(none)";
        s = s.trim();
        return s.length() <= 400 ? s : s.substring(s.length() - 400);
    }

    @NonNull
    private static String fmt(double v) {
        return String.format(Locale.US, "%.1f", v);
    }

    // ── loudnorm measurement parsing ──────────────────────────────────────

    // "-?inf": real pass-1 logs emit UNSIGNED "inf" for target_offset on digital silence
    // (caught by the C2.E behaviour proof, 2026-08-23 — the strict -inf-only pattern made
    // every fully-silent clip fail its bake).
    private static final Pattern P_INPUT_I =
            Pattern.compile("\"input_i\"\\s*:\\s*\"?(-?[\\d.]+|-?inf|nan)\"?");
    private static final Pattern P_INPUT_TP =
            Pattern.compile("\"input_tp\"\\s*:\\s*\"?(-?[\\d.]+|-?inf|nan)\"?");
    private static final Pattern P_INPUT_LRA =
            Pattern.compile("\"input_lra\"\\s*:\\s*\"?(-?[\\d.]+|-?inf|nan)\"?");
    private static final Pattern P_INPUT_THRESH =
            Pattern.compile("\"input_thresh\"\\s*:\\s*\"?(-?[\\d.]+|-?inf|nan)\"?");
    private static final Pattern P_TARGET_OFFSET =
            Pattern.compile("\"target_offset\"\\s*:\\s*\"?(-?[\\d.]+|-?inf|nan)\"?");

    /** The five values pass 2 needs, parsed from pass 1's {@code print_format=json} block. */
    static final class Measured {
        final String inputI, inputTp, inputLra, inputThresh, targetOffset;
        Measured(String i, String tp, String lra, String thresh, String offset) {
            inputI = i; inputTp = tp; inputLra = lra; inputThresh = thresh; targetOffset = offset;
        }
        /** Numbers the second pass takes: silence measures "-inf", which it refuses. */
        boolean usable() {
            return within(inputI, -99, 0) && within(inputTp, -99, 99) && within(inputLra, 0, 99)
                    && within(inputThresh, -99, 0) && within(targetOffset, -99, 99);
        }

        private static boolean within(String v, double lo, double hi) {
            try {
                double d = Double.parseDouble(v);
                return d >= lo && d <= hi;
            } catch (NumberFormatException e) {
                return false;   // "-inf", "nan"
            }
        }

        /** Pass-2 parameter string: measured values + linear mode (gain-only correction). */
        @NonNull
        String asApplyParams() {
            return "measured_I=" + inputI + ":measured_TP=" + inputTp
                    + ":measured_LRA=" + inputLra + ":measured_thresh=" + inputThresh
                    + ":offset=" + targetOffset
                    + ":linear=true:" + loudnormTargets();
        }
    }

    /**
     * Values kept as STRINGS on purpose: loudnorm emits {@code "-inf"} for silence, which
     * has no finite double form: pass 2 refuses it ({@link Measured#usable}).
     */
    @Nullable
    static Measured parseMeasured(@NonNull String logs) {
        String ii = find(P_INPUT_I, logs);
        String tp = find(P_INPUT_TP, logs);
        String lra = find(P_INPUT_LRA, logs);
        String th = find(P_INPUT_THRESH, logs);
        String off = find(P_TARGET_OFFSET, logs);
        if (ii == null || tp == null || lra == null || th == null || off == null) return null;
        return new Measured(ii, tp, lra, th, off);
    }

    @Nullable
    private static String find(@NonNull Pattern p, @NonNull String logs) {
        Matcher m = p.matcher(logs);
        return m.find() ? m.group(1) : null;
    }

    // ── Revert ────────────────────────────────────────────────────────────

    /**
     * REVERT: delete the bake; the caller repoints the clip at
     * {@link Result#originalSourceUri}. Constraint 3 is STRUCTURAL here: this class never
     * opens the original source for write, so revert restores the original exactly because
     * the original was never touched. Returns false only if a baked file existed but
     * refused to delete (caller keeps pointing at it rather than losing audio).
     */
    public static boolean discardBake(@NonNull File bakedFile) {
        if (!bakedFile.exists()) return true;
        boolean gone = bakedFile.delete();
        if (!gone) FLog.w(TAG, "Refused to disappear: " + bakedFile.getAbsolutePath());
        return gone;
    }

    /** Convenience overload resolving the bake from its parts. */
    public boolean discardBake(@NonNull File projectDir, @NonNull Uri sourceUri,
                               long startMs, long endMs, @NonNull String chain) {
        return discardBake(bakedFileFor(projectDir, sourceUri, startMs, endMs, chain));
    }

    /** ffmpeg null-output sentinel (pass 1 writes measurements, not media). */
    private static final String NULL_OUTPUT = "-f null -";
}
