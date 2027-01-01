package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.view.View;

import androidx.lifecycle.Lifecycle;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** STU-exportretry: the export's second try while the person leaves, comes back or opens Studio anew, and when the export's process ends in it. */
@RunWith(AndroidJUnit4.class)
public class ExportOnceMoreReturnTest extends ExportWalk {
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
}
