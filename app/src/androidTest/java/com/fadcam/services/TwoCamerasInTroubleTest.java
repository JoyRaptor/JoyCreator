package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.content.Intent;
import android.os.SystemClock;

import androidx.core.content.ContextCompat;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.dualcam.service.DualCameraRecordingService;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

/** Filming with both cameras when one of them goes, or when no picture comes. */
@RunWith(AndroidJUnit4.class)
public class TwoCamerasInTroubleTest {
    private TakeTrouble t;

    @Before public void ready() { t = new TakeTrouble(); }

    /**
     * For the cases that film with both cameras at once. EMU-ARM-ONLY is not the reason here: the cloud emulator opens both
     * cameras and then gets no picture from either, so these cases can only be shown on a real phone.
     */
    private void bothCamerasGivePictures() {
        assumeTrue("SKIPPED: needs a real phone: " + BothCamerasHere.seen,
                BothCamerasHere.givePictures(t.rig.app));
    }

    @After public void back() {
        if (t == null) return;
        t.rig.app.stopService(new Intent(t.rig.app, DualCameraRecordingService.class));
        t.back();
    }

    /** Android takes both cameras away: what was filmed is kept, and the person is told. */
    @Test public void theCamerasAreTaken() throws Exception {
        bothCamerasGivePictures();
        go(true);
        t.filming();
        SystemClock.sleep(8000);
        t.allow("CAMERA", false);
        boolean over = t.until(15, () -> !t.rig.prefs.isRecordingInProgress());
        SystemClock.sleep(5000);
        List<TakeTrouble.Piece> all = t.kept();
        assertTrue("it runs on without a camera", over);
        assertFalse("nothing is kept", all.isEmpty());
        assertTrue("LOST: " + all, all.get(0).pictureTo > 6 && all.get(0).soundTo > 6);
        assertTrue("nobody was told: " + t.rig.heard(), t.heard("dual_camera_lost"));
    }

    /** Only the second one goes: the take goes on with the first. */
    @Test public void theSecondGoes() throws Exception {
        bothCamerasGivePictures();
        go(true);
        t.filming();
        SystemClock.sleep(8000);
        TakeTrouble.call(TakeTrouble.service(DualCameraRecordingService.class), "cameraLost", new Class<?>[]{boolean.class}, false);
        SystemClock.sleep(8000);
        assertTrue("it goes on", t.rig.prefs.isRecordingInProgress());
        int files = t.rig.fresh().size();
        go(false);
        SystemClock.sleep(8000);
        List<TakeTrouble.Piece> all = t.kept();
        assertFalse("nothing is kept", all.isEmpty());
        assertEquals("a file of a take that did film went: " + all, files, all.size());
        assertTrue("LOST: " + all, all.get(0).pictureTo > 14 && all.get(0).soundTo > 14);
        assertEquals("told once", "dual_second_camera_lost", t.rig.heard());
    }

    /** The big picture's camera goes: the other one takes its place and the take goes on. */
    @Test public void theFirstGoes() throws Exception {
        bothCamerasGivePictures();
        go(true);
        t.filming();
        SystemClock.sleep(8000);
        TakeTrouble.call(TakeTrouble.service(DualCameraRecordingService.class), "cameraLost", new Class<?>[]{boolean.class}, true);
        SystemClock.sleep(8000);
        assertTrue("it goes on", t.rig.prefs.isRecordingInProgress());
        go(false);
        SystemClock.sleep(8000);
        List<TakeTrouble.Piece> all = t.kept();
        assertFalse("nothing is kept", all.isEmpty());
        assertTrue("LOST: " + all, all.get(0).pictureTo > 14 && all.get(0).soundTo > 14 && all.get(0).pictureHole < 3);
        assertEquals("told once", "dual_first_camera_lost", t.rig.heard());
    }

