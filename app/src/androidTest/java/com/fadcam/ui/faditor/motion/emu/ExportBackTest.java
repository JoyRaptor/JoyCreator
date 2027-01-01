package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.os.SystemClock;
import android.view.View;

import androidx.lifecycle.Lifecycle;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.export.ExportService;
import com.fadcam.ui.faditor.export.ExportSheetParts;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * STU-exportback: with the export screen open the preview has let its players go for the export. Leaving the app and coming
 * back must not take them again; and however the export ends, here or in the back, the preview is there by itself, paused
 * at the playhead. Before it, {@link #comingBackInMidExportLeavesThePhonesDecodersToIt} fails: the return built the players.
 */
@RunWith(AndroidJUnit4.class)
public class ExportBackTest extends ExportWalk {

    @Test public void comingBackInMidExportLeavesThePhonesDecodersToIt() throws Exception {
        exportWithItsScreen(0);
        leaveAndComeBack();
        int looks = 0;
        for (long end = SystemClock.uptimeMillis() + 3000; SystemClock.uptimeMillis() < end && count(COMPLETED) == 0; Thread.sleep(100)) {
            assertFalse("the preview took its players again", playerThere());
            looks++;
        }
        assertTrue("the export still ran, or this shows nothing: " + looks, looks >= 5);
        assertEquals("the export screen is up", View.VISIBLE, (int) main(() -> ((View) field(ed, "exportProgressOverlay")).getVisibility()));
        waitFor(COMPLETED, 180);
        closeTheScreen();
        thereAndPlays();
    }

    @Test public void madeSmallAfterComingBackGivesThePictureBack() throws Exception {
        exportWithItsScreen(0);
        leaveAndComeBack();
        madeSmall();
        assertEquals("the export goes on", 0, count(COMPLETED) + count(ERROR));
        assertPausedAtHead();
        waitFor(COMPLETED, 180);
        thereAndPlays();
    }

    @Test public void endedInTheBack() throws Exception {
        exportWithItsScreen(0);
        sc.moveToState(Lifecycle.State.CREATED);
        waitFor(COMPLETED, 180);
        Thread.sleep(1000);
        sc.moveToState(Lifecycle.State.RESUMED);
        closeTheScreen();
        thereAndPlays();
    }

    @Test public void cancelledInTheBack() throws Exception {
        exportWithItsScreen(0);
        sc.moveToState(Lifecycle.State.CREATED);
        ExportSheetParts.stop(app);   // the notice's Cancel
        waitFor(CANCELLED, 20);
        Thread.sleep(1000);
        assertFalse("nothing is built in the back", playerThere());
        sc.moveToState(Lifecycle.State.RESUMED);
        thereAndPlays();
    }

    @Test public void failedInTheBack() throws Exception {
        exportWithItsScreen(STOPS_AT);   // in both tries
        sc.moveToState(Lifecycle.State.CREATED);
        waitFor(ERROR, 240);
        Thread.sleep(1000);
        sc.moveToState(Lifecycle.State.RESUMED);
        Thread.sleep(1500);
        android.view.accessibility.AccessibilityNodeInfo close = ExportSnapshotFailTest.node("Close");
        if (close != null) close.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);
        Thread.sleep(700);
        thereAndPlays();
    }

    /** A film laid above the other has players of its own: gone with the rest, and back with it. */
    @Test public void aFilmAboveGoesAndComesBackToo() throws Exception {
        sc.close();
        com.fadcam.ui.faditor.model.Clip above = new com.fadcam.ui.faditor.model.Clip(android.net.Uri.fromFile(film), FILM_MS);
        above.setOverlayStartMs(0);
        project = new com.fadcam.ui.faditor.model.FaditorProject("TEST export back, a film above");
        project.getTimeline().addClip(new com.fadcam.ui.faditor.model.Clip(android.net.Uri.fromFile(film), FILM_MS));
        project.getTimeline().addOverlayClip(above);
        assertTrue("the project saves", new ProjectStorage(app).save(project));
        launch();
        main(() -> { timeline().seekToTimelineMs(HEAD_MS); return null; });
        waitUntil("the film above is there", 10, this::aboveThere);
        exportWithItsScreen(0);
        leaveAndComeBack();
        Thread.sleep(1000);
        assertEquals("the export still runs", 0, count(COMPLETED));
        assertFalse("the film above took its player again", aboveThere());
        waitFor(COMPLETED, 180);
        closeTheScreen();
        waitUntil("the film above is back", 10, this::aboveThere);
        thereAndPlays();
    }

    private boolean aboveThere() throws Exception {
        return main(() -> {
            Object view = field(ed, "overlayVideoLayer");
            java.lang.reflect.Field one = view.getClass().getDeclaredField("player"), more = view.getClass().getDeclaredField("extraLive");
            one.setAccessible(true);
            more.setAccessible(true);
            if (one.get(view) != null) return true;
            Object[] pool = (Object[]) more.get(view);
            if (pool != null) for (Object el : pool) {
                if (el == null) continue;
                java.lang.reflect.Field p = el.getClass().getDeclaredField("player");
                p.setAccessible(true);
                if (p.get(el) != null) return true;
            }
            return false;
        });
    }

    // ── tools ─────────────────────────────────────────────────────────

    /** As the editor's Export does it: the players go, the project copy goes to the export's process, its screen opens. */
    private void exportWithItsScreen(int stopsAt) throws Exception {
        synchronized (told) { told.clear(); }
        main(() -> { call("prepareMemoryForExport"); return null; });
        File copy = new File(app.getFilesDir(), "faditor/export_snapshot_" + System.currentTimeMillis() + ".json");
        try (FileOutputStream o = new FileOutputStream(copy)) {
            o.write(new ProjectStorage(app).toJson(new ProjectStorage(app).load(project.getId())).getBytes(StandardCharsets.UTF_8));
        }
        app.startForegroundService(new Intent(app, ExportService.class).setAction(ExportService.ACTION_START_EXPORT)
                .putExtra(ExportService.EXTRA_PROJECT_SNAPSHOT_PATH, copy.getPath())
                .putExtra("debug_encoder_fails", stopsAt));
        waitFor(STARTED, 60);
        Thread.sleep(500);
        assertFalse("the export has the players", playerThere());
    }

    private void leaveAndComeBack() {
        sc.moveToState(Lifecycle.State.CREATED);
        sc.moveToState(Lifecycle.State.RESUMED);
    }

    private void closeTheScreen() throws Exception {
        Thread.sleep(700);
        main(() -> { call("hideExportProgress"); return null; });   // its arrow and its Done
    }

    private void thereAndPlays() throws Exception {
        waitUntil("the preview is there", 10, this::playerThere);
        assertPausedAtHead();
        main(() -> { ed.findViewById(com.fadcam.R.id.btn_play_pause).performClick(); return null; });
        waitUntil("it plays", 10, () -> main(() -> manager().isPlaying()));
    }
}
