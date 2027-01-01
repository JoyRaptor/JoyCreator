package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.fadrec.encoding.RecordingClock;
import com.fadcam.fadrec.encoding.ScreenFilm;
import com.fadcam.fadrec.services.ScreenRecordingService;
import com.fadcam.media.FragmentFileWriter;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;
import java.util.Locale;

/**
 * CAP-screentail: the last pictures of the screen before Stop. What was drawn last before Stop is held against what came into the
 * film last, on the take's own clock. The whole screen keeps the emulator busy, a quarter of it does not. Our recorder is the
 * measure for the one before it, which is what the others are about.
 */
@RunWith(AndroidJUnit4.class)
public class ScreenEndTest {
    private static final String TAG = "ScreenEnd";
    /** Less than two pictures at 30 a second. */
    private static final double MOST_GONE = 0.06;
    private TakeTrouble t;
    private boolean quarter, waits;
    private double given, stop;
    private RecordingClock clock;
    private long asked;
    private volatile boolean looking;
    /** The longest the app's main thread did not answer, in milliseconds. */
    private volatile long stood;

    @Before public void ready() { t = new TakeTrouble(); }

    @After public void back() throws Exception {
        looking = false;
        FragmentFileWriter.fullAfterForTest = -1;
        EndlessEncoder.set(false);
        if (quarter) {
            t.rig.shell("wm size reset");
            t.rig.shell("wm density reset");
        }
        t.back();
    }

    @Test public void busyOld() throws Exception { plain(true, false); }

    @Test public void quietOld() throws Exception { plain(true, true); }

    @Test public void busyOurs() throws Exception { plain(false, false); }

    @Test public void quietOurs() throws Exception { plain(false, true); }

    /** Stop right after Pause: what was drawn before the pause is still on its way. */
    @Test public void pausedOld() throws Exception {
        begin(true, false);
        drawnUntilNow();
        t.rig.app.startService(ask(Constants.INTENT_ACTION_PAUSE_SCREEN_RECORDING));
        SystemClock.sleep(150);
        t.go(false, false);
        judge("old, paused", 20);
    }

    /** An encoder that never says it has ended keeps neither the film nor the app waiting, and its sound ends at Stop. */
    @Test public void neverEndsOld() throws Exception {
        assumeTrue("SKIPPED: this app does not wait for the encoder's end", EndlessEncoder.set(true));
        begin(true, true);
        drawnUntilNow();
        watchMain();
        t.go(false, false);
        TakeTrouble.Piece p = whole("old, without an end", 15);
        long took = closedAfter;
        Log.i(TAG, "old, without an end: closed after " + took + " ms, the main thread stood " + stood + " ms at most; Stop at " + stop + " s, " + p);
        assertTrue("closed only after " + took + " ms", took < 9000);
        assertTrue("the app stood still for " + stood + " ms", stood < 3000);
        assertTrue("sound after Stop at " + stop + " s: " + p, p.soundTo < stop + 1.5);
        assertEquals("said", "nothing", t.rig.heard());
    }

    /** A second Stop, and Android putting the service away, while the film is still being closed. */
    @Test public void endedInTheWaitOld() throws Exception {
        waits = EndlessEncoder.set(true);
        begin(true, true);
        drawnUntilNow();
        t.go(false, false);
        SystemClock.sleep(300);
        watchMain();
        t.go(false, false);
        t.rig.app.stopService(new Intent(t.rig.app, ScreenRecordingService.class));
        TakeTrouble.Piece p = whole("old, ended in the wait", 20);
        Log.i(TAG, "old, ended in the wait (" + (waits ? "a real one" : "this app has none") + "): closed after " + closedAfter + " ms, the main thread stood "
                + stood + " ms at most; " + p);
        assertTrue("the app stood still for " + stood + " ms", stood < 3000);
    }

    /** Record pressed while the film is being closed: not without a word, and the next press films. */
    @Test public void pressedInTheWaitOld() throws Exception {
        waits = EndlessEncoder.set(true);
        begin(true, true);
        drawnUntilNow();
        t.go(false, false);
        SystemClock.sleep(waits ? 500 : 30);
        androidx.core.content.ContextCompat.startForegroundService(t.rig.app, ask(Constants.INTENT_ACTION_START_SCREEN_RECORDING));
        whole("old, pressed in the wait", 20);
        String said = t.rig.heard();
        EndlessEncoder.set(false);
        t.go(false, true);
        assertTrue("the next press does not film", t.until(25, () -> t.rig.fresh().size() == 2 && t.rig.take().length() > 5000));
        t.go(false, false);
        assertTrue("the next take does not end", t.until(20, () -> !t.rig.prefs.isScreenRecordingInProgress()));
        assertEquals("said to the press", "record_refused_still_saving", said);
    }

