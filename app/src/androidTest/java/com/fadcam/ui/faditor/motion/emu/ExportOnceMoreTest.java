package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.net.Uri;
import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Method;

/**
 * STU-exportretry: when the phone's video encoder stops in the middle of an export, the export is made once more by
 * itself. The encoder is the test's own (the debug door's {@code encoder_fails}): at a given picture it throws the real
 * fault, a video encoder's "encoding failed". The editor is open on the project, its export made small.
 * Coming and going: {@link ExportOnceMoreReturnTest}; a long film's parts: {@link ExportOnceMorePartsTest}.
 *
 * <p>Nothing here names what only the new code has, so the same file runs on the code before it, where
 * {@link #stoppedOnceIsMadeInTheSecondTry} and {@link #stoppedTwiceIsToldAndCanBeTriedAgain} must fail.</p>
 */
@RunWith(AndroidJUnit4.class)
public class ExportOnceMoreTest extends ExportWalk {
    // ── the two cases that are red on the code before ─────────────────

    @Test public void stoppedOnceIsMadeInTheSecondTry() throws Exception {
        String before = saved();
        export(STOPS_AT, true);
        waitFor(STARTED, 60);
        madeSmall();
        waitFor(ONCE_MORE, 90);
        waitUntil("the preview lets its players go", 5, () -> !playerThere());
        // The bar and the words: screen and notice say "once more"
        waitUntil("the notice says it", 5, () -> notices().contains("Trying once more"));
        assertEquals("the export screen's title", "Trying once more…", title());
        // An edit meanwhile: kept and saved, and not in this film
        main(() -> {
            project().getTimeline().addClip(new Clip(Uri.fromFile(film), FILM_MS));
            call("saveProjectNow");
            return null;
        });
        waitUntil("the second try moves on", 60, () -> secondTryProgress() > 0);
        waitUntil("the preview is back", 10, this::playerThere);
        assertTrue("the notice still says it: " + notices(), notices().contains("Trying once more"));
        assertPausedAtHead();
        shot("second-try");
        Intent done = waitFor(COMPLETED, 120);
        assertEquals("one second try", 1, count(ONCE_MORE));
        assertEquals("the export screen is not opened again", 1, count(STARTED));
        assertEquals("nothing failed", 0, count(ERROR));
        File made = new File(String.valueOf(done.getStringExtra("output_path")));
        MotionEmu.log("once-more film " + made + " " + made.length());
        assertTrue("the film is there: " + made, made.length() > 0);
        assertEquals("the project as it was when Export was pressed", FILM_MS, lengthOf(made), 400);
        assertNoHalfFilm(made.getParentFile());
        waitUntil("the edit is saved", 10, () -> new ProjectStorage(app).load(project.getId()).getTimeline().getClipCount() == 2);
        assertFalse("the edit changed the project", before.equals(saved()));
        //noinspection ResultOfMethodCallIgnored
        made.delete();
    }

    @Test public void stoppedTwiceIsToldAndCanBeTriedAgain() throws Exception {
        String before = saved();
        export(STOPS_AT, false);
        Intent failed = waitFor(ERROR, 180);
        Thread.sleep(6000);   // a third try would begin in this time
        assertEquals("exactly one second try", 1, count(ONCE_MORE));
        assertEquals("told once", 1, count(ERROR));
        assertEquals("ExportEncoderGaveUp", failed.getStringExtra("error_class"));
        String shown = failureWords();
        shot("stopped-twice");
        assertTrue("its own words (got: " + shown + ")", shown.contains("The phone stopped twice while making this film"));
        assertTrue("Retry is offered (got: " + shown + ")", ExportSnapshotFailTest.hasLine(shown, "Retry"));
        assertTrue("the notice has the words: " + notices(), notices().contains("The phone stopped twice"));
        assertEquals("the project is untouched", before, saved());
        assertNoHalfFilm(exportsFolder());
        assertEquals("nothing is left to carry on", 0, jobsOnTheList());
    }

    // ── the folder the person chose ───────────────────────────────────

