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
 * Runs the player toolkit (PTK-1; PTK-r recipes, owner 12-18): an edit is a step on the file's recipe
 * ({@link EditStack}), rendered into the file's ONE cached version ({@link RenderCache}) that the player plays; the
 * source is only ever read and nothing is written beside it per tweak. A real file is written only on Save as new,
 * Shrink to send or GIF, after a free-space check ({@link SpaceCheck}). Steps run Studio's Clean-up bake, Studio's
 * silence finder, the shake and face trackers or a plain FFmpeg recipe. One job at a time on the app; progress and
 * the outcome come on the main thread.
 */
public final class QuickEditRunner {

    private static final String TAG = "QuickEditRunner";
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile boolean busy;

    // ── stopping a long one ──
    /** Said when the person stopped it. */
    static final String STOPPED = "Stopped. Nothing was changed.";
    private static final Object STOP = new Object();
    private static volatile boolean stopAsked, stoppable;
    @Nullable private static Thread working;
    /** What else to call off besides this runner's own FFmpeg runs (Studio's voice cleaner). */
    @Nullable private static Runnable callOff;
    private static final java.util.Set<Long> RUNS = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** True while an edit is being made that {@link #stop} can call off. */
    public static boolean canStop() { return busy && stoppable && !stopAsked; }

    /** True from {@link #stop} until the edit has let go. */
    public static boolean stopping() { return busy && stopAsked; }

    /** Calls off the edit being made: nothing changes, and its half-made files go. */
    public static void stop() {
        synchronized (STOP) {
            if (!canStop()) return;
            stopAsked = true;
            FLog.i(TAG, "stopped by the person");
            if (working != null) working.interrupt();
            if (callOff != null) callOff.run();
            for (long id : RUNS) FFmpegKit.cancel(id);
        }
    }

    /** An FFmpeg run {@link #stop} should end too. */
    static void mayStop(@NonNull com.arthenica.ffmpegkit.Session s) {
        synchronized (STOP) {
            RUNS.add(s.getSessionId());
            if (stopAsked) FFmpegKit.cancel(s.getSessionId());
        }
    }

    private static void checkStop() throws InterruptedException {
        if (stopAsked) throw new InterruptedException("stopped");
    }

    /** From here the edit is kept: too late to stop (Undo takes it off). */
    private static void keepIt() throws InterruptedException {
        synchronized (STOP) {
            checkStop();
            stoppable = false;
        }
    }
    /**
     * Stands in for the source in a plan's arguments: every FFmpeg run gets a freshly opened link in its place. A
     * {@code saf:} link (any file in the Joy Creator folder) works for ONE run only; reusing it gave "Bad file
     * descriptor" for every edit after the first look at the file (PTK-p phone bench, 12-18).
     */
    static final String SOURCE = "joy-source-link";
    /** The video encoder that made the last copy ("copy" for a stream copy, "" for none): the phone bench reads it. */
    static volatile String lastEncoder = "";

    /** What a job did. */
    public static final class Outcome {
        /** True when this file's recipe changed (an edit went on or off): the player shows {@link #version}. */
        public final boolean changed;
        /** The render the player plays: the recipe's baked part, or null for the original. */
        @Nullable public final File version;
        /** The recipe's live end, drawn by the player over {@link #version} (null: nothing live). */
        @Nullable public final LiveLook look;
        /** A real file written on request (Save as new, a shrunk copy, a GIF), or null. */
        @Nullable public final LibraryItem copy;
        /** Share: the whole edited version, ready under its logical name, or null. */
        @Nullable public final File shareable;
        /** Words for the chat and the player. */
        @NonNull public final String said;
        /** Joybot's offer to tidy older saved versions, now that one more was saved, or null. */
        @Nullable public final EditTrail.Offer offer;

        Outcome(boolean changed, @Nullable Version v, @Nullable LibraryItem copy, @Nullable File shareable,
                @NonNull String said, @Nullable EditTrail.Offer offer) {
            this.changed = changed;
            this.version = v == null ? null : v.file;
            this.look = v == null || v.look == null || v.look.isEmpty() ? null : v.look;
            this.copy = copy;
            this.shareable = shareable;
            this.said = said;
            this.offer = offer;
        }

        /** True when the file plays with edits on (rendered or live). */
        public boolean edited() { return version != null || look != null; }

        static Outcome said(String words) { return new Outcome(false, null, null, null, words, null); }

        static Outcome now(Version v, String words) { return new Outcome(true, v, null, null, words, null); }
    }

    /** What plays: the baked render (null: the original) and the live end over it. */
    static final class Version {
        @Nullable final File file;
        @Nullable final LiveLook look;

        Version(@Nullable File file, @Nullable LiveLook look) {
            this.file = file;
            this.look = look;
        }
    }

    public interface Listener {
        /** 0..100, main thread. */
        void progress(int percent);

        /** Main thread. */
        void done(@NonNull Outcome o);
    }

    private interface Job {
        Outcome run() throws Exception;
    }

    private QuickEditRunner() {}

    /** True while an edit is being made. */
    public static boolean busy() { return busy; }

    /**
     * A quick edit (PTK-r): a step goes on this file's recipe and the player shows the new version (nothing is
     * written beside the original; a cheap step shows at once, live); Shrink to send and GIF write their file. A
     * refused step leaves the recipe as it was.
     */
    public static void run(@NonNull Context c, @NonNull LibraryItem source, @NonNull Uri uri, @NonNull QuickEdit e,
                           @NonNull Map<String, Double> values, double playheadS, @NonNull Listener l) {
        run(c, source, uri, e, values, java.util.Collections.emptyMap(), playheadS, l);
    }

    /** @param texts words typed or files picked for it ({@link QuickEdit#texts}) */
    public static void run(@NonNull Context c, @NonNull LibraryItem source, @NonNull Uri uri, @NonNull QuickEdit e,
                           @NonNull Map<String, Double> values, @NonNull Map<String, String> texts, double playheadS, @NonNull Listener l) {
        final Context app = c.getApplicationContext();
        job(e.id, true, l, () -> QuickEdits.writesFile(e) ? sendFile(app, source, uri, e, values, playheadS, l)
                : addStep(app, source, uri, new EditStack.Step(e.id, values, texts, playheadS), e, l));
    }

    /** What the player should play for this file now (made again when the cache let it go). */
    public static void show(@NonNull Context c, @NonNull LibraryItem source, @NonNull Uri uri, @NonNull Listener l) {
        final Context app = c.getApplicationContext();
        job("show", l, () -> Outcome.now(version(app, source, uri, l, 0, 100), ""));
    }

    /** Undo of the newest edit (one press, one step); the player shows the version before it. */
    public static void undo(@NonNull Context c, @NonNull LibraryItem source, @NonNull Uri uri, @NonNull Listener l) {
        final Context app = c.getApplicationContext();
        final String key = LibraryEditCopies.keyOf(source);
        job("undo", l, () -> {
            boolean[] did = {false};
            EditStackStore.change(app, s -> did[0] = s.undo(key));
            if (!did[0]) return Outcome.said("There's no edit to take back.");
            FLog.i(TAG, "undo on " + key + ": " + EditStackStore.read(app).steps(key).size() + " steps on");
            Version v = version(app, source, uri, l, 0, 100);
            return Outcome.now(v, v.file == null && v.look == null ? "Back to the original." : "Took the last edit off.");
        });
    }

    /** Redo of the edit undo took off. */
    public static void redo(@NonNull Context c, @NonNull LibraryItem source, @NonNull Uri uri, @NonNull Listener l) {
        final Context app = c.getApplicationContext();
        final String key = LibraryEditCopies.keyOf(source);
        job("redo", l, () -> {
            boolean[] did = {false};
            EditStackStore.change(app, s -> did[0] = s.redo(key));
            if (!did[0]) return Outcome.said("There's no edit to put back.");
            return Outcome.now(version(app, source, uri, l, 0, 100), "Put the edit back.");
        });
    }

    /** Back to the original: every edit off and its render dropped (the original was never changed). */
    public static void revert(@NonNull Context c, @NonNull LibraryItem source, @NonNull Listener l) {
        final Context app = c.getApplicationContext();
        final String key = LibraryEditCopies.keyOf(source);
        job("revert", l, () -> {
            if (!EditStackStore.read(app).edited(key)) return Outcome.said("It's the original already.");
            EditStackStore.change(app, s -> s.revert(key));
            synchronized (EditStackStore.class) { EditStackStore.cache(app).forget(key); }
            return Outcome.now(new Version(null, null), "Back to the original. Your edits are kept: Undo puts them back.");
        });
    }

    /** The first {@code n} steps on again (the undo of a revert). */
    public static void turnOn(@NonNull Context c, @NonNull LibraryItem source, @NonNull Uri uri, int n, @NonNull Listener l) {
        final Context app = c.getApplicationContext();
        final String key = LibraryEditCopies.keyOf(source);
        job("turn-on", l, () -> {
            EditStackStore.change(app, s -> s.setOn(key, n));
            return Outcome.now(version(app, source, uri, l, 0, 100), "Your edits are back.");
        });
    }

    /**
     * Save as new video (and Export): the whole edited version written as a real file beside the original, under a
     * name that says what was done, after a check that the phone keeps 2 GB free. After a few of these from one
     * original Joybot offers to tidy the older ones.
     */
    public static void saveAsNew(@NonNull Context c, @NonNull LibraryItem source, @NonNull Uri uri, @NonNull Listener l) {
        final Context app = c.getApplicationContext();
        final String key = LibraryEditCopies.keyOf(source);
        job(EditTrail.SAVE_NEW, true, l, () -> {
            List<EditStack.Step> steps = EditStackStore.read(app).steps(key);
            if (steps.isEmpty()) return Outcome.said("There are no edits on it to save yet: it's the original.");
            Whole w = whole(app, source, uri, steps, l, 0, 90);
            try {
                String name = nameFor(source, steps, null, w.file.getName().endsWith(".m4a") ? "m4a" : "mp4");
                return write(app, source, w.file, name, EditTrail.SAVE_NEW, false, null);
            } finally {
                w.drop();
            }
        });
    }

    /** Share with the edits: the whole edited version under its logical name in the share folder (one at a time). */
    public static void shareFile(@NonNull Context c, @NonNull LibraryItem source, @NonNull Uri uri, @NonNull Listener l) {
        final Context app = c.getApplicationContext();
        final String key = LibraryEditCopies.keyOf(source);
        job("share", true, l, () -> {
            List<EditStack.Step> steps = EditStackStore.read(app).steps(key);
            if (steps.isEmpty()) return Outcome.said("There are no edits on it: share the original.");
            Whole w = whole(app, source, uri, steps, l, 0, 95);
            try {
                String no = SpaceCheck.refusal(EditStackStore.freeBytes(app), w.file.length());
                if (no != null) throw new EditRecipe.Refused(no);
                File dir = new File(app.getCacheDir(), "ptk-share");
                File[] old = dir.listFiles();
                if (old != null) for (File f : old) f.delete();
                if (!dir.isDirectory() && !dir.mkdirs()) throw new IllegalStateException("no room to share");
                String ext = w.file.getName().endsWith(".m4a") ? "m4a" : "mp4";
                File out = new File(dir, nameFor(source, steps, null, ext).replace('/', '-'));
                if (!(w.owned && w.file.renameTo(out))) copy(w.file, out);
                return new Outcome(false, null, null, out, "Sharing it with your edits.", null);
            } finally {
                w.drop();
            }
        });
    }

    private static void job(String what, Listener l, Job j) { job(what, false, l, j); }

    /** @param mayStop the person can stop it ({@link #stop}); an Undo is not one of those: its step is off already */
    private static void job(String what, boolean mayStop, Listener l, Job j) {
        synchronized (STOP) {
            if (busy) {
                if ("show".equals(what)) {      // another video opened meanwhile: it plays with its edits as soon as this one is done
                    WAITING.add(() -> begin(what, mayStop, l, j));
                    return;
                }
            } else {
                begin(what, mayStop, l, j);
                return;
            }
        }
        l.done(Outcome.said("I'm still making the last one. A moment."));
    }

    /** Videos opened while an edit was being made, waiting for their own edits. Guarded by {@link #STOP}. */
    private static final java.util.ArrayDeque<Runnable> WAITING = new java.util.ArrayDeque<>();
    /** The half-made files of an app that was closed midway are cleared once, before the first job. */
    private static boolean swept;

    /** {@link #STOP} is held. */
    private static void begin(String what, boolean mayStop, Listener l, Job j) {
        busy = true;
        stopAsked = false;
        stoppable = mayStop;
        WORKER.execute(() -> {
            synchronized (STOP) { working = Thread.currentThread(); }
            Outcome o;
            try {
                checkStop();
                o = j.run();
            } catch (EditRecipe.Refused r) {
                o = Outcome.said(stopAsked ? STOPPED : r.getMessage());
            } catch (Throwable t) {
                if (stopAsked) {
                    o = Outcome.said(STOPPED);
                } else if (SpaceCheck.outOfSpace(String.valueOf(t.getMessage()))) {
                    FLog.w(TAG, what + ": the phone is full", t);
                    o = Outcome.said(SpaceCheck.FULL);
                } else {
                FLog.e(TAG, what + " failed", t);
                o = Outcome.said(t instanceof LinkageError || String.valueOf(t.getMessage()).contains("FFmpegKit failed")
                        ? "This device can't run the video tools (its video library didn't load). The original is untouched."
                        : "That didn't work: " + plain(t));
                }
            } finally {
                synchronized (STOP) {
                    working = null;
                    callOff = null;
                    RUNS.clear();
                    Thread.interrupted();            // a stop that came at the last moment is not the next job's
                    Runnable next = WAITING.poll();
                    if (next != null) next.run(); else busy = false;
                }
            }
            final Outcome out = o;
            MAIN.post(() -> l.done(out));
        });
    }

    // ── the recipe ──────────────────────────────────────────────────────────

    private static Outcome addStep(Context app, LibraryItem source, Uri uri, EditStack.Step step, QuickEdit e,
                                   Listener l) throws Exception {
        long t0 = System.currentTimeMillis();
        EditStackStore.startFollowing();
        String key = LibraryEditCopies.keyOf(source);
        List<EditStack.Step> steps = EditStackStore.read(app).steps(key);
        String[] extra = {null};
        if (LiveLook.live(e.id)) {
            // shown at once by the player: only checked here (a refusal says why), nothing rendered
            Version now = version(app, source, uri, l, 0, 90);
            MediaFacts base = facts(app, now.file, source, uri);
            MediaFacts shown = LiveLook.of(steps, base).out;
            EditRecipe.plan(e, step.values, step.playheadS, shown, "in", "out");
            steps.add(step);
            EditStackStore.change(app, s -> s.add(EditStackStore.nowKey(key), step, System.currentTimeMillis()));
            FLog.i(TAG, e.id + " on " + key + " (" + steps.size() + " steps) in " + (System.currentTimeMillis() - t0) + " ms, live");
            progress(l, 100);
            return Outcome.now(new Version(now.file, LiveLook.of(steps, base)),
                    done(e, LookFilters.finish(e.id) == null ? null : ", and the saved video gets " + LookFilters.finish(e.id) + " too"));
        }
        Version base = steps.isEmpty() ? new Version(null, null) : version(app, source, uri, l, 0, 40);
        File in = base.file;
        File made = null, mid = null;
        try {
            int from = steps.isEmpty() ? 0 : 40;
            // the live end of the recipe is baked first, then this step on top
            int baked = LiveLook.bakedCount(steps);
            for (int i = baked; i < steps.size(); i++) {
                EditStack.Step s = steps.get(i);
                File m = renderStep(app, in != null ? Uri.fromFile(in) : uri, in != null ? in.getName() : fileName(source),
                        in != null ? in.length() : source.size, QuickEdits.byId(s.id), s, new String[1], sub(l, from, from));
                if (mid != null) mid.delete();
                mid = m;
                in = m;
            }
            made = renderStep(app, in != null ? Uri.fromFile(in) : uri, in != null ? in.getName() : fileName(source),
                    in != null ? in.length() : source.size, e, step, extra, sub(l, from, 99));
            keepIt();
            steps.add(step);
            String fp = EditStack.fingerprintOf(steps);
            File v;
            synchronized (EditStackStore.class) {
                v = EditStackStore.cache(app).put(EditStackStore.nowKey(key), fp, made, System.currentTimeMillis(), EditStackStore.budget(app));
            }
            made = null;
            EditStackStore.change(app, s -> s.add(EditStackStore.nowKey(key), step, System.currentTimeMillis()));
            FLog.i(TAG, e.id + " on " + key + " (" + steps.size() + " steps) in " + (System.currentTimeMillis() - t0) + " ms");
            progress(l, 100);
            return Outcome.now(new Version(v, null), done(e, extra[0]));
        } finally {
            if (made != null && made.exists()) made.delete();
            if (mid != null && mid.exists()) mid.delete();
        }
    }

    private static String done(QuickEdit e, @Nullable String extra) {
        return e.label + ": done" + (extra != null ? extra : "") + ". The original is untouched; Save as new keeps this as its own video.";
    }

    /** What the player plays for this file's recipe now: the baked part's render and the live end over it. */
    private static Version version(Context app, LibraryItem source, Uri uri, @Nullable Listener l, int from, int to)
            throws Exception {
        sweepOnce(app);
        String key = LibraryEditCopies.keyOf(source);
        List<EditStack.Step> steps = EditStackStore.read(app).steps(key);
        if (steps.isEmpty()) return new Version(null, null);
        int baked = LiveLook.bakedCount(steps);
        File file = bake(app, source, uri, steps.subList(0, baked), l, from, to);
        if (baked == steps.size()) return new Version(file, null);
        return new Version(file, LiveLook.of(steps, facts(app, file, source, uri)));
    }

    private static MediaFacts facts(Context app, @Nullable File file, LibraryItem source, Uri uri) {
        MediaFacts f = file != null ? MediaProbe.read(file.getPath(), file.getName(), file.length())
                : MediaProbe.read(MediaProbe.input(app, uri), fileName(source), source.size);
        if (f == null || f.durationMs <= 0) throw new EditRecipe.Refused("I couldn't read this file to edit it.");
        return f;
    }

    /**
     * The render of exactly these steps, kept as the file's one render (null for no steps: the original). From the
     * cache when it holds it; else made from the longest first part of them the cache holds, else from the original,
     * step by step.
     */
    @Nullable
    private static File bake(Context app, LibraryItem source, Uri uri, List<EditStack.Step> steps, @Nullable Listener l,
                             int from, int to) throws Exception {
        if (steps.isEmpty()) return null;
        String key = LibraryEditCopies.keyOf(source);
        String fp = EditStack.fingerprintOf(steps);
        RenderCache cache = EditStackStore.cache(app);
        synchronized (EditStackStore.class) {
            File hit = cache.get(key, fp, System.currentTimeMillis());
            if (hit != null) return hit;
        }
        int start = 0;
        File in = null;
        synchronized (EditStackStore.class) {
            String held = cache.fingerprintOf(key);
            for (int n = steps.size() - 1; n >= 1 && held != null; n--)
                if (held.equals(EditStack.fingerprintOf(steps.subList(0, n)))) { start = n; in = cache.fileOf(key); break; }
        }
        FLog.i(TAG, "making " + key + " again from step " + start + " of " + steps.size());
        File last = chain(app, source, uri, in, steps, start, l, from, to);
        synchronized (EditStackStore.class) {
            return cache.put(key, fp, last, System.currentTimeMillis(), EditStackStore.budget(app));
        }
    }

    /** Renders {@code steps[start..]} on {@code in} (null: the original) into a new file of the caller's. */
    private static File chain(Context app, LibraryItem source, Uri uri, @Nullable File in, List<EditStack.Step> steps,
                              int start, @Nullable Listener l, int from, int to) throws Exception {
        File prev = null;
        boolean ok = false;
        try {
            for (int i = start; i < steps.size(); i++) {
                EditStack.Step s = steps.get(i);
                QuickEdit e = QuickEdits.byId(s.id);
                if (e == null) throw new EditRecipe.Refused("One of its edits (" + s.id + ") isn't in this version of the app.");
                int a = from + (to - from) * (i - start) / (steps.size() - start);
                int b = from + (to - from) * (i - start + 1) / (steps.size() - start);
                File made = renderStep(app, in != null ? Uri.fromFile(in) : uri, in != null ? in.getName() : fileName(source),
                        in != null ? in.length() : source.size, e, s, new String[1], sub(l, a, b));
                if (prev != null) prev.delete();
                prev = made;
                in = made;
            }
            ok = true;
            return prev;
        } finally {
            if (!ok && prev != null && prev.exists()) prev.delete();
        }
    }

    /** The whole edited version (live end included): a file to write or share. */
    private static final class Whole {
        final File file;
        /** True when it is a file of its own (delete it after); false when it is the cached render itself. */
        final boolean owned;

        Whole(File file, boolean owned) {
            this.file = file;
            this.owned = owned;
        }

        void drop() { if (owned && file.exists()) file.delete(); }
    }

    private static Whole whole(Context app, LibraryItem source, Uri uri, List<EditStack.Step> steps, @Nullable Listener l,
                               int from, int to) throws Exception {
        int baked = LiveLook.bakedCount(steps);
        int mid = baked == steps.size() ? to : from + (to - from) / 2;
        File base = bake(app, source, uri, steps.subList(0, baked), l, from, mid);
        if (baked == steps.size()) {
            if (base == null) throw new IllegalStateException("the edited version could not be made");
            return new Whole(base, false);
        }
        return new Whole(chain(app, source, uri, base, steps, baked, l, mid, to), true);
    }

    /** Shrink to send / GIF: made from what the player shows (the edits included), written as a real file. */
    private static Outcome sendFile(Context app, LibraryItem source, Uri uri, QuickEdit e, Map<String, Double> values,
                                    double playheadS, Listener l) throws Exception {
        String key = LibraryEditCopies.keyOf(source);
        List<EditStack.Step> steps = EditStackStore.read(app).steps(key);
        Whole base = steps.isEmpty() ? null : whole(app, source, uri, steps, l, 0, 40);
        String[] extra = {null};
        File made = null;
        try {
            made = renderStep(app, base != null ? Uri.fromFile(base.file) : uri, base != null ? base.file.getName() : fileName(source),
                    base != null ? base.file.length() : source.size, e, new EditStack.Step(e.id, values, playheadS), extra,
                    sub(l, base != null ? 40 : 0, 95));
            String ext = made.getName().substring(made.getName().lastIndexOf('.') + 1);
            return write(app, source, made, nameFor(source, steps, e.tag, ext), e.id, true, extra[0]);
        } finally {
            if (made != null && made.exists()) made.delete();
            if (base != null) base.drop();
        }
    }

    /** Writes {@code file} beside the source as a real file named {@code name}, after the free-space check. */
    private static Outcome write(Context app, LibraryItem source, File file, String name, String tool, boolean send,
                                 @Nullable String extra) throws Exception {
        String no = SpaceCheck.refusal(EditStackStore.freeBytes(app), file.length());
        if (no != null) throw new EditRecipe.Refused(no);
        keepIt();
        LibraryItem copy = LibraryEditCopies.save(app, source, file, name);
        if (copy == null) throw new EditRecipe.Refused("There's no Joy Creator folder to save it in. Pick one in Settings first.");
        final String from = LibraryEditCopies.keyOf(source), to = LibraryEditCopies.keyOf(copy);
        AtomicReference<EditTrail.Offer> offer = new AtomicReference<>();
        TrailStore.change(app, t -> {
            t.made(to, from, tool, System.currentTimeMillis());
            offer.set(t.offer(to));
        });
        FLog.i(TAG, tool + " wrote " + to + " (" + file.length() + " bytes)");
        return new Outcome(false, null, copy, null, "Saved “" + copy.name + "” beside the original" + (extra != null ? extra : "")
                + (send ? "." : ". It's its own video now; the original is untouched."), offer.get());
    }

    /** "holiday - B&W - trimmed.mp4": the source's name and what was done, newest last. */
    public static String nameFor(LibraryItem source, List<EditStack.Step> steps, @Nullable String lastTag, String ext) {
        String name = fileName(source);
        for (EditStack.Step s : steps) {
            QuickEdit e = QuickEdits.byId(s.id);
            if (e != null) name = CopyNames.of(name, e.tag, ext);
        }
        if (lastTag != null) name = CopyNames.of(name, lastTag, ext);
        return steps.isEmpty() && lastTag == null ? CopyNames.of(name, "edited", ext) : name;
    }

    private static void copy(File from, File to) throws java.io.IOException {
        try (InputStream in = new FileInputStream(from); java.io.OutputStream o = new FileOutputStream(to)) {
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
        }
    }

    private static String fileName(LibraryItem source) { return source.fileName != null ? source.fileName : source.name; }

    /** Progress of a part of a job, shown on the whole job's 0..100. */
    private static Listener sub(@Nullable Listener l, int from, int to) {
        if (l == null) return null;
        return new Listener() {
            @Override public void progress(int p) { l.progress(from + (to - from) * Math.max(0, Math.min(100, p)) / 100); }
            @Override public void done(@NonNull Outcome o) { }
        };
    }

    /**
     * One step on {@code uri} into a new file in the app's cache (the caller keeps or deletes it). {@code extra}
     * gets a few words for Joybot's answer, or stays null.
     */
    private static File renderStep(Context app, Uri uri, String fileName, long size, QuickEdit e, EditStack.Step step,
                                   String[] extra, @Nullable Listener l) throws Exception {
        long t0 = System.currentTimeMillis();
        Map<String, Double> values = step.values;
        double playheadS = step.playheadS;
        java.util.function.Supplier<String> src = () -> MediaProbe.input(app, uri);
        final String input = SOURCE;
        MediaFacts f = MediaProbe.read(src.get(), fileName, size);
        if (f == null || f.durationMs <= 0) throw new EditRecipe.Refused("I couldn't read this file to edit it.");
        if (e.needsPicture && !f.hasVideo) throw new EditRecipe.Refused("That needs a video with a picture.");
        String ext = EditRecipe.extFor(e, f);
        File cache = new File(app.getCacheDir(), "player-edit");
        sweepOnce(app);
        checkRoom(app);
        if (!cache.isDirectory() && !cache.mkdirs()) throw new IllegalStateException("no room for the edit");
        File made = new File(cache, "edit-" + t0 + "." + ext);
        File sound = new File(cache, "voice-" + t0 + ".m4a");
        boolean ok = false;
        try {
            checkStop();
            progress(l, 1);
            switch (e.id) {
                case QuickEdits.CLEAN_VOICE: {
                    if (!f.hasAudio) throw new EditRecipe.Refused("There's no sound in it to clean.");
                    cleanVoice(app, uri, src.get(), f, sound, l, f.hasVideo ? 0.9f : 1f);
                    if (f.hasVideo) runPlan(app, EditRecipe.withSound(f, input, sound.getPath(), made.getPath()), src, f.durationMs, l, 90, 99);
                    else if (!sound.renameTo(made)) throw new IllegalStateException("the cleaned sound could not be kept");
                    break;
                }
                case QuickEdits.EVEN_SOUND: {
                    if (!f.hasAudio) throw new EditRecipe.Refused("There's no sound in it to even out.");
                    double amount = (values.containsKey("amount") ? values.get("amount") : 60.0) / 100.0;
                    File flac = new File(cache, "even-" + t0 + ".flac");
                    try {
                        runPlan(app, EditRecipe.evenSound(input, flac.getPath(), amount), src, f.durationMs, l, 2, 45);
                        // -14 LUFS: what the video sites play everything at. False = digital silence (or unreadable sound)
                        if (!com.fadcam.ui.faditor.audio.LoudnessAnalyzer.normalize(flac, sound, -14, false, QuickEditRunner::mayStop)) {
                            checkStop();
                            throw new EditRecipe.Refused("I couldn't hear anything in it to even out.");
                        }
                        checkStop();
                        progress(l, 90);
                        if (f.hasVideo) runPlan(app, EditRecipe.withSound(f, input, sound.getPath(), made.getPath()), src, f.durationMs, l, 90, 99);
                        else if (!sound.renameTo(made)) throw new IllegalStateException("the evened sound could not be kept");
                    } finally {
                        if (flac.exists()) flac.delete();
                    }
                    break;
                }
                case QuickEdits.SILENCES: {
                    if (!f.hasAudio) throw new EditRecipe.Refused("There's no sound in it to find silences in.");
                    double strength = values.containsKey("strength") ? values.get("strength") : 50.0;
                    List<double[]> keep = keepRanges(app, uri, f, (float) (strength / 100.0));
                    double cut = f.seconds() - KeepCut.kept(KeepCut.tidy(keep, f.seconds()));
                    if (cut < 0.3) throw new EditRecipe.Refused("I didn't find any silences worth cutting.");
                    extra[0] = String.format(Locale.ROOT, " (%.1f s of quiet gone)", cut);
                    runPlan(app, EditRecipe.keep(f, input, made.getPath(), keep), src, Math.round(KeepCut.kept(keep) * 1000), l, 10, 99);
                    break;
                }
                case QuickEdits.LOCK_EYES:
                case QuickEdits.FOLLOW_TALL:
                case QuickEdits.FOLLOW_SQUARE: {
                    extra[0] = faceEdit(app, src, f, e, values, cache, t0, made, l);
                    break;
                }
                case QuickEdits.MUSIC: {
                    music(app, src, f, step, cache, t0, made, l);
                    break;
                }
                case QuickEdits.SOUND_LOOK: {
                    soundLook(app, uri, src, f, step, made, l);
                    break;
                }
                case QuickEdits.TITLE: {
                    title(app, src, f, step, cache, t0, made, l);
                    break;
                }
                case QuickEdits.BLUR_FACES: {
                    extra[0] = blurFaces(app, src, f, values, cache, t0, made, l);
                    break;
                }
                case QuickEdits.CAPTIONS: {
                    if (!f.hasAudio) throw new EditRecipe.Refused("There's no sound in it to caption.");
                    List<CaptionCues.Cue> cues = CaptionCues.of(hear(app, uri, f, l));
                    if (cues.isEmpty()) throw new EditRecipe.Refused("I didn't hear any words to caption.");
                    int cw = FrameMath.even(f.width), ch = FrameMath.even(f.height);
                    int[] strip = CaptionCues.strip(ch);
                    File dir = new File(cache, "captions-" + t0);
                    if (!dir.mkdirs()) throw new java.io.IOException("no room for the captions");
                    try {
                        WordPicture.clear(new File(dir, "clear.png"), cw, strip[0]);
                        for (int i = 0; i < cues.size(); i++) WordPicture.draw(app, cues.get(i).text, new File(dir, "line-" + i + ".png"), cw, strip[0],
                                Math.min(cw, ch) * 0.065f, 0.86, strip[1], strip[1], 0);
                        File list = new File(dir, "list.txt");
                        try (Writer w = new OutputStreamWriter(new FileOutputStream(list), StandardCharsets.UTF_8)) {
                            w.write(CaptionCues.list(cues, f.seconds()));
                        }
                        extra[0] = " (" + cues.size() + (cues.size() == 1 ? " line" : " lines") + ")";
                        runPlan(app, EditRecipe.captions(f, input, made.getPath(), list.getPath()), src, f.durationMs, l, 60, 99);
                    } finally {
                        File[] drawn = dir.listFiles();
                        if (drawn != null) for (File x : drawn) x.delete();
                        dir.delete();
                    }
                    break;
                }
                case QuickEdits.AUTO_FIX: {
                    double amount = (values.containsKey("amount") ? values.get("amount") : 80.0) / 100.0;
                    AutoFix.Stats st = AutoFix.stats(sampleRgb(src, f, cache, t0), SAMPLE_PIXELS);
                    AutoFix.Fix fix = AutoFix.of(st, amount);
                    FLog.i(TAG, "auto fix measured " + st + ": " + fix.filter());
                    if (!fix.needed()) throw new EditRecipe.Refused("It looks right already: the light and colours are balanced.");
                    extra[0] = " (" + fix.words() + ")";
                    runPlan(app, EditRecipe.autoFix(f, input, made.getPath(), fix), src, f.durationMs, l, 10, 99);
                    break;
                }
                case QuickEdits.STEADY: {
                    double amount = EditRecipe.steadyAmount(values);
                    File cmds = new File(cache, "steady-" + t0 + ".txt");
                    try {
                        String text = steadyPath(app, src, f, amount, l);
                        try (Writer w = new OutputStreamWriter(new FileOutputStream(cmds), StandardCharsets.UTF_8)) { w.write(text); }
                        runPlan(app, EditRecipe.steady(f, input, made.getPath(), cmds.getPath(), amount), src, f.durationMs, l, 50, 99);
                    } finally {
                        if (cmds.exists()) cmds.delete();
                    }
                    break;
                }
                default:
                    extra[0] = EditRecipe.shortened(e, values, playheadS, f);
                    runPlan(app, EditRecipe.plan(e, values, playheadS, f, input, made.getPath()), src, f.durationMs, l, 2, 99);
                    break;
            }
            if (!made.isFile() || made.length() == 0) throw new IllegalStateException("the edit came out empty");
            FLog.i(TAG, e.id + " step made in " + (System.currentTimeMillis() - t0) + " ms");
            ok = true;
            return made;
        } finally {
            if (sound.exists()) sound.delete();
            if (!ok && made.exists()) made.delete();
        }
    }

    // ── the steps ───────────────────────────────────────────────────────────

    private static void cleanVoice(Context app, Uri uri, String input, MediaFacts f, File out, Listener l, float share)
            throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<String> error = new AtomicReference<>();
        Runnable cancel = VoiceCleanFile.clean(app, uri, input, f.durationMs, out,
                p -> { if (p >= 0) progress(l, Math.round(p * share * 100)); },
                err -> { error.set(err); done.countDown(); });
        synchronized (STOP) {
            callOff = cancel;
            if (stopAsked) cancel.run();
        }
        // a 20 s clip takes seconds; never let one stuck clean-up hold every later edit for half an hour
        long limitS = Math.max(180, f.durationMs / 1000 * 20);
        if (!done.await(limitS, TimeUnit.SECONDS)) throw new IllegalStateException("the clean-up took too long");
        if (error.get() != null) throw new IllegalStateException(error.get());
    }

