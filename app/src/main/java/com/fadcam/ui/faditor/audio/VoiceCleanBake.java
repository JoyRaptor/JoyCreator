package com.fadcam.ui.faditor.audio;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.arthenica.ffmpegkit.FFmpegKitConfig;
import com.arthenica.ffmpegkit.FFmpegSession;
import com.arthenica.ffmpegkit.ReturnCode;
import com.fadcam.FLog;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * VOX-1: renders one of {@link VoiceCleanChains}' bakes for {@link BakedAudioCache}, which keys,
 * validates and commits the file like any other bake (same source clock, same Undo/Revert).
 *
 * <p>Steps: FFmpeg cuts the span to raw 48 kHz mono float; DeepFilterNet3 cleans it, then (echo chains)
 * LocalVQE turns the room echo down through a 16 kHz copy ({@link RoomEcho}) (Java + ONNX
 * Runtime); the hum/ring finder listens to the cleaned sound; FFmpeg runs the notches and the mic
 * polish, measures loudness and applies it (Do it all, Windy outside), puts {@code startMs} of silence in front
 * and writes AAC. Voice is mono: a stereo source comes out as the same voice on both sides, as loud as it was
 * ({@link VoiceSides}).</p>
 */
final class VoiceCleanBake {
    private static final String TAG = "VoiceCleanBake";
    /** One neural render at a time on the whole app: they are heavy and share the CPU. */
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();

    /**
     * {@code levelled}: false when a chain that evens the loudness could not measure it, so the cleaned sound is whole but
     * at the level it was. {@code workMs}: how long the work itself took, without the wait for its turn.
     */
    interface Done { void finished(@Nullable String error, @Nullable String found, boolean levelled, long workMs); }

    private VoiceCleanBake() {}

    /** One clean-up asked for, waiting its turn or running, so it can be stopped by itself. */
    static final class Job {
        private volatile boolean cancelled;
        /** Its FFmpeg step running now, so Cancel can stop it mid-step (0 = none). */
        private volatile long ffmpegSession;

        void cancel() {
            cancelled = true;
            long id = ffmpegSession;
            if (id != 0) com.arthenica.ffmpegkit.FFmpegKit.cancel(id);
        }

        private void stopIfCancelled() throws InterruptedException {
            if (cancelled) throw new InterruptedException("Cancelled");
        }
    }

