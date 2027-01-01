package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.media.FilmWatch;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/** A take whose pictures never reach the file: it says so and starts again by itself; when that fails too, it stops and says so. */
@RunWith(AndroidJUnit4.class)
public class FilmlessTakeTest {
    private TakeRig rig;

    @Before public void ready() { rig = new TakeRig(); }

    @After public void back() { if (rig != null) rig.back(); }

    @Test public void cameraStartsAgain() throws Exception { startsAgain(true); }

    @Test public void screenStartsAgain() throws Exception { startsAgain(false); }

    @Test public void cameraGivesUpAndSaysSo() { givesUp(true); }

    @Test public void screenGivesUpAndSaysSo() { givesUp(false); }

    @Test public void cameraFilmedAndItsNextPieceDidNot() throws Exception { filmedBefore(true); }

    @Test public void screenFilmedAndItsNextPieceDidNot() throws Exception { filmedBefore(false); }

    /** A take that did film goes on in a new file, and that one gets sound only: it did start, so both stay (CAP-shortlost). */
    private void filmedBefore(boolean camera) throws Exception {
        go(camera, true);
        long end = SystemClock.elapsedRealtime() + 40_000;
        while (SystemClock.elapsedRealtime() < end && (rig.take() == null || rig.take().length() < 5000)) SystemClock.sleep(300);
        SystemClock.sleep(6000);
        FilmWatch.filmlessForTest.set(1);
        Object work = camera ? TakeTrouble.camera()
                : TakeTrouble.field(TakeTrouble.service(com.fadcam.fadrec.services.ScreenRecordingService.class), "work");
        rig.ins.runOnMainSync(() -> {
            try {
                TakeTrouble.call(work, "beginAgain", new Class<?>[]{boolean.class}, true);
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        end = SystemClock.elapsedRealtime() + 60_000;
        while (SystemClock.elapsedRealtime() < end && !rig.said(R.string.record_picture_gone)) SystemClock.sleep(500);
        assertTrue("nobody was told that the picture is gone: " + rig.heard(), rig.said(R.string.record_picture_gone));
        SystemClock.sleep(10_000);
        java.io.File[] all = rig.fresh().toArray(new java.io.File[0]);
        java.util.Arrays.sort(all, java.util.Comparator.comparingLong(java.io.File::lastModified));
        assertEquals("both pieces are kept: " + rig.fresh(), 2, all.length);
        assertTrue("the first has its pictures", TakeRig.track(all[0], "video/")[0] > 3);
        assertEquals("the second has none", 0, TakeRig.track(all[1], "video/")[0], 0);
        assertTrue("and its sound", TakeRig.track(all[1], "audio/")[1] > 3);
    }

    /** Paused for longer than the watch waits: that is no fault. */
    @Test public void aPauseIsNotAFault() {
        FilmWatch.filmlessForTest.set(1);
        rig.camera(true);
        SystemClock.sleep(5000);
        rig.app.startService(new android.content.Intent(rig.app, RecordingService.class)
                .setAction(com.fadcam.Constants.INTENT_ACTION_PAUSE_RECORDING));
        SystemClock.sleep(15_000);
        assertFalse("it was started again while paused", rig.said(R.string.record_starting_again));
    }

    /** Android (or a cleaner app) ends the recorder in the middle of a take: the app goes on and the film is kept. */
    @Test public void endedFromOutside() throws Exception {
        for (int i = 1; i <= 3; i++) {
            rig.screen(true);
            SystemClock.sleep(10_000);
            rig.app.stopService(new android.content.Intent(rig.app, com.fadcam.fadrec.services.ScreenRecordingService.class));
            java.util.concurrent.CountDownLatch alive = new java.util.concurrent.CountDownLatch(1);
            SystemClock.sleep(500);
            new android.os.Handler(android.os.Looper.getMainLooper()).post(alive::countDown);
            assertTrue("the app is frozen", alive.await(8, java.util.concurrent.TimeUnit.SECONDS));
            SystemClock.sleep(4000);
            assertEquals("the takes are kept: " + rig.fresh(), i, rig.fresh().size());
            assertTrue("with film", TakeRig.track(rig.take(), "video/")[0] > 3);
            assertFalse("it still says it is recording", rig.prefs.isScreenRecordingInProgress());
        }
    }

    private void startsAgain(boolean camera) throws Exception {
        FilmWatch.filmlessForTest.set(1);
        go(camera, true);
        long end = SystemClock.elapsedRealtime() + 40_000;
        while (SystemClock.elapsedRealtime() < end && !rig.said(R.string.record_starting_again)) SystemClock.sleep(500);
        assertTrue("it ran on with no film and nobody was told", rig.said(R.string.record_starting_again));
        SystemClock.sleep(20_000);
        rig.ins.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);
        SystemClock.sleep(1000);
        go(camera, false);
        SystemClock.sleep(12_000);
        assertEquals("one take is kept, and no empty one: " + rig.fresh(), 1, rig.fresh().size());
        double[] film = TakeRig.track(rig.take(), "video/");
        assertTrue("the second start films: " + film[0] + " pictures", film[0] > 3);
        assertFalse("it gave up: " + rig.heard(), rig.said(R.string.record_did_not_start));
    }

    private void givesUp(boolean camera) {
        FilmWatch.filmlessForTest.set(2);
        go(camera, true);
        long end = SystemClock.elapsedRealtime() + 80_000;
        while (SystemClock.elapsedRealtime() < end && !rig.said(R.string.record_did_not_start)) SystemClock.sleep(500);
        assertTrue("nobody was told that it does not record: " + rig.heard(), rig.said(R.string.record_did_not_start));
        SystemClock.sleep(12_000);
        assertFalse("it still says it is recording", camera ? rig.prefs.isRecordingInProgress() : rig.prefs.isScreenRecordingInProgress());
        assertEquals("no empty file is left: " + rig.fresh(), 0, rig.fresh().size());
    }

    private void go(boolean camera, boolean on) {
        if (camera) rig.camera(on); else rig.screen(on);
    }
}
