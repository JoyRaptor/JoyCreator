package com.fadcam.ui.lobby;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.LruCache;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The animations Joybot ships with: what each is called, which mood it belongs to, and its frames.
 *
 * <p>They come from the owner's big sprite sheet, packed by {@code tools/joybot/pack_joybot.py}
 * into {@code assets/joybot/}: one small picture per animation plus {@code acts.json}. A picture is
 * opened only while he plays it and a few are kept, because the whole sheet at once is about 66 MB.</p>
 *
 * <p>This class is the catalogue and the picture cache. Choosing what to play is
 * {@link JoybotDirector}'s job; drawing is {@link JoybotFilm}'s.</p>
 */
public final class JoybotActs {

    private static final String DIR = "joybot/";
    /** Pictures kept open. Nine frames at 240 px are about 2 MB, so this is roughly 12 MB at most. */
    private static final int KEEP = 6;
    /** A way out longer than this plays at double speed: putting things away must not hold up a reply. */
    private static final int LONG_OUT = 3;

    /** One animation. Frame numbers index into its own picture; frame 0 there is the home pose. */
    public static final class Act {
        public final String name, mood, file;
        public final boolean general;
        public final float fps;
        final int cols, rows;
        final int[] in, loop, out;
        /** How its loop plays (acts.json "play"): loop, pingpong, stutter, strokes. */
        @NonNull final JoybotFilm.Style style;
        /** Moods it can also stand in for, moments it serves, words in a job that fit it (acts.json "uses"). */
        @NonNull final String[] moods, moments, words;
        /** Choreography (acts.json "moves"): scale, hop, drift, sparks, flip chance, and whether a play may face the other way. */
        final float scale, hopDp, hopMs, driftDp, driftMs, flipChance;
        final boolean sparks;
        public final boolean mirrorable;
        /** How often it is picked among its mood's animations (acts.json "weight"; 1 = as often as any). */
        final float weight;
        /** Loop positions it may rest on a while (acts.json "rests", given as frames). */
        @Nullable final int[] restsAt;
        /** Its body language (acts.json "moves.body"), or null. */
        @Nullable final String body;

        Act(JSONObject o) throws Exception {
            name = o.getString("name");
            mood = o.getString("mood");
            file = o.getString("file");
            general = o.optBoolean("general", false);
            fps = (float) o.optDouble("fps", 8.0);
            cols = Math.max(1, o.getInt("cols"));
            rows = Math.max(1, o.getInt("rows"));
            in = ints(o.optJSONArray("in"));
            loop = ints(o.optJSONArray("loop"));
            out = ints(o.optJSONArray("out"));
            if (loop.length == 0) throw new IllegalArgumentException("no loop: " + name);
            String play = o.optString("play", "loop");
            style = "stutter".equals(play) ? JoybotFilm.Style.STUTTER : "strokes".equals(play) ? JoybotFilm.Style.STROKES
                    : "pingpong".equals(play) ? JoybotFilm.Style.PINGPONG : JoybotFilm.Style.LOOP;
            JSONObject u = o.optJSONObject("uses");
            moods = strings(u != null ? u.optJSONArray("moods") : null);
            moments = strings(u != null ? u.optJSONArray("moments") : null);
            words = strings(u != null ? u.optJSONArray("words") : null);
            JSONObject mv = o.optJSONObject("moves");
            scale = mv != null ? (float) mv.optDouble("scale", 1.0) : 1f;
            JSONArray hop = mv != null ? mv.optJSONArray("hop") : null;
            hopDp = hop != null && hop.length() == 2 ? (float) hop.optDouble(0, 0) : 0f;
            hopMs = hop != null && hop.length() == 2 ? (float) hop.optDouble(1, 500) : 500f;
            JSONArray drift = mv != null ? mv.optJSONArray("drift") : null;
            driftDp = drift != null && drift.length() == 2 ? (float) drift.optDouble(0, 0) : 0f;
            driftMs = drift != null && drift.length() == 2 ? (float) drift.optDouble(1, 3000) : 3000f;
            flipChance = mv != null ? (float) mv.optDouble("flip", 0) : 0f;
            sparks = mv != null && mv.optBoolean("sparks", false);
            mirrorable = mv != null && "random".equals(mv.optString("mirror", "never"));
            body = mv != null && mv.has("body") ? mv.optString("body", null) : null;
            weight = (float) Math.max(0.0, o.optDouble("weight", 1.0));
            int[] rf = ints(o.optJSONArray("rests"));
            List<Integer> at = new ArrayList<>();
            for (int f : rf) for (int p = 0; p < loop.length; p++) if (loop[p] == f && !at.contains(p)) at.add(p);
            int[] ra = new int[at.size()];
            for (int i = 0; i < ra.length; i++) ra[i] = at.get(i);
            restsAt = ra.length > 0 ? ra : null;
        }

