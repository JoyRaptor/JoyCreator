package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.RectF;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.TextOverlayItem;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk, keyframes and easing (rows 288 and 407): a red picture between a standing and a moving one, that one mixed in with
 * Multiply. Its first key by the diamond, the second by pulling the slider further on; the diamond held gives the curve; a tap on a key
 * takes it away. Where it must stand is worked out from the keys and the curve. The film cut, the picture cut, the last film faster and
 * the start thrown away change nothing about it. Undo and Redo, leaving and opening, and the film.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkKeysTest {
    private static final long FROM = 1000, TO = 3000;
    private static final long[] AT = {600, 1500, 2000, 2500, 3300};
    private static final String POS = "Pos X";

    private StateWalkMaskHand h;
    private StateWalkTitleHand t;
    private float start, end;

    private interface Curve { float at(float share); }

    /** The red picture stands where keys and curve put it at each moment; the moments of the pictures are {@code by} ms sooner. */
    private void stands(String name, long by, Bitmap[] seen, Curve curve) {
        for (int i = 0; i < AT.length; i++) {
            int k = i;
            h.look.step(name + "-" + (AT[i] - by), () -> {
                float share = Math.max(0, Math.min(1, (AT[k] - FROM) / (float) (TO - FROM)));
                float want = start + (end - start) * curve.at(share);
                RectF r = StateWalkMaskHand.where(seen[k], StateWalkMaskHand.RED);
                String line = name + " at " + (AT[k] - by) + " ms: red stands at " + StateWalkShapeHand.said(r) + ", its middle should be " + want;
                h.look.info(line);
                if (r == null || Math.abs(r.centerX() - want) > 0.02f || Math.abs(r.width() - 0.2f) > 0.025f) throw new AssertionError(line);
            });
        }
    }

    private String keys(TextOverlayItem o) {
        StringBuilder b = new StringBuilder(o.getStartMs() + "-" + o.getEndMs() + ":");
        for (com.fadcam.ui.faditor.keyframe.Keyframe k : o.getKeyframes().getOrCreate(StateWalkMaskHand.X).keyframes) b.append(' ').append(k.timeMs).append("ms ").append(k.value).append(' ').append(k.easing);
        return b.toString();
    }

    private void keys() {
        for (TextOverlayItem o : h.project().getTimeline().getTextOverlays()) if ("red".equals(o.getName())) h.look.info("red " + keys(o));
    }

    @Test public void keyedByHand() throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand("walk-keys")) {
            h = hand;
            t = new StateWalkTitleHand(h);
            com.fadcam.ui.faditor.model.FaditorProject p = StateWalkTitleHand.films("keys", 0.72f, 0.16f, 500, 3500);
            StateWalkMaskHand.picture(p, "red", StateWalkMaskHand.RED, 0.25f, 0.6f, 0.2f, 5, 500, 3500);
            t.f.ownFilms();
            h.open(p);
            Bitmap[] still = t.sees("0-still", AT);
            int before = h.steps();
            TextOverlayItem red = h.item("red");

            h.playhead(FROM);
            t.drawer(red, 0.25f, 0.6f, "Transform");
            h.look.shot("rows");
            h.look.tap(t.diamond(POS));
            h.playhead(TO);
            t.pull(POS, 0.2f);
            h.look.shot("second-key");
            keys();
            start = red.animatedCenterX(FROM);
            end = red.animatedCenterX(TO);
            h.look.step("1-two-keys", () -> {
                if (red.getKeyframes().getOrCreate(StateWalkMaskHand.X).keyframes.size() != 2 || end < start + 0.15f) throw new AssertionError(keys(red));
                if (h.steps() != before + 2) throw new AssertionError((h.steps() - before) + " steps for a tap and a pull");
            });
            h.letGo();
            // A new key eases in and out.
            Bitmap[] even = t.sees("1-ease-in-out", AT);
            stands("1-ease-in-out", 0, even, x -> x < 0.5f ? 2 * x * x : 1 - 2 * (1 - x) * (1 - x));
            int two = h.steps();

            h.playhead(1500);
            t.drawer(red, start + (end - start) / 4, 0.6f, "Transform");
            t.curve(POS, "ease in");
            keys();
            h.letGo();
            Bitmap[] slow = t.sees("2-ease-in", AT);
            stands("2-ease-in", 0, slow, x -> x * x);
            h.look.step("2-one-undo", () -> {
                if (h.steps() != two + 1) throw new AssertionError((h.steps() - two) + " steps for a curve");
                h.undoTo(two);
                h.same("even again", t.see(AT[2], "2-undone"), even[2]);
                h.redoTo(two + 1);
                h.same("slow again", t.see(AT[2], "2-redone"), slow[2]);
            });
            h.redoTo(two + 1);

            // A tap on the diamond while it stands on a key takes the key away; Undo brings it back.
            h.playhead(TO);
            t.drawer(red, end, 0.6f, "Transform");
            h.look.tap(t.diamond(POS));
            h.look.shot("key-gone");
            keys();
            h.look.step("3-a-tap-on-a-key", () -> { if (red.getKeyframes().getOrCreate(StateWalkMaskHand.X).keyframes.size() != 1) throw new AssertionError(keys(red)); });
            h.letGo();
            Bitmap gone = t.see(TO, "3-key-gone");
            h.look.step("3-it-stays-at-the-first", () -> h.stands("without the second key", gone, StateWalkMaskHand.RED, start - 0.1f, 0.5f, start + 0.1f, 0.7f));
            h.undoTo(two + 1);

            // Nothing done to the films or to the picture's own length moves it.
            t.f.split(2000, 0);
            keys();
            Bitmap[] cut = t.sees("4-film-cut", AT);
            stands("4-film-cut", 0, cut, x -> x * x);
            // A picture is chosen and the film has a cut close by: Split still cuts the picture.
            int whole = h.steps();
            h.look.step("5-split-near-a-cut-of-the-film", () -> {
                int layers = h.project().getTimeline().getTextOverlays().size(), clips = t.f.clips();
                h.letGo();
                h.playhead(2200);
                Look.main(() -> t.f.strip().selectLayerItemById(red.getId()));
                t.s.tool(com.fadcam.R.id.tool_split);
                h.look.shot("split-near-a-cut");
                int now = h.project().getTimeline().getTextOverlays().size();
                String line = "Split with the picture chosen, 0.2 s after a cut of the film: layers " + layers + " to " + now + ", clips " + clips + " to " + t.f.clips();
                h.look.info(line);
                if (now != layers + 1 || t.f.clips() != clips) throw new AssertionError(line);
            });
            h.undoTo(whole);
            t.splitLayer(red, 2400);            keys();
            Bitmap[] pieces = t.sees("5-picture-cut", AT);
            stands("5-picture-cut", 0, pieces, x -> x * x);
            t.f.speed(2, "2x", 2f);
            t.s.cutOffTheStart(500);
            keys();
            long[] now = new long[AT.length];
            for (int i = 0; i < now.length; i++) now[i] = AT[i] - 500;
            Bitmap[] done = t.sees("6-start-gone", now);
            stands("6-start-gone", 500, done, x -> x * x);

            int after = h.steps();
            h.look.step("7-all-undone-and-done-again", () -> {
                h.undoTo(before);
                h.same("undone", t.see(AT[3], "7-undone"), still[3]);
                h.redoTo(after);
                h.same("done again", t.see(now[3], "7-redone"), done[3]);
            });
            h.redoTo(after);
            h.leaveAndReopen();
            keys();
            t.same("8-reopened", now, t.sees("8-reopened", now), done);
            h.look.step("9-the-film-is-the-preview", () -> t.film(h.export(), "9-film", now, done));
            h.end();
        }
    }
}
