package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * STATE walk (STU-pauseshift): a film of one cut clip loaded anew at its end never flashes a picture of the part that was cut away (frame 60
 * and later). StateWalkFilmEndOneClipTest asks for the picture it comes to rest on; here the screen is read all the while.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkFilmEndFlashTest {
    private final StateWalkFilmEndHand w = new StateWalkFilmEndHand();

    /** Reads the film's part of the screen about every 50 ms, as fast as the emulator gives pictures of it. */
    private final class Watcher extends Thread {
        private final Rect at;
        private final List<Long> gaps = new ArrayList<>();
        private final StringBuilder seen = new StringBuilder();
        private final List<Bitmap> cutAway = new ArrayList<>();
        private volatile boolean over;
        private volatile Throwable broke;

        Watcher(Rect at) { super("walk-flash-watcher"); this.at = at; }

        @Override public void run() {
            try {
                long from = SystemClock.uptimeMillis(), last = from;
                String before = "";
                while (!over) {
                    Bitmap screen = Look.ins().getUiAutomation().takeScreenshot();
                    long now = SystemClock.uptimeMillis();
                    gaps.add(now - last);
                    last = now;
                    if (screen != null) {
                        Bitmap b = Bitmap.createScaledBitmap(Bitmap.createBitmap(screen.copy(Bitmap.Config.ARGB_8888, false), at.left, at.top, at.width(), at.height()),
                                StateWalkMaskHand.W, StateWalkMaskHand.H, true);
                        StateWalkShapeHand.Frame f = StateWalkShapeHand.read(b);
                        if (!f.toString().equals(before)) seen.append(String.format(Locale.ROOT, " %d ms %s;", now - from, f));
                        before = f.toString();
                        if (f.film == 'A' && f.number > 59.6) cutAway.add(b);
                    }
                    long rest = 50 - (SystemClock.uptimeMillis() - now);
                    if (rest > 0) Look.sleep(rest);
                }
            } catch (Throwable no) {
                broke = no;
            }
        }
    }

    private void watched(String name, Look.Body body) throws Exception {
        Rect on = Look.placeNow((View) Look.get(w.h.a, "overlayLayer"));
        RectF c = (RectF) Look.call(w.h.a, "computeCanvasRect");
        int left = on.left + Math.round(c.left), top = on.top + Math.round(c.top);
        Watcher see = new Watcher(new Rect(left, top, left + Math.round(c.width()), top + Math.round(c.height())));
        see.start();
        try { body.run(); } finally { see.over = true; see.join(5000); }
        if (see.broke != null) throw new AssertionError(name + ": the watcher broke off", see.broke);
        List<Long> g = new ArrayList<>(see.gaps);
        Collections.sort(g);
        long middle = g.isEmpty() ? 9999 : g.get(g.size() / 2), most = g.isEmpty() ? 9999 : g.get(g.size() - 1);
        w.h.look.info(name + ": " + g.size() + " pictures, one every " + middle + " ms in the middle, at most " + most + " ms apart; seen" + see.seen);
        for (int i = 0; i < Math.min(3, see.cutAway.size()); i++) w.h.save(see.cutAway.get(i), name + "-cut-away-" + i);
        w.noted(() -> {
            if (!see.cutAway.isEmpty()) throw new AssertionError(name + ": " + see.cutAway.size() + " pictures of the part that was cut away");
            if (g.size() < 20 || middle > 200) throw new AssertionError(name + ": NOT TRIED, too few pictures: " + g.size() + ", every " + middle + " ms");
        });
    }

    @Test public void noneWhenLoadedAnew() throws Exception {
        w.walk("walk-end-flash", () -> {
            w.open("flash", "A2000", c -> { });
            watched("flash-to-the-end", () -> { w.h.playhead(2000); Look.sleep(4000); });
            watched("flash-opened-again", () -> { w.h.leaveAndReopen(); w.h.letGo(); w.h.playhead(2000); Look.sleep(4000); });
            watched("flash-back-from-behind", () -> { w.h.awayAndBack(); Look.sleep(3000); });
            int steps = w.h.steps();
            w.e.s.choose(0);
            w.h.playhead(1000);
            w.h.tool("Split");
            if (w.e.s.clips() != 2) throw new AssertionError("Split left " + w.e.s.clips() + " clips");
            w.h.letGo();
            w.h.playhead(2000);
            Look.sleep(2000);
            watched("flash-undone", () -> { w.h.undoTo(steps); Look.sleep(4000); });
            w.noted(() -> w.shows("flash-at-rest", 1997));
        });
    }
}
