package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.TimerSpec;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.List;

/**
 * STATE walk, counters and timers (rows 303 and 167). First whether a person can make one at all: a title's drawer is looked through
 * tab by tab, and the title held. Then a countdown over its own length and a clock of the whole film, put into the project by the test,
 * over a standing picture and under a moving one: the digits that stand there each second, in the paused preview, after the film is cut
 * and its start thrown away, undone, done again, opened again, and in the film.
 *
 * <p>Digits are read by holding the picture against plain titles of the same words, size and place.</p>
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkTimerTest {
    private static final int W = StateWalkMaskHand.W, H = StateWalkMaskHand.H, DIGITS = 6;
    private static final float HIGH = 0.3f, LOW = 0.7f, SIZE = 0.2f, HALF = 0.13f;
    private static final long FROM = 1000, TO = 6000;
    private static final long[] AT = {1500, 2500, 3500, 4500, 5500};
    private static final int[] DOWN = {5, 4, 3, 2, 1}, UP = {1, 2, 3, 4, 5};

    private StateWalkMaskHand h;
    private StateWalkTitleHand t;
    private final Bitmap[] plain = new Bitmap[DIGITS];

    private static TextOverlayItem words(FaditorProject p, String name, String words, float y, long from, long to) {
        TextOverlayItem o = new TextOverlayItem(words, 0xFFFFFFFF, 0.5f, y, SIZE, 0f);
        o.setName(name);
        o.setLayerId(name);
        o.setTimeRange(from, to);
        p.getTimeline().addTextOverlay(o);
        p.getTimeline().getOrCreateTrackFlags(name).zIndex = 5;
        return o;
    }

    private static boolean white(Bitmap b, int x, int y) {
        if (x < 0 || y < 0 || x >= W || y >= H) return false;
        int p = b.getPixel(x, y);
        return Math.min(Color.red(p), Math.min(Color.green(p), Color.blue(p))) > 170;
    }

    /** Points that are white in one of the two and not in the other, at the best place within two points. */
    private static int apart(Bitmap a, Bitmap b, float middle) {
        int least = Integer.MAX_VALUE;
        for (int dx = -2; dx <= 2; dx++) for (int dy = -1; dy <= 1; dy++) {
            int n = 0;
            for (int y = Math.round((middle - HALF) * H); y < (middle + HALF) * H; y++) {
                for (int x = 0; x < W; x++) if (white(a, x, y) != white(b, x + dx, y + dy)) n++;
            }
            least = Math.min(least, n);
        }
        return least;
    }

    /** The seconds that stand at this height; -1 when it is none of them for certain. */
    private int read(Bitmap b, float middle, StringBuilder said) {
        int best = -1, least = Integer.MAX_VALUE, next = Integer.MAX_VALUE;
        for (int d = 0; d < DIGITS; d++) {
            int n = apart(b, plain[d], middle);
            said.append(d).append(':').append(n).append(' ');
            if (n < least) { next = least; least = n; best = d; } else next = Math.min(next, n);
        }
        return least * 1.4 < next ? best : -1;
    }

    private void reads(String name, Bitmap[] seen, int[] down, int[] up) {
        for (int i = 0; i < seen.length; i++) {
            int k = i;
            h.look.step(name + "-" + (k + 1), () -> {
                StringBuilder a = new StringBuilder(), b = new StringBuilder();
                int high = read(seen[k], HIGH, a), low = read(seen[k], LOW, b);
                h.look.info(name + " " + (k + 1) + ": the countdown reads " + high + " (" + a + "), the clock " + low + " (" + b + ")");
                if (high != down[k] || low != up[k]) {
                    throw new AssertionError("the countdown reads " + high + ", should be " + down[k] + "; the clock reads " + low + ", should be " + up[k]);
                }
            });
        }
    }

    private boolean offersATimer(String where) throws Exception {
        View[] v = {null};
        Look.main(() -> v[0] = Look.first(x -> Look.says(x, "timer", false) || Look.says(x, "countdown", false) || Look.says(x, "counter", false)));
        h.look.shot("door-" + where.replaceAll("[^A-Za-z0-9]+", "-"));
        h.look.info(where + (v[0] == null ? " offers no timer" : " offers " + v[0].getContentDescription()));
        return v[0] != null;
    }

    /** All that a title offers by its own buttons. */
    private void aDoor(TextOverlayItem o) throws Exception {
        h.playhead(o.getStartMs() + 500);
        t.drawer(o, 0.5f, HIGH, "Text");
        boolean found = false;
        for (Object tab : (List<?>) Look.get(Look.get(h.a, "objectDrawer"), "tabs")) {
            String name = String.valueOf(Look.call(tab, "pillLabel"));
            h.tab(name);
            found |= offersATimer("the tab " + name);
        }
        h.closeDrawer();
        found |= offersATimer("the title chosen, with its tools");
        if (!found) throw new AssertionError("a title's drawer and tools have nothing that makes it a timer or counter");
    }

    @Test public void theyCount() throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand("walk-timer")) {
            h = hand;
            t = new StateWalkTitleHand(h);
            FaditorProject digits = StateWalkMaskHand.film("digits", DIGITS * 1000);
            for (int d = 0; d < DIGITS; d++) {
                words(digits, "high " + d, "0:0" + d, HIGH, d * 1000L, d * 1000L + 1000);
                words(digits, "low " + d, "0:0" + d, LOW, d * 1000L, d * 1000L + 1000);
            }
            h.open(digits);
            for (int d = 0; d < DIGITS; d++) plain[d] = t.see(d * 1000L + 500, "0-plain");
            h.look.step("0-the-digits-can-be-told-apart", () -> {
                for (int d = 0; d < DIGITS; d++) for (int e = d + 1; e < DIGITS; e++) {
                    int a = apart(plain[d], plain[e], HIGH), b = apart(plain[d], plain[e], LOW);
                    if (Math.min(a, b) < 20) throw new AssertionError(d + " and " + e + " differ in " + a + " and " + b + " points only");
                }
            });
            h.look.step("1-a-title-can-be-made-a-timer", () -> aDoor(h.item("high 1")));

            FaditorProject p = StateWalkMaskHand.film("timers", 7000);
            StateWalkMaskHand.picture(p, "still", StateWalkMaskHand.YELLOW, 0.5f, HIGH, 0.26f, 1, 500, 6500);
            TextOverlayItem moving = StateWalkMaskHand.picture(p, "moving", StateWalkMaskHand.GREEN, 0.2f, 0.5f, 0.1f, 9, 500, 6500);
            StateWalkMaskHand.slides(moving, StateWalkMaskHand.X, 0.2f, 0.8f);
            words(p, "countdown", "0:00", HIGH, FROM, TO).setTimerSpec(new TimerSpec());
            words(p, "clock", "0:00", LOW, FROM, TO).setTimerSpec(
                    new TimerSpec(TimerSpec.Direction.COUNT_UP, TimerSpec.Basis.ABSOLUTE, false, true, true, TimerSpec.Precision.NONE));
            h.open(p);
            Bitmap[] first = t.sees("2-first", AT);
            reads("2-first", first, DOWN, UP);
            int before = h.steps();

            // The countdown goes by its own length, so it is the same number further forward; the clock tells the film's time.
            long[] now = new long[AT.length];
            int[] less = new int[AT.length];
            for (int i = 0; i < AT.length; i++) { now[i] = AT[i] - 1000; less[i] = UP[i] - 1; }
            t.f.split(4000, 0);
            h.look.step("3-the-film-cut", () -> h.same("after a cut", t.see(AT[2], "3-cut"), first[2]));
            t.s.cutOffTheStart(1000);
            Bitmap[] sooner = t.sees("4-a-second-gone", now);
            reads("4-a-second-gone", sooner, DOWN, less);
            int after = h.steps();
            h.look.step("5-undone-and-done-again", () -> {
                h.undoTo(before);
                h.same("undone", t.see(AT[1], "5-undone"), first[1]);
                h.redoTo(after);
                h.same("done again", t.see(now[1], "5-redone"), sooner[1]);
            });
            h.redoTo(after);
            h.leaveAndReopen();
            reads("6-reopened", t.sees("6-reopened", now), DOWN, less);
            h.look.step("7-the-film-is-the-preview", () -> t.film(h.export(), "7", now, sooner));
            Bitmap[] film = new Bitmap[now.length];
            for (int i = 0; i < now.length; i++) {
                int k = i;
                h.look.step("7-a-picture-of-the-film-" + now[i], () -> {
                    film[k] = BitmapFactory.decodeFile(new File(h.look.dir, "7-film-" + now[k] + ".png").getPath());
                    if (film[k] == null) throw new AssertionError("none");
                });
                if (film[i] == null) film[i] = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
            }
            reads("8-in-the-film", film, DOWN, less);
            h.end();
        }
    }
}
