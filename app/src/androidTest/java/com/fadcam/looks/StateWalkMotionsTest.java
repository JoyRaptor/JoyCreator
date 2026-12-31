package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.RectF;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.Keyframe;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.List;
import java.util.Locale;

/**
 * STATE walk, the motions and curves StateWalkTitleMotionTest and StateWalkKeysTest left (rows 303, 167, 288 and 407). Eight titles one
 * after the other, each given another motion by its drawer's button; a red and a yellow picture that go to and fro by keys, each leg
 * given another curve by its diamond. In the middle of a move a title must look unlike itself at rest, and at rest like the plain title;
 * the pictures must stand where their curve puts them. Then a cut of the film, the last curves undone and done again, leaving and
 * opening, and the film.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkMotionsTest {
    private static final String[] MOTIONS = {"Fade", "Ghost", "Beam", "Matrix", "Unscramble", "Mask wipe", "Odometer", "Neon flicker"};
    private static final Easing[] RED = {Easing.EASE_OUT, Easing.HOLD, Easing.EASE_IN_EXPO, Easing.EASE_OUT_EXPO, Easing.ANTICIPATE, Easing.OVERSHOOT,
            Easing.SPRING_SOFT, Easing.SPRING};
    private static final Easing[] YELLOW = {Easing.SPRING_BOUNCY, Easing.BOUNCE, Easing.STAIRS_4};
    /**
     * A title's time, its first moment, how long before it the pictures set out, how far into it the move and the rest are looked at. The
     * moves are looked at on a picture of the film (30 a second): between two of them the film has nothing to compare with.
     */
    private static final long EACH = 1100, FIRST = 500, SOONER = 330, MOVING = 100, RESTING = 715;
    private static final float LEFT = 0.25f, RIGHT = 0.75f, TITLE = 0.28f, RED_Y = 0.84f, YELLOW_Y = 0.6f, WORDS = 0.46f;
    private static final String POS = "Pos X", NAME = "title ";

    private StateWalkMaskHand h;
    private StateWalkTitleHand t;

    private static long starts(int i) { return FIRST + i * EACH; }

    private static long key(int leg) { return starts(leg) - SOONER; }

    /** Even legs from one place to the other and back; the curves come by hand. */
    private static void legs(TextOverlayItem o, int n) {
        for (int i = 0; i <= n; i++) {
            o.getKeyframes().getOrCreate(StateWalkMaskHand.X).put(key(i) - o.getStartMs(), i % 2 == 0 ? LEFT : RIGHT, Easing.LINEAR);
        }
    }

    private static float place(Easing[] curves, long at) {
        for (int i = 0; i < curves.length; i++) {
            if (at >= key(i + 1)) continue;
            float a = i % 2 == 0 ? LEFT : RIGHT, b = i % 2 == 0 ? RIGHT : LEFT;
            return a + (b - a) * curves[i].apply((at - key(i)) / (float) EACH);
        }
        return curves.length % 2 == 0 ? LEFT : RIGHT;
    }

    private static String called(Easing e) { return e.name().toLowerCase(Locale.ROOT).replace('_', ' '); }

    /** Each picture where its curve puts it at this moment. */
    private void stands(String name, long at, Bitmap seen, Easing[] red, Easing[] yellow) {
        String line = "", wrong = "";
        for (int i = 0; i < 2; i++) {
            RectF r = StateWalkMaskHand.where(seen, i == 0 ? StateWalkMaskHand.RED : StateWalkMaskHand.YELLOW);
            float want = place(i == 0 ? red : yellow, at);
            String one = (i == 0 ? "red " : "yellow ") + StateWalkShapeHand.said(r) + ", its middle should be " + want + "; ";
            line += one;
            if (r == null || Math.abs(r.centerX() - want) > 0.02f || Math.abs(r.width() - 0.16f) > 0.025f) wrong += one;
        }
        h.look.info(name + " at " + at + " ms: " + line);
        if (!wrong.isEmpty()) throw new AssertionError("at " + at + " ms: " + wrong);
    }

    /** The drawer of a picture standing open: the leg under the playhead gets this curve. */
    private void curve(int leg, Easing e, boolean picture) throws Exception {
        h.playhead(key(leg) + EACH / 2);
        h.look.hold(t.diamond(POS), 1000, null);
        View tile = h.look.want(called(e), 6000);
        if (picture) h.look.shot("curves");
        h.press(tile);
        Look.sleep(1200);
    }

    private void curves(String name, float y, Easing[] all) throws Exception {
        TextOverlayItem o = h.item(name);
        h.playhead(key(0) + EACH / 2);
        t.drawer(o, 0.5f, y, "Transform");
        for (int i = 0; i < all.length; i++) {
            int leg = i;
            h.look.step("2-" + name + "-" + called(all[i]).replace(' ', '-'), () -> {
                int steps = h.steps();
                curve(leg, all[leg], leg == 0);
                List<Keyframe> keys = o.getKeyframes().getOrCreate(StateWalkMaskHand.X).keyframes;
                if (keys.size() != all.length + 1 || keys.get(leg).easing != all[leg] || h.steps() != steps + 1) {
                    throw new AssertionError(keys.size() + " keys, leg " + leg + " goes by " + keys.get(leg).easing + ", " + (h.steps() - steps) + " steps");
                }
            });
        }
        h.look.shot(name + "-done");
        h.letGo();
    }

    @Test public void eachMotionAndEachCurve() throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand("walk-motions")) {
            h = hand;
            t = new StateWalkTitleHand(h);
            long all = starts(MOTIONS.length) + 200;
            FaditorProject p = StateWalkMaskHand.film("motions", all);
            for (int i = 0; i < MOTIONS.length; i++) {
                TextOverlayItem o = new TextOverlayItem("OLD MILL", 0xFFFFFFFF, 0.5f, TITLE, 0.2f, 0f);
                o.setName(NAME + i);
                o.setLayerId("titles");
                o.setTimeRange(starts(i), starts(i + 1));
                p.getTimeline().addTextOverlay(o);
            }
            p.getTimeline().getOrCreateTrackFlags("titles").zIndex = 5;
            legs(StateWalkMaskHand.picture(p, "red", StateWalkMaskHand.RED, LEFT, RED_Y, 0.16f, 1, 0, all), RED.length);
            legs(StateWalkMaskHand.picture(p, "yellow", StateWalkMaskHand.YELLOW, LEFT, YELLOW_Y, 0.16f, 9, 0, all), YELLOW.length);
            h.open(p);
            Bitmap still = t.see(starts(0) + RESTING, "0-still");

            for (int i = 0; i < MOTIONS.length; i++) {
                int k = i;
                h.look.step("1-" + MOTIONS[i].replace(' ', '-'), () -> {
                    TextOverlayItem o = h.item(NAME + k);
                    h.letGo();
                    h.playhead(starts(k) + RESTING);
                    t.drawer(o, 0.5f, TITLE, "Text");
                    h.pressInDrawer("Motion");
                    h.look.tap(h.look.want("Word", 6000));
                    if (k == 0) h.look.shot("motions");
                    h.press(h.look.want(MOTIONS[k], 6000));
                    Look.sleep(1500);
                    h.letGo();
                    h.look.info(o.getName() + " moves " + o.getTextAnimPreset() + " by " + o.getTextAnimGranularity() + ", in " + o.getTextAnimInPct());
                });
            }
            curves("red", RED_Y, RED);
            int two = h.steps();
            curves("yellow", YELLOW_Y, YELLOW);
            int done = h.steps();

            long[] at = new long[MOTIONS.length];
            Bitmap[] moving = new Bitmap[at.length];
            for (int i = 0; i < at.length; i++) {
                int k = i;
                at[i] = starts(i) + MOVING;
                moving[i] = t.see(at[i], "3-moving");
                Bitmap rest = t.see(starts(i) + RESTING, "3-resting");
                h.look.step("3-" + MOTIONS[i].replace(' ', '-') + "-moves-and-rests", () -> {
                    double on = StateWalkTitleHand.offAbove(moving[k], still, WORDS), at_ = StateWalkTitleHand.offAbove(rest, still, WORDS);
                    String line = MOTIONS[k] + ": moving it differs from the plain title on " + StateWalkTitleHand.pct(on) + ", at rest on " + StateWalkTitleHand.pct(at_);
                    h.look.info(line);
                    // A title with a motion is drawn word by word, a plain one whole: the edge of its shadow differs a little, on 1.1 %.
                    if (on < 0.04 || at_ > 0.02) throw new AssertionError(line);
                });
                h.look.step("3-the-pictures-" + at[i], () -> stands("moving", at[k], moving[k], RED, YELLOW));
                h.look.step("3-the-pictures-" + (starts(i) + RESTING), () -> stands("resting", starts(k) + RESTING, rest, RED, YELLOW));
            }

            Easing[] even = {Easing.LINEAR, Easing.LINEAR, Easing.LINEAR};
            h.look.step("4-the-last-curves-undone-and-done-again", () -> {
                h.undoTo(two);
                stands("undone", at[1], t.see(at[1], "4-undone"), RED, even);
                h.redoTo(done);
                h.same("done again", t.see(at[1], "4-redone"), moving[1]);
            });
            h.redoTo(done);
            t.f.split(4700, 0);
            h.leaveAndReopen();
            Bitmap[] again = t.sees("5-cut-and-reopened", at);
            t.same("5-cut-and-reopened", at, again, moving);
            h.look.step("6-the-film-is-the-preview", () -> t.film(h.export(), "6", at, again));
            for (int i = 0; i < at.length; i++) {
                int k = i;
                h.look.step("6-in-the-film-" + MOTIONS[i].replace(' ', '-'), () -> {
                    Bitmap b = BitmapFactory.decodeFile(new File(h.look.dir, "6-film-" + at[k] + ".png").getPath());
                    if (b == null) throw new AssertionError("no picture of the film at " + at[k]);
                    double off = StateWalkTitleHand.offAbove(b, moving[k], WORDS);
                    h.look.info(MOTIONS[k] + " in the film against the preview: " + StateWalkTitleHand.pct(off) + " of the title's half");
                    if (off > StateWalkMaskHand.SAME) throw new AssertionError("the title differs on " + StateWalkTitleHand.pct(off) + " of its half");
                });
            }
            h.end();
        }
    }
}
