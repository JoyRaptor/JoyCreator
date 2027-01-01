package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

/** CAP-leaveclose: Capture opened, covered and used while the last film closes. Apart from {@link PressWaitsTest}, for the cloud gives a class 15 minutes. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public final class CaptureWhileClosingTest extends LeftAndBackCase {
    /** Somebody opens Capture while it waits, and Capture asks for its picture: nobody pressed Stop, so it still films. */
    @Test public void s_captureOpenedWhileAPressWaits() throws Exception {
        waits("Capture opened", true, null, () -> { }, () -> {
            boolean waited = com.fadcam.services.RecordingService.takeWaits();
            icon();
            until("the app is back", 15_000, () -> main(() -> activity().hasWindowFocus()));
            return waited ? null : "no press waited";
        });
    }

    /** The same, and then Stop. */
    @Test public void t_stopAfterCaptureWasOpened() throws Exception {
        waits("Capture opened, then Stop", false, null, () -> { }, () -> {
            boolean waited = com.fadcam.services.RecordingService.takeWaits();
            icon();
            until("the app is back", 15_000, () -> main(() -> activity().hasWindowFocus()));
            sleep(300);
            rig.app.startService(new android.content.Intent(rig.app, com.fadcam.services.RecordingService.class).setAction(com.fadcam.Constants.INTENT_ACTION_STOP_RECORDING));
            return waited ? null : "no press waited";
        });
        assertEquals("it films later", 0, fresh().size());
    }

    /** Pressed twice before Capture is opened: one take. */
    @Test public void u_pressedTwiceThenCaptureOpened() throws Exception {
        waits("pressed twice, Capture opened", true, null, () -> { }, () -> {
            ask(false);
            sleep(500);
            boolean waited = com.fadcam.services.RecordingService.takeWaits();
            icon();
            until("the app is back", 15_000, () -> main(() -> activity().hasWindowFocus()));
            return waited ? null : "no press waited";
        });
        assertEquals("takes made by two presses", 1, fresh().size());
    }

    /** Covered for a moment and then left for good: the film that closes stays looked after, and its picture is there when Capture is seen again. */
    @Test public void v_coveredAndLeftWhileItCloses() throws Exception {
        begin();
        Object work = work();
        android.os.PowerManager.WakeLock awake = (android.os.PowerManager.WakeLock) field(work, "recordingWakeLock");
        assertTrue("no wake lock in the take", awake != null && awake.isHeld());
        int clock = end(22_000);
        long stopped = SystemClock.elapsedRealtime();
        java.io.File film = only();
        mine.add(film);
        covered();
        sleep(3000);
        shell("input keyevent 3");
        sleep(700);
        String wrong = whileItCloses(work, stopped, () -> {
            if (main(() -> (Boolean) field(work, "puttingAway") && !awake.isHeld())) return "the wake lock was let go";
            String says = notice();
            return says.equals(saving()) ? null : "the notification says: " + says;
        });
        icon();
        until("the app is back", 15_000, () -> main(() -> activity().hasWindowFocus()));
        until("the camera's picture", 20_000, CameraRoomCase::live);
        whole("covered and left", film, clock);
        assertEquals("nothing went wrong on the way", null, wrong);
    }

    /** Covered for a moment while it closes, and Capture stays open: its picture comes back by itself. */
    @Test public void w_thePictureComesBackByItself() throws Exception {
        begin();
        Object work = work();
        int clock = end(10_000);
        java.io.File film = only();
        mine.add(film);
        covered();
        until("the film is closed", 30_000, () -> !closes(work));
        long closed = SystemClock.elapsedRealtime();
        until("the camera's picture", 20_000, CameraRoomCase::live);
        android.util.Log.i(TAG, "COVERED | the picture is back " + (SystemClock.elapsedRealtime() - closed) + " ms after the film was closed");
        whole("covered, and Capture stays", film, clock);
    }

    /** Record by finger while the film before it closes: does it film, is that film whole, and is the app looked after till it is closed. */
    @Test public void x_recordByFingerWhileItCloses() throws Exception { byFinger(false); }
}