    private static final java.util.Set<Job> JOBS = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** Cancel every voice clean-up, running or waiting (VoiceCleanService's Cancel). */
    static void cancelAll() {
        for (Job j : JOBS) j.cancel();
    }

    /** The raw sound of a clean-up the app was killed in (hundreds of MB for a long clip) is nobody's: clear it. */
    static void sweepLeftovers(@NonNull Context app, long beforeMs) {
        File[] left = app.getCacheDir().listFiles((d, n) -> n.startsWith("vox-in-") || n.startsWith("vox-clean-"));
        if (left == null) return;
        for (File f : left) {
            if (f.lastModified() >= beforeMs) continue;
            long kb = f.length() / 1024;
            if (f.delete()) FLog.i(TAG, "cleared " + f.getName() + " (" + kb + " KB), left by a clean-up that was stopped");
        }
    }

    private static StepCosts costs;

    /** What each step costs on this phone, kept from one clean-up to the next. */
    static synchronized StepCosts costs(@NonNull Context app) {
        if (costs == null) costs = StepCosts.from(kept(app).getString("steps", null));
        return costs;
    }

    private static android.content.SharedPreferences kept(Context app) {
        return app.getSharedPreferences("voice_clean_costs", Context.MODE_PRIVATE);
    }

    private static long now() { return System.nanoTime() / 1_000_000; }

    static Job start(@NonNull Context app, @NonNull String input, @NonNull BakedAudioCache.Request request,
                      @NonNull File tmp, @Nullable BakedAudioCache.ProgressListener progress, @NonNull Done done) {
        final Job job = new Job();
        JOBS.add(job);
        WORKER.execute(() -> {
            String found = null;
            final long began = System.nanoTime();
            final boolean[] levelled = {true};
            try {
                job.stopIfCancelled();
                found = render(app, input, request, tmp, progress, job, levelled);
            } catch (Throwable t) {
                JOBS.remove(job);
                FLog.e(TAG, "voice clean-up failed: " + t);
                done.finished(t.getMessage() != null ? t.getMessage() : t.toString(), null, false, 0);
                return;
            }
            JOBS.remove(job);
            done.finished(null, found, levelled[0], (System.nanoTime() - began) / 1_000_000);
        });
        return job;
    }

    /** @return what the hum/ring finder found, or null when the chain does not listen for it. */
    @Nullable
    private static String render(Context app, String input, BakedAudioCache.Request request, File tmp,
                                 @Nullable BakedAudioCache.ProgressListener progress,
                                 Job job, boolean[] levelled) throws Exception {
        final DeepFilterNet.Cancel cancel = () -> job.cancelled;
        request.holes = com.fadcam.ui.faditor.export.AacIndex.holes(app, request.sourceUri);
        List<VoiceCleanChains.Step> steps = VoiceCleanChains.steps(request.chain);
        long spanMs = request.endMs - request.startMs;
        // A stretch is saved another way (WAV): it goes by what is known and teaches nothing.
        StepCosts costs = request.stretch ? StepCosts.from(costs(app).keep()) : costs(app);
        StepCosts.Run way = costs.new Run(request.chain, spanMs);
        final Part part = p -> report(progress, way.whole(p));
        // one for the sound as it comes (stereo: two, and then the one voice made of them), one for each step
        long rawBytes = (spanMs + 1000) * 48L * 4 * (steps.contains(VoiceCleanChains.Step.NOISE) ? 4 : 3)
                + (steps.contains(VoiceCleanChains.Step.WIND_CUT) ? (spanMs + 1000) * 48L * 4 : 0)
                + (steps.contains(VoiceCleanChains.Step.ECHO) ? (spanMs + 1000) * (48L + 16L) * 4 : 0);
        if (app.getCacheDir().getUsableSpace() < rawBytes + (64L << 20))
            throw new IOException("Not enough free space for voice clean-up");
        File raw = File.createTempFile("vox-in-", ".f32", app.getCacheDir());
        File clean = File.createTempFile("vox-clean-", ".f32", app.getCacheDir());
        File sides = new File(app.getCacheDir(), clean.getName() + ".sides");
        File voice16 = new File(app.getCacheDir(), clean.getName() + ".16k");
        File dry = new File(app.getCacheDir(), clean.getName() + ".dry");
        File calm = new File(app.getCacheDir(), clean.getName() + ".calm");
        try {
            // The source's own sides first: just added up they can take a voice away (VoiceSides).
            way.next(StepCosts.READ, now());
            run(job, extract(input, request, sides), part, request.endMs);
            int sideCount = VoiceSides.channels(sides.length(), Math.max(100, spanMs));
            if (sideCount == 1) {
                raw.delete();
                if (!sides.renameTo(raw)) throw new IOException("The sound could not be put in place");
            } else if (sideCount == 2) {
                if (VoiceSides.toOne(sides, raw, () -> job.cancelled) < 0) FLog.i(TAG, "one side ran against the other and was turned over");
            } else {
                run(job, extract(input, request, raw, "-ac", "1"), part, request.endMs);
            }
            sides.delete();
            if (raw.length() < 4 * 480) throw new IOException("No audio in this span");
            if (request.previewFromMs >= 0 && !request.stretch) {
                // VOX-3b: the "before" of a preview, the same seconds untouched, cut from the same extracted sound
                // so Before and After line up to the sample.
                run(job, rawInput(raw, "-af", String.format(Locale.US, "atrim=start=%.3f,asetpts=PTS-STARTPTS",
                                (request.previewFromMs - request.startMs) / 1000.0),
                        "-c:a", "aac", "-b:a", "192k", "-f", "mp4", BakedAudioCache.beforeTmp(tmp).getPath()), null, 0);
            }
            File sound = raw;
            if (steps.contains(VoiceCleanChains.Step.WIND_CUT)) {
                way.next(StepCosts.WIND_CUT, now());
                run(job, rawInput(raw, "-af", VoiceCleanChains.WIND_LOW_CUT, "-c:a", "pcm_f32le", "-f", "f32le", calm.getPath()), part, spanMs);
                sound = calm;
            }
            if (steps.contains(VoiceCleanChains.Step.NOISE)) {
                long t0 = System.nanoTime();
                way.next(StepCosts.NOISE, now());
                try (DfnModel model = loadModel(app)) {
                    way.loaded(now());
                    DeepFilterNet.processFile(sound, clean, model, true, (d, total) -> part.done((float) d / Math.max(1, total)), cancel);
                }
                FLog.i(TAG, String.format(Locale.US, "DeepFilterNet3: %.1f s of audio in %.1f s",
                        raw.length() / 4 / 48000.0, (System.nanoTime() - t0) / 1e9));
                sound = clean;
            }
            if (steps.contains(VoiceCleanChains.Step.ECHO)) {
                // VOX-2: the echo model hears a 16 kHz copy; its mask goes on the 48 kHz voice (RoomEcho)
                way.next(StepCosts.ECHO, now());
                run(job, rawInput(sound, "-ar", "16000", "-c:a", "pcm_f32le", "-f", "f32le", voice16.getPath()), null, 0);
                long t0 = System.nanoTime();
                try (EchoModel model = loadEchoModel(app)) {
                    way.loaded(now());
                    RoomEcho.processFile(voice16, sound, dry, model, (d, total) -> part.done((float) d / Math.max(1, total)), cancel);
                }
                FLog.i(TAG, String.format(Locale.US, "LocalVQE room echo: %.1f s of audio in %.1f s",
                        sound.length() / 4 / 48000.0, (System.nanoTime() - t0) / 1e9));
                sound = dry;
            }
            if (cancel.cancelled()) throw new InterruptedException("Cancelled");
            String notches = null, found = null;
            if (steps.contains(VoiceCleanChains.Step.ROOM)) {
                way.next(StepCosts.LISTEN, now());
                VoiceRoomNotches.Result r = VoiceRoomNotches.analyse(sound);
                notches = r.filter();
                found = r.describe();
                FLog.i(TAG, "hum/ring finder: " + found + " -> " + (notches.isEmpty() ? "(nothing)" : notches));
            }
            String filters = VoiceCleanChains.filters(request.chain, notches);
            if (steps.contains(VoiceCleanChains.Step.LOUDNESS)) {
                BakedAudioCache.Measured m = null;
                way.next(StepCosts.MEASURE + request.chain, now());
                try {
                    // the session's own text, which waits for what is still on its way from FFmpeg's thread: read from the
                    // log callback it was now and then not there yet, and the finished clean-up was lost (12-22)
                    m = BakedAudioCache.parseMeasured(run(job, rawInput(sound, "-af",
                            filters + ",loudnorm=I=-16:TP=-1.5:LRA=11:print_format=json", "-f", "null", "-"),
                            part, spanMs).getAllLogsAsString());
                } catch (IOException e) {
                    FLog.w(TAG, "loudness: the measuring step failed: " + e.getMessage());
                }
                // Not measured, or silence (no loudness to set): keep the cleaned sound at its own level, and say so.
                // Everything before this can be a quarter of an hour's work.
                levelled[0] = m != null && m.usable();
                if (levelled[0]) filters = filters + ",loudnorm=" + m.asApplyParams();
                else FLog.w(TAG, "loudness left as it was: " + (m == null ? "not measured" : m.asApplyParams()));
            }
            // A bake runs on the source's clock (alignment silence before the span); a preview is cut to just its
            // seconds after the model's warm-up, starting at 0 (VOX-3b).
            String align = request.previewFromMs >= 0
                    ? String.format(Locale.US, ",atrim=start=%.3f", (request.previewFromMs - request.startMs) / 1000.0)
                            + BakedAudioCache.sourceClock(0)
                    : BakedAudioCache.sourceClock(request.startMs);
            long t1 = System.nanoTime();
            way.next(StepCosts.SAVE + request.chain, now());
            run(job, request.stretch ? rawInput(sound, "-af", filters + align, "-c:a", "pcm_s16le", "-f", "wav", tmp.getPath())
                            : request.holes != null ? rawInput(sound, "-af", filters + align, "-c:a", "aac", "-b:a", "192k",
                                    "-metadata", "comment=" + ClosedCopies.MARK, "-f", "mp4", tmp.getPath())
                            : rawInput(sound, "-af", filters + align, "-c:a", "aac", "-b:a", "192k", "-f", "mp4", tmp.getPath()),
                    part, BakedAudioCache.writtenEndMs(request));
            way.done(now());
            if (!request.stretch) kept(app).edit().putString("steps", costs.keep()).apply();
            // This step logged nothing: on the owner's Note 20 (12-21) it was a silent 4.8 minutes for 53 minutes of
            // sound, while folder mirrors held the disk.
            FLog.i(TAG, String.format(Locale.US, "saved as AAC: %.1f s of audio in %.1f s (%d KB)",
                    sound.length() / 4 / 48000.0, (System.nanoTime() - t1) / 1e9, tmp.length() / 1024));
            return found;
        } finally {
            raw.delete();
            sides.delete();
            clean.delete();
            voice16.delete();
            dry.delete();
            calm.delete();
        }
    }

    /** The span's sound at 48 kHz, as raw floats. */
    private static String[] extract(String input, BakedAudioCache.Request request, File to, String... more) {
        List<String> a = new ArrayList<>(Arrays.asList("-nostdin", "-v", "error", "-y",
                "-ss", BakedAudioCache.seek(request),
                "-i", input, "-vn", "-af", BakedAudioCache.spanTrim(request)));
        a.addAll(Arrays.asList(more));
        a.addAll(Arrays.asList("-ar", "48000", "-c:a", "pcm_f32le", "-f", "f32le", to.getPath()));
        return a.toArray(new String[0]);
    }

    private static String[] rawInput(File raw, String... rest) {
        List<String> a = new ArrayList<>(Arrays.asList("-nostdin", "-v", "info", "-y",
                "-f", "f32le", "-ar", "48000", "-ac", "1", "-i", raw.getPath()));
        a.addAll(Arrays.asList(rest));
        return a.toArray(new String[0]);
    }

    private static DfnModel loadModel(Context app) throws Exception {
        int threads = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors()));
        return new OrtDfnModel(asset(app, "deepfilternet3/enc.onnx"), asset(app, "deepfilternet3/erb_dec.onnx"),
                asset(app, "deepfilternet3/df_dec.onnx"), threads);
    }

    private static EchoModel loadEchoModel(Context app) throws Exception {
        int threads = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors()));
        return new OrtEchoModel(asset(app, "localvqe/localvqe-v1.2.onnx"), threads);
    }

    private static byte[] asset(Context app, String name) throws IOException {
        try (InputStream in = app.getAssets().open(name)) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(4 << 20);
            byte[] buf = new byte[1 << 16];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    private static void report(@Nullable BakedAudioCache.ProgressListener p, float v) {
        if (p == null) return;
        try { p.onProgress(Math.max(0f, Math.min(1f, v))); } catch (RuntimeException ignored) { }
    }

    /** How much of the step under way is done, 0..1. */
    private interface Part { void done(float part); }

    /**
     * Runs FFmpeg with an argument list (no quoting); {@code part} hears how far it is on a clock of {@code clockMs}. What it said is in the
     * session: ask that ({@code getAllLogsAsString}), never a log callback, whose text can arrive after this returns.
     */
    private static FFmpegSession run(Job job, String[] args, @Nullable Part part, long clockMs) throws IOException, InterruptedException {
        FFmpegSession session = FFmpegSession.create(args, null, null,
                stats -> {
                    if (part != null && clockMs > 0 && stats != null) part.done((float) (stats.getTime() / clockMs));
                });
        job.ffmpegSession = session.getSessionId();
        try {
            job.stopIfCancelled();   // cancelled between two steps: do not start the next one
            FFmpegKitConfig.ffmpegExecute(session);
        } finally {
            job.ffmpegSession = 0;
        }
        job.stopIfCancelled();
        if (!ReturnCode.isSuccess(session.getReturnCode())) {
            String all = session.getAllLogsAsString();
            String tail = all == null ? "" : all.substring(Math.max(0, all.length() - 400));
            throw new IOException("FFmpeg step failed (" + session.getReturnCode() + "): " + tail);
        }
        return session;
    }
}
