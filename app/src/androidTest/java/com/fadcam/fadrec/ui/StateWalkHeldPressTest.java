package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.ui;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.Intent;
import android.graphics.Rect;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import android.util.Log;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.fadrec.MediaProjectionHelper;
import com.fadcam.fadrec.ScreenRecordingState;
import com.fadcam.fadrec.services.ScreenRecordingService;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * CAP-lostpress: Pause on the notification of a take of the screen, held for the same short time, once while the notification is
 * sent anew under the finger and once while it is not. Every press has to reach the recorder. The count of both kinds tells
 * whether the sending anew is what loses it.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkHeldPressTest extends StateWalkMoreHands {
    private static final int NOTICE = 2, PRESSES = 6, ALL = 20;
    /** Shorter than the long press that opens Android's own settings of a notification. */
    private static final long HELD = 400;

    @After public void noTakeLeft() {
        if (rig == null || !prefs.isScreenRecordingInProgress()) return;
        main(() -> {
            new MediaProjectionHelper(rig.app).stopScreenRecording();
            return null;
        });
        sleep(4000);
    }

    @Test public void everyPauseTakes() {
        Log.i(TAG, "SKIPPED: Android's question before a take of the screen: it is allowed beforehand, a script never answers it");
        shell("appops set " + rig.app.getPackageName() + " PROJECT_MEDIA allow");
        prefs.setScreenRecordingAudioSource(Constants.AUDIO_SOURCE_MIC);
        walkIn();
        mode(R.string.capture_ui_mode_screen_hint);
        hit(R.id.capture_record);
        until("filming", 30_000, () -> prefs.isScreenRecordingInProgress() && clock() >= 5);
        home();
        shade();
        int[] tried = new int[2], took = new int[2];        // [0] left alone under the finger, [1] sent anew under it
        for (int i = 0; i < 4 * PRESSES && Math.min(tried[0], tried[1]) < PRESSES; i++) {
            int kind = press(i % 2 == 1);
            boolean paused = is(ScreenRecordingState.PAUSED, 5000);
            tried[kind]++;
            if (paused) took[kind]++;
            Log.i(TAG, "held " + HELD + " ms, " + (kind == 1 ? "sent anew under the finger" : "left alone") + ": " + (paused ? "paused" : "LOST"));
            if (paused) {
                rig.app.startService(new Intent(rig.app, ScreenRecordingService.class).setAction(Constants.INTENT_ACTION_RESUME_SCREEN_RECORDING));
                assertTrue("it does not go on", is(ScreenRecordingState.IN_PROGRESS, 8000));
            }
            sleep(2500);
            if (!paused && main(() -> activity().hasWindowFocus())) {
                Log.i(TAG, "and the app came up instead: the touch went to the notification, not to its button");
                home();
            }
            if (inShade(word(R.string.button_stop)) == null) shade();
            if (tried[0] >= ALL && tried[1] == 0) break;        // this one is never sent anew while it films
        }
        String says = "left alone: " + took[0] + " of " + tried[0] + " took; sent anew under the finger: " + took[1] + " of " + tried[1];
        Log.i(TAG, says);
        rig.shot(shot("after"));
        assertTrue("too few presses: " + says, tried[0] >= PRESSES);
        assertEquals(says, tried[0] + tried[1], took[0] + took[1]);
    }

    /** While it films nothing is sent, and the head counts the film's time; in a pause no clock runs and the words hold the time. */
    @Test public void theHeadCountsAlone() {
        shell("appops set " + rig.app.getPackageName() + " PROJECT_MEDIA allow");
        prefs.setScreenRecordingAudioSource(Constants.AUDIO_SOURCE_MIC);
        walkIn();
        mode(R.string.capture_ui_mode_screen_hint);
        hit(R.id.capture_record);
        until("filming", 30_000, () -> prefs.isScreenRecordingInProgress());
        sleep(3000);
        headIsTheFilmsTime("3 s after Record in Capture");
        home();
        sleep(2000);
        long was = sent(), end = SystemClock.elapsedRealtime() + 20_000;
        int times = 0;
        while (SystemClock.elapsedRealtime() < end) {
            long now = sent();
            if (now != was) times++;
            was = now;
            SystemClock.sleep(50);
        }
        Log.i(TAG, "sent " + times + " times in 20 s of filming");
        assertEquals("sent while nothing changed", 0, times);
        headIsTheFilmsTime("filming");

        tell(Constants.INTENT_ACTION_PAUSE_SCREEN_RECORDING);
        assertTrue("it does not pause", is(ScreenRecordingState.PAUSED, 8000));
        sleep(1500);
        Notification n = takesNotice();
        String words = String.valueOf(n.extras.getCharSequence(Notification.EXTRA_TEXT));
        Log.i(TAG, "paused: " + words);
        assertTrue("a clock runs in the pause", !n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) && !n.extras.getBoolean(Notification.EXTRA_SHOW_WHEN));
        if (com.fadcam.media.OldRecorder.screen()) assertTrue("the time is not in the words: " + words, words.matches(".*\\d:\\d\\d.*"));
        sleep(8000);
        tell(Constants.INTENT_ACTION_RESUME_SCREEN_RECORDING);
        assertTrue("it does not go on", is(ScreenRecordingState.IN_PROGRESS, 8000));
        sleep(1500);
        headIsTheFilmsTime("after the pause");
    }

    /** The first notification is the only one until a pause: started from the widget it has its clock too. */
    @Test public void theHeadCountsFromTheWidget() {
        shell("appops set " + rig.app.getPackageName() + " PROJECT_MEDIA allow");
        prefs.setScreenRecordingAudioSource(Constants.AUDIO_SOURCE_MIC);
        shell("input keyevent 3");
        rig.fan = com.fadcam.fadrec.ui.fan.FanLook.fan(rig.app);        // the menu a person gets who chose nothing
        rig.start();
        try {
            rig.openMenu();
            tap(rig.find(HoverRig.C.RECORD));
            until("filming", 30_000, () -> prefs.isScreenRecordingInProgress());
            sleep(3000);
            headIsTheFilmsTime("3 s after Record in the widget");
        } finally {
            noTakeLeft();
            rig.stop();
        }
    }

    private void headIsTheFilmsTime(String when) {
        Notification n = takesNotice();
        assertTrue(when + ": no clock in the head", n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) && n.extras.getBoolean(Notification.EXTRA_SHOW_WHEN));
        double head = (System.currentTimeMillis() - n.when) / 1000.0;
        double film = (SystemClock.elapsedRealtime() - prefs.sharedPreferences.getLong("screen_recording_start_time", 0)) / 1000.0;
        Log.i(TAG, when + ": the head says " + head + " s, the film is " + film + " s");
        assertEquals(when + ": the head is not the film's time", film, head, 1.0);
    }

    private Notification takesNotice() {
        for (StatusBarNotification n : rig.app.getSystemService(NotificationManager.class).getActiveNotifications()) if (n.getId() == NOTICE) return n.getNotification();
        throw new AssertionError("no notification of the take");
    }

    private void tell(String what) {
        rig.app.startService(new Intent(rig.app, ScreenRecordingService.class).setAction(what));
    }

    /** @return 1 when the notification was sent anew between finger down and finger up, else 0 */
    private int press(boolean under) {
        String word = word(R.string.button_pause);
        until("Pause on the notification", 15_000, () -> inShade(word) != null);
        AccessibilityNodeInfo b = inShade(word);
        Rect r = new Rect();
        b.getBoundsInScreen(r);
        long was = sent(), end = SystemClock.uptimeMillis() + 2500;
        while (sent() == was && SystemClock.uptimeMillis() < end) SystemClock.sleep(5);
        // It has just been sent; the next time is a second later. The same hold lies over that moment, or well before it.
        SystemClock.sleep(under ? 800 : 300);
        long before = sent(), down = SystemClock.uptimeMillis();
        finger(down, MotionEvent.ACTION_DOWN, r);
        SystemClock.sleep(HELD);
        long then = sent();         // before the finger goes up: what it does sends the notification too
        finger(down, MotionEvent.ACTION_UP, r);
        Rect now = new Rect();
        AccessibilityNodeInfo still = inShade(word);
        if (still != null) still.getBoundsInScreen(now);
        Log.i(TAG, "sent " + (System.currentTimeMillis() - then) + " ms ago; the button was at " + r + ", now at " + now);
        return then != before ? 1 : 0;
    }

    private static void finger(long down, int action, Rect at) {
        MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, at.exactCenterX(), at.exactCenterY(), 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        ui().injectInputEvent(e, false);
        e.recycle();
    }

    /** When Android last got the take's notification. */
    private long sent() {
        for (StatusBarNotification n : rig.app.getSystemService(NotificationManager.class).getActiveNotifications()) if (n.getId() == NOTICE) return n.getPostTime();
        return 0;
    }

    private boolean is(ScreenRecordingState want, long ms) {
        long end = SystemClock.elapsedRealtime() + ms;
        do {
            if (want.name().equals(prefs.getScreenRecordingState())) return true;
            SystemClock.sleep(50);
        } while (SystemClock.elapsedRealtime() < end);
        return false;
    }
}