        /** The motion for one play of it ({@code flip}: start this one with a backflip). */
        @NonNull
        JoybotFilm.Moves moves(boolean flip) {
            JoybotFilm.Moves m = new JoybotFilm.Moves();
            m.scale = scale;
            m.hopDp = hopDp;
            m.hopMs = hopMs;
            m.driftDp = driftDp;
            m.driftMs = driftMs;
            m.sparks = sparks;
            m.flip = flip;
            return m;
        }

        /** True when it may stand in for {@code m}: its own mood or one of its "uses" moods. */
        boolean suits(@NonNull String m) {
            if (mood.equals(m)) return true;
            for (String x : moods) if (x.equals(m)) return true;
            return false;
        }

        boolean serves(@NonNull String moment) {
            for (String x : moments) if (x.equals(moment)) return true;
            return false;
        }

        public int cols() { return cols; }
        public int rows() { return rows; }

        /** How many cells of its picture it uses (the highest frame number it plays, plus one). */
        public int frames() {
            int m = 0;
            for (int[] part : new int[][]{in, loop, out}) for (int i : part) m = Math.max(m, i);
            return Math.min(cols * rows, m + 1);
        }
    }

    public interface Ready { void onReady(@Nullable Bitmap picture); }

    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    @Nullable private static JoybotActs instance;
    private static boolean tried;

    private final Context app;
    private final List<Act> acts = new ArrayList<>();
    @Nullable private final RectF focus;
    /** Seconds of idleness → the animation he drifts into (reading, then sleeping). */
    private final List<long[]> idleAt = new ArrayList<>();
    private final List<String> idleWhat = new ArrayList<>();
    private final LruCache<String, Bitmap> open = new LruCache<>(KEEP);

    private JoybotActs(Context app, JSONObject doc) throws Exception {
        this.app = app;
        JSONArray f = doc.optJSONArray("focus");
        focus = f != null && f.length() == 4
                ? new RectF((float) f.getDouble(0), (float) f.getDouble(1), (float) f.getDouble(2), (float) f.getDouble(3))
                : null;
        JSONArray a = doc.getJSONArray("acts");
        for (int i = 0; i < a.length(); i++) {
            try { acts.add(new Act(a.getJSONObject(i))); } catch (Exception ignored) { /* one bad entry never costs the rest */ }
        }
        JSONObject idle = doc.optJSONObject("idleAfterSeconds");
        if (idle != null) {
            java.util.Iterator<String> k = idle.keys();
            while (k.hasNext()) {
                String key = k.next();
                try {
                    long s = Long.parseLong(key);
                    String what = idle.getString(key);
                    if (named(what) == null) continue;
                    int at = 0;
                    while (at < idleAt.size() && idleAt.get(at)[0] < s) at++;
                    idleAt.add(at, new long[]{s});
                    idleWhat.add(at, what);
                } catch (Exception ignored) { /* skip */ }
            }
        }
    }

    /** His animations, or null when he keeps his stills: the look picked for him is the line drawing, or the app has none. */
    @WorkerThread
    @Nullable
    public static JoybotActs get(@NonNull Context c) {
        return cc.joycreator.joybot.JoybotLook.now(c) == cc.joycreator.joybot.JoybotLook.DRAWN ? null : shipped(c);
    }

    /** The shipped animations whatever his look, or null when the app has none. Blocking the first time. */
    @WorkerThread
    @Nullable
    public static synchronized JoybotActs shipped(@NonNull Context c) {
        if (tried) return instance;
        tried = true;
        try {
            Context app = c.getApplicationContext();
            JSONObject doc = new JSONObject(new String(read(app, DIR + "acts.json"), StandardCharsets.UTF_8));
            JoybotActs a = new JoybotActs(app, doc);
            if (!a.acts.isEmpty()) instance = a;
        } catch (Exception | OutOfMemoryError ignored) {
            // No animations in this build: Joybot keeps his stills. Never an error on screen.
        }
        return instance;
    }

    /** His body inside a cell, as fractions (left, top, right, bottom), or null when not given. */
    @Nullable
    public RectF focus() { return focus != null ? new RectF(focus) : null; }

