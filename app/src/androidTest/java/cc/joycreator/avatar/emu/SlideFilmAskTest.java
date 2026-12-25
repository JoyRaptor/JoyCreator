package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.export.ExportService;
import com.fadcam.ui.faditor.export.ExportSheetParts;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.ExportSettings;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.GeneratedSource;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.motion.emu.MotionFootageTransitionTest;
import com.fadcam.ui.faditor.motion.emu.SlideViewSurvivesTest;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.After;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * A film with a card that can't be drawn. First what the export's own process does when a full-screen card's film file is
 * missing; then the real editor, which asks before the film is made: a card on top may be left out if the person says so,
 * a full-screen card may not, and nothing is ever left out unsaid.
 */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)   // the one that fails an export goes last: the next editor would tell of it, over the question
public final class SlideFilmAskTest {

    private final Context app = Emu.ins().getTargetContext();
    private final File out = Emu.dir("slide-ask");
    private Activity editor;

    /** What an export came to: a film, or why not, and what it said it left out. */
    private final class Ears implements ExportSheetParts.Events {
        final CountDownLatch done = new CountDownLatch(1);
        volatile String film, why, notes;
        final BroadcastReceiver receiver = ExportSheetParts.receiver(this);
        Ears() { Emu.ins().runOnMainSync(() -> ExportSheetParts.listen(app, receiver)); }
        @Override public void onStarted() { }
        @Override public void onProgress(float v, int item, int items, long bytes, long etaMs, @Nullable String phase) { }
        @Override public void onFinalizing() { }
        @Override public void onCompletedNotes(@NonNull String n) { notes = n; }
        @Override public void onCompleted(@Nullable String o, boolean audioOnly, boolean copyToFolderFailed) { film = o; done.countDown(); }
        @Override public void onError(@Nullable String m, @Nullable String c) { why = m + " (" + c + ")"; done.countDown(); }
        @Override public void onCancelled() { why = "cancelled"; done.countDown(); }
        void await() throws Exception {
            try {
                assertTrue("the export ends", done.await(420, TimeUnit.SECONDS));
            } finally {
                app.unregisterReceiver(receiver);
            }
            Log.i(Emu.TAG, "export: film " + film + ", why not " + why + ", notes " + notes);
        }
    }

    private Clip film(int frames) throws Exception {
        File f = new File(app.getCacheDir(), "TEST_ask" + frames + ".mp4");
        MotionFootageTransitionTest.film(f, 640, 360, frames);
        long ms = frames * 1000L / 30;
        Clip c = new Clip(Uri.fromFile(f), ms);
        c.setOutPointMs(ms);
        return c;
    }

    private FaditorProject project(String name) {
        FaditorProject p = new FaditorProject(name);
        p.setCanvasPreset("9_16");
        p.getExportSettings().setResolution(ExportSettings.Resolution.SD_480P);
        return p;
    }

    /** A full-screen card of two seconds whose film was never drawn; its page is gone too, so it can't be. */
    private Clip fullScreen(File dir) {
        File never = new File(dir, "slides/never.mp4");
        Clip c = new Clip(Uri.fromFile(never), 2000);
        c.setOutPointMs(2000);
        c.setGeneratedSource(new GeneratedSource(GeneratedSource.MODE_FULLSCREEN, Uri.fromFile(new File(dir, "slides/never.html")).toString(), "never", 2000, 540, 960));
        return c;
    }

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

    // ---- the editor asks

