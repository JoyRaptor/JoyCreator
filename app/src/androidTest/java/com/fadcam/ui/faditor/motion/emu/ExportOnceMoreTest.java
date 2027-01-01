package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.ActivityManager;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import android.view.View;
import android.widget.TextView;

import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileInputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;

/**
 * STU-exportretry: when the phone's video encoder stops in the middle of an export, the export is made once more by
 * itself. The encoder is the test's own (the debug door's {@code encoder_fails}): at a given picture it throws the real
 * fault, a video encoder's "encoding failed". The editor is open on the project, its export made small.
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
        String shown = ExportSnapshotFailTest.screenText();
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

    // ── the mark outlives the process ─────────────────────────────────

    @Test public void theExportProcessEndedInTheSecondTryIsNotTriedAThirdTime() throws Exception {
        export(STOPS_AT, false);
        waitFor(ONCE_MORE, 120);
        int first = exportPid();
        waitUntil("the second try moves on", 60, () -> secondTryProgress() > 0 || count(ERROR) > 0);
        assertEquals("still in the second try", 0, count(ERROR));
        android.os.Process.killProcess(exportPid());
        MotionEmu.log("once-more ended the export's process " + first);
        Intent failed = waitFor(ERROR, 150);   // Android starts it again, it carries on, and the encoder stops
        Thread.sleep(6000);
        assertTrue("another process told it", exportPid() != first);
        assertEquals("ExportEncoderGaveUp", failed.getStringExtra("error_class"));
        assertEquals("no third try", 1, count(ONCE_MORE));
    }

    // ── coming and going in the rest ──────────────────────────────────

    @Test public void leavingAndComingBackInTheRestDoesNotTakeTheDecoders() throws Exception {
        export(STOPS_AT, true);
        waitFor(STARTED, 60);
        madeSmall();
        waitFor(ONCE_MORE, 90);
        waitUntil("the preview lets its players go", 5, () -> !playerThere());
        sc.moveToState(Lifecycle.State.CREATED);
        sc.moveToState(Lifecycle.State.RESUMED);
        if (secondTryProgress() == 0) assertFalse("back in the rest: the preview still rests", playerThere());
        // Play says why nothing plays, and a drag is kept
        boolean resting = !playerThere();
        main(() -> { ed.findViewById(com.fadcam.R.id.btn_play_pause).performClick(); return null; });
        Thread.sleep(300);
        if (resting) {
            shot("play-in-the-rest");
            String shown = ExportSnapshotFailTest.screenText();
            assertTrue("the words (got: " + shown + ")", shown.contains("The picture is back in a moment"));
        }
        main(() -> { timeline().seekToTimelineMs(3000L); return null; });
        waitUntil("the second try moves on", 60, () -> secondTryProgress() > 0);
        waitUntil("the preview is back", 10, this::playerThere);
        Thread.sleep(1500);
        if (resting) assertFalse("it does not play by itself", main(() -> manager().isPlaying()));
        assertEquals("where the drag left it", 3000L, main(() -> timeline().getPlayheadPositionMs()), 120);
        assertEquals("and the picture with it", 3000L, main(() -> manager().getCurrentPosition()), 120);
        waitFor(COMPLETED, 120);
    }

    @Test public void endedWhileTheAppIsInTheBackThePreviewIsThereOnReturn() throws Exception {
        export(STOPS_AT, true);
        waitFor(STARTED, 60);
        madeSmall();
        waitFor(ONCE_MORE, 90);
        sc.moveToState(Lifecycle.State.CREATED);
        waitFor(COMPLETED, 150);
        assertEquals("no failure", 0, count(ERROR));
        sc.moveToState(Lifecycle.State.RESUMED);
        waitUntil("the preview is there", 10, this::playerThere);
        Thread.sleep(1500);
        assertPausedAtHead();
        // and it plays when asked
        main(() -> { ed.findViewById(com.fadcam.R.id.btn_play_pause).performClick(); return null; });
        waitUntil("it plays", 10, () -> main(() -> manager().isPlaying()));
    }

    @Test public void anEditorOpenedInTheSecondTryShowsIt() throws Exception {
        export(STOPS_AT, true);
        waitFor(STARTED, 60);
        madeSmall();
        waitFor(ONCE_MORE, 90);
        sc.close();
        launch();
        waitUntil("the second try moves on", 60, () -> secondTryProgress() > 0);
        int seen = secondTryProgress();
        waitUntil("one more progress reading", 20, () -> secondTryProgress() > seen || count(COMPLETED) > 0);
        assertEquals("still running, or this shows nothing", 0, count(COMPLETED));
        assertEquals("the export screen is up", View.VISIBLE, (int) main(() -> ((View) field(ed, "exportProgressOverlay")).getVisibility()));
        assertEquals("and says which try", "Trying once more…", title());
        shot("opened-in-second-try");
        waitFor(COMPLETED, 120);
    }

    // ── a long film's parts ───────────────────────────────────────────

    /** Its part has a second try of its own; the whole film does not begin again for it. */
    @Test public void aPartThatAlwaysStopsIsTriedTwiceAndTold() throws Exception {
        threeParts();
        String since = now();
        exportParts("0:9");
        Intent failed = waitFor(ERROR, 180);
        Thread.sleep(6000);
        assertEquals("tries of the part", 2, stopsOfPart(0, since));
        assertEquals("the film does not begin again", 0, count(ONCE_MORE));
        assertEquals("told once", 1, count(ERROR));
        assertEquals("ExportEncoderGaveUp", failed.getStringExtra("error_class"));
        String shown = ExportSnapshotFailTest.screenText();
        assertTrue("its words (got: " + shown + ")", shown.contains("The phone stopped twice while making this film"));
        assertTrue("Retry is offered (got: " + shown + ")", ExportSnapshotFailTest.hasLine(shown, "Retry"));
    }

    /**
     * The part's own second try is only for a part that stops while other work runs. After one part used it, the parts go
     * one at a time, and with the sound done the last one stops alone, tried once: then the film begins again, its finished
     * parts are kept, and that part has the one try left.
     */
    @Test public void aPartThatStopsAloneHasItsSecondTryInTheFilmsSecondTry() throws Exception {
        threeParts();
        String since = now();
        exportParts("0:1,2:9");
        Intent failed = waitFor(ERROR, 300);
        Thread.sleep(6000);
        assertEquals("the first part", 1, stopsOfPart(0, since));
        assertEquals("the last part: twice is the most", 2, stopsOfPart(2, since));
        assertTrue("the film begins again at most once", count(ONCE_MORE) <= 1);
        MotionEmu.log("once-more parts: the film began again " + count(ONCE_MORE) + " time(s)");
        assertEquals("told once", 1, count(ERROR));
        assertEquals("ExportEncoderGaveUp", failed.getStringExtra("error_class"));
        assertEquals("this case is for the road outside the part's own second try", 1, count(ONCE_MORE));
    }

    private void threeParts() throws Exception {
        sc.close();
        project = new FaditorProject("TEST once more in parts");
        for (int i = 0; i < 3; i++) project.getTimeline().addClip(new Clip(Uri.fromFile(film), FILM_MS));
        assertTrue("the project saves", new ProjectStorage(app).save(project));
        launch();
    }

    private void exportParts(String which) throws Exception {
        synchronized (told) { told.clear(); }
        Intent door = new Intent().setClassName(app, "com.fadcam.ui.faditor.export.ExportDebugActivity")
                .putExtra("project_id", project.getId()).putExtra("keep_awake", false)
                .putExtra("encoder_fails", STOPS_AT).putExtra("encoder_fails_parts", which).putExtra("part_ms", FILM_MS);
        main(() -> { ed.startActivity(door); return null; });
    }

    private static String now() { return new java.text.SimpleDateFormat("MM-dd HH:mm:ss.SSS", java.util.Locale.US).format(new java.util.Date()); }

    /** How many encoders that stop were given to this part, from the app's own log. */
    private static int stopsOfPart(int part, String since) throws Exception {
        Process p = new ProcessBuilder("logcat", "-d", "-v", "time", "-T", since, "-s", "StoppingEncoder").redirectErrorStream(true).start();
        int n = 0;
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            for (String l; (l = r.readLine()) != null; ) if (l.endsWith("a stopping encoder for part " + part)) n++;
        }
        MotionEmu.log("once-more part " + part + " stopped " + n + " time(s)");
        return n;
    }

    // ── what stays as it was ──────────────────────────────────────────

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