    @Nullable
    public Act named(@NonNull String name) {
        for (Act a : acts) if (a.name.equals(name)) return a;
        return null;
    }

    /** Every animation he may choose by himself for this mood (its own, or one it also stands in for). */
    @NonNull
    public List<Act> generalFor(@NonNull String mood) {
        List<Act> out = new ArrayList<>();
        for (Act a : acts) if (a.general && a.suits(mood)) out.add(a);
        return out;
    }

    /**
     * An animation for a moment (greet, on-it, thanks, done, you-did-it, cheer, present, tip, point-left, point-right,
     * point-down), never {@code notThis} when another fits; null when none serves it.
     */
    @Nullable
    public Act forMoment(@NonNull String moment, @Nullable String notThis, @NonNull java.util.Random dice) {
        List<Act> pool = new ArrayList<>();
        for (Act a : acts) if (a.serves(moment)) pool.add(a);
        if (pool.isEmpty()) return null;
        if (pool.size() > 1 && notThis != null) {
            for (int i = pool.size() - 1; i >= 0; i--) if (pool.get(i).name.equals(notThis)) pool.remove(i);
        }
        return pool.get(dice.nextInt(pool.size()));
    }

    int idleSteps() { return idleAt.size(); }
    long idleSeconds(int step) { return idleAt.get(step)[0]; }
    @NonNull String idleAct(int step) { return idleWhat.get(step); }

    /**
     * The animation that fits a job described in words ("Trimming the clip", "Deleting 3 clips"),
     * or null when nothing specific fits and he should pick a general one.
     */
    @Nullable
    public Act forTask(@Nullable String task) {
        if (task == null) return null;
        // A tool by name first: every tool he can run has its own animation (JoybotCues, owner 12-04).
        String cue = JoybotCues.forTask(task);
        if (cue != null && named(cue) != null) { lastTask = named(cue); return lastTask; }
        String t = " " + task.toLowerCase(Locale.US) + " ";
        // The words each animation fits come from acts.json "uses" (owner, 11-15: one animation, many uses); several
        // can fit one job, so he picks one of them, not the one he played last.
        List<Act> fit = new ArrayList<>();
        for (Act a : acts) {
            for (String w : a.words) {
                if (!w.isEmpty() && t.contains(w)) { fit.add(a); break; }
            }
        }
        if (!fit.isEmpty()) {
            if (fit.size() > 1 && lastTask != null) {
                for (int i = fit.size() - 1; i >= 0; i--) if (fit.get(i) == lastTask) fit.remove(i);
            }
            lastTask = fit.get(taskDice.nextInt(fit.size()));
            return lastTask;
        }
        // An older pack without "uses": the table this used before.
        String[][] table = {
                {"discarding-clip", "delet", "remov", "discard", "trash", "clear"},
                {"cutting-film", "trim", "split", "cut", "shorten"},
                {"joining-film", "join", "merg", "stitch", "combin"},
                {"transcribing-audio", "transcrib", "caption", "subtitle", "speech"},
                {"reading-transcript", "transcript"},
                {"color-grading", "grade", "lut", "look"},
                {"adjusting-colors", "colour", "color", "bright", "contrast", "saturat"},
                {"arranging-clips", "arrang", "reorder", "order", "move", "slide"},
                {"comparing-videos", "compar"},
                {"choosing-video", "choos", "pick"},
                {"inspecting-video", "check", "scan", "analy", "detect"},
                {"inspecting-files", "file", "import", "librar"},
        };
        for (String[] row : table) {
            for (int i = 1; i < row.length; i++) {
                if (t.contains(row[i])) {
                    Act a = named(row[0]);
                    if (a != null) return a;
                }
            }
        }
        return null;
    }

    /** The picture if it is already open, else null (ask {@link #open}). Main thread. */
    @Nullable
    public Bitmap opened(@NonNull Act a) {
        Bitmap b = open.get(a.file);
        return b != null && !b.isRecycled() ? b : null;
    }