    /** Stop, and Record again before the first file is done: two films, both whole. */
    @Test public void againAtOnce() throws Exception {
        bothCamerasGivePictures();
        go(true);
        t.filming();
        SystemClock.sleep(6000);
        go(false);
        go(true);
        assertTrue("the second never began", t.until(40, () -> t.rig.fresh().size() == 2 && t.rig.prefs.isRecordingInProgress()));
        SystemClock.sleep(8000);
        go(false);
        SystemClock.sleep(8000);
        List<TakeTrouble.Piece> all = t.kept();
        assertEquals("" + all, 2, all.size());
        for (TakeTrouble.Piece p : all) assertTrue("LOST: " + all, p.pictureTo > 4 && p.soundTo > 4);
    }

    /** No picture ever comes: it stops, says so and leaves no empty file. */
    @Test public void noPicture() throws Exception {
        com.fadcam.media.FilmWatch.filmlessForTest.set(1);
        go(true);
        assertTrue("it did not begin", t.until(25, () -> t.rig.prefs.isRecordingInProgress()));
        assertTrue("it runs on with nothing", t.until(35, () -> !t.rig.prefs.isRecordingInProgress()));
        SystemClock.sleep(4000);
        assertTrue("nobody was told: " + t.rig.heard(), t.heard("record_did_not_start"));
        assertTrue("a file without one picture is left: " + t.rig.fresh(), t.rig.fresh().isEmpty());
    }

    /**
     * A phone that will not open its second camera beside the first: the first films, and the small picture is the second
     * camera's, taken by turns every few seconds. The person is told what the corner is.
     */
    @Test public void theSecondWillNotOpenBesideTheFirst() throws Exception {
        java.lang.reflect.Field refuses = Class.forName("com.fadcam.dualcam.service.TwoCameras").getDeclaredField("secondRefusesForTest");
        refuses.setAccessible(true);
        refuses.setBoolean(null, true);
        int before = turns();
        try {
            go(true);
            t.filming();
            SystemClock.sleep(16_000);
            assertTrue("it does not film", t.rig.prefs.isRecordingInProgress());
            go(false);
            SystemClock.sleep(8000);
        } finally {
            refuses.setBoolean(null, false);
        }
        List<TakeTrouble.Piece> all = t.kept();
        assertFalse("nothing is kept", all.isEmpty());
        assertTrue("LOST: " + all, all.get(0).pictureTo > 12 && all.get(0).soundTo > 12);
        assertEquals("what the person is told", "dual_by_turns", t.rig.heard());
        int turns = turns() - before;
        assertTrue("the second camera had " + turns + " turns in 16 seconds", turns >= 2);
    }

    /** The file takes no more in the middle of a take (its card is out, or it is as big as the card allows): on in another one. */
    @Test public void theFileTakesNoMore() throws Exception {
        bothCamerasGivePictures();
        go(true);
        t.filming();
        Object film = TakeTrouble.field(TakeTrouble.field(TakeTrouble.service(DualCameraRecordingService.class), "take"), "film");
        assertTrue("it films", t.until(60, () -> ((com.fadcam.opengl.CameraFilm) film).picturesWritten() >= 60));
        ((Runnable) TakeTrouble.field(film, "writeFailureListener")).run();
        SystemClock.sleep(20_000);
        assertTrue("it does not go on", t.rig.prefs.isRecordingInProgress());
        go(false);
        SystemClock.sleep(12_000);
        List<TakeTrouble.Piece> all = t.kept();
        assertEquals("before and after: " + all, 2, all.size());
        assertTrue("the second films: " + all, all.get(1).pictures > 3 && all.get(1).length() > 10);
        assertTrue("nobody was told: " + t.rig.heard(), t.heard("record_new_file"));
    }

    /** Pictures the second camera has taken by turns since the app began. */
    private static int turns() throws Exception {
        return ((java.util.concurrent.atomic.AtomicInteger) Class.forName("cc.joycreator.record.ByTurns")
                .getField("turnsForTest").get(null)).get();
    }

    private void go(boolean on) {
        Intent i = new Intent(t.rig.app, DualCameraRecordingService.class)
                .setAction(on ? Constants.INTENT_ACTION_START_DUAL_RECORDING : Constants.INTENT_ACTION_STOP_DUAL_RECORDING);
        if (on) ContextCompat.startForegroundService(t.rig.app, i);
        else t.rig.app.startService(i);
    }
}
