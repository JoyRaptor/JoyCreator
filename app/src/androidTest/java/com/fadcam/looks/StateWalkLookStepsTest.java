package com.fadcam.looks;

import android.graphics.Bitmap;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.compositor.FxLivePreviewController;
import com.fadcam.ui.faditor.compositor.FxPreviewTextureView;
import com.fadcam.ui.faditor.effects.LookTablePass;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.player.FaditorPlayerManager;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.locks.LockSupport;

/**
 * STATE walk (STU-looklag), a proof and RED ON PURPOSE on joy-creator of 12-31: the preview is given a look in two steps, its colour
 * table and then its sliders, and whatever is drawn between them has the one of the new clip and the other of the old one. Seen once in
 * StateWalkLookPlayTest: Vivid's table with Cool's sliders.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkLookStepsTest {
    /** Each look's table, and the vignette that tells its sliders from the others'. */
    private static final String[] TABLE = {"teal_orange", "cool", "punchy", "desaturated"};
    private static final float[] VIGNETTE = {0.25f, 0.1f, 0f, 0.35f};
    private static final long[] AT = {2000, 6000, 10_000, 14_000};
    private static final int PLAYS = 3;

    @Test public void tableAndSlidersOfOneClip() throws Exception {
        try (StateWalkLookHand w = new StateWalkLookHand("walk-look-steps")) {
            w.eachLookChosen("A4000 B4000 A4000 B4000", AT);
            w.step("2-made-slow-between", () -> madeSlow(w));
            w.step("3-left-alone", () -> leftAlone(w));
            w.h.end();
        }
    }

    private static int tableOf(Object look) {
        if (look == null) return -1;
        for (int i = 0; i < TABLE.length; i++) if (TABLE[i].equals(((LookTablePass.Look) look).id())) return i;
        return -1;
    }

    private static int slidersOf(Object grade) {
        if (grade == null) return -1;
        float v = (Float) Look.get(grade, "vignette");
        for (int i = 0; i < VIGNETTE.length; i++) if (Math.abs(VIGNETTE[i] - v) < 0.01f) return i;
        return -1;
    }

    private static String named(int i) { return i < 0 ? "none" : StateWalkLookHand.LOOKS[i]; }

    private static FxPreviewTextureView preview(StateWalkMaskHand h) {
        Object p = Look.get(h.a, "glPreview");
        if (p == null) throw new AssertionError("NOT TRIED: the film does not play in the GL preview");
        return (FxPreviewTextureView) p;
    }

    /** What the preview has drawn last, on the main thread. */
    private static Bitmap drawn(FxPreviewTextureView p) {
        return p.getBitmap(Bitmap.createBitmap(StateWalkMaskHand.W, StateWalkMaskHand.H, Bitmap.Config.ARGB_8888));
    }

    /** From the start to the last clip, and stopped. */
    private static void play(StateWalkLookHand w, Runnable begins, Look.Body ended) throws Exception {
        View button = w.h.a.findViewById(R.id.btn_play_pause);
        FaditorPlayerManager m = (FaditorPlayerManager) Look.get(w.h.a, "playerManager");
        Timeline film = w.e.s.timeline();
        w.h.letGo();
        w.h.playhead(0);
        Look.sleep(2000);
        long[] at = {0};
        begins.run();
        try {
            Look.main(button::performClick);
            long until = SystemClock.uptimeMillis() + 60_000;
            while (at[0] < 14_500 && SystemClock.uptimeMillis() < until) {
                Look.sleep(50);
                Look.main(() -> at[0] = m.getCurrentTimelineMs(film));
            }
        } finally {
            Look.main(() -> { if (m.isPlaying()) button.performClick(); });
            ended.run();
        }
        if (at[0] < 14_500) throw new AssertionError("the film did not come to its last clip, the player is at " + at[0]);
    }

    /**
     * The gap made long. The preview asks its host whether motion blur is on after the table was given and before the sliders are; asked that
     * with the table of one clip and the sliders of another, the host answers late, as a slow phone would, and looks at what the
     * preview draws meanwhile. Nothing else is changed: the order of the calls, the values and the drawing are the app's own.
     */
    private static void madeSlow(StateWalkLookHand w) throws Exception {
        StateWalkMaskHand h = w.h;
        FxPreviewTextureView preview = preview(h);
        Bitmap[] own = new Bitmap[AT.length];
        for (int i = 0; i < AT.length; i++) {
            int k = i;
            h.letGo();
            h.playhead(AT[k]);
            Look.sleep(3000);
            Look.main(() -> own[k] = drawn(preview));
            h.save(own[k], "2-own-" + StateWalkLookHand.LOOKS[k]);
        }
        Object live = Look.get(h.a, "fxLivePreview");
        Field f = FxLivePreviewController.class.getDeclaredField("host");
        f.setAccessible(true);
        Object real = f.get(live);
        List<Object[]> seen = new ArrayList<>();
        boolean[] on = {false}, in = {false};
        Object slow = Proxy.newProxyInstance(FxLivePreviewController.Host.class.getClassLoader(), new Class<?>[]{FxLivePreviewController.Host.class}, (proxy, method, args) -> {
            if (on[0] && !in[0] && method.getName().equals("motionBlurEnabled") && Looper.myLooper() == Looper.getMainLooper()) {
                int t = tableOf(Look.get(preview, "look")), s = slidersOf(Look.get(preview, "grade"));
                if (t != s) {
                    in[0] = true;
                    long from = SystemClock.uptimeMillis();
                    Bitmap first = drawn(preview), b = first;
                    while (SystemClock.uptimeMillis() - from < 3000 && StateWalkLookHand.apart(b, first, StateWalkLookHand.CLEAR) < 1) {
                        SystemClock.sleep(100);
                        b = drawn(preview);
                    }
                    seen.add(new Object[]{t, s, b, SystemClock.uptimeMillis() - from});
                    in[0] = false;
                }
            }
            try {
                return method.invoke(real, args);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        });
        try {
            f.set(live, slow);
            play(w, () -> on[0] = true, () -> Look.main(() -> on[0] = false));
        } finally {
            f.set(live, real);
        }
        List<String> wrong = new ArrayList<>();
        for (int i = 0; i < seen.size(); i++) {
            int t = (Integer) seen.get(i)[0], s = (Integer) seen.get(i)[1];
            Bitmap b = (Bitmap) seen.get(i)[2];
            h.save(b, "2-between-" + i);
            StringBuilder off = new StringBuilder();
            double least = 999;
            for (int k = 0; k < own.length; k++) {
                double d = StateWalkLookHand.apart(b, own[k], StateWalkLookHand.CLEAR);
                least = Math.min(least, d);
                off.append(String.format(Locale.ROOT, " %s %.1f;", StateWalkLookHand.LOOKS[k], d));
            }
            String line = String.format(Locale.ROOT, "%s's table with %s's sliders, drawn %d ms later: of 255 off%s ground %06x, stripe %06x",
                    named(t), named(s), (Long) seen.get(i)[3], off, b.getPixel(10, 140) & 0xffffff, b.getPixel(23, 140) & 0xffffff);
            h.look.info(line);
            if (least > StateWalkLookHand.NEAR) wrong.add("NO LOOK KNOWN: " + line);
        }
        h.look.info("made slow between the two: " + seen.size() + " times, " + wrong.size() + " pictures of no look");
        if (!wrong.isEmpty()) throw new AssertionError(wrong.toString());
    }

    /**
     * Reads the two values the drawing thread reads, as it does, from a thread of its own. The table is read before and after the sliders:
     * the same both times, so the two were there together. Only reads; nothing in the app is held back or called.
     */
    private static final class Watcher extends Thread {
        final Object preview;
        final List<String> spells = new ArrayList<>();
        volatile boolean over;
        volatile Throwable broke;
        long reads, longestNs, allNs, slowestReadNs;
        int changes = -1;

        Watcher(Object preview) { super("walk-look-watcher"); this.preview = preview; }

        @Override public void run() {
            try {
                long since = 0, last = System.nanoTime();
                int t0 = -2, s0 = -2, table = -2;
                while (!over) {
                    Object l = Look.get(preview, "look"), g = Look.get(preview, "grade");
                    if (Look.get(preview, "look") != l) continue;
                    long now = System.nanoTime();
                    slowestReadNs = Math.max(slowestReadNs, now - last);
                    last = now;
                    reads++;
                    int t = tableOf(l), s = slidersOf(g);
                    if (t != table) { changes++; table = t; }
                    if (since != 0 && (t != t0 || s != s0)) { ended(t0, s0, now - since); since = 0; }
                    if (t != s && since == 0) { since = now; t0 = t; s0 = s; }
                    LockSupport.parkNanos(50_000);
                }
                if (since != 0) ended(t0, s0, System.nanoTime() - since);
            } catch (Throwable no) {
                broke = no;
            }
        }

        private void ended(int t, int s, long ns) {
            longestNs = Math.max(longestNs, ns);
            allNs += ns;
            spells.add(String.format(Locale.ROOT, "%s's table with %s's sliders for %.2f ms", named(t), named(s), ns / 1e6));
        }
    }

    /** The film played {@link #PLAYS} times, nothing held back and nothing put between. */
    private static void leftAlone(StateWalkLookHand w) throws Exception {
        List<String> all = new ArrayList<>();
        int changes = 0;
        for (int k = 0; k < PLAYS; k++) {
            Watcher see = new Watcher(preview(w.h));
            play(w, see::start, () -> { see.over = true; see.join(5000); });
            if (see.broke != null) throw new AssertionError("the watcher broke off", see.broke);
            changes += see.changes;
            w.h.look.info(String.format(Locale.ROOT, "play %d: read %d times, at most %.1f ms between two; the table changed %d times; table and sliders of two clips %d times, together %.2f ms, the longest %.2f ms",
                    k + 1, see.reads, see.slowestReadNs / 1e6, see.changes, see.spells.size(), see.allNs / 1e6, see.longestNs / 1e6));
            for (String s : see.spells) { w.h.look.info("play " + (k + 1) + ": " + s); all.add(s); }
        }
        if (changes < 3 * PLAYS) throw new AssertionError("NOT TRIED: the table changed only " + changes + " times in " + PLAYS + " plays over three cuts");
        if (!all.isEmpty()) throw new AssertionError("TWO LOOKS AT ONCE: " + all.size() + " times at " + changes + " changes: " + all);
    }
}