    /**
     * There the film is written straight into the folder, and a half one is taken out of it on a thread of its own. The
     * encoder stops in both tries, so no film ever arrives: the folder must be as it was, and never hold two half films.
     */
    @Test public void noHalfFilmStaysInTheChosenFolder() throws Exception {
        org.junit.Assume.assumeTrue("SKIPPED: no Joy Creator folder is chosen here",
                com.fadcam.joyfolder.android.JoyFolderHome.isReachable(app));
        java.util.Set<String> before = halfInTheFolder();
        export(STOPS_AT, false);
        int most = 0;
        for (long end = SystemClock.uptimeMillis() + 240_000L; SystemClock.uptimeMillis() < end && count(ERROR) == 0; Thread.sleep(150)) {
            java.util.Set<String> now = halfInTheFolder();
            now.removeAll(before);
            most = Math.max(most, now.size());
        }
        assertEquals("told", 1, count(ERROR));
        assertEquals("one second try", 1, count(ONCE_MORE));
        waitUntil("the folder is as it was", 15, () -> halfInTheFolder().equals(before));
        MotionEmu.log("once-more folder: at most " + most + " half film(s) at once");
        assertEquals("the half film was written in the folder, and the first one was gone before the second", 1, most);
    }

    private java.util.Set<String> halfInTheFolder() throws Exception {
        java.util.Set<String> names = new java.util.TreeSet<>();
        for (com.fadcam.joyfolder.JoyFs.Entry e : com.fadcam.joyfolder.android.JoyFolderHome.open(app).fs.list(com.fadcam.joyfolder.JoyFolder.WRITING)) names.add(e.name);
        return names;
    }

    // ── cancelled ─────────────────────────────────────────────────────

    @Test public void cancelledInTheRestStaysCancelled() throws Exception {
        export(STOPS_AT, true);
        waitFor(STARTED, 60);
        madeSmall();
        waitFor(ONCE_MORE, 90);
        cancelAndNothingMore();
    }

    @Test public void cancelledInTheSecondTryStaysCancelled() throws Exception {
        export(STOPS_AT, true);
        waitFor(STARTED, 60);
        madeSmall();
        waitFor(ONCE_MORE, 90);
        waitUntil("the second try moves on", 60, () -> secondTryProgress() > 0);
        cancelAndNothingMore();
    }

    private void cancelAndNothingMore() throws Exception {
        com.fadcam.ui.faditor.export.ExportSheetParts.stop(app);
        waitFor(CANCELLED, 15);
        int then;
        synchronized (told) { then = told.size(); }
        Thread.sleep(8000);
        assertEquals("no film and no failure is told", 0, count(COMPLETED) + count(ERROR));
        synchronized (told) { assertTrue("it does not go on: " + (told.size() - then), told.size() - then <= 1); }
        waitUntil("the preview is back", 5, this::playerThere);
        assertPausedAtHead();
        assertNoHalfFilm(exportsFolder());
        assertEquals("nothing is left to carry on", 0, jobsOnTheList());
    }

    @Test public void anExportWithoutTheFaultGoesAsBefore() throws Exception {
        export(0, false);
        waitFor(STARTED, 60);
        madeSmall();
        boolean marked = false, away = false;
        for (int i = 0; i < 1200 && count(COMPLETED) + count(ERROR) == 0; i++) {
            marked |= list().contains("once_more");
            away |= !playerThere();
            Thread.sleep(100);
        }
        assertEquals("made", 1, count(COMPLETED));
        assertEquals("no second try", 0, count(ONCE_MORE) + secondTryProgress());
        assertFalse("nothing is written for one", marked);
        assertFalse("the preview never rests", away);
        // Play goes as ever
        main(() -> { ed.findViewById(com.fadcam.R.id.btn_play_pause).performClick(); return null; });
        waitUntil("it plays", 10, () -> main(() -> manager().isPlaying()));
    }

    @Test public void onlyAVideoEncodersFaultIsTriedAgain() throws Exception {
        Method in = Class.forName("com.fadcam.ui.faditor.export.EncoderStopped").getDeclaredMethod("in", Throwable.class);
        in.setAccessible(true);
        Exception real = fault(4002, true, false);
        assertEquals("the real fault", true, in.invoke(null, real));
        assertEquals("a long film's part", true, in.invoke(null, new IllegalStateException("Part 3 of 12: stopped", real)));
        assertEquals("a sound encoder", false, in.invoke(null, fault(4002, false, false)));
        assertEquals("a format the phone cannot encode", false, in.invoke(null, fault(4003, true, false)));
        assertEquals("a decoder", false, in.invoke(null, fault(3002, true, true)));
        assertEquals("anything else", false, in.invoke(null, new java.io.IOException("encoder codec")));
        assertEquals("nothing", false, in.invoke(null, new Object[] {null}));
    }

    private static Exception fault(int code, boolean video, boolean decoder) {
        return androidx.media3.transformer.ExportException.createForCodec(new IllegalStateException("x"), code,
                new androidx.media3.transformer.ExportException.CodecInfo("format", video, decoder, "name"));
    }
}
