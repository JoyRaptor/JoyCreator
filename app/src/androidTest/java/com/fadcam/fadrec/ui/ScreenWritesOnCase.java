package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.ActivityManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Intent;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.fadrec.MediaProjectionHelper;
import com.fadcam.fadrec.services.ScreenRecordingService;
import com.fadcam.media.FileLine;

import org.junit.After;

import java.io.File;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * CAP-screenslowclose: after Stop the storage still writes the film, longer than the recorder waits for it (half a minute). What
 * {@link ScreenWritesOnTest} and {@link ScreenWritesOnEndsTest} share: a storage that stands still until it is let go on.
 */
abstract class ScreenWritesOnCase extends SavedTooSoonCase {
    static final int NOTICE = 2;
    private CountDownLatch storage = new CountDownLatch(0);

    @After public void storageGoesOn() {
        storage.countDown();
        if (rig == null) return;
        MediaProjectionHelper.setStayReady(rig.app, false);
        if (prefs.isScreenRecordingInProgress()) new MediaProjectionHelper(rig.app).stopScreenRecording();
        long end = SystemClock.elapsedRealtime() + 40_000;
        while ((prefs.isScreenRecordingInProgress() || !FileLine.allWritten()) && SystemClock.elapsedRealtime() < end) sleep(200);
    }

    /** Stop, with a storage that stands still from now on until {@link #goOn}. What the clock said. */
    int stopSlow() throws Exception {
        FileLine line = line(work(ScreenRecordingService.class), 6);
        assertNotNull("the film's own file line", line);
        CountDownLatch mine = storage = new CountDownLatch(1);
        line.then(() -> {
            try {
                mine.await(200, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        int at = clock();
        said.clear();
        stopped = SystemClock.elapsedRealtime();
        hit(R.id.capture_record);
        return at;
    }

    void goOn() { storage.countDown(); }

    /** The recorder has waited as long as it does; the storage still has not written the film. */
    void letGo() {
        until("the recorder lets go", 50_000, () -> !prefs.isScreenRecordingInProgress());
        sleep(1500);
        Log.i(TAG, "WRITES ON | the recorder let go " + (SystemClock.elapsedRealtime() - stopped) + " ms after Stop | " + state());
        assertTrue("the film is written already, so this shows nothing", !FileLine.allWritten());
    }

    /** The service stays in front and its notification says why, for so long. */
    void stays(String when, long ms) {
        long end = SystemClock.elapsedRealtime() + ms;
        while (SystemClock.elapsedRealtime() < end) {
            assertTrue(when + ": the film is written already", !FileLine.allWritten());
            assertTrue(when + ": the service has gone while the film was still being written: " + state(), foreground());
            assertEquals(when + ": its notification", rig.app.getString(R.string.sound_still_saving), notice2());
            sleep(250);
        }
        assertTrue(when + ": the phone may sleep while the film is still being written", heldAwake());
    }

    /** Held awake for a film, by Android's own list. The screen is not held: only its processor. */
    boolean heldAwake() {
        for (String l : shell("dumpsys power").split("\n")) {
            if (!l.contains("'FadCam:ScreenFilmCloses'")) continue;       // without the marks it is Android's history, which also has what was let go
            assertTrue("more than the processor is held: " + l, l.contains("PARTIAL_WAKE_LOCK"));
            return true;
        }
        return false;
    }

    /** Nothing of the recorder is left. */
    void goes(String when, long ms) {
        long end = SystemClock.elapsedRealtime() + ms;
        while ((service() != null || notice2() != null) && SystemClock.elapsedRealtime() < end) sleep(100);
        Log.i(TAG, "WRITES ON | " + when + " | " + (SystemClock.elapsedRealtime() - stopped) + " ms after Stop | " + state());
        assertTrue(when + ": the service stays for nothing: " + state(), service() == null);
        assertEquals(when + ": its notification is still there", null, notice2());
        assertTrue(when + ": the phone is still held awake", !heldAwake());
    }

    boolean foreground() {
        ActivityManager.RunningServiceInfo i = service();
        return i != null && i.foreground;
    }

    private ActivityManager.RunningServiceInfo service() {
        for (ActivityManager.RunningServiceInfo i : rig.app.getSystemService(ActivityManager.class).getRunningServices(100)) {
            if (i.service.getClassName().equals(ScreenRecordingService.class.getName())) return i;
        }
        return null;
    }

    String notice2() {
        for (StatusBarNotification n : rig.app.getSystemService(NotificationManager.class).getActiveNotifications()) {
            if (n.getId() == NOTICE && n.getTag() == null) return String.valueOf(n.getNotification().extras.getCharSequence(Notification.EXTRA_TEXT));
        }
        return null;
    }

    String state() {
        return "service " + (service() == null ? "gone" : foreground() ? "in front" : "behind") + " | notification " + notice2()
                + " | sharing " + shell("dumpsys media_projection").replaceAll("\\s+", " ").trim() + " | all written " + FileLine.allWritten();
    }

    boolean shares() { return shell("dumpsys media_projection").contains(rig.app.getPackageName()); }

    /** What a button of the app or the widget asks. */
    void ask(String what) { rig.app.startService(new Intent(rig.app, ScreenRecordingService.class).setAction(what)); }

    static ScreenRecordingService theService() throws Exception {
        Object thread = Class.forName("android.app.ActivityThread").getMethod("currentActivityThread").invoke(null);
        for (Object s : ((Map<?, ?>) field(thread, "mServices")).values()) if (s instanceof ScreenRecordingService) return (ScreenRecordingService) s;
        return null;
    }

    void films(int seconds) { until("filming", 40_000, () -> prefs.isScreenRecordingInProgress() && clock() >= seconds); }

    /** Its film is written and whole; the next take looks for its own. */
    void kept(String how, File film, int clock) throws Exception {
        before.add(film);
        mine.add(film);
        whole(how, film, clock);
    }

    /** The last take: stopped with a storage that works. */
    int stopWell() {
        int at = clock();
        stopped = SystemClock.elapsedRealtime();
        hit(R.id.capture_record);
        until("the take is over", 40_000, () -> !prefs.isScreenRecordingInProgress());
        written(40_000);
        return at;
    }
}
