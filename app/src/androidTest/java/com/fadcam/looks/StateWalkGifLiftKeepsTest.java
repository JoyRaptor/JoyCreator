package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.List;

/**
 * STATE walk, what a GIF lifted to a layer may not lose (STU-giflift): what a sprite can not carry keeps it a film, and the person is told;
 * its moves and its speed go along; nothing half done is left when the clip or the project went away meanwhile. The change that is tested for
 * is set on the clip itself, the lift is the Move drawer's arrow.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkGifLiftKeepsTest extends StateWalkGifLiftHand {
    @Test public void turnedOverItStaysAFilm() throws Exception {
        staysAFilm("walk-gif-keeps-flip", 320, 180, 3, R.string.gif_lift_stays, c -> c.setFlipHorizontal(true));
    }

    @Test public void withoutItsFileItStaysAFilm() throws Exception {
        staysAFilm("walk-gif-keeps-file", 320, 180, 3, R.string.gif_lift_stays, c -> {
            if (!new File(c.getGif().getPath()).delete()) throw new AssertionError("the GIF's file is not there");
        });
    }

    /** 66 pictures of 640 x 360 fit on a sheet, 70 do not. */
    @Test public void tooBigForASheetItStaysAFilm() throws Exception {
        staysAFilm("walk-gif-keeps-big", 640, 360, 70, R.string.gif_lift_too_big, c -> { });
    }

    /** Twice as fast, trimmed at its beginning, and it moves: the sprite does the same at the same times. */
    @Test public void itsMovesAndSpeedGoAlong() throws Exception {
        with("walk-gif-keeps-moves", 320, 180, 3, 400, () -> h.look.step("moves", () -> {
            Clip clip = timeline().getClip(0);
            Look.main(() -> {
                clip.setSpeedMultiplier(2f);
                clip.setInPointMs(400);
                KeyframeSet k = new KeyframeSet();
                k.getOrCreate(KeyframeSet.X).put(100, 0.2f, com.fadcam.ui.faditor.keyframe.Easing.LINEAR);
                k.getOrCreate(KeyframeSet.X).put(900, 0.8f, com.fadcam.ui.faditor.keyframe.Easing.LINEAR);
                k.getOrCreate(KeyframeSet.SCALE).put(0, 0.5f, com.fadcam.ui.faditor.keyframe.Easing.LINEAR);
                clip.setOverlayTransform(k);
            });
            long lasts = clip.getTrimmedDurationMs();
            arrow();
            for (int i = 0; i < 60 && timeline().getSpriteOverlays().isEmpty(); i++) Look.sleep(500);
            is(1, 0, 1);
            SpriteOverlayItem s = timeline().getSpriteOverlays().get(0);
            long from = s.getStartMs();
            if (Math.abs(s.getEndMs() - from - lasts) > 2) throw new AssertionError("it lasts " + (s.getEndMs() - from) + ", the clip lasted " + lasts);
            for (long t : new long[]{100, 300, 500, 900}) {
                float x = s.animatedCenterX(from + t), due = clip.getOverlayTransform().valueAt(KeyframeSet.X, from + t, -1f);
                h.look.info("at " + t + " ms its middle is at " + x + ", due " + due);
                if (Math.abs(x - due) > 0.002f) throw new AssertionError("at " + t + " ms at " + x + ", due " + due);
                int cell = com.fadcam.ui.faditor.sprite.SpriteFrameResolver.resolveCellAt(h.project().getSpriteSheets().get(0), s, from + t);
                int want = (int) ((400 + 2 * t) / 400 % 3);
                if (cell != want) throw new AssertionError("at " + t + " ms picture " + cell + ", due " + want);
            }
            if (Math.abs(s.animatedSizeFraction(from) - 0.5f) > 0.01f) throw new AssertionError("its height is " + s.animatedSizeFraction(from));
            drawerAway();
            h.look.shot("moves");
        }));
    }

    /** A lane holds one sprite: the second GIF gets its own, just above. */
    @Test public void aSecondOneGetsItsOwnLaneAbove() throws Exception {
        with("walk-gif-keeps-two", 320, 180, 3, 400, () -> h.look.step("two", () -> {
            File other = StateWalkGifLiftTest.gif("walk-gif-keeps-two-b", 320, 180, 3, 400);
            putIn(other, 3);
            other.deleteOnExit();   // the project plays this very file
            arrow();
            for (int i = 0; i < 60 && timeline().getSpriteOverlays().isEmpty(); i++) Look.sleep(500);
            is(2, 0, 1);
            Look.sleep(3000);
            drawerAway();
            h.letGo();
            arrow();
            for (int i = 0; i < 60 && timeline().getSpriteOverlays().size() < 2; i++) Look.sleep(500);
            is(1, 0, 2);
            if (sheets() != 2) throw new AssertionError(sheets() + " sheets");
            Look.sleep(3000);
            drawerAway();
            h.look.shot("two");
            List<SpriteOverlayItem> s = timeline().getSpriteOverlays();
            int a = row(s.get(0)), b = row(s.get(1));
            h.look.info("the first lies in row " + a + " (" + s.get(0).getLayerId() + "), the second in row " + b + " (" + s.get(1).getLayerId() + ")");
            if (b != a - 1) throw new AssertionError("rows " + a + " and " + b);
        }));
    }

    /** The clip changes while the card is up: nothing is dropped. Then the project is closed in a second try: no sheet is left. */
    @Test public void nothingHalfDoneWhenItGoesAway() throws Exception {
        with("walk-gif-keeps-gone", 400, 225, 150, 40, () -> h.look.step("gone", () -> {
            Clip clip = timeline().getClip(0);
            int steps = h.steps();
            arrow();
            h.look.want(h.a.getString(R.string.gif_film_making), 8000);
            Look.main(() -> clip.setRotationDegrees(90));
            Look.sleep(20000);
            is(2, 0, 0);
            if (h.steps() != steps) throw new AssertionError((h.steps() - steps) + " steps");
            if (sheets() != 0) throw new AssertionError(sheets() + " sheets are left");
            Look.main(() -> clip.setRotationDegrees(0));
            drawerAway();
            arrow();
            h.look.want(h.a.getString(R.string.gif_film_making), 8000);
            Look.main(() -> h.a.finish());
            Look.sleep(20000);
            if (sheets() != 0) throw new AssertionError(sheets() + " sheets are left in the closed project");
        }));
    }
}