    /**
     * The words said in a clip, with their times, by Studio's offline speech engine (the model already on this phone,
     * else the small fast one, fetched once with progress). 0..60% of the step.
     */
    private static List<CaptionCues.Word> hear(Context app, Uri uri, MediaFacts f, @Nullable Listener l) throws Exception {
        com.fadcam.ui.faditor.transcript.TranscriptionEngine engine = new com.fadcam.ui.faditor.transcript.TranscriptionEngine(app);
        com.fadcam.ui.faditor.transcript.TranscriptionEngine.ModelType model = engine.anyReadyModel();
        if (model == null) model = com.fadcam.ui.faditor.transcript.TranscriptionEngine.ModelType.FAST;
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<com.fadcam.ui.faditor.transcript.Transcript> got = new AtomicReference<>();
        AtomicReference<String> error = new AtomicReference<>();
        FLog.i(TAG, "captions: hearing with " + model);
        try {
            engine.transcribe(uri, 0, f.durationMs, model, new com.fadcam.ui.faditor.transcript.TranscriptionEngine.Callback() {
                @Override public void onProgress(@NonNull String status, float fraction) {
                    if (fraction >= 0) progress(l, Math.round(fraction * 60));
                }

                @Override public void onResult(@NonNull com.fadcam.ui.faditor.transcript.Transcript t) { got.set(t); done.countDown(); }

                @Override public void onError(@NonNull String message) { error.set(message); done.countDown(); }
            });
            long limitS = Math.max(300, f.durationMs / 1000 * 6);
            if (!done.await(limitS, TimeUnit.SECONDS)) throw new IllegalStateException("hearing the words took too long");
        } finally {
            engine.shutdown();
        }
        if (error.get() != null) throw new IllegalStateException(error.get());
        List<CaptionCues.Word> out = new ArrayList<>();
        if (got.get() != null) {
            for (com.fadcam.ui.faditor.transcript.TranscriptWord w : got.get().words)
                out.add(new CaptionCues.Word(w.text, w.startMs / 1000.0, w.endMs / 1000.0));
        }
        FLog.i(TAG, "captions: heard " + out.size() + " words");
        return out;
    }

