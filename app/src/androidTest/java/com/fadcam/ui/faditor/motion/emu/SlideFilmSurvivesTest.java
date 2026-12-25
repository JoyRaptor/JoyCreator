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
 * is drawn once more; lost again it is reported as not drawn, in plain words, and no half or blank card is left for a film.
 */
@RunWith(AndroidJUnit4.class)
public final class SlideFilmSurvivesTest {

    private final Context app = MotionEmu.ins().getTargetContext();
    private final FaditorProject p = new FaditorProject("TEST card film survives");
    private final File dir = new ProjectStorage(app).projectDir(p.getId());
    private final AtomicReference<String> said = new AtomicReference<>("nothing said");
    private TextOverlayItem card;

    private Thread draw() throws Exception {
        card = SlideViewSurvivesTest.card(dir, 8000);                        // long enough to be caught half way
        p.getTimeline().addTextOverlay(card);
        Thread film = new Thread(() -> said.set(SlideRenderer.renderOverlayOne(app, dir, card)));
        film.start();
        return film;
    }

    private void loseItHalfWay(Thread film, String how) throws Exception {
        int half = 0;
        for (int i = 0; i < 2400 && film.isAlive() && (half = drawn(dir)) < 5; i++) Thread.sleep(50);
        assertTrue("it is being drawn: " + half, half >= 5 && film.isAlive());
        long begun = begun(dir);
        SlideViewSurvivesTest.crash(app, how);
        MotionEmu.log("the app lives; pictures so far " + drawn(dir) + ", still drawing " + film.isAlive());
        for (int i = 0; i < 1200 && begun(dir) == begun; i++) Thread.sleep(50);  // the half card is thrown away
    }

    @Test public void lostOnceItIsDrawnOnceMore() throws Exception {
        Thread film = draw();
        loseItHalfWay(film, "chrome://crash");
        film.join(240_000);
        assertNull("drawn after all, and nothing to say", said.get());
        whole("once");
    }

    @Test public void lostTwiceItSaysSo() throws Exception {
        Thread film = draw();
        loseItHalfWay(film, "chrome://crash");
        loseItHalfWay(film, "chrome://crash");
        film.join(90_000);                                                    // the wait for a card that stands still is 144 seconds
        assertTrue("it does not wait for minutes", !film.isAlive());
        MotionEmu.log("said: " + said.get());
        assertNotNull("not drawn, and said so", said.get());
        int words = app.getResources().getIdentifier("slide_draw_stopped", "string", app.getPackageName());
        assertTrue("there are words for it", words != 0);
        assertEquals("in plain words", app.getString(words), said.get());
        assertEquals("no picture of it is left", 0, drawn(dir));
        assertEquals("it still waits to be drawn", 1, SlideRenderer.collectUnrenderedOverlays(dir, p).size());
        assertNotNull("by itself the app doesn't try that card again", SlideRenderer.renderAllOverlays(app, dir, SlideRenderer.collectUnrenderedOverlays(dir, p)));
        assertEquals("not even begun", 0, drawn(dir));
        assertNull("but when the person asks, it does", SlideRenderer.renderOverlayOne(app, dir, card));
        whole("twice");
    }

    @Test public void aPhoneShortOfMemoryGetsMoreTries() throws Exception {
        Thread film = draw();
        loseItHalfWay(film, "chrome://kill");
        loseItHalfWay(film, "chrome://kill");
        film.join(240_000);
        assertNull("drawn after all", said.get());
        whole("memory");
    }

    private void whole(String name) throws Exception {
        assertTrue("nothing waits", SlideRenderer.collectUnrenderedOverlays(dir, p).isEmpty());
        File frames = new File(Uri.parse(card.getGeneratedSource().renderSequenceDir).getPath());
        File[] all = frames.listFiles();
        assertNotNull(all);
        assertEquals("every picture is there", 240, all.length);
        java.util.Arrays.sort(all);
        for (File f : new File[]{all[0], all[all.length / 2], all[all.length - 1]}) {
            Bitmap b = BitmapFactory.decodeFile(f.getPath());
            MotionEmu.save(b, new File(MotionEmu.dir("card-survives"), "film-" + name + "-" + f.getName()));
            assertEquals("the red box is whole in " + f.getName(), 90_000, SlideViewSurvivesTest.count(b, SlideViewSurvivesTest.RED), 900);
            assertTrue("the green is there", SlideViewSurvivesTest.count(b, SlideViewSurvivesTest.GREEN) > 300_000);
        }
    }

    /** When the card's first picture was written; 0 while there is none. */
    private static long begun(File f) {
        if (f.getName().equals("frame0000.png")) return f.lastModified();
        long at = 0;
        File[] all = f.listFiles();
        if (all != null) for (File k : all) at = Math.max(at, begun(k));
        return at;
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
