package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.effects.LutManager;
import com.fadcam.ui.faditor.fx.FxGradeMigration;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk, the looks' colour tables (STU-lookprev), beside StateWalkLookTablesTest: a look on a cropped clip, on a still, at half
 * the strength, on a clip whose sliders have become effect cards, and on a clip that has nothing else.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkLookShapesTest {
    @Test public void shapesStrengthAndCards() throws Exception {
        try (StateWalkLookHand w = new StateWalkLookHand("walk-tables-made")) {
            StateWalkMaskHand h = w.h;
            w.ownFilms();
            FaditorProject p = StateWalkShapeHand.films("look tables made", "A2000 B2000");
            Clip cut = p.getTimeline().getClip(0), half = p.getTimeline().getClip(1);
            cut.setCustomCropBounds(0.2f, 0, 0.6f, 1);
            StateWalkLookHand.look(cut, LutManager.BUILTIN_WARM, 1);
            StateWalkLookHand.look(half, LutManager.BUILTIN_COOL, 0.5f);
            Clip still = new Clip(Uri.fromFile(StateWalkMaskHand.flat("blue", StateWalkMaskHand.BLUE)), 3_600_000);
            still.setImageClip(true);
            still.setOutPointMs(2000);
            StateWalkLookHand.look(still, LutManager.BUILTIN_TEAL_ORANGE, 1);
            p.getTimeline().addClip(still);
            // As older projects have it: the sliders became effect cards when it was reopened, so they come after the table.
            Clip cards = StateWalkShapeHand.clip('A', 2000);
            cards.getEffectStack().setContrast(0.2f);
            cards.getEffectStack().setSaturation(1.3f);
            if (!FxGradeMigration.migrate(cards.getEffectStack(), cards.getOrCreateFx())) throw new AssertionError("no cards were made");
            StateWalkLookHand.look(cards, LutManager.BUILTIN_PUNCHY, 1);
            p.getTimeline().addClip(cards);
            w.open(p);
            if (!h.project().getTimeline().getClip(3).getEffectStack().isFxMigrated()) throw new AssertionError("the last clip's sliders are no cards");
            Bitmap[] seen = w.sees("1-made", StateWalkLookHand.AT);
            w.step("1-black-beside-the-cropped-clip", () -> {
                for (int x : new int[]{8, StateWalkMaskHand.W - 8}) {
                    int c = seen[0].getPixel(x, StateWalkMaskHand.H / 2);
                    h.look.info("beside the cropped clip: " + Integer.toHexString(c));
                    if (Math.max(Color.red(c), Math.max(Color.green(c), Color.blue(c))) > 10) throw new AssertionError("beside the cropped clip stands " + Integer.toHexString(c));
                }
            });
            String film = w.export();
            String[] of = {"cropped", "half-strength", "still", "cards"};
            for (int i = 0; i < of.length; i++) w.film(film, "2-" + of[i], StateWalkLookHand.AT[i], seen[i]);
            h.end();
        }
    }

    /** Reopened, its cards all taken off, only the table left, and nothing else in the project that needs the GL preview. */
    @Test public void onlyTheTableIsLeft() throws Exception {
        try (StateWalkLookHand w = new StateWalkLookHand("walk-tables-only")) {
            w.ownFilms();
            FaditorProject p = StateWalkShapeHand.films("look tables only", "A2000");
            p.setTrueLayerOrder(false);
            StateWalkLookHand.look(p.getTimeline().getClip(0), LutManager.BUILTIN_WARM, 1).setFxMigrated(true);
            w.open(p);
            Bitmap seen = w.see(StateWalkLookHand.AT[0], "1-only");
            w.film(w.export(), "2-only", StateWalkLookHand.AT[0], seen);
            w.h.end();
        }
    }
}
