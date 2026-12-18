package com.fadcam.ui.player.edit;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.FFmpegKitConfig;
import com.arthenica.ffmpegkit.FFprobeKit;
import com.arthenica.ffmpegkit.FFmpegSession;
import com.arthenica.ffmpegkit.ReturnCode;
import com.fadcam.FLog;
import com.fadcam.ui.faditor.audio.VoiceCleanFile;
import com.fadcam.ui.faditor.util.SilenceDetector;
import com.fadcam.ui.library.LibraryEditCopies;
import com.fadcam.ui.library.LibraryItem;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Makes one player-toolkit edit (PTK-1): reads the file, runs the recipe (or Studio's Clean-up bake, or Studio's
 * silence finder first), saves the result as a NEW copy beside the source in the Library, and records it in the
 * trail. The source is only ever read. One edit at a time on the app; progress and the outcome come on the main
 * thread.
 */
public final class QuickEditRunner {

    private static final String TAG = "QuickEditRunner";
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile boolean busy;
    /**
     * Stands in for the source in a plan's arguments: every FFmpeg run gets a freshly opened link in its place. A
     * {@code saf:} link (any file in the Joy Creator folder) works for ONE run only; reusing it gave "Bad file
     * descriptor" for every edit after the first look at the file (PTK-p phone bench, 12-18).
     */
    static final String SOURCE = "joy-source-link";
    /** The video encoder that made the last copy ("copy" for a stream copy, "" for none): the phone bench reads it. */
    static volatile String lastEncoder = "";

    /** What an edit did. */
    public static final class Outcome {
        /** The new copy's card, null when nothing was made. */
        @Nullable public final LibraryItem copy;
        /** Words for the chat and the player. */
        @NonNull public final String said;
        /** Joybot's offer to tidy the trail, now that this copy was made, or null. */
        @Nullable public final EditTrail.Offer offer;

        Outcome(@Nullable LibraryItem copy, @NonNull String said, @Nullable EditTrail.Offer offer) {
            this.copy = copy;
            this.said = said;
            this.offer = offer;
        }
    }

    public interface Listener {
        /** 0..100, main thread. */
        void progress(int percent);

        /** Main thread. */
        void done(@NonNull Outcome o);
    }

    private QuickEditRunner() {}

    /** True while an edit is being made. */
    public static boolean busy() { return busy; }

    public static void run(@NonNull Context c, @NonNull LibraryItem source, @NonNull Uri uri, @NonNull QuickEdit e,
                           @NonNull Map<String, Double> values, double playheadS, @NonNull Listener l) {
        final Context app = c.getApplicationContext();
        if (busy) { l.done(new Outcome(null, "I'm still making the last one. A moment.", null)); return; }
        busy = true;
        WORKER.execute(() -> {
            Outcome o;
            try {
                o = make(app, source, uri, e, values, playheadS, l);
            } catch (EditRecipe.Refused r) {
                o = new Outcome(null, r.getMessage(), null);
            } catch (Throwable t) {
                FLog.e(TAG, e.id + " failed", t);
                o = new Outcome(null, t instanceof LinkageError || String.valueOf(t.getMessage()).contains("FFmpegKit failed")
                        ? "This device can't run the video tools (its video library didn't load). The original is untouched."
                        : "That didn't work: " + plain(t), null);
            } finally {
                busy = false;
            }
            final Outcome out = o;
            MAIN.post(() -> l.done(out));
        });
    }