    /** Auto fix looks at eight small frames spread over the clip. */
    private static final int SAMPLE_W = 96, SAMPLE_H = 54, SAMPLE_FRAMES = 8;
    static final int SAMPLE_PIXELS = SAMPLE_W * SAMPLE_H * SAMPLE_FRAMES;

    /** An FFmpeg run that {@link #stop} ends too. */
    private static FFmpegSession ffmpeg(String... args) throws InterruptedException {
        FFmpegSession s = FFmpegSession.create(args);
        mayStop(s);
        FFmpegKitConfig.ffmpegExecute(s);
        checkStop();
        return s;
    }

    /** Eight small frames spread over the clip as RGB bytes (what {@link AutoFix#stats} measures). */
    static byte[] sampleRgb(java.util.function.Supplier<String> src, MediaFacts f, File cache, long t0) throws Exception {
        File raw = new File(cache, "sample-" + t0 + ".rgb");
        try {
            byte[] out = new byte[SAMPLE_PIXELS * 3];
            int got = 0;
            // each moment is gone to on its own: reading a two hour video through for eight frames takes minutes
            for (int i = 0; i < SAMPLE_FRAMES; i++) {
                if (raw.exists()) raw.delete();
                FFmpegSession s = ffmpeg("-nostdin", "-v", "error", "-y",
                        "-ss", String.format(Locale.ROOT, "%.3f", f.seconds() * (i + 0.5) / SAMPLE_FRAMES), "-i", src.get(),
                        "-vf", "scale=" + SAMPLE_W + ":" + SAMPLE_H, "-frames:v", "1", "-f", "rawvideo", "-pix_fmt", "rgb24", raw.getPath());
                if (!ReturnCode.isSuccess(s.getReturnCode()) || raw.length() != SAMPLE_W * SAMPLE_H * 3) continue;   // past the last frame
                try (java.io.DataInputStream in = new java.io.DataInputStream(new FileInputStream(raw))) {
                    in.readFully(out, got, SAMPLE_W * SAMPLE_H * 3);
                }
                got += SAMPLE_W * SAMPLE_H * 3;
            }
            if (got == 0) throw new IllegalStateException("couldn't look at the picture");
            return java.util.Arrays.copyOf(out, got);
        } finally {
            if (raw.exists()) raw.delete();
        }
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
        final String none = "I couldn't find a face in it to " + (follow ? "follow." : "lock on to.");
        if (f.seconds() > 15 && FaceTracker.nobody(app, src.get(), f)) throw new EditRecipe.Refused(none);
        checkStop();
        List<FacePath.Sample> samples = FaceTracker.track(app, src.get(), f, times, p -> progress(l, 2 + p * 58 / 100));
        int seen = 0;
        for (FacePath.Sample s : samples) if (s.eyes != null) seen++;
        if (seen == 0) throw new EditRecipe.Refused(none);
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
            runPlan(app, plan, src, f.durationMs, l, 60, 99);
        } finally {
            if (cmds.exists()) cmds.delete();
        }
        int pct = samples.isEmpty() ? 0 : seen * 100 / samples.size();
        return pct < 70 ? " (I could see a face in " + pct + "% of it; the rest follows the nearest look)" : null;
    }

    /** Copies a picked file into {@code to}; a plain refusal when it is gone or the phone won't let the app read it. */
    private static void fetch(Context app, String uri, File to, String what) throws Exception {
        try (InputStream in = app.getContentResolver().openInputStream(Uri.parse(uri));
             java.io.OutputStream o = new FileOutputStream(to)) {
            if (in == null) throw new java.io.FileNotFoundException(uri);
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
        } catch (java.io.IOException | SecurityException e) {
            FLog.w(TAG, "picked file: " + e);
            throw new EditRecipe.Refused("I can't open that " + what + " any more: pick it again.");
        }
    }

    /** PTK-16: the song under the clip, stepping back where Studio's Ducker hears the voice. */
    private static void music(Context app, java.util.function.Supplier<String> src, MediaFacts f, EditStack.Step step,
                              File cache, long t0, File made, @Nullable Listener l) throws Exception {
        String uri = step.texts.get("file");
        if (uri == null) throw new EditRecipe.Refused("Pick the music first.");
        double level = (step.values.containsKey("level") ? step.values.get("level") : 40.0) / 100.0;
        double duck = (step.values.containsKey("duck") ? step.values.get("duck") : 80.0) / 100.0;
        File song = new File(cache, "song-" + t0), voice = new File(cache, "voice-" + t0 + ".s16"), bed = new File(cache, "bed-" + t0 + ".txt");
        try {
            fetch(app, uri, song, "song");
            List<double[]> points = new ArrayList<>();
            if (f.hasAudio && duck > 0.01) {
                FFmpegSession s = ffmpeg("-nostdin", "-v", "error", "-y", "-i", src.get(), "-map", "0:a:0",
                        "-vn", "-ac", "1", "-ar", "8000", "-f", "s16le", voice.getPath());
                if (!ReturnCode.isSuccess(s.getReturnCode())) throw new IllegalStateException("couldn't listen to the voice");
                com.fadcam.ui.faditor.audio.Ducker.Params p = new com.fadcam.ui.faditor.audio.Ducker.Params();
                p.duckMultiplier = (float) (1 - duck);
                for (com.fadcam.ui.faditor.model.VolumeKeyframe k : com.fadcam.ui.faditor.audio.Ducker.compute(
                        envelope(voice), MusicBed.SLICES_A_SECOND, 0, 0, f.durationMs, p))
                    points.add(new double[]{k.timeMs / 1000.0, k.volume});
                FLog.i(TAG, "music: ducks at " + points.size() / 4 + " places");
            }
            progress(l, 20);
            try (Writer w = new OutputStreamWriter(new FileOutputStream(bed), StandardCharsets.UTF_8)) {
                w.write(MusicBed.commands(points, level, f.seconds()));
            }
            runPlan(app, EditRecipe.music(f, SOURCE, song.getPath(), bed.getPath(), made.getPath()), src, f.durationMs, l, 20, 99);
        } finally {
            song.delete(); voice.delete(); bed.delete();
        }
    }

    /** The voice's loudness, {@link MusicBed#SLICES_A_SECOND} a second, read a minute at a time (an hour is 58 MB). */
    private static int[] envelope(File s16) throws java.io.IOException {
        int slice = 8000 / MusicBed.SLICES_A_SECOND;
        int[] all = new int[(int) (s16.length() / 2 / slice)];
        byte[] buf = new byte[slice * 2 * MusicBed.SLICES_A_SECOND * 60];
        int at = 0;
        try (java.io.DataInputStream in = new java.io.DataInputStream(new FileInputStream(s16))) {
            while (at < all.length) {
                byte[] part = all.length - at >= buf.length / 2 / slice ? buf : new byte[(all.length - at) * slice * 2];
                in.readFully(part);
                int[] e = MusicBed.envelope(part, slice);
                System.arraycopy(e, 0, all, at, e.length);
                at += e.length;
            }
        }
        return all;
    }

    /** PTK-19: words, a logo, or both over the opening seconds. */
    private static void title(Context app, java.util.function.Supplier<String> src, MediaFacts f, EditStack.Step step,
                              File cache, long t0, File made, @Nullable Listener l) throws Exception {
        String words = step.texts.get("words"), pic = step.texts.get("logo");
        if (words == null && pic == null) throw new EditRecipe.Refused("Type a title or pick a logo first.");
        double seconds = Math.min(f.seconds(), step.values.containsKey("seconds") ? step.values.get("seconds") : 3.0);
        File raw = new File(cache, "logo-" + t0), png = new File(cache, "logo-" + t0 + ".png"), said = new File(cache, "title-" + t0 + ".png");
        try {
            if (pic != null) {
                fetch(app, pic, raw, "picture");
                logoPng(raw, png);
            }
            String style = step.texts.get("style");
            if (words != null && style != null) {
                styledTitle(app, src, f, words, style, pic == null ? null : png.getPath(), seconds, made, l);
                return;
            }
            int w = FrameMath.even(f.width), h = FrameMath.even(f.height);
            int[] place = TitleCard.place(h, pic != null);
            if (words != null) WordPicture.draw(app, words, said, w, h, TitleCard.size(w, h), 0.84, place[1], -1, place[0]);
            runPlan(app, EditRecipe.title(f, SOURCE, pic == null ? null : png.getPath(), made.getPath(), words == null ? null : said.getPath(), seconds),
                    src, f.durationMs, l, 5, 99);
        } finally {
            raw.delete(); png.delete(); said.delete();
        }
    }

    /** PTK-15: the title's words drawn by a TitleScreen look, frame by frame, as Studio's export draws them. */
    private static void styledTitle(Context app, java.util.function.Supplier<String> src, MediaFacts f, String words, String style,
                                    @Nullable String logo, double seconds, File made, @Nullable Listener l) throws Exception {
        org.json.JSONObject look = cc.joycreator.textlab.TextLookShelf.load(app, style);
        if (look == null) throw new EditRecipe.Refused("That TitleScreen look isn't here any more: pick another.");
        final cc.joycreator.textlab.TitleLook title = cc.joycreator.textlab.TitleLook.of(style, look.optString("name", style), look.toString());
        final int vw = FrameMath.even(f.width), vh = FrameMath.even(f.height);
        final double s = Math.min(1, 1280.0 / Math.max(vw, vh));
        final int w = FrameMath.even(vw * s), h = FrameMath.even(vh * s);
        final String lines = TitleCard.wrap(words, w > h ? 22 : 13);
        final double fps = LookOver.fps(f.fps), em = Math.min(w, h) * 0.16;
        final cc.joycreator.textlab.StudioTextLab lab = cc.joycreator.textlab.StudioTextLab.get(app);
        final String key = cc.joycreator.textlab.StudioTextLab.exportKey("ptk-title");
        // the first picture says how far the words must shrink to fit; the same for all, so they never breathe
        cc.joycreator.textlab.StudioTextLab.Frame first = lab.renderForExport(key, title, lines, 0, em);
        if (first == null) throw new EditRecipe.Refused("This phone can't draw that look: pick Plain.");
        final double fit = Math.min(1, Math.min(w * 0.92 / first.bitmap.getWidth(), h * (logo == null ? 0.8 : 0.42) / first.bitmap.getHeight()));
        first.bitmap.recycle();
        final int cy = (int) Math.round(h * (logo == null ? 0.5 : 0.76));
        final android.graphics.Paint smooth = new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);
        FramePipe.Drawer draw = i -> {
            cc.joycreator.textlab.StudioTextLab.Frame fr = lab.renderForExport(key, title, lines, Math.round(i * 1000 / fps), em);
            if (fr == null) throw new IllegalStateException("the title look stopped drawing");
            android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888);
            float bw = (float) (fr.bitmap.getWidth() * fit), bh = (float) (fr.bitmap.getHeight() * fit);
            new android.graphics.Canvas(b).drawBitmap(fr.bitmap, null,
                    new android.graphics.RectF((w - bw) / 2, cy - bh / 2, (w + bw) / 2, cy + bh / 2), smooth);
            fr.bitmap.recycle();
            return b;
        };
        runPlan(app, EditRecipe.styledTitle(f, SOURCE, logo, made.getPath(), FramePipe.FRAMES, w, h, fps, seconds), src, f.durationMs, l, 5, 99,
                () -> FramePipe.start(app, (int) Math.ceil(seconds * fps), draw));
    }

    /** PTK-15: a MusicScape look over the whole clip, moving to the clip's own sound, by Studio's export route. */
    private static void soundLook(Context app, Uri uri, java.util.function.Supplier<String> src, MediaFacts f, EditStack.Step step,
                                  File made, @Nullable Listener l) throws Exception {
        String id = step.texts.get("look");
        if (id == null) throw new EditRecipe.Refused("Pick a look first.");
        com.fadcam.vislab.room.VisLabSession session = com.fadcam.vislab.room.VisLabSession.get(app);
        CountDownLatch loaded = new CountDownLatch(1);
        session.whenLoaded(loaded::countDown);                       // the person's own looks come from their folder
        loaded.await(5, TimeUnit.SECONDS);
        final String json = session.lookJson(id);
        if (json == null) throw new EditRecipe.Refused("That MusicScape look isn't here any more: pick another.");
        if (f.hasAudio && !com.fadcam.ui.faditor.waveform.PcmSidecar.isBaked(app, uri)) {
            CountDownLatch heard = new CountDownLatch(1);
            com.fadcam.ui.faditor.waveform.PcmSidecar.bakeAsync(app, uri, new com.fadcam.ui.faditor.waveform.PcmSidecar.BakeCallback() {
                @Override public void onBaked(@NonNull File file) { heard.countDown(); }

                @Override public void onFailed(@NonNull String message) {
                    FLog.w(TAG, "music look: no sound copy (" + message + "), it draws without hearing");
                    heard.countDown();
                }
            });
            heard.await(10, TimeUnit.MINUTES);
        }
        progress(l, 8);
        final double strength = (step.values.containsKey("amount") ? step.values.get("amount") : 80.0) / 100.0;
        final int[] size = LookOver.size(f.width, f.height);
        final double fps = LookOver.fps(f.fps);
        final com.fadcam.vislab.studio.StudioVis vis = com.fadcam.vislab.studio.StudioVis.get(app);
        final String key = com.fadcam.vislab.studio.StudioVis.exportKey("ptk-look");
        final com.fadcam.vislab.studio.VisControls asMade = new com.fadcam.vislab.studio.VisControls(1f, 1f, 0f, 1f, 1f);
        final Uri ears = f.hasAudio ? uri : null;
        FramePipe.Drawer draw = i -> {
            long at = Math.round(i * 1000 / fps);
            android.graphics.Bitmap b = vis.renderBlocking(key, json, ears, at, at, size[0], size[1], asMade, null, null);
            if (b == null) throw new EditRecipe.Refused("This phone can't draw that look: pick another.");
            return b;
        };
        runPlan(app, EditRecipe.lookOver(f, SOURCE, FramePipe.FRAMES, size[0], size[1], fps, strength, made.getPath()), src, f.durationMs, l, 8, 99,
                () -> FramePipe.start(app, (int) Math.ceil(f.seconds() * fps) + 1, draw));
    }

    /** Any picture Android can open (HEIC and WebP too, turned the right way up) as a PNG no bigger than 1280, see-through kept. */
    private static void logoPng(File raw, File png) throws Exception {
        android.graphics.Bitmap b = null;
        try {
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                b = android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(raw), (d, info, s) -> {
                    int big = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
                    d.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE);
                    if (big > 1280) d.setTargetSampleSize((int) Math.ceil(big / 1280.0));
                });
            } else {
                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                android.graphics.BitmapFactory.decodeFile(raw.getPath(), o);
                o.inSampleSize = Math.max(1, (int) Math.ceil(Math.max(o.outWidth, o.outHeight) / 1280.0));
                o.inJustDecodeBounds = false;
                b = android.graphics.BitmapFactory.decodeFile(raw.getPath(), o);
            }
        } catch (java.io.IOException e) {
            FLog.w(TAG, "logo: " + e);
        }
        if (b == null) throw new EditRecipe.Refused("I couldn't read that picture: try a PNG or a JPG.");
        try (java.io.OutputStream o = new FileOutputStream(png)) {
            b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o);
        } finally {
            b.recycle();
        }
    }

    /** PTK-18: find every face in every frame, then blur a window that follows each ({@link FaceBlur}). */
    private static String blurFaces(Context app, java.util.function.Supplier<String> src, MediaFacts f, Map<String, Double> values,
                                    File cache, long t0, File made, @Nullable Listener l) throws Exception {
        int w = FrameMath.even(f.width), h = FrameMath.even(f.height);
        double[] times = frameTimes(src.get());
        List<FaceBlur.Frame> frames = FaceTracker.boxes(app, src.get(), f, times, p -> progress(l, 2 + p * 58 / 100));
        FaceBlur.Plan plan = FaceBlur.plan(frames, w, h);
        if (plan.faces() == 0) throw new EditRecipe.Refused("I couldn't find a face in it to blur.");
        double strength = (values.containsKey("strength") ? values.get("strength") : 80.0) / 100.0;
        File cmds = new File(cache, "blur-" + t0 + ".txt");
        try {
            try (Writer wr = new OutputStreamWriter(new FileOutputStream(cmds), StandardCharsets.UTF_8)) {
                wr.write(FaceBlur.commands(plan, w));
            }
            runPlan(app, EditRecipe.blurFaces(f, SOURCE, made.getPath(), cmds.getPath(), plan, strength), src, f.durationMs, l, 60, 99);
        } finally {
            if (cmds.exists()) cmds.delete();
        }
        int seen = 0;
        for (FaceBlur.Frame x : frames) if (!x.boxes.isEmpty()) seen++;
        int pct = frames.isEmpty() ? 0 : seen * 100 / frames.size();
        // a blur is a promise of privacy: say plainly when some of the clip showed no face to cover
        return pct < 95 ? " (I saw a face in " + pct + "% of it, so watch it through before you share it)" : null;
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
            mayStop(dec.get());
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
            if (!done.await(Math.max(600, f.durationMs / 1000), TimeUnit.SECONDS)) throw new IllegalStateException("finding the silences took too long");
        } finally {
            d.shutdown();
        }
        if (err.get() != null) throw err.get();
        return keep;
    }

    /** Each try in turn; the first that writes the copy wins. */
    private static void runPlan(Context app, EditRecipe.Plan p, java.util.function.Supplier<String> src, long outMs, Listener l,
                                int from, int to) throws Exception {
        runPlan(app, p, src, outMs, l, from, to, null);
    }

    /** @param feed starts the drawn pictures a plan with {@link FramePipe#FRAMES} needs, afresh for each try */
    private static void runPlan(Context app, EditRecipe.Plan p, java.util.function.Supplier<String> src, long outMs, Listener l,
                                int from, int to, @Nullable java.util.function.Supplier<FramePipe> feed) throws Exception {
        String last = null;
        for (List<String> planned : p.tries) {
            List<String> args = new ArrayList<>(planned);
            for (int i = 0; i < args.size(); i++) if (SOURCE.equals(args.get(i))) args.set(i, src.get());
            checkStop();
            FramePipe pipe = feed == null ? null : feed.get();
            if (pipe != null) args.replaceAll(x -> FramePipe.FRAMES.equals(x) ? pipe.path() : x);
            final long started = System.currentTimeMillis();
            final boolean[] full = {false};
            FFmpegSession s = FFmpegSession.create(args.toArray(new String[0]), null, null, stats -> {
                if (stats != null && !full[0] && SpaceCheck.tooFull(EditStackStore.freeBytes(app))) full[0] = true;
                if (stats != null && (stopAsked || full[0])) FFmpegKit.cancel(stats.getSessionId());
                if (stats != null && outMs > 0) {
                    double frac = Math.min(1.0, stats.getTime() / (double) outMs);
                    progress(l, from + (int) Math.round(frac * (to - from)));
                }
            });
            mayStop(s);
            FFmpegKitConfig.ffmpegExecute(s);
            if (stopAsked) Thread.interrupted();         // the pipe closes properly first
            if (pipe != null) pipe.end();
            checkStop();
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
            if (full[0] || SpaceCheck.outOfSpace(all)) throw new EditRecipe.Refused(SpaceCheck.FULL);   // another try would fill it again
            last = all == null ? "" : all.substring(Math.max(0, all.length() - 300));
            FLog.w(TAG, "ffmpeg try failed (" + s.getReturnCode() + "): " + brief(args) + "\n" + last);
        }
        throw new IllegalStateException("FFmpeg could not make it" + (last != null ? ": " + last.trim() : ""));
    }

    /** Nothing is begun on a phone that is full already. */
    private static void checkRoom(Context app) {
        if (SpaceCheck.tooFull(EditStackStore.freeBytes(app))) throw new EditRecipe.Refused(SpaceCheck.FULL);
    }

    /** Worker thread, before this process made any of its own. */
    private static void sweepOnce(Context app) {
        if (swept) return;
        swept = true;
        sweep(new File(app.getCacheDir(), "player-edit"));
    }

    private static void sweep(File dir) {
        File[] old = dir.listFiles();
        if (old == null) return;
        for (File f : old) {
            if (f.isDirectory()) sweep(f);
            if (!f.delete()) FLog.w(TAG, "left over and still there: " + f.getName());
        }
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