    /**
     * Open an animation's picture on the calling worker thread, now, and keep it open for {@link #opened}; null when it
     * cannot be read. For a caller with its own worker that must not queue behind the animations {@link #open} is
     * already reading (a pop-up's flight opens his flight pictures while the pop-up's own act is opening, 12-04).
     */
    @androidx.annotation.WorkerThread
    @Nullable
    public Bitmap openNow(@NonNull Act a) {
        Bitmap b = open.get(a.file);
        if (b != null && !b.isRecycled()) return b;
        try {
            byte[] bytes = read(app, DIR + a.file);
            b = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
        if (b != null) open.put(a.file, b);
        return b;
    }

    /** Open an animation's picture off the main thread; {@code then} runs on the caller's view thread via {@code post}. */
    public void open(@NonNull Act a, @NonNull android.view.View poster, @NonNull Ready then) {
        IO.execute(() -> {
            Bitmap b = null;
            try {
                byte[] bytes = read(app, DIR + a.file);
                b = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            } catch (Exception | OutOfMemoryError ignored) {
                // Falls back to the stills.
            }
            final Bitmap got = b;
            poster.post(() -> {
                if (got != null) open.put(a.file, got);
                then.onReady(got);
            });
        });
    }

    @Nullable private Act lastTask;
    private final java.util.Random taskDice = new java.util.Random();

    @NonNull
    private static String[] strings(@Nullable JSONArray a) {
        if (a == null) return new String[0];
        String[] out = new String[a.length()];
        for (int i = 0; i < out.length; i++) out[i] = a.optString(i, "").toLowerCase(Locale.US);
        return out;
    }

    /** The way in, then the loop. */
    @NonNull
    public JoybotFilm film(@NonNull Act a, @NonNull Bitmap picture) { return film(a, picture, false, false); }

    @NonNull
    JoybotFilm film(@NonNull Act a, @NonNull Bitmap picture, boolean mirror, boolean flip) {
        Rect[] r = new Rect[a.in.length + a.loop.length];
        for (int i = 0; i < a.in.length; i++) r[i] = cell(a, picture, a.in[i]);
        for (int i = 0; i < a.loop.length; i++) r[a.in.length + i] = cell(a, picture, a.loop[i]);
        JoybotFilm f = new JoybotFilm(picture, r, null, a.fps, true).withIntro(a.in.length).asActor(focus).withStyle(a.style)
                .withMoves(a.moves(flip), mirror).withRests(a.restsAt).withBody(a.body).tagged(a.name);
        if (NOTES.equals(a.name)) {
            // His pencil follows your keys (owner, 12-04): writing cells there and back, the pad ready, the pencil up.
            int[] write = new int[NOTES_WRITE.length];
            for (int i = 0; i < write.length; i++) write[i] = loopIndex(a, NOTES_WRITE[i]);
            int ready = loopIndex(a, NOTES_READY), look = loopIndex(a, NOTES_LOOK);
            boolean ok = ready >= 0 && look >= 0;
            for (int w : write) ok &= w >= 0;
            if (ok) f.withKeys(write, ready, look);
        }
        return f;
    }

    /** The notepad animation, whose pencil follows your typing. Cells: writing 4-7, pad ready 3, pencil up 8. */
    static final String NOTES = "taking-notes";
    static final int[] NOTES_WRITE = {4, 5, 6, 7, 6, 5};
    static final int NOTES_READY = 3, NOTES_LOOK = 8;

    /** Where cell {@code c} sits in {@link #film}'s frames (in, then loop), or -1 when the loop does not use it. */
    private static int loopIndex(@NonNull Act a, int c) {
        for (int i = 0; i < a.loop.length; i++) if (a.loop[i] == c) return a.in.length + i;
        return -1;
    }

    /**
     * Every cell of an animation, none playing by itself: a frame is chosen with {@link JoybotFilm#scrubTo} (frame i
     * is cell i). For his tumble, which picks drawings by how fast he turns.
     */
    @NonNull
    JoybotFilm cellsFilm(@NonNull Act a, @NonNull Bitmap picture) {
        int n = Math.max(1, a.frames());
        Rect[] r = new Rect[n];
        for (int i = 0; i < n; i++) r[i] = cell(a, picture, i);
        JoybotFilm f = new JoybotFilm(picture, r, null, a.fps, false).asActor(focus).tagged(a.name);
        f.scrubTo(0, false);
        return f;
    }

    /** The whole animation once through (in, loop, out), for an entrance or a flourish before something else. */
    @NonNull
    JoybotFilm onceFilm(@NonNull Act a, @NonNull Bitmap picture) { return onceFilm(a, picture, false, false); }

    @NonNull
    JoybotFilm onceFilm(@NonNull Act a, @NonNull Bitmap picture, boolean mirror, boolean flip) {
        return onceFilm(a, picture, mirror, flip, false);
    }

    /**
     * {@code lively}: played because he was tapped, so he moves around while he does it (owner, 11-15: "one of many
     * different actions, and he moves around while doing it"): a drift side to side and a little hop, if it has none.
     */
    @NonNull
    JoybotFilm onceFilm(@NonNull Act a, @NonNull Bitmap picture, boolean mirror, boolean flip, boolean lively) {
        Rect[] r = new Rect[a.in.length + a.loop.length + a.out.length];
        int k = 0;
        for (int i : a.in) r[k++] = cell(a, picture, i);
        for (int i : a.loop) r[k++] = cell(a, picture, i);
        for (int i : a.out) r[k++] = cell(a, picture, i);
        JoybotFilm.Moves m = a.moves(flip);
        if (lively) {
            if (m.driftDp <= 0f) { m.driftDp = 10f + taskDice.nextInt(9); m.driftMs = 1500f + taskDice.nextInt(900); }
            if (m.hopDp <= 0f && taskDice.nextBoolean()) { m.hopDp = 4f + taskDice.nextInt(5); m.hopMs = 460f + taskDice.nextInt(200); }
        }
        return new JoybotFilm(picture, r, null, a.fps, false).asActor(focus).withMoves(m, mirror).withBody(a.body);
    }

    /**
     * A pose built from the frames we have (owner, 11-15: "beg, built from the frames we have"): chosen frames of an
     * animation, each held {@code holds[i]} ticks, played once, drawn at the animation's own size.
     */
    @NonNull
    JoybotFilm framesFilm(@NonNull Act a, @NonNull Bitmap picture, @NonNull int[] frames, @Nullable int[] holds) {
        Rect[] r = new Rect[frames.length];
        for (int i = 0; i < frames.length; i++) r[i] = cell(a, picture, frames[i]);
        JoybotFilm.Moves m = new JoybotFilm.Moves();
        m.scale = a.scale;
        return new JoybotFilm(picture, r, holds, a.fps, false).asActor(focus).withMoves(m, false).withBody(a.body);
    }

    /** One of his idle acts (job 22): frames and holds from {@link JoybotIdles.Idle}, with its own body motion on top. */
    @NonNull
    JoybotFilm idleFilm(@NonNull Act a, @NonNull Bitmap picture, @NonNull JoybotIdles.Idle i, boolean mirror) {
        Rect[] r = new Rect[i.frames.length];
        for (int k = 0; k < r.length; k++) r[k] = cell(a, picture, i.frames[k]);
        JoybotFilm.Moves m = new JoybotFilm.Moves();
        m.scale = a.scale * i.scale;
        m.hopDp = i.hopDp; m.hopMs = i.hopMs; m.driftDp = i.driftDp; m.driftMs = i.driftMs; m.sparks = i.sparks;
        return new JoybotFilm(picture, r, i.holds, a.fps, false).asActor(focus).withMoves(m, mirror).withBody(i.body)
                .tagged(a.name);
    }

    /** The way out (played once), or null when this animation has none. */
    @Nullable
    JoybotFilm outFilm(@NonNull Act a, @NonNull Bitmap picture) { return outFilm(a, picture, false); }

    @Nullable
    JoybotFilm outFilm(@NonNull Act a, @NonNull Bitmap picture, boolean mirror) {
        if (a.out.length == 0) return null;
        Rect[] r = new Rect[a.out.length];
        for (int i = 0; i < r.length; i++) r[i] = cell(a, picture, a.out[i]);
        float fps = a.out.length > LONG_OUT ? a.fps * 2f : a.fps;
        return new JoybotFilm(picture, r, null, fps, false).asActor(focus).withMoves(a.moves(false), mirror).withBody(a.body);
    }

    private static Rect cell(Act a, Bitmap picture, int i) {
        int cw = picture.getWidth() / a.cols, ch = picture.getHeight() / a.rows;
        int n = a.cols * a.rows;
        int k = Math.max(0, Math.min(i, n - 1));
        int x = (k % a.cols) * cw, y = (k / a.cols) * ch;
        return new Rect(x, y, x + cw, y + ch);
    }

    private static int[] ints(@Nullable JSONArray a) throws Exception {
        if (a == null) return new int[0];
        int[] out = new int[a.length()];
        for (int i = 0; i < out.length; i++) out[i] = a.getInt(i);
        return out;
    }

    private static byte[] read(Context app, String path) throws Exception {
        try (InputStream in = app.getAssets().open(path)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }
}
