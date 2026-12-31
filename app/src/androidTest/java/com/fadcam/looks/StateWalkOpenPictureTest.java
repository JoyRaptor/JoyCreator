package com.fadcam.looks;

import android.graphics.Color;
import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.SolidColourFile;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

/**
 * STU-openblack: a project opened shows its film, the playhead at its start and nothing touched. First with the app just started, then
 * left and opened again three times, with layers over it, and with a black clip before the film (there black is right until the film).
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkOpenPictureTest {
    /** From the editor being there; the cloud's emulator is slow. */
    private static final long WITHIN = 5000;

    @Test public void theFilmIsThere() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-open")) {
            StateWalkOpenHand o = new StateWalkOpenHand(h);
            File film = new File(Look.app().getFilesDir(), "TEST_walk_open.mp4");
            StateWalkFilmMaker.make(film, 30, 120, false);
            h.look.step("0-the-film-itself", () -> { if (!o.firstPicture(film)) throw new AssertionError("the test's film begins black"); });
            FaditorProject p = new FaditorProject("TEST walk open");
            p.getTimeline().addClip(StateWalkOpenHand.clip(film, 4000));
            p.setTrueLayerOrder(true);
            o.save(p);
            h.look.step("1-app-just-started", () -> o.shows("just started", o.open("1-just-started"), WITHIN));
            for (int i = 1; i <= 3; i++) {
                String name = "2-opened-again-" + i;
                h.look.step(name, () -> { o.leave(); o.shows(name, o.open(name), WITHIN); });
            }
            o.leave();
            o.delete();

            FaditorProject layers = StateWalkFilmHand.project("open layers");
            o.save(layers);
            h.look.step("3-with-layers", () -> o.shows("with layers", o.open("3-with-layers"), WITHIN));
            h.look.step("4-with-layers-again", () -> { o.leave(); o.shows("with layers again", o.open("4-with-layers-again"), WITHIN); });
            o.leave();
            o.delete();

            FaditorProject later = new FaditorProject("TEST walk open later");
            Clip black = new Clip(SolidColourFile.ensure(Look.app(), Color.BLACK, 0f), 1500);
            black.setImageClip(true);
            black.setOutPointMs(1500);
            later.getTimeline().addClip(black);
            later.getTimeline().addClip(StateWalkOpenHand.clip(film, 4000));
            later.setTrueLayerOrder(true);
            o.save(later);
            h.look.step("5-the-film-starts-later", () -> {
                if (o.open("5-later") >= 0) throw new AssertionError("the film shows where the black clip is");
            });
            h.look.step("6-the-playhead-put-on-it", () -> {
                h.playhead(2500);
                o.shows("the playhead put on the film", o.watch("6-later-on-the-film", SystemClock.uptimeMillis()), WITHIN);
            });
            o.leave();
            o.delete();
            h.end();
        }
    }
}