    private void open(FaditorProject p) throws Exception {
        assertTrue(new ProjectStorage(app).save(p));
        app.startActivity(new Intent(app, FaditorEditorActivity.class).putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        editor = Emu.resumed(FaditorEditorActivity.class, 40_000);
        assertNotNull("the editor is up", editor);
    }

    @After public void close() {
        if (editor != null) Emu.ins().runOnMainSync(editor::finish);
        Emu.sleep(1500);
    }

    private void export() {
        Emu.ins().runOnMainSync(() -> {
            try {
                Method m = FaditorEditorActivity.class.getDeclaredMethod("startOutOfProcessExport", boolean.class);
                m.setAccessible(true);
                m.invoke(editor, false);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("could not start an export", e);
            }
        });
    }

    private void shows(String name) throws Exception { Emu.save(Emu.screen(), new File(out, name + ".png")); }

    private static int drawn(File dir) {
        String[] f = dir.list((d, n) -> n.matches("frame\\d+\\.png"));
        return f == null ? 0 : f.length;
    }

    /** The folder of a card's pictures; its last part of the name follows the card, so it is found by its page's hash. */
    private static File frames(File dir, String hash) {
        File[] all = dir.listFiles();
        if (all != null) for (File f : all) {
            if (f.isDirectory() && f.getName().contains(hash)) return f;
            File in = f.isDirectory() ? frames(f, hash) : null;
            if (in != null) return in;
        }
        return null;
    }

    private void crashWhileDrawing(File dir, String hash) throws Exception {
        boolean begun = false;
        for (int i = 0; i < 1200 && !begun; i++) {
            File f = frames(dir, hash);
            int n = f == null ? 0 : drawn(f);
            begun = n >= 3 && n < 120;
            if (!begun) Emu.sleep(50);
        }
        assertTrue("the card is being drawn", begun);
        SlideViewSurvivesTest.crash(app, "chrome://crash");
        for (int i = 0; i < 40 && drawn(frames(dir, hash)) >= 3; i++) Emu.sleep(25);
    }

    @Test public void aCardOnTopIsLeftOutOnlyWhenThePersonSaysSo() throws Exception {
        FaditorProject p = project("TEST ask on top");
        File dir = new ProjectStorage(app).projectDir(p.getId());
        p.getTimeline().addClip(film(330));
        TextOverlayItem bad = SlideViewSurvivesTest.card(dir, 8000);
        bad.setName("Opening words");
        p.getTimeline().addTextOverlay(bad);
        TextOverlayItem good = SlideViewSurvivesTest.card(dir, 2900);
        good.setTimeRange(8000, 10_900);
        p.getTimeline().addTextOverlay(good);
        open(p);
        String badHash = bad.getGeneratedSource().contentHash, goodHash = good.getGeneratedSource().contentHash;
        // The editor draws both by itself when it opens. Then the first card's pictures go, as when the phone cleans up.
        for (int i = 0; i < 480 && (frames(dir, goodHash) == null || drawn(frames(dir, goodHash)) < 87); i++) Emu.sleep(500);
        Emu.sleep(4000);
        assertEquals("both are drawn", 240, drawn(frames(dir, badHash)));
        for (File f : frames(dir, badHash).listFiles()) assertTrue(f.delete());
        long goodAt = new File(frames(dir, goodHash), "frame0000.png").lastModified();

        export();
        crashWhileDrawing(dir, badHash);
        crashWhileDrawing(dir, badHash);
        assertNotNull("the editor asks before there is a film", Emu.find("Something is missing", 30_000));
        assertNotNull("and names the card", Emu.find("This couldn't be drawn, so the film would be made without it:\nOpening words, at 0:00", 2000));
        assertNull("only that one", Emu.find("Card at", 500));
        shows("top-1-asks");

        Emu.tapText("=Try again", 3000);
        crashWhileDrawing(dir, badHash);
        assertNotNull("it fails again: the same question, no loop and no dead end", Emu.find("Something is missing", 30_000));
        assertNotNull(Emu.find("=Try again", 2000));
        shows("top-2-asks-again");
        assertEquals("the other card was not drawn again", goodAt, new File(frames(dir, goodHash), "frame0000.png").lastModified());

        Ears ears = new Ears();
        Emu.tapText("=Export anyway", 3000);
        ears.await();
        assertNotNull("the film is made: " + ears.why, ears.film);
        int[] green = look(ears.film, "top-film", 4000, 9500);
        assertTrue("without the card that couldn't be drawn: " + green[0], green[0] < 500);
        assertTrue("with the one that could: " + green[1], green[1] > 20_000);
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
        Emu.sleep(6000);
        export();
        assertNotNull("the editor asks", Emu.find("Something is missing", 30_000));
        shows("full-1-asks");
        assertNotNull("one question names them all", Emu.find("This couldn't be drawn, and the film can't be made without it:\nCard at 0:02\nClosing title, at 0:04", 2000));
        assertNull("a film with a hole is not offered", Emu.find("=Export anyway", 500));
        Emu.tapText("=Try again", 3000);
        Emu.sleep(2500);
        assertNotNull("the same question again", Emu.find("Something is missing", 30_000));
        Emu.tapText("=Cancel", 3000);
        Emu.sleep(2500);
        assertNull("the question is gone", Emu.find("Something is missing", 500));
        shows("full-2-back-at-the-card");
        long[] at = new long[1];
        Emu.ins().runOnMainSync(() -> at[0] = head());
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

    /** Pictures of the film at these moments, and how many of their points are the card's green. */
    private int[] look(String film, String name, long... ms) throws Exception {
        Emu.sleep(2500);
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        int[] green = new int[ms.length];
        try {
            r.setDataSource(Emu.exportedFile(app, film, name + ".mp4").getAbsolutePath());
            Log.i(Emu.TAG, name + " lasts " + r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION) + " ms");
            for (int i = 0; i < ms.length; i++) {
                Bitmap b = r.getFrameAtTime(ms[i] * 1000, MediaMetadataRetriever.OPTION_CLOSEST);
                if (b == null) {
                    Log.i(Emu.TAG, name + " has no picture at " + ms[i]);
                    continue;
                }
                Emu.save(b, new File(out, name + "-" + ms[i] + ".png"));
                green[i] = SlideViewSurvivesTest.count(b.copy(Bitmap.Config.ARGB_8888, false), SlideViewSurvivesTest.GREEN);
            }
            return green;
        } finally {
            r.release();
            Emu.trashExported(app, film);
        }
    }
}