    private static Outcome make(Context app, LibraryItem source, Uri uri, QuickEdit e, Map<String, Double> values,
                                double playheadS, Listener l) throws Exception {
        long t0 = System.currentTimeMillis();
        java.util.function.Supplier<String> src = () -> MediaProbe.input(app, uri);
        final String input = SOURCE;
        String fileName = source.fileName != null ? source.fileName : source.name;
        MediaFacts f = MediaProbe.read(src.get(), fileName, source.size);
        if (f == null || f.durationMs <= 0) throw new EditRecipe.Refused("I couldn't read this file to edit it.");
        if (e.needsPicture && !f.hasVideo) throw new EditRecipe.Refused("That needs a video with a picture.");
        String ext = EditRecipe.extFor(e, f);
        File cache = new File(app.getCacheDir(), "player-edit");
        if (!cache.isDirectory() && !cache.mkdirs()) throw new IllegalStateException("no room for the copy");
        File made = new File(cache, "edit-" + t0 + "." + ext);
        File sound = new File(cache, "voice-" + t0 + ".m4a");
        try {
            progress(l, 1);
            String extra = null;
            switch (e.id) {
                case QuickEdits.CLEAN_VOICE: {
                    if (!f.hasAudio) throw new EditRecipe.Refused("There's no sound in it to clean.");
                    cleanVoice(app, uri, src.get(), f, sound, l, f.hasVideo ? 0.9f : 1f);
                    if (f.hasVideo) runPlan(EditRecipe.withSound(f, input, sound.getPath(), made.getPath()), src, f.durationMs, l, 90, 99);
                    else if (!sound.renameTo(made)) throw new IllegalStateException("the cleaned sound could not be kept");
                    break;
                }
                case QuickEdits.SILENCES: {
                    if (!f.hasAudio) throw new EditRecipe.Refused("There's no sound in it to find silences in.");
                    double strength = values.containsKey("strength") ? values.get("strength") : 50.0;
                    List<double[]> keep = keepRanges(app, uri, f, (float) (strength / 100.0));
                    double cut = f.seconds() - KeepCut.kept(KeepCut.tidy(keep, f.seconds()));
                    if (cut < 0.3) throw new EditRecipe.Refused("I didn't find any silences worth cutting.");
                    extra = String.format(Locale.ROOT, " (%.1f s of quiet gone)", cut);
                    runPlan(EditRecipe.keep(f, input, made.getPath(), keep), src, Math.round(KeepCut.kept(keep) * 1000), l, 10, 99);
                    break;
                }
                case QuickEdits.LOCK_EYES:
                case QuickEdits.FOLLOW_TALL:
                case QuickEdits.FOLLOW_SQUARE: {
                    extra = faceEdit(app, src, f, e, values, cache, t0, made, l);
                    break;
                }
                case QuickEdits.STEADY: {
                    double amount = EditRecipe.steadyAmount(values);
                    File cmds = new File(cache, "steady-" + t0 + ".txt");
                    try {
                        String text = steadyPath(app, src, f, amount, l);
                        try (Writer w = new OutputStreamWriter(new FileOutputStream(cmds), StandardCharsets.UTF_8)) { w.write(text); }
                        runPlan(EditRecipe.steady(f, input, made.getPath(), cmds.getPath(), amount), src, f.durationMs, l, 50, 99);
                    } finally {
                        if (cmds.exists()) cmds.delete();
                    }
                    break;
                }
                default:
                    runPlan(EditRecipe.plan(e, values, playheadS, f, input, made.getPath()), src, f.durationMs, l, 2, 99);
                    break;
            }
            if (!made.isFile() || made.length() == 0) throw new IllegalStateException("the copy came out empty");
            String name = CopyNames.of(fileName, e.tag, ext);
            LibraryItem copy = LibraryEditCopies.save(app, source, made, name);
            if (copy == null) throw new EditRecipe.Refused("There's no Joy Creator folder to save the copy in. Pick one in Settings first.");
            final String from = LibraryEditCopies.keyOf(source), to = LibraryEditCopies.keyOf(copy);
            AtomicReference<EditTrail.Offer> offer = new AtomicReference<>();
            TrailStore.change(app, t -> {
                t.made(to, from, e.id, System.currentTimeMillis());
                offer.set(t.offer(to));
            });
            FLog.i(TAG, e.id + " made " + to + " in " + (System.currentTimeMillis() - t0) + " ms");
            progress(l, 100);
            return new Outcome(copy, "Saved “" + copy.name + "” beside the original" + (extra != null ? extra : "")
                    + ". The original is untouched.", offer.get());
        } finally {
            if (made.exists()) made.delete();
            if (sound.exists()) sound.delete();
        }
    }

    // ── the steps ───────────────────────────────────────────────────────────

