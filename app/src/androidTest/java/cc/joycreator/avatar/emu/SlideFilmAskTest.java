package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.export.ExportService;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;

/**
 * A film with a full-screen card that can't be drawn: what the export's own process does when the card's film file is
 * missing, and the real editor, which asks before the film is made and offers no film with a hole. A card on top, which may
 * be left out, is in {@link SlideFilmLeftOutTest}.
 */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)   // the one that fails an export goes last: the next editor would tell of it, over the question
public final class SlideFilmAskTest extends SlideFilmAsk {

    /** The export's own process, given a full-screen card without its film file: no film with a hole that nobody speaks of. */
    @Test public void theExportItselfWithoutTheCardsFilm() throws Exception {
        FaditorProject p = project("TEST ask export");
        File dir = new ProjectStorage(app).projectDir(p.getId());
        p.getTimeline().addClip(film(60));
        p.getTimeline().addClip(fullScreen(dir));
        File snap = new File(app.getFilesDir(), "faditor/export_snapshot_" + java.util.UUID.randomUUID() + ".json");
        snap.getParentFile().mkdirs();
        try (FileOutputStream o = new FileOutputStream(snap)) { o.write(new ProjectStorage(app).toJson(p).getBytes(StandardCharsets.UTF_8)); }
        Ears ears = new Ears();
        app.startForegroundService(new Intent(app, ExportService.class).setAction(ExportService.ACTION_START_EXPORT)
                .putExtra(ExportService.EXTRA_PROJECT_SNAPSHOT_PATH, snap.getAbsolutePath()).putExtra(ExportService.EXTRA_AUDIO_ONLY, false)
                .putExtra(ExportService.EXTRA_OUTPUT_FILE_NAME, "TEST ask export"));
        ears.await();
        if (ears.film == null) {
            assertNotNull("it says why", ears.why);
            return;
        }
        look(ears.film, "export-hole", 1000, 3000);
        assertNotNull("a film was made without the card, and not a word about it", ears.notes);
    }

    @Test public void aFullScreenCardIsNeverLeftOut() throws Exception {
        FaditorProject p = project("TEST ask full");
        File dir = new ProjectStorage(app).projectDir(p.getId());
        p.getTimeline().addClip(film(60));
        p.getTimeline().addClip(fullScreen(dir));
        Clip named = fullScreen(dir);
        named.setName("Closing title");
        p.getTimeline().addClip(named);
        open(p);
        export();
        assertNotNull("the editor asks", Emu.find("Something is missing", 120_000));
        shows("full-1-asks");
        assertNotNull("one question names them all", Emu.find("This couldn't be drawn, and the film can't be made without it:\nCard at 0:02\nClosing title, at 0:04", 30_000));
        assertNull("a film with a hole is not offered", Emu.find("=Export anyway", 500));
        Emu.tapText("=Try again", 30_000);
        Emu.sleep(2500);
        assertNotNull("the same question again", Emu.find("Something is missing", 120_000));
        Emu.tapText("=Cancel", 30_000);
        for (int i = 0; i < 60 && Emu.find("Something is missing", 0) != null; i++) Emu.sleep(500);
        assertNull("the question is gone", Emu.find("Something is missing", 500));
        assertNotNull("the card's place is not left black: it says why", Emu.find("This card's page is missing, so it can't be shown here", 30_000));
        shows("full-2-back-at-the-card");
        long[] at = new long[1];
        for (int i = 0; i < 60 && at[0] < 2000; i++) {
            Emu.sleep(500);
            Emu.ins().runOnMainSync(() -> at[0] = head());
        }
        assertTrue("at the first card: " + at[0], at[0] >= 2000 && at[0] < 2100);
        assertTrue("in the editor", !editor.isFinishing());
    }

    private long head() {
        try {
            Field f = FaditorEditorActivity.class.getDeclaredField("lastPlayheadAbsoluteMs");
            f.setAccessible(true);
            return f.getLong(editor);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("where is the playhead", e);
        }
    }
}
