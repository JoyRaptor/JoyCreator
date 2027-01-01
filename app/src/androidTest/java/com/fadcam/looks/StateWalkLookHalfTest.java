package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.compositor.FxLivePreviewController;
import com.fadcam.ui.faditor.compositor.FxPreviewTextureView;
import com.fadcam.ui.faditor.effects.LookTablePass;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.player.FaditorPlayerManager;
import com.google.android.material.slider.Slider;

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
 * STATE walk (STU-lookhalf): a look is its colour table and its sliders, and the preview never draws the one of a clip with the other of
 * the clip before. Until 01-01 the table was handed over first and the sliders, which are effect cards, last: what was drawn in between
 * had Vivid's table under Cool's sliders (StateWalkLookPlayTest, run 53061469325). And what must stay: no look is kept where a clip has
 * none, and a slider shows while the finger pulls it.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkLookHalfTest {
    private static final long[] AT = {2000, 6000, 10_000, 14_000};
    private static final int PLAYS = 3;
    private FxPreviewTextureView preview;

    @Test public void neverHalfALook() throws Exception {
        try (StateWalkLookHand w = new StateWalkLookHand("walk-look-half")) {
            Bitmap[][] looks = w.eachLookChosen("A4000 B4000 A4000 B4000", AT);
            preview = (FxPreviewTextureView) Look.get(w.h.a, "glPreview");
            w.step("2-made-slow", () -> madeSlow(w));
            w.step("3-left-alone", () -> leftAlone(w));
            w.step("4-a-slider-under-the-finger", () -> underTheFinger(w));
            w.step("5-no-look-is-kept", () -> noneKept(w, looks));
            w.h.end();
        }
    }

    /** What the preview has drawn last, on the main thread. */
    private Bitmap drawn() { return preview.getBitmap(Bitmap.createBitmap(StateWalkMaskHand.W, StateWalkMaskHand.H, Bitmap.Config.ARGB_8888)); }

    private Bitmap drawnNow() {
        Bitmap[] b = {null};
        Look.main(() -> b[0] = drawn());
        return b[0];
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

    /** One moment of a cut in which the host answers late, and what was drawn while it did. */
    private record Held(String clip, String where, Bitmap first, Bitmap last, long ms, boolean moved) {}

    /**
     * The hand-over made long. At each cut the preview's host answers late twice: where sync begins ({@code motionBlurEnabled}) and in its
     * middle ({@code spinePoseAt}), as a slow phone would. The film goes on meanwhile, and every picture drawn is one of the four looks.
     * Nothing else is changed: the calls, their order, the values and the drawing are the app's own.
     */
    private void madeSlow(StateWalkLookHand w) throws Exception {
        StateWalkMaskHand h = w.h;
        Bitmap[] own = new Bitmap[AT.length];
        for (int i = 0; i < AT.length; i++) {
            h.letGo();
            h.playhead(AT[i]);
            Look.sleep(3000);
            own[i] = drawnNow();
            h.save(own[i], "2-own-" + StateWalkLookHand.LOOKS[i]);
        }
        Object live = Look.get(h.a, "fxLivePreview");
        Field f = FxLivePreviewController.class.getDeclaredField("host");
        f.setAccessible(true);
        FxLivePreviewController.Host real = (FxLivePreviewController.Host) f.get(live);
        List<Held> held = new ArrayList<>();
        boolean[] on = {false}, in = {false};
        String[] clip = {null, null};   // the clip each of the two places was last held at
        Object slow = Proxy.newProxyInstance(FxLivePreviewController.Host.class.getClassLoader(), new Class<?>[]{FxLivePreviewController.Host.class}, (proxy, method, args) -> {
            int place = method.getName().equals("motionBlurEnabled") ? 0 : method.getName().equals("spinePoseAt") ? 1 : -1;
            if (on[0] && !in[0] && place >= 0 && Looper.myLooper() == Looper.getMainLooper()) {
                Clip under = real.clipAtPlayhead();
                String id = under == null ? "" : under.getId();
                if (clip[place] == null) clip[place] = id;      // the first clip: no cut yet
                if (!id.equals(clip[place])) {
                    clip[place] = id;
                    in[0] = true;
                    long from = SystemClock.uptimeMillis();
                    Bitmap first = drawn(), b = first;
                    boolean moved = false;
                    while (SystemClock.uptimeMillis() - from < 1500) {
                        SystemClock.sleep(100);
                        b = drawn();
                        moved |= StateWalkLookHand.apart(b, first, 0) > 0.1;
                        if (StateWalkLookHand.apart(b, first, StateWalkLookHand.CLEAR) >= 1) break;   // another colour: that one is looked at
                    }
                    held.add(new Held(id, place == 0 ? "where sync begins" : "in its middle", first, b, SystemClock.uptimeMillis() - from, moved));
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
        int moved = 0;
        for (int i = 0; i < held.size(); i++) {
            Held one = held.get(i);
            h.save(one.last, "2-held-" + i);
            StringBuilder off = new StringBuilder();
            double least = 999;
            for (int k = 0; k < own.length; k++) {
                double d = StateWalkLookHand.apart(one.last, own[k], StateWalkLookHand.CLEAR);
                least = Math.min(least, d);
                off.append(String.format(Locale.ROOT, " %s %.1f;", StateWalkLookHand.LOOKS[k], d));
            }
            if (one.moved) moved++;
            String line = String.format(Locale.ROOT, "held %s for %d ms, the film %s: of 255 off%s ground %06x, stripe %06x", one.where, one.ms,
                    one.moved ? "went on" : "stood", off, one.last.getPixel(10, 140) & 0xffffff, one.last.getPixel(23, 140) & 0xffffff);
            h.look.info(line);
            if (least > StateWalkLookHand.NEAR) wrong.add("NO LOOK KNOWN: " + line);
        }
        h.look.info("held " + held.size() + " times, " + moved + " times a new picture was drawn meanwhile, " + wrong.size() + " pictures of no look");
        if (held.size() < 6) wrong.add("NOT TRIED: held only " + held.size() + " times at three cuts");
        if (moved < 3) wrong.add("NOT TRIED: a new picture was drawn only " + moved + " times while it was held");
        if (!wrong.isEmpty()) throw new AssertionError(wrong.toString());
    }

    /** Where the view keeps what it draws next: one value since STU-lookhalf, two before. */
    private boolean oneValue() {
        for (Field f : FxPreviewTextureView.class.getDeclaredFields()) if (f.getName().equals("scene")) return true;
        return false;
    }

    /**
     * How long the gap is when nothing is held: from the moment the drawing thread could read a new clip's table until it could read the
     * plan that came with it. Reads only, from a thread of its own.
     */
    private final class Watcher extends Thread {
        final List<Double> gaps = new ArrayList<>();
        volatile boolean over;
        volatile Throwable broke;
        long slowestReadNs;

        Watcher() { super("walk-look-watcher"); }

        @Override public void run() {
            try {
                String table = null;
                Object old = null;
                long since = 0, last = System.nanoTime();
                while (!over) {
                    Object l = Look.get(preview, "look"), p = Look.get(preview, "plan");
                    long now = System.nanoTime();
                    slowestReadNs = Math.max(slowestReadNs, now - last);
                    last = now;
                    if (since != 0 && p != old) { gaps.add((now - since) / 1e6); since = 0; }
                    String id = l == null ? "" : ((LookTablePass.Look) l).id();
                    if (table != null && !id.equals(table)) { since = now; old = p; }
                    table = id;
                    LockSupport.parkNanos(50_000);
                }
            } catch (Throwable no) {
                broke = no;
            }
        }
    }

    private void leftAlone(StateWalkLookHand w) throws Exception {
        if (oneValue()) { w.h.look.info("table and cards are one value: there is no gap between them"); return; }
        List<Double> all = new ArrayList<>();
        for (int k = 0; k < PLAYS; k++) {
            Watcher see = new Watcher();
            play(w, see::start, () -> { see.over = true; see.join(5000); });
            if (see.broke != null) throw new AssertionError("the watcher broke off", see.broke);
            w.h.look.info(String.format(Locale.ROOT, "play %d, nothing held: from the new table to its cards %s ms; at most %.1f ms between two reads", k + 1, see.gaps, see.slowestReadNs / 1e6));
            all.addAll(see.gaps);
        }
        if (all.size() < 3 * PLAYS) throw new AssertionError("NOT TRIED: the table changed only " + all.size() + " times");
        throw new AssertionError("A GAP: the new table came before its cards at each of " + all.size() + " changes, by ms " + all);
    }

    /** Exposure pulled on the paused film, the finger still down: the picture follows each move. */
    private void underTheFinger(StateWalkLookHand w) throws Exception {
        StateWalkMaskHand h = w.h;
        h.letGo();
        w.e.filterSheet(1, AT[1]);
        Slider bar = (Slider) h.look.waitFor("the slider Exposure", x -> x instanceof Slider && Look.says(x, "Exposure", true), 6000);
        Look.main(() -> bar.requestRectangleOnScreen(new Rect(0, 0, bar.getWidth(), bar.getHeight()), true));
        Look.sleep(1000);
        Rect r = Look.placeNow(bar);
        float left = r.left + bar.getTrackSidePadding(), wide = bar.getTrackWidth(), all = bar.getValueTo() - bar.getValueFrom();
        float x = left + wide * (bar.getValue() - bar.getValueFrom()) / all, y = r.exactCenterY();
        long down = SystemClock.uptimeMillis();
        List<String> stood = new ArrayList<>();
        Look.touch(down, MotionEvent.ACTION_DOWN, x, y);
        try {
            for (int i = 1; i <= 8; i++) Look.touch(down, MotionEvent.ACTION_MOVE, x + wide * 0.01f * i, y);   // past the slop
            Look.sleep(1000);
            for (int i = 1; i <= 4; i++) {
                Bitmap before = drawnNow();
                float was = bar.getValue();
                long asked = SystemClock.uptimeMillis();
                Look.touch(down, MotionEvent.ACTION_MOVE, x + wide * (0.08f + 0.06f * i), y);
                double off = 0;
                while (off < 1 && SystemClock.uptimeMillis() - asked < 3000) { Look.sleep(20); off = StateWalkLookHand.apart(drawnNow(), before, 0); }
                String line = String.format(Locale.ROOT, "the finger down, Exposure from %.2f to %.2f: the picture %s after %d ms, %.1f of 255 off", was, bar.getValue(),
                        off < 1 ? "STOOD" : "changed", SystemClock.uptimeMillis() - asked, off);
                h.look.info(line);
                if (off < 1) stood.add(line);
                Look.sleep(500);
            }
        } finally {
            Look.touch(down, MotionEvent.ACTION_UP, x + wide * 0.32f, y);
        }
        Look.sleep(900);
        h.look.shot("4-pulled");
        Look.back();
        Look.sleep(1000);
        if (!stood.isEmpty()) throw new AssertionError(stood.toString());
    }

    /** A clip whose look is taken away is the plain film again, also coming from a clip that has one; and the film without any look. */
    private void noneKept(StateWalkLookHand w, Bitmap[][] looks) throws Exception {
        none(w, 1);
        w.near("the second clip without a look", w.see(AT[1], "5-none"), looks[0][1], 0);
        w.near("the first clip still has its own", w.see(AT[0], "5-first"), looks[1][0], 0);
        w.near("the second again, coming from the first", w.see(AT[1], "5-none-again"), looks[0][1], 0);
        for (int i : new int[]{0, 2, 3}) none(w, i);
        for (int i = 0; i < AT.length; i++) w.near("no look in the film, clip " + (i + 1), w.see(AT[i], "5-without"), looks[0][i], 0);
        if (oneValue()) {
            Object look = Look.get(Look.get(preview, "scene"), "look"), table = look == null ? null : Look.get(look, "table");
            w.h.look.info("no look in the film: the preview is told " + (look == null ? "no clip" : "a clip with the table " + table));
            if (table != null) throw new AssertionError("a look is kept: " + table);
        }
    }

    private static void none(StateWalkLookHand w, int clip) throws Exception {
        w.time("take the look from clip " + (clip + 1), () -> {
            w.e.filterSheet(clip, AT[clip]);
            w.e.inSheet("None");
            Look.back();
            Look.sleep(1000);
        });
    }
}
