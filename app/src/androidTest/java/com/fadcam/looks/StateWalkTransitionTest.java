package com.fadcam.looks;

import android.graphics.Bitmap;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk, transitions (row 300): a card of the strip's Transitions, made a second long, then changed on its own card to a Push, a
 * Push upwards, a squeezed one and an effect of the second row. Over it a standing picture and a moving one mixed in with Multiply.
 * What a blend must show is made from the two films as they stood before it. Then a cut and the start thrown away, Undo and Redo,
 * leaving and opening, and films of a built-in blend and of a shader one held against the paused preview.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkTransitionTest {
    /** Film A is 4 s, so a blend of a second lies from 3 s to 4 s; film B stands a second earlier than it did. */
    private static final long[] AT = {2500, 3200, 3500, 3800, 4500}, EARLIER = {2000, 2700, 3000, 3300, 4000};
    private static final int W = StateWalkMaskHand.W, H = StateWalkMaskHand.H;
    /** The two pictures lie below this height. */
    private static final float TOP = 0.7f;

    private interface Blend { int at(int x, int y, float done, Bitmap a, Bitmap b); }

    private static int mix(int a, int b, float p) {
        int c = 0xFF;
        for (int s = 16; s >= 0; s -= 8) c = c << 8 | Math.round((a >> s & 255) * (1 - p) + (b >> s & 255) * p);
        return c;
    }

    private StateWalkMaskHand h;
    private StateWalkTitleHand t;
    private Bitmap[] a, b;

    /** The three pictures inside the blend are what it should make of the two films, a tenth sooner or later. */
    private void blends(String name, Bitmap[] seen, Blend how) {
        for (int i = 1; i <= 3; i++) {
            int k = i;
            h.look.step(name + "-" + AT[i], () -> {
                double least = 2;
                float at = 0;
                Bitmap best = null;
                for (int d = -10; d <= 10; d++) {
                    float done = (AT[k] - 3000) / 1000f + d / 100f;
                    int[] p = new int[W * H];
                    for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) p[y * W + x] = how.at(x, y, done, a[k], b[k]);
                    Bitmap should = Bitmap.createBitmap(p, W, H, Bitmap.Config.ARGB_8888);
                    double off = StateWalkTitleHand.offAbove(seen[k], should, TOP);
                    if (off < least) { least = off; at = done; best = should; }
                }
                t.save(best, name + "-should-be-" + AT[k]);
                String line = name + " at " + AT[k] + " ms: nearest to a blend " + Math.round(at * 100) + "% done, differs on " + StateWalkTitleHand.pct(least);
                h.look.info(line);
                if (least > 0.05) throw new AssertionError(line);
            });
        }
    }

    @Test public void builtInAndShader() throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand("walk-transition")) {
            h = hand;
            t = new StateWalkTitleHand(h);
            com.fadcam.ui.faditor.model.FaditorProject project = StateWalkTitleHand.films("transition", 0.86f, 0.18f, 500, 5500);
            t.f.ownFilms();
            h.open(project);
            a = new Bitmap[AT.length];
            b = new Bitmap[AT.length];
            for (int i = 0; i < AT.length; i++) if (AT[i] < 4000) a[i] = t.f.preview("0-film-a", 1, AT[i]);
            for (int i = 0; i < AT.length; i++) if (AT[i] >= 3000) b[i] = t.f.preview("0-film-b", 1, AT[i] + 1000);
            int before = h.steps();

            h.playhead(3900);
            t.s.tool(R.id.tool_transitions);
            h.look.shot("bar");
            Look.sleep(1000); t.press(R.id.transition_cross_dissolve);
            h.look.info("put on: " + t.kinds());
            h.look.step("1-one-step", () -> { if (h.steps() != before + 1 || t.transitions().size() != 1) throw new AssertionError((h.steps() - before) + " steps, " + t.kinds()); });
            t.openCard(0);
            h.look.shot("card");
            t.choose(R.id.transition_inspector_duration, "1 s");
            t.closeCard();
            h.look.info("a second long: " + t.kinds());
            h.look.step("1-the-film-is-a-second-shorter", () -> {
                long is = h.project().getTimeline().getTotalDurationMs();
                if (t.transitions().get(0).durationMs != 1000 || is != 6000) throw new AssertionError(t.kinds());
            });
            Bitmap[] fade = t.sees("1-crossfade", AT);
            h.look.step("1-before-it-film-a", () -> same("before", fade[0], a[0]));
            h.look.step("1-after-it-film-b", () -> same("after", fade[4], b[4]));
            blends("1-crossfade", fade, (x, y, p, m, n) -> mix(m.getPixel(x, y), n.getPixel(x, y), Math.max(0, Math.min(1, p))));

            t.openCard(0);
            t.press(R.id.transition_push);
            h.look.shot("push-card");
            t.closeCard();
            h.look.info("Push: " + t.kinds());
            Bitmap[] push = t.sees("2-push", AT);
            blends("2-push", push, (x, y, p, m, n) -> {
                int from = x + Math.round(p * W);
                return from < W ? m.getPixel(from, y) : n.getPixel(Math.min(W - 1, from - W), y);
            });
            h.look.step("2-film", () -> t.film(h.export(), "2-film", AT, push));

            t.openCard(0);
            t.press(R.id.transition_inspector_type);
            h.look.tap(h.look.want("Push", 6000));
            Look.sleep(1200);
            h.look.shot("direction");
            h.look.tap(h.look.want("Up", 6000));
            Look.sleep(1200);
            t.closeCard();
            h.look.info("Push up: " + t.kinds());
            Bitmap[] up = t.sees("3-up", AT);
            blends("3-up", up, (x, y, p, m, n) -> {
                int from = y + Math.round(p * H);
                return from < H ? m.getPixel(x, from) : n.getPixel(x, Math.min(H - 1, from - H));
            });
            int upSteps = h.steps();

            t.openCard(0);
            t.choose(R.id.transition_inspector_motion, "Squeeze:");
            t.closeCard();
            h.look.info("squeezed: " + t.kinds());
            Bitmap[] squeezed = t.sees("4-squeezed", AT);
            blends("4-squeezed", squeezed, (x, y, p, m, n) -> {
                float q = Math.max(0.01f, Math.min(0.99f, p)), v = y / (float) H;
                return v < 1 - q ? m.getPixel(x, Math.min(H - 1, Math.round(v / (1 - q) * H))) : n.getPixel(x, Math.min(H - 1, Math.round((v - 1 + q) / q * H)));
            });
            h.look.step("4-undone-it-slides-again", () -> {
                h.undoTo(upSteps);
                h.same("sliding", t.see(AT[2], "4-undone"), up[2]);
                h.redoTo(upSteps + 1);
            });

            t.openCard(0);
            h.press(h.look.wantPart("More effects", 6000));
            Look.sleep(1200);
            h.look.shot("more-effects");
            h.press(h.look.want("Heart Reveal", 6000));
            Look.sleep(1500);
            t.closeCard();
            h.look.info("effect: " + t.kinds());
            Bitmap[] heart = t.sees("5-heart", AT);
            h.look.step("5-both-films-in-it", () -> {
                double fromA = StateWalkTitleHand.offAbove(heart[2], a[2], TOP), fromB = StateWalkTitleHand.offAbove(heart[2], b[2], TOP);
                h.look.info("in the middle it differs from film A on " + StateWalkTitleHand.pct(fromA) + ", from film B on " + StateWalkTitleHand.pct(fromB));
                if (fromA < 0.02 || fromB < 0.02) throw new AssertionError("only one film shows");
            });

            t.s.cutOffTheStart(500);
            h.look.info("start gone: " + t.kinds());
            Bitmap[] done = t.sees("6-start-gone", EARLIER);
            for (int i = 0; i < AT.length; i++) {
                int k = i;
                h.look.step("6-as-before-" + EARLIER[i], () -> h.same("half a second earlier", done[k], heart[k]));
            }
            int after = h.steps();
            h.look.step("7-all-undone-and-done-again", () -> {
                h.undoTo(before);
                if (!t.transitions().isEmpty()) throw new AssertionError("left: " + t.kinds());
                h.same("undone", t.see(AT[2], "7-undone"), a[2]);
                h.redoTo(after);
                h.same("done again", t.see(EARLIER[2], "7-redone"), done[2]);
            });
            h.redoTo(after);
            h.leaveAndReopen();
            h.look.info("reopened: " + t.kinds());
            t.same("8-reopened", EARLIER, t.sees("8-reopened", EARLIER), done);
            h.look.step("9-the-film-is-the-preview", () -> t.film(h.export(), "9-film", EARLIER, done));
            h.end();
        }
    }

    private void same(String what, Bitmap seen, Bitmap want) {
        double off = StateWalkTitleHand.offAbove(seen, want, TOP);
        h.look.info(what + ": differs on " + StateWalkTitleHand.pct(off));
        if (off > StateWalkMaskHand.SAME) throw new AssertionError(what + ": differs on " + StateWalkTitleHand.pct(off));
    }
}
