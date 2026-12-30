package com.fadcam.ui.lobby.arrival;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.util.Log;
import android.view.Choreographer;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.dialogkit.DialogJoybot;
import com.fadcam.ui.lobby.JoybotActs;
import com.fadcam.ui.lobby.JoybotArrival;
import com.fadcam.ui.lobby.JoybotView;
import com.fadcam.ui.lobby.RingHeat;
import com.fadcam.ui.lobby.arrival.stage.StageView;

import java.io.InputStream;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Joybot's flight out of his button into a pop-up's seat (UI-DIALOGS, big asks: delete, warnings, errors, export and
 * progress). The spec: "He starts small at his button, grows to about 300% toward the camera with trails and a whoosh,
 * then lands in his seat" ({@code tasks/jobs/UI-DIALOGS_joybot_dialogs.md}).
 *
 * <p>The chat's arrival, reused whole: one of the owner's seven paths stretched from the button to the seat
 * ({@link Flight}), his tumble out of the button, rocket, plop or skim, and the double-bounce landing, drawn on the GL
 * stage with its light trail, plasma rings, sparks and landing flash ({@link StageView}). For a pop-up he also swells
 * toward us mid-flight on every path, not only the looping ones ({@link Flight#withSwell}), and it is the shorter show,
 * because the card is already up and waiting for an answer. No drawer, no title, no heat haze. The whoosh is the light
 * trail's streak: the app makes no sounds.</p>
 *
 * <p>The pop-up's own Joybot (the real {@link JoybotView}, already in his seat) is hidden until the stage's last
 * picture of him, then shows exactly where the flight ends and starts his act from its beginning, as the chat's Joybot
 * takes over from its arrival. When his pictures are slow to open, or the stage cannot draw, he simply appears in his
 * seat: never an error on screen.</p>
 *
 * <p>Registered once at start-up ({@link #install}). Declines, so the kit pops him instead, when the pop-up is not on
 * screen or his button is right beside his seat (there would be no flight to see).</p>
 */
public final class DialogFlight implements DialogJoybot.Flight {

    /** His log (adb logcat -s JoybotLife): every flight, with its path, approach and length. */
    private static final String LIFE = "JoybotLife";
    /**
     * The longest the flight waits for his pictures. The card is already up, so he may come a beat after it; the first
     * pop-up after the app starts opens three pictures (on the cloud emulator 260 ms was not enough, run 47410895505).
     */
    private static final long SPRITE_WAIT_MS = 700L;
    /** His entrance when the flight cannot be shown: the kit's pop (to 118% and back), but on the frame clock. */
    private static final long POP_MS = 500L;
    /** He swells toward us by at least this share of {@link Flight#DEPTH} mid-flight: about 2.9 times his seat size. */
    static final float SWELL = .75f;
    /** A path he cannot grow to this size on (the dive and skim runs low) gives way to the next. */
    static final float LEAST_SWELL = 2.2f;
    /** Closer than this (dp) and there is no flight to see: the kit pops him. */
    static final float MIN_TRIP_DP = 80f;
    /** His body inside a cell, until acts.json is read (the same numbers as the chat's). */
    private static final RectF DEFAULT_FOCUS = new RectF(.2667f, .1625f, .6833f, .9167f);
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();

    private final Random dice = new Random();
    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());

    private DialogFlight() {}

    /** Joybot flies out of his button into every big pop-up from now on. Call once, at start-up. */
    public static void install() { DialogJoybot.setFlight(new DialogFlight()); }

    // ── his flight pictures, opened ahead of time ──────────────────────────────────────────────────────────────────
    // On the cloud emulator (runs 47410895505, 47415507801) the flight often waited out its 700 ms: the pop-up's own act
    // was being opened on JoybotActs' one worker, and his flight pictures queued behind it. Now they open on this class's
    // own worker, and as soon as a room puts his button up (JoybotOpen.markButton), so the first big pop-up has them.
    // Kept softly: the system may take them back when memory is short, and the next room or flight opens them again.

    /** Everything a flight draws him with. */
    private static final class Pictures {
        @Nullable Bitmap idle, spin, hi;
        int idleCols = 8, idleRows = 2, spinCols = 8, spinRows = 2, spinCount = 10;
        @NonNull RectF focus = DEFAULT_FOCUS;
        @NonNull List<float[]> paths = java.util.Collections.emptyList();
    }

    @Nullable private static volatile java.lang.ref.SoftReference<Pictures> kept;
    private static boolean warming;

    @Nullable
    private static Pictures kept() {
        java.lang.ref.SoftReference<Pictures> r = kept;
        Pictures p = r != null ? r.get() : null;
        if (p == null || p.idle == null || p.idle.isRecycled() || (p.spin != null && p.spin.isRecycled())
                || (p.hi != null && p.hi.isRecycled())) return null;
        return p;
    }

    /** Open them now, on this thread (a worker); the kept ones if they are still there. */
    @androidx.annotation.WorkerThread
    @NonNull
    private static Pictures load(@NonNull Context app, @NonNull String why) {
        Pictures k = kept();
        if (k != null) return k;
        long t = SystemClock.uptimeMillis();
        Pictures p = new Pictures();
        p.paths = FlightPaths.get(app);
        // his home pose at 480 px: he swells to about three times his size on the way (as the chat's arrival)
        try (InputStream in = app.getAssets().open("joybot/hi/home.webp")) {
            p.hi = BitmapFactory.decodeStream(in);
        } catch (java.io.IOException | RuntimeException | OutOfMemoryError ignored) { /* the 240 px home will do */ }
        JoybotActs acts = JoybotActs.get(app);
        JoybotActs.Act ia = acts != null ? acts.named("idle") : null;
        if (acts == null || ia == null) {
            Log.i(LIFE, "flight pictures: no acts to open");
            return p;
        }
        RectF f = acts.focus();
        if (f != null) p.focus = f;
        p.idleCols = ia.cols();
        p.idleRows = ia.rows();
        p.idle = acts.openNow(ia);
        JoybotActs.Act sa = acts.named("spin");
        if (sa != null) {
            p.spinCols = sa.cols();
            p.spinRows = sa.rows();
            p.spinCount = sa.frames();
            p.spin = acts.openNow(sa);
        }
        if (p.idle != null) kept = new java.lang.ref.SoftReference<>(p);
        Log.i(LIFE, "flight pictures opened " + why + " in " + (SystemClock.uptimeMillis() - t) + " ms"
                + (p.idle == null ? " (no idle picture)" : ""));
        return p;
    }

    /** Open his flight pictures ahead of the first big pop-up: a room has put his button up. Main thread. */
    static void warm(@NonNull Context c) {
        if (warming || kept() != null) return;
        warming = true;
        final Context app = c.getApplicationContext();
        IO.execute(() -> {
            load(app, "ahead (his button is up)");
            MAIN.post(() -> warming = false);
        });
    }

    @Override
    public boolean fly(@NonNull JoybotView bot, @NonNull Rect from, @NonNull Rect seat, @NonNull Runnable landed) {
        View root = bot.getRootView();
        if (!(root instanceof ViewGroup) || !bot.isAttachedToWindow() || bot.getWidth() < 2 || bot.getHeight() < 2) return false;
        // His seat from his own view, whole: {@code seat} is its visible part, cut where he hangs past the screen's edge
        // (95 of his 104 dp on the cloud emulator's phone), which would land the flight beside his view's centre.
        int[] at = new int[2];
        bot.getLocationInWindow(at);
        Rect whole = new Rect(at[0], at[1], at[0] + bot.getWidth(), at[1] + bot.getHeight());
        float d = bot.getResources().getDisplayMetrics().density;
        if (Math.hypot(from.exactCenterX() - whole.exactCenterX(), from.exactCenterY() - whole.exactCenterY()) < MIN_TRIP_DP * d) {
            return false;
        }
        // His line drawing has no pictures to fly with: he is simply there.
        if (cc.joycreator.joybot.JoybotLook.now(bot.getContext()) == cc.joycreator.joybot.JoybotLook.DRAWN) return false;
        new Trip(bot, (ViewGroup) root, new Rect(from), whole, landed, dice).start();
        return true;
    }

    /** One flight, from asking for his pictures to handing over to the pop-up's own Joybot. */
    private static final class Trip {
        private final JoybotView bot;
        private final ViewGroup root;
        private final Rect from, seat;
        private final Runnable landed;
        private final Random dice;
        private final Context app;
        private final float d;

        @Nullable private Pictures pics;
        private boolean begun, handed;
        private long asked, waitUntil, t0;
        @Nullable private Flight flight;
        @Nullable private StageView gl;

        Trip(@NonNull JoybotView bot, @NonNull ViewGroup root, @NonNull Rect from, @NonNull Rect seat,
             @NonNull Runnable landed, @NonNull Random dice) {
            this.bot = bot;
            this.root = root;
            this.from = from;
            this.seat = seat;
            this.landed = landed;
            this.dice = dice;
            this.app = bot.getContext().getApplicationContext();
            this.d = bot.getResources().getDisplayMetrics().density;
        }

        void start() {
            bot.setVisibility(View.INVISIBLE);                  // in his seat already; seen once he lands there
            asked = SystemClock.uptimeMillis();
            waitUntil = asked + SPRITE_WAIT_MS;
            Pictures k = kept();
            if (k != null) {
                pics = k;                                       // opened ahead (a room's button, or the last flight)
            } else {
                IO.execute(() -> {
                    Pictures p = load(app, "for a pop-up");
                    MAIN.post(() -> pics = p);
                });
            }
            Choreographer.getInstance().postFrameCallback(n -> tryBegin());
        }

        private void tryBegin() {
            if (begun) return;
            if (!bot.isAttachedToWindow()) { begun = true; return; }       // the pop-up closed while his pictures opened
            if (pics == null && SystemClock.uptimeMillis() < waitUntil) { bot.postDelayed(this::tryBegin, 16L); return; }
            begin();
        }

        private void begin() {
            begun = true;
            Pictures p = pics;
            Bitmap still = p != null ? p.idle : null;
            long waited = SystemClock.uptimeMillis() - asked;
            if (still == null) {
                Log.i(LIFE, "flight into a pop-up: no pictures after " + waited + " ms, he pops in instead");
                handOff(false);
                return;
            }
            // Window coordinates throughout: the stage covers the pop-up's whole window, as his button's rect and his
            // seat's are given in their windows' coordinates (the pop-up fills the screen like the room under it).
            float bx = from.exactCenterX() / d, by = from.exactCenterY() / d;
            float ex = seat.exactCenterX() / d, ey = seat.exactCenterY() / d;   // his body centre sits at his view's centre
            float actorDp = seat.width() / d;
            float cellW = still.getWidth() / (float) p.idleCols, cellH = still.getHeight() / (float) p.idleRows;
            float pegUp = Show.pegUp(cellW, cellH, p.focus, actorDp);
            List<float[]> ps = p.paths;
            // the owner's paths in turn, as the chat's arrival takes them, skipping any he could not grow on
            int path = ps.isEmpty() ? 0 : JoybotArrival.nextPath(app, ps.size(), dice);
            int approach = JoybotArrival.nextApproach(app, Flight.Approach.values().length, dice);
            Flight f = Flight.popUp(bx, by, ex, ey, pegUp, ps, path, approach, SWELL, LEAST_SWELL);
            flight = f;
            Reveal r = new Reveal(JoybotArrival.Reveal.BUTTON, JoybotArrival.Title.DRAWER, f.quick, bx, by,
                    new RectF(ex, ey, ex, ey), f);                       // no drawer: the reveal only times the show
            t0 = System.nanoTime();
            Log.i(LIFE, "flight into a pop-up: " + (f.quick ? "hop" : "path " + f.pathIndex()) + ", " + f.approach
                    + ", " + f.dur + " ms, swells to " + Math.round(f.peakDepth() * 100f) + "%, " + Math.round(actorDp)
                    + " dp, rings " + (RingHeat.hot(app) ? "red-hot" : "faint") + ", pictures in " + waited + " ms"
                    + (p.spin == null ? " (no tumble picture)" : ""));
            try {
                Bitmap home = p.hi != null ? p.hi : still;
                int hc = p.hi != null ? 1 : p.idleCols, hr = p.hi != null ? 1 : p.idleRows;
                Show show = new Show(f, r, d, t0, home, hc, hr, p.spin, p.spinCols, p.spinRows, p.spinCount, p.focus, actorDp);
                show.ringsHot = RingHeat.hot(app);
                StageView v = new StageView(bot.getContext());
                root.addView(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                gl = v;
                v.play(show, this::stageDone);
            } catch (RuntimeException | OutOfMemoryError e) {
                Log.w(LIFE, "flight into a pop-up: no stage this time", e);
                gl = null;
                handOff(false);
                return;
            }
            Choreographer.getInstance().postFrameCallback(tick);
        }

        /** Hands over on the frame the stage stops drawing him (its settle), so he is never twice or nowhere. */
        private final Choreographer.FrameCallback tick = new Choreographer.FrameCallback() {
            @Override
            public void doFrame(long nanos) {
                Flight f = flight;
                if (handed || f == null || !bot.isAttachedToWindow()) return;
                if ((nanos - t0) / 1_000_000L >= f.tSettle()) { handOff(true); return; }
                Choreographer.getInstance().postFrameCallback(this);
            }
        };

        private void handOff(boolean flew) {
            if (handed) return;
            handed = true;
            if (!bot.isAttachedToWindow()) return;
            bot.setVisibility(View.VISIBLE);
            bot.setCalmThruster(true);                          // his resting rings, as on the chat's seat
            if (flew) {
                bot.replayFilm();                               // his act begins as he lands, not part-way through
                landed.run();
            } else {
                popIn();                                        // never just there: an entrance whatever went wrong
            }
        }

        /**
         * The kit's pop (from nothing to 118% to his size), on the frame clock rather than a system animator, so he still
         * makes his entrance with the phone's animations off (he always animates: owner, 11-14).
         */
        private void popIn() {
            bot.setPivotX(bot.getWidth() / 2f);
            bot.setPivotY(bot.getHeight() / 2f);
            bot.setScaleX(0f);
            bot.setScaleY(0f);
            final long start = System.nanoTime();
            Choreographer.getInstance().postFrameCallback(new Choreographer.FrameCallback() {
                @Override
                public void doFrame(long nanos) {
                    float u = Math.max(0f, (nanos - start) / 1_000_000f / POP_MS);
                    float s = u >= 1f ? 1f : u < .6f ? 1.18f * Flight.easeOut(u / .6f) : 1.18f - .18f * Flight.smooth((u - .6f) / .4f);
                    bot.setScaleX(s);
                    bot.setScaleY(s);
                    if (u < 1f && bot.isAttachedToWindow()) Choreographer.getInstance().postFrameCallback(this);
                    else { bot.setScaleX(1f); bot.setScaleY(1f); landed.run(); }
                }
            });
        }

        /** The stage has shown everything (or could not): it goes, and he is in his seat whatever happened. */
        private void stageDone(boolean drew) {
            StageView v = gl;
            gl = null;
            if (v != null && v.getParent() == root) root.removeView(v);
            if (!handed) {
                if (!drew) Log.i(LIFE, "flight into a pop-up: the stage could not draw, he pops in instead");
                handOff(false);
            }
        }
    }
}
