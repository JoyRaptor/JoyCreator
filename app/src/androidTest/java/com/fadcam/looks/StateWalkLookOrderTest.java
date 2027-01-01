package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Color;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.effects.LutManager;
import com.fadcam.ui.faditor.fx.FxGradeMigration;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

/** STATE walk, the looks' colour tables (STU-lookprev), beside StateWalkLookTablesTest: a look and the sliders on one clip. */
@RunWith(AndroidJUnit4.class)
public final class StateWalkLookOrderTest {
    /**
     * One order, the table and then the sliders: the colours pulled out under a warm look leave a plain grey. The other way round it is a
     * warm grey. The first clip by the Filter sheet, just now; the second as older projects have it, its sliders on cards.
     */
    @Test public void aLookAndSlidersTogether() throws Exception {
        try (StateWalkLookHand w = new StateWalkLookHand("walk-tables-order")) {
            StateWalkMaskHand h = w.h;
            StateWalkEditHand e = w.e;
            w.ownFilms();
            FaditorProject p = StateWalkShapeHand.films("look tables order", "A2000 B2000");
            Clip cards = p.getTimeline().getClip(1);
            cards.getEffectStack().setSaturation(0);
            if (!FxGradeMigration.migrate(cards.getEffectStack(), cards.getOrCreateFx())) throw new AssertionError("no cards were made");
            StateWalkLookHand.look(cards, LutManager.BUILTIN_WARM, 1);
            w.open(p);
            w.time("choose Warm and pull the sliders", () -> {
                e.filterSheet(0, StateWalkLookHand.AT[0]);
                e.inSheet("Warm");
                e.pullInSheet("Saturation", 0);
                e.pullInSheet("Temperature", 0);      // the chip sets it too, and it colours the grey again
                h.look.shot("warm-and-no-colour");
                Look.back();
                Look.sleep(1000);
            });
            long[] at = {StateWalkLookHand.AT[0], StateWalkLookHand.AT[1]};
            String[] of = {"sheet", "cards"};
            Bitmap[] seen = w.sees("1-order", at);
            for (int i = 0; i < 2; i++) { int k = i; w.step("1-" + of[i] + "-plain-grey", () -> grey(h, "preview, " + of[k], seen[k])); }
            String film = w.export();
            for (int i = 0; i < 2; i++) {
                int k = i;
                w.step("2-" + of[i] + "-the-film-is-the-preview", () -> {
                    Bitmap f = e.film(film, "2-" + of[k], new long[]{at[k]}, new Bitmap[]{seen[k]}, 0, 1, StateWalkMaskHand.SAME, false)[0];
                    w.near(of[k] + ", film against preview", f, seen[k], 0);
                    grey(h, "film, " + of[k], f);
                });
            }
            Look.sleep(8000);      // the notice that the film is saved lies over the button at the top for some seconds
            w.time("leave and reopen", () -> h.leaveAndReopen());
            e.same("3-reopened", at, w.sees("3-reopened", at), seen);
            h.end();
        }
    }

    /** Red, green and blue alike: how far they lie apart on the average point, of 255. */
    private static void grey(StateWalkMaskHand h, String name, Bitmap b) {
        double red = 0, blue = 0;
        for (int y = 0; y < b.getHeight(); y++) for (int x = 0; x < b.getWidth(); x++) {
            int c = b.getPixel(x, y);
            red += Color.red(c) - Color.green(c);
            blue += Color.blue(c) - Color.green(c);
        }
        double n = b.getWidth() * (double) b.getHeight();
        String line = String.format(java.util.Locale.ROOT, "%s: red lies %.1f and blue %.1f from green, of 255", name, red / n, blue / n);
        h.look.info(line);
        if (Math.max(Math.abs(red), Math.abs(blue)) / n > 4) throw new AssertionError(line);
    }
}
