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
 * and writes AAC. Voice is mono: a stereo source comes out as the same voice on both sides.</p>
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

    /** Bumped by Cancel (the notification's button): every running clean-up started before it stops. */
    private static final java.util.concurrent.atomic.AtomicInteger CANCELS = new java.util.concurrent.atomic.AtomicInteger();
    /** The FFmpeg step running now, so Cancel can stop it mid-step (0 = none). */
    private static volatile long ffmpegSession;

    private static boolean cancelledSince(int gen) { return CANCELS.get() != gen; }

    /** Cancel every running voice clean-up (VoiceCleanService's Cancel). */
    static void cancelAll() {
        CANCELS.incrementAndGet();
        long id = ffmpegSession;
        if (id != 0) com.arthenica.ffmpegkit.FFmpegKit.cancel(id);
    }

    static void start(@NonNull Context app, @NonNull String input, @NonNull BakedAudioCache.Request request,
                      @NonNull File tmp, @Nullable BakedAudioCache.ProgressListener progress, @NonNull Done done) {
        final int gen = CANCELS.get();
        WORKER.execute(() -> {
            String found = null;
            final long began = System.nanoTime();
            final boolean[] levelled = {true};
            try {
                if (CANCELS.get() != gen) throw new InterruptedException("Cancelled");
                found = render(app, input, request, tmp, progress, () -> CANCELS.get() != gen, levelled);
            } catch (Throwable t) {
                FLog.e(TAG, "voice clean-up failed: " + t);
                done.finished(t.getMessage() != null ? t.getMessage() : t.toString(), null, false, 0);
                return;
            }
            done.finished(null, found, levelled[0], (System.nanoTime() - began) / 1_000_000);
        });
    }

    /** @return what the hum/ring finder found, or null when the chain does not listen for it. */
    @Nullable
    private static String render(Context app, String input, BakedAudioCache.Request request, File tmp,
                                 @Nullable BakedAudioCache.ProgressListener progress,
                                 DeepFilterNet.Cancel cancel, boolean[] levelled) throws Exception {
        List<VoiceCleanChains.Step> steps = VoiceCleanChains.steps(request.chain);
        long spanMs = request.endMs - request.startMs;
        long rawBytes = (spanMs + 1000) * 48L * 4 * (steps.contains(VoiceCleanChains.Step.NOISE) ? 2 : 1)
                + (steps.contains(VoiceCleanChains.Step.WIND_CUT) ? (spanMs + 1000) * 48L * 4 : 0)
                + (steps.contains(VoiceCleanChains.Step.ECHO) ? (spanMs + 1000) * (48L + 16L) * 4 : 0);
        if (app.getCacheDir().getUsableSpace() < rawBytes + (64L << 20))
            throw new IOException("Not enough free space for voice clean-up");
        File raw = File.createTempFile("vox-in-", ".f32", app.getCacheDir());
        File clean = File.createTempFile("vox-clean-", ".f32", app.getCacheDir());
        File voice16 = new File(app.getCacheDir(), clean.getName() + ".16k");
        File dry = new File(app.getCacheDir(), clean.getName() + ".dry");
        File calm = new File(app.getCacheDir(), clean.getName() + ".calm");
        try {
            run(new String[]{"-nostdin", "-v", "error", "-y",
                    "-ss", String.format(Locale.US, "%.3f", BakedAudioCache.coarseSeekS(request)),
                    "-i", input, "-vn", "-af", BakedAudioCache.spanTrim(request),
                    "-ac", "1", "-ar", "48000", "-c:a", "pcm_f32le", "-f", "f32le", raw.getPath()},
                    progress, request.endMs, 0f, 0.08f);
            if (raw.length() < 4 * 480) throw new IOException("No audio in this span");
            if (request.previewFromMs >= 0) {
                // VOX-3b: the "before" of a preview, the same seconds untouched, cut from the same extracted sound
                // so Before and After line up to the sample.
                run(rawInput(raw, "-af", String.format(Locale.US, "atrim=start=%.3f,asetpts=PTS-STARTPTS",
                                (request.previewFromMs - request.startMs) / 1000.0),
                        "-c:a", "aac", "-b:a", "192k", "-f", "mp4", BakedAudioCache.beforeTmp(tmp).getPath()),
                        null, 0, 0f, 0f);
            }
            File sound = raw;
            if (steps.contains(VoiceCleanChains.Step.WIND_CUT)) {
                run(rawInput(raw, "-af", VoiceCleanChains.WIND_LOW_CUT, "-c:a", "pcm_f32le", "-f", "f32le", calm.getPath()),
                        null, 0, 0.08f, 0f);
                sound = calm;
            }
            if (steps.contains(VoiceCleanChains.Step.NOISE)) {
                long t0 = System.nanoTime();
                try (DfnModel model = loadModel(app)) {
                    float share = steps.contains(VoiceCleanChains.Step.ECHO) ? 0.42f : 0.72f;
                    DeepFilterNet.processFile(sound, clean, model, true,
                            (d, total) -> report(progress, 0.08f + share * d / Math.max(1, total)), cancel);
                }
                FLog.i(TAG, String.format(Locale.US, "DeepFilterNet3: %.1f s of audio in %.1f s",
                        raw.length() / 4 / 48000.0, (System.nanoTime() - t0) / 1e9));
                sound = clean;
            }
            if (steps.contains(VoiceCleanChains.Step.ECHO)) {
                // VOX-2: the echo model hears a 16 kHz copy; its mask goes on the 48 kHz voice (RoomEcho)
                run(rawInput(sound, "-ar", "16000", "-c:a", "pcm_f32le", "-f", "f32le", voice16.getPath()),
                        progress, 0, 0.5f, 0f);
                long t0 = System.nanoTime();
                try (EchoModel model = loadEchoModel(app)) {
                    RoomEcho.processFile(voice16, sound, dry, model,
                            (d, total) -> report(progress, 0.5f + 0.3f * d / Math.max(1, total)), cancel);
                }
                FLog.i(TAG, String.format(Locale.US, "LocalVQE room echo: %.1f s of audio in %.1f s",
                        sound.length() / 4 / 48000.0, (System.nanoTime() - t0) / 1e9));
                sound = dry;
            }
            if (cancel.cancelled()) throw new InterruptedException("Cancelled");
            String notches = null, found = null;
            if (steps.contains(VoiceCleanChains.Step.ROOM)) {
                VoiceRoomNotches.Result r = VoiceRoomNotches.analyse(sound);
                notches = r.filter();
                found = r.describe();
                FLog.i(TAG, "hum/ring finder: " + found + " -> " + (notches.isEmpty() ? "(nothing)" : notches));
            }
            report(progress, 0.82f);
            String filters = VoiceCleanChains.filters(request.chain, notches);
            if (steps.contains(VoiceCleanChains.Step.LOUDNESS)) {
                BakedAudioCache.Measured m = null;
                try {
                    // the session's own text, which waits for what is still on its way from FFmpeg's thread: read from the
                    // log callback it was now and then not there yet, and the finished clean-up was lost (12-22)
                    m = BakedAudioCache.parseMeasured(run(rawInput(sound, "-af",
                            filters + ",loudnorm=I=-16:TP=-1.5:LRA=11:print_format=json", "-f", "null", "-"),
                            progress, spanMs, 0.82f, 0.08f).getAllLogsAsString());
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
                    ? String.format(Locale.US, ",atrim=start=%.3f,asetpts=PTS-STARTPTS", (request.previewFromMs - request.startMs) / 1000.0)
                    : request.startMs > 0 ? ",adelay=delays=" + request.startMs + ":all=1" : "";
            long t1 = System.nanoTime();
            run(rawInput(sound, "-af", filters + align, "-c:a", "aac", "-b:a", "192k", "-f", "mp4", tmp.getPath()),
                    progress, BakedAudioCache.writtenEndMs(request), 0.9f, 0.1f);
            // This step logged nothing: on the owner's Note 20 (12-21) it was a silent 4.8 minutes for 53 minutes of
            // sound, while folder mirrors held the disk.
            FLog.i(TAG, String.format(Locale.US, "saved as AAC: %.1f s of audio in %.1f s (%d KB)",
                    sound.length() / 4 / 48000.0, (System.nanoTime() - t1) / 1e9, tmp.length() / 1024));
            return found;
        } finally {
            raw.delete();
            clean.delete();
            voice16.delete();
            dry.delete();
            calm.delete();
        }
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

    /**
     * Runs FFmpeg with an argument list (no quoting), progress mapped into [base, base+weight]. What it said is in the
     * session: ask that ({@code getAllLogsAsString}), never a log callback, whose text can arrive after this returns.
     */
    private static FFmpegSession run(String[] args,
                            @Nullable BakedAudioCache.ProgressListener progress, long clockMs,
                            float base, float weight) throws IOException, InterruptedException {
        FFmpegSession session = FFmpegSession.create(args, null, null,
                stats -> {
                    if (clockMs > 0 && stats != null)
                        report(progress, base + weight * Math.min(1f, (float) (stats.getTime() / clockMs)));
                });
        final int sessionGen = CANCELS.get();
        ffmpegSession = session.getSessionId();
        try {
            FFmpegKitConfig.ffmpegExecute(session);
        } finally {
            ffmpegSession = 0;
        }
        if (cancelledSince(sessionGen)) throw new InterruptedException("Cancelled");
        if (!ReturnCode.isSuccess(session.getReturnCode())) {
            String all = session.getAllLogsAsString();
            String tail = all == null ? "" : all.substring(Math.max(0, all.length() - 400));
            throw new IOException("FFmpeg step failed (" + session.getReturnCode() + "): " + tail);
        }
        return session;
    }
}
