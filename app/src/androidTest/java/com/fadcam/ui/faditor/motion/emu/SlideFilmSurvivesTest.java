package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.slides.SlideRenderer;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The page process is lost while a card is drawn for the film (see {@link SlideViewSurvivesTest}): the app lives, the card
 * is reported as not drawn, in plain words, no half or blank card is left for a film to use, and the next try works.
 */
@RunWith(AndroidJUnit4.class)
public final class SlideFilmSurvivesTest {

    @Test public void aCardLostWhileItIsDrawnIsNotInTheFilm() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        FaditorProject p = new FaditorProject("TEST card film survives");
        File dir = new ProjectStorage(app).projectDir(p.getId());
        TextOverlayItem card = SlideViewSurvivesTest.card(dir, 8000);        // long enough to be caught half way
        p.getTimeline().addTextOverlay(card);
        AtomicReference<String> said = new AtomicReference<>("nothing said");
        Thread film = new Thread(() -> said.set(SlideRenderer.renderOverlayOne(app, dir, card)));
        film.start();
        int half = 0;
        for (int i = 0; i < 400 && (half = drawn(dir)) < 5; i++) Thread.sleep(50);
        assertTrue("it is being drawn: " + half, half >= 5 && film.isAlive());
        SlideViewSurvivesTest.crash(app);
        MotionEmu.log("the app lives; pictures so far " + drawn(dir) + ", still drawing " + film.isAlive());
        film.join(20_000);
        assertTrue("it does not wait for minutes", !film.isAlive());
        MotionEmu.log("said: " + said.get());
        assertNotNull("not drawn, and said so", said.get());
        int words = app.getResources().getIdentifier("slide_draw_stopped", "string", app.getPackageName());
        assertTrue("there are words for it", words != 0);
        assertEquals("in plain words", app.getString(words), said.get());
        assertEquals("no picture of it is left", 0, drawn(dir));
        assertEquals("it still waits to be drawn", 1, SlideRenderer.collectUnrenderedOverlays(dir, p).size());

        assertNull("the next try works", SlideRenderer.renderOverlayOne(app, dir, card));
        assertTrue("nothing waits", SlideRenderer.collectUnrenderedOverlays(dir, p).isEmpty());
        File frames = new File(Uri.parse(card.getGeneratedSource().renderSequenceDir).getPath());
        File[] all = frames.listFiles();
        assertNotNull(all);
        java.util.Arrays.sort(all);
        for (File f : new File[]{all[0], all[all.length / 2], all[all.length - 1]}) {
            Bitmap b = BitmapFactory.decodeFile(f.getPath());
            MotionEmu.save(b, new File(MotionEmu.dir("card-survives"), "film-" + f.getName()));
            assertEquals("the red box is whole in " + f.getName(), 90_000, SlideViewSurvivesTest.count(b, SlideViewSurvivesTest.RED), 900);
            assertTrue("the green is there", SlideViewSurvivesTest.count(b, SlideViewSurvivesTest.GREEN) > 300_000);
        }
    }

    /** The pictures of cards anywhere in the project. */
    private static int drawn(File f) {
        File[] all = f.listFiles();
        if (all == null) return f.getName().matches("frame\\d+\\.png") ? 1 : 0;
        int n = 0;
        for (File k : all) n += drawn(k);
        return n;
    }
}
