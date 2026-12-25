package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.motion.emu.SlideViewSurvivesTest;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

/**
 * A film with a card on top that can't be drawn: the real editor asks, and the card is left out only when the person says so.
 * By itself, because a real film is made: on a slow emulator that alone takes most of the time a class may have.
 */
@RunWith(AndroidJUnit4.class)
public final class SlideFilmLeftOutTest extends SlideFilmAsk {

    @Test public void aCardOnTopIsLeftOutOnlyWhenThePersonSaysSo() throws Exception {
        FaditorProject p = project("TEST ask on top");
        File dir = new ProjectStorage(app).projectDir(p.getId());
        p.getTimeline().addClip(film(270));
        TextOverlayItem bad = SlideViewSurvivesTest.card(dir, 8000);
        bad.setName("Opening words");
        p.getTimeline().addTextOverlay(bad);
        TextOverlayItem good = SlideViewSurvivesTest.card(dir, 900);
        good.setTimeRange(8000, 8900);
        p.getTimeline().addTextOverlay(good);
        open(p);
        String badHash = bad.getGeneratedSource().contentHash, goodHash = good.getGeneratedSource().contentHash;
        // The editor draws both by itself when it opens. Then the first card's pictures go, as when the phone cleans up.
        for (int i = 0; i < 480 && (drawn(frames(dir, badHash)) < 240 || drawn(frames(dir, goodHash)) < 27); i++) Emu.sleep(500);
        editor = SlideViewSurvivesTest.editorInFront();
        assertEquals("both are drawn", 240 + 27, drawn(frames(dir, badHash)) + drawn(frames(dir, goodHash)));
        for (File f : frames(dir, badHash).listFiles()) assertTrue(f.delete());
        long goodAt = new File(frames(dir, goodHash), "frame0000.png").lastModified();

        export();
        crashWhileDrawing(dir, badHash);
        crashWhileDrawing(dir, badHash);
        assertNotNull("the editor asks before there is a film", Emu.find("Something is missing", 120_000));
        assertNotNull("and names the card", Emu.find("This couldn't be drawn, so the film would be made without it:\nOpening words, at 0:00", 30_000));
        assertNull("only that one", Emu.find("Card at", 500));
        shows("top-1-asks");

        Emu.tapText("=Try again", 30_000);
        crashWhileDrawing(dir, badHash);
        assertNotNull("it fails again: the same question, no loop and no dead end", Emu.find("Something is missing", 120_000));
        assertNotNull(Emu.find("=Try again", 30_000));
        shows("top-2-asks-again");
        assertEquals("the other card was not drawn again", goodAt, new File(frames(dir, goodHash), "frame0000.png").lastModified());

        Ears ears = new Ears();
        Emu.tapText("=Export anyway", 30_000);
        ears.await();
        assertNotNull("the film is made: " + ears.why, ears.film);
        int[] green = look(ears.film, "top-film", 4000, 8450);
        assertTrue("without the card that couldn't be drawn: " + green[0], green[0] < 500);
        assertTrue("with the one that could: " + green[1], green[1] > 20_000);
    }
}
