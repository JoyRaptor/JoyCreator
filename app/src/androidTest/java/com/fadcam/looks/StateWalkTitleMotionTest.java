package com.fadcam.looks;

import android.graphics.Bitmap;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk, titles and their animation (rows 303 and 167): a title that lies between a standing picture and a moving one mixed in
 * with Multiply rises word by word and leaves again; another, made with the strip's Text and typed, is written letter by letter over a
 * cut of the film. Both by the drawer's motion button. Then Undo and Redo, the typed title cut in two, the first film shortened,
 * leaving and opening, and the film held against the paused preview in the middle of each move. Counters and timers are not walked.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkTitleMotionTest {
    private static final long[] AT = {600, 900, 1300, 1700, 2600, 3300, 5000};

    @Test public void twoTitlesArriveAndLeave() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-title-motion")) {
            StateWalkTitleHand t = new StateWalkTitleHand(h);
            FaditorProject p = StateWalkTitleHand.films("title motion", 0.84f, 0.24f, 500, 5500);
            StateWalkTitleHand.title(p, "OLD MILL", 0.84f, 0.16f, 500, 3500);
            t.f.ownFilms();
            h.open(p);

            TextOverlayItem typed = t.addTitle(1000, "WIDE RIVER");
            Bitmap[] still = h.previews("1-still", AT);
            int before = h.steps();
            int[] low = new int[AT.length], high = new int[AT.length];
            for (int i = 0; i < AT.length; i++) {
                low[i] = StateWalkTitleHand.white(still[i], 0.7f, 1);
                high[i] = StateWalkTitleHand.white(still[i], 0.4f, 0.62f);
            }
            h.look.info("white points before any motion, low title " + java.util.Arrays.toString(low) + ", typed title " + java.util.Arrays.toString(high));

            // The seeded title: Rise by Word, and it leaves from 3 s on.
            h.playhead(1500);       // the green picture is left of the spot touched
            t.drawer(h.item("OLD MILL"), 0.6f, 0.84f, "Text");
            t.motion("Word", "Rise");
            h.letGo();
            h.playhead(1500);
            t.drawer(h.item("OLD MILL"), 0.6f, 0.84f, "Text");
            h.playhead(3000);
            h.pressInDrawer("Exit starts here");
            h.look.shot("exit-set");
            h.letGo();

            // The typed one: Type by Letter.
            h.playhead(3000);
            t.drawer(typed, 0.5f, 0.5f, "Text");
            t.motion("Letter", "Type");
            h.letGo();
            h.look.info("the low title moves " + told(h.item("OLD MILL")) + "; the typed one " + told(typed));
            int after = h.steps();
            Bitmap[] moved = h.previews("2-moved", AT);
            for (int i = 0; i < AT.length; i++) {
                low[i] = StateWalkTitleHand.white(moved[i], 0.7f, 1);
                high[i] = StateWalkTitleHand.white(moved[i], 0.4f, 0.62f);
            }
            h.look.info("white points in motion, low title " + java.util.Arrays.toString(low) + ", typed title " + java.util.Arrays.toString(high));
            h.look.step("2-the-low-title-arrives-and-leaves", () -> {
                if (low[0] > low[2] * 0.8 || low[5] > low[2] * 0.8) throw new AssertionError("it does not come in or go out: " + java.util.Arrays.toString(low));
                h.same("settled", moved[4], still[4]);
            });
            h.look.step("2-the-typed-title-is-written", () -> {
                if (high[2] >= high[3] || high[3] >= high[4]) throw new AssertionError("its letters do not come one after the other: " + java.util.Arrays.toString(high));
                h.same("all there", moved[6], still[6]);
            });

            h.look.step("3-undone-and-done-again", () -> {
                h.undoTo(before);
                h.same("undone", h.preview(1300, "3-undone"), still[2]);
                h.redoTo(after);
                h.same("done again", h.preview(1300, "3-redone"), moved[2]);
            });
            h.redoTo(after);

            t.splitLayer(typed, 4200);
            Bitmap[] cut = h.previews("4-cut", AT);
            t.same("4-a-cut-changes-nothing", AT, cut, moved);
            t.f.pullEnd(0, true, -300);
            Bitmap[] done = h.previews("5-shorter", AT);
            h.look.step("5-before-the-shorter-end", () -> h.same("the titles before it", done[1], moved[1]));

            h.leaveAndReopen();
            t.same("6-reopened", AT, h.previews("6-reopened", AT), done);
            h.look.step("7-the-film-is-the-preview", () -> t.film(h.export(), "7-film", AT, done));
            h.end();
        }
    }

    private static String told(TextOverlayItem o) {
        return o.getTextAnimPreset() + " by " + o.getTextAnimGranularity() + ", in " + o.getTextAnimInPct() + ", out " + o.getTextAnimOutPct();
    }
}