    /** The storage is full while the last pictures are still to come: one sentence, and the film is kept up to there. */
    @Test public void fullInTheWaitOld() throws Exception {
        begin(true, false);
        drawnUntilNow();
        FragmentFileWriter.fullAfterForTest = t.rig.take().length();
        t.go(false, false);
        whole("old, full in the wait", 20);
        assertTrue("nothing is said", t.until(10, () -> !t.rig.heard().equals("nothing")));
        assertEquals("said", "record_stopped_write_problem", t.rig.heard());
    }

    private void plain(boolean old, boolean small) throws Exception {
        begin(old, small);
        drawnUntilNow();
        t.go(false, false);
        judge((old ? "old" : "ours") + (small ? ", a quarter of the screen" : ", the whole screen"), 30);
    }

    /** Films, and the screen is still moving when this is over. */
    private void begin(boolean old, boolean small) throws Exception {
        if (small) {
            assumeTrue("SKIPPED: the screen of a phone keeps its size", t.rig.emulator);
            quarter = true;
            t.rig.shell("wm size 540x1140");
            t.rig.shell("wm density 220");
            SystemClock.sleep(3000);
        }
        t.rig.recorder.want(old);
        t.go(false, true);
        t.filming();
        clock = ((ScreenFilm) TakeTrouble.film(false)).getRecordingClock();
        for (int i = 0; i < 2; i++) {
            shade(true);
            SystemClock.sleep(1500);
            shade(false);
            SystemClock.sleep(1000);
        }
        shade(true);
        SystemClock.sleep(400);
    }

    private void shade(boolean open) {
        t.rig.ins.getUiAutomation().performGlobalAction(open ? AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS : AccessibilityService.GLOBAL_ACTION_HOME);
    }

    private Intent ask(String what) { return new Intent(t.rig.app, ScreenRecordingService.class).setAction(what); }

    private void drawnUntilNow() throws Exception {
        long drawn = (long) TakeTrouble.field(clock, "lastDrawn");
        asked = System.nanoTime();
        given = clock.newStream().videoPtsUs(drawn / 1000) / 1e6;
        stop = clock.take().at(asked) / 1e6;
    }

    private void watchMain() {
        looking = true;
        stood = 0;
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            while (looking) {
                long from = SystemClock.elapsedRealtime();
                Object here = new Object();
                boolean[] answered = new boolean[1];
                main.post(() -> {
                    synchronized (here) {
                        answered[0] = true;
                        here.notifyAll();
                    }
                });
                synchronized (here) {
                    try {
                        while (!answered[0] && looking) here.wait(200);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
                stood = Math.max(stood, SystemClock.elapsedRealtime() - from);
                SystemClock.sleep(50);
            }
        }).start();
    }

    private long closedAfter;

    /** One film that opens and has pictures. */
    private TakeTrouble.Piece whole(String who, int seconds) throws Exception {
        assertTrue(who + ": the take does not end", t.until(seconds, () -> !t.rig.prefs.isScreenRecordingInProgress()));
        closedAfter = (System.nanoTime() - asked) / 1_000_000;
        looking = false;
        SystemClock.sleep(3000);
        List<TakeTrouble.Piece> all = t.kept();
        assertEquals(who + ": not one film " + all, 1, all.size());
        assertTrue(who + ": LOST " + all, all.get(0).pictures > 3);
        return all.get(0);
    }

    private void judge(String who, int seconds) throws Exception {
        TakeTrouble.Piece p = whole(who, seconds);
        double written = (long) TakeTrouble.field(TakeTrouble.field(clock, "primary"), "last") / 1e6;
        String what = String.format(Locale.US, "%s: Stop at %.3f s, drawn until %.3f s, in the film until %.3f s: %.3f s before Stop, %.3f s of pictures gone; "
                + "sound until %.3f s; closed after %d ms", who, stop, given, written, stop - written, Math.max(0, given - written), p.soundTo, closedAfter);
        Log.i(TAG, what);
        assertTrue("nothing was drawn: " + what, given > 3);
        assertTrue("LOST at the end: " + what, given - written < MOST_GONE);
    }
}