    private static void cleanVoice(Context app, Uri uri, String input, MediaFacts f, File out, Listener l, float share)
            throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<String> error = new AtomicReference<>();
        VoiceCleanFile.clean(app, uri, input, f.durationMs, out,
                p -> { if (p >= 0) progress(l, Math.round(p * share * 100)); },
                err -> { error.set(err); done.countDown(); });
        // a 20 s clip takes seconds; never let one stuck clean-up hold every later edit for half an hour
        long limitS = Math.max(180, f.durationMs / 1000 * 20);
        if (!done.await(limitS, TimeUnit.SECONDS)) throw new IllegalStateException("the clean-up took too long");
        if (error.get() != null) throw new IllegalStateException(error.get());
    }

    /** Every frame's time in display order, from the packets (no decoding). */
    private static double[] frameTimes(String input) {
        com.arthenica.ffmpegkit.FFprobeSession ps = FFprobeKit.executeWithArguments(new String[]{"-v", "error",
                "-select_streams", "v:0", "-show_entries", "packet=pts_time", "-of", "csv=p=0", input});
        return SteadyPath.times(ps.getOutput());
    }

    /**
     * Lock on my eyes and Crop follows the face: the face model finds the eyes in every frame (the first 60%), then
     * the picture is moved around them, or a 9:16 / 1:1 window glides after them.
     *
     * @return a few words for Joybot's answer when the face was often out of sight, else null
     */
    private static String faceEdit(Context app, java.util.function.Supplier<String> src, MediaFacts f, QuickEdit e, Map<String, Double> values,
                                   File cache, long t0, File made, Listener l) throws Exception {
        int w = FrameMath.even(f.width), h = FrameMath.even(f.height);
        boolean follow = !QuickEdits.LOCK_EYES.equals(e.id);
        int cw = w, ch = h;
        if (follow) {
            int aw = QuickEdits.FOLLOW_SQUARE.equals(e.id) ? 1 : 9, ah = QuickEdits.FOLLOW_SQUARE.equals(e.id) ? 1 : 16;
            if (FrameMath.hasShape(w, h, aw, ah)) throw new EditRecipe.Refused("It's already " + aw + ":" + ah + ", so there's nothing to follow in.");
            int[] c = FrameMath.crop(w, h, aw, ah);
            cw = c[0]; ch = c[1];
        }
        final String input = SOURCE;
        double[] times = frameTimes(src.get());
        if (times.length < 5) throw new EditRecipe.Refused("That's too short to follow a face in.");
        List<FacePath.Sample> samples = FaceTracker.track(app, src.get(), f, times, p -> progress(l, 2 + p * 58 / 100));
        int seen = 0;
        for (FacePath.Sample s : samples) if (s.eyes != null) seen++;
        if (seen == 0) throw new EditRecipe.Refused("I couldn't find a face in it to " + (follow ? "follow." : "lock on to."));
        File cmds = new File(cache, "face-" + t0 + ".txt");
        try {
            String text;
            EditRecipe.Plan plan;
            if (follow) {
                double[][] eyes = FacePath.eyesAt(samples, times, FacePath.LOCK_SMOOTH_S);
                int[][] xy = FacePath.follow(eyes, w, h, cw, ch, FacePath.FOLLOW_CALM_S, f.fps);
                text = FacePath.followCommands(times, xy);
                plan = EditRecipe.follow(f, input, made.getPath(), cmds.getPath(), cw, ch, xy[0][0], xy[0][1]);
            } else {
                double amount = values.containsKey("amount") ? values.get("amount") / 100.0 : 0.5;
                double z = FacePath.lockZoom(amount);
                double[][] eyes = FacePath.eyesAt(samples, times, FacePath.LOCK_SMOOTH_S);
                int zw = FrameMath.even(w * z), zh = FrameMath.even(h * z);
                text = SteadyPath.commands(times, FacePath.lock(eyes, w, h, z), 1, (zw - w) / 2, (zh - h) / 2);
                plan = EditRecipe.shifted(f, input, made.getPath(), cmds.getPath(), z);
            }
            try (Writer wr = new OutputStreamWriter(new FileOutputStream(cmds), StandardCharsets.UTF_8)) { wr.write(text); }
            runPlan(plan, src, f.durationMs, l, 60, 99);
        } finally {
            if (cmds.exists()) cmds.delete();
        }
        int pct = samples.isEmpty() ? 0 : seen * 100 / samples.size();
        return pct < 70 ? " (I could see a face in " + pct + "% of it; the rest follows the nearest look)" : null;
    }

    /**
     * Steady it, first half: every frame's time (ffprobe, no decoding), then small grey frames through a pipe into
     * {@link SteadyPath#track} as FFmpeg decodes them, then the calm path as sendcmd text.
     */
    private static String steadyPath(Context app, java.util.function.Supplier<String> src, MediaFacts f, double amount, Listener l) throws Exception {
        double[] times = frameTimes(src.get());
        if (times.length < 10) throw new EditRecipe.Refused("That's too short to steady.");
        int aw = SteadyPath.ANALYSE_W, ah = SteadyPath.analyseH(f.width, f.height);
        String pipe = FFmpegKitConfig.registerNewFFmpegPipe(app);
        AtomicReference<FFmpegSession> dec = new AtomicReference<>();
        CountDownLatch decoded = new CountDownLatch(1);
        try {
            dec.set(FFmpegKit.executeWithArgumentsAsync(new String[]{"-nostdin", "-y", "-hide_banner", "-v", "error",
                    "-i", src.get(), "-map", "0:v:0", "-vf", "scale=" + aw + ":" + ah + ",format=gray", "-fps_mode", "passthrough",
                    "-f", "rawvideo", pipe}, s -> {
                        // a failure before FFmpeg opened the pipe would leave the reader waiting: open and close it
                        if (!ReturnCode.isSuccess(s.getReturnCode())) {
                            try { new FileOutputStream(pipe).close(); } catch (Exception ignored) { }
                        }
                        decoded.countDown();
                    }));
            final int total = times.length;
            List<double[]> motion;
            try (InputStream in = new BufferedInputStream(new FileInputStream(pipe), aw * ah * 4)) {
                motion = SteadyPath.track(in, aw, ah, n -> { if (n % 30 == 0) progress(l, 2 + Math.min(46, n * 46 / total)); });
            }
            decoded.await(2, TimeUnit.MINUTES);
            FFmpegSession s = dec.get();
            if (s != null && s.getReturnCode() != null && !ReturnCode.isSuccess(s.getReturnCode()))
                throw new IllegalStateException("couldn't read the picture to steady it");
            if (motion.size() < 10) throw new IllegalStateException("couldn't read the picture to steady it");
            FLog.i(TAG, "steady: tracked " + motion.size() + " frames, " + times.length + " times");
            return SteadyPath.plan(motion, times, FrameMath.even(f.width), FrameMath.even(f.height), amount, f.fps);
        } finally {
            FFmpegKitConfig.closeFFmpegPipe(pipe);
        }
    }

    /** Studio's own silence finder (the timeline's Remove silences) says what to keep. */
    private static List<double[]> keepRanges(Context app, Uri uri, MediaFacts f, float sensitivity) throws Exception {
        SilenceDetector d = new SilenceDetector(app);
        CountDownLatch done = new CountDownLatch(1);
        List<double[]> keep = new ArrayList<>();
        AtomicReference<Exception> err = new AtomicReference<>();
        try {
            d.detect(uri, 0, f.durationMs, sensitivity, new SilenceDetector.Callback() {
                @Override public void onResult(@NonNull List<long[]> ranges, int gaps, long saved) {
                    for (long[] r : ranges) keep.add(new double[]{r[0] / 1000.0, r[1] / 1000.0});
                    done.countDown();
                }

                @Override public void onError(@NonNull Exception e) {
                    err.set(e);
                    done.countDown();
                }
            });
            if (!done.await(10, TimeUnit.MINUTES)) throw new IllegalStateException("finding the silences took too long");
        } finally {
            d.shutdown();
        }
        if (err.get() != null) throw err.get();
        return keep;
    }

    /** Each try in turn; the first that writes the copy wins. */
    private static void runPlan(EditRecipe.Plan p, java.util.function.Supplier<String> src, long outMs, Listener l,
                                int from, int to) throws Exception {
        String last = null;
        for (List<String> planned : p.tries) {
            List<String> args = new ArrayList<>(planned);
            for (int i = 0; i < args.size(); i++) if (SOURCE.equals(args.get(i))) args.set(i, src.get());
            final long started = System.currentTimeMillis();
            FFmpegSession s = FFmpegSession.create(args.toArray(new String[0]), null, null, stats -> {
                if (stats != null && outMs > 0) {
                    double frac = Math.min(1.0, stats.getTime() / (double) outMs);
                    progress(l, from + (int) Math.round(frac * (to - from)));
                }
            });
            FFmpegKitConfig.ffmpegExecute(s);
            if (ReturnCode.isSuccess(s.getReturnCode())) {
                int cv = args.indexOf("-c:v");
                int pf = args.indexOf("-pix_fmt");
                lastEncoder = cv >= 0 && cv + 1 < args.size()
                        ? args.get(cv + 1) + (pf >= 0 && pf + 1 < args.size() ? "/" + args.get(pf + 1) : "")
                        : (args.contains("-c") ? "copy" : "");
                FLog.i(TAG, "ffmpeg ok in " + (System.currentTimeMillis() - started) + " ms: " + brief(args));
                return;
            }
            String all = s.getAllLogsAsString();
            last = all == null ? "" : all.substring(Math.max(0, all.length() - 300));
            FLog.w(TAG, "ffmpeg try failed (" + s.getReturnCode() + "): " + brief(args) + "\n" + last);
        }
        throw new IllegalStateException("FFmpeg could not make it" + (last != null ? ": " + last.trim() : ""));
    }

    private static String brief(List<String> args) {
        String s = String.join(" ", args);
        return s.length() > 400 ? s.substring(0, 400) + "…" : s;
    }

    private static void progress(@Nullable Listener l, int percent) {
        if (l == null) return;
        final int p = Math.max(0, Math.min(100, percent));
        MAIN.post(() -> l.progress(p));
    }

    private static String plain(Throwable t) {
        String m = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
        int nl = m.indexOf('\n');
        return nl > 0 ? m.substring(0, nl) : m;
    }
}
