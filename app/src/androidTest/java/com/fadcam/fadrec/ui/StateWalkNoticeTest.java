package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.C;
import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Service;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.fadrec.MediaProjectionHelper;
import com.fadcam.services.RecordingService;

import org.junit.After;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;

/**
 * STATE walk, the take's notification, with the app out of sight: a take of the camera carried on and stopped from it, a take of
 * the screen paused, carried on and stopped from it. Each film has all that was filmed, is in the Library and plays. Pausing a take
 * of the camera from it is a walk of its own.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public final class StateWalkNoticeTest extends StateWalkMoreHands {

    @After public void noTakeLeft() {
        if (rig == null || !prefs.isScreenRecordingInProgress()) return;
        main(() -> {
            new MediaProjectionHelper(rig.app).stopScreenRecording();
            return null;
        });
        sleep(4000);
    }

    @Test public void a_cameraCarriedOnAndStopped() throws Exception {
        cameraRoom();
        hit(R.id.capture_record);
        until("filming", 30_000, () -> clock() >= 6);
        hit(R.id.capture_pause);
        until("paused", 10_000, () -> said(R.id.capture_pause, R.string.capture_ui_resume));
        sleep(1500);
        int at = clock();
        home();
        shade();
        press(word(R.string.button_resume));
        closeShade();
        sleep(6000);
        comeBack();
        until("carried on from the notification", 10_000, () -> clock() >= at + 6);
        rig.shot(shot("carried_on"));
        home();
        shade();
        Stop stop = stopOnTheNotice(false, word(R.string.button_stop));
        over();
        toTheFilm(stop);
    }

    @Test public void b_screenPausedCarriedOnAndStopped() throws Exception {
        Log.i(TAG, "SKIPPED: Android's question before a take of the screen: it is allowed beforehand, a script never answers it");
        screenTake();
        sleep(6000);
        press(word(R.string.button_resume));
        until("the notification offers Pause again", 15_000, () -> inShade(word(R.string.button_pause)) != null);
        sleep(8000);
        Stop stop = stopOnTheNotice(true, word(R.string.notification_action_stop));
        over();
        toTheFilm(stop);
    }

    /** Filming the screen, the app left, paused from the notification; when the take began by its clock. */
    private long screenTake() {
        shell("appops set " + rig.app.getPackageName() + " PROJECT_MEDIA allow");
        prefs.setScreenRecordingAudioSource(Constants.AUDIO_SOURCE_MIC);
        walkIn();
        mode(R.string.capture_ui_mode_screen_hint);
        hit(R.id.capture_record);
        until("filming", 30_000, () -> prefs.isScreenRecordingInProgress() && clock() >= 5);
        long began = SystemClock.elapsedRealtime() - clock() * 1000L;
        home();
        shade();
        press(word(R.string.button_pause));
        until("the notification offers to carry on", 15_000, () -> inShade(word(R.string.button_resume)) != null);      // each recorder has its own words
        return began;
    }

    @Test public void d_screenPausedAndTheClockInCapture() {
        long began = screenTake();
        int filmed = Math.round((SystemClock.elapsedRealtime() - began) / 1000f);
        closeShade();
        sleep(5000);
        comeBack();
        until("paused in Capture too", 10_000, () -> said(R.id.capture_pause, R.string.capture_ui_resume));
        rig.shot(shot("paused"));
        Log.i(TAG, "paused after " + filmed + " s, Capture's clock says " + clock() + " s");
        stands("paused from the notification", 6000);
        assertTrue("paused after " + filmed + " s, and Capture says " + clock() + " s", Math.abs(clock() - filmed) <= NEAR);
    }

    @Test public void e_cameraTheNotificationSaysHowItStands() {
        cameraRoom();
        hit(R.id.capture_record);
        until("filming", 30_000, () -> clock() >= 4);
        hit(R.id.capture_pause);
        until("paused", 10_000, () -> said(R.id.capture_pause, R.string.capture_ui_resume));
        home();
        shade();
        until("it says it is paused", 10_000, () -> inShade(word(R.string.notification_video_recording_paused_description)) != null);
        press(word(R.string.button_resume));
        watchNotice(8000);
        rig.shot(shot("after_resume"));
        until("it says it films", 15_000, () -> inShade(word(R.string.notification_video_recording_progress_description)) != null);
    }

    @Test public void c_cameraPaused() {
        cameraRoom();
        hit(R.id.capture_record);
        until("filming", 30_000, () -> clock() >= 4);
        home();
        shade();
        press(word(R.string.button_pause));
        until("the notification says it is paused", 15_000, () -> inShade(word(R.string.notification_video_recording_paused_description)) != null);
    }

    /**
     * Android shows what a service hands it with startForeground from a queue of its own, and what comes by notify at once. Here that
     * queue is made 600 ms slow, in its order, as a busy phone's can be: carried on, the notification must still end up saying that
     * the take is filmed, with its Stop.
     */
    @Test public void f_carriedOnWhileAndroidIsSlow() throws Exception {
        cameraRoom();
        hit(R.id.capture_record);
        until("filming", 30_000, () -> clock() >= 4);
        HandlerThread queue = new HandlerThread("slow-android");
        queue.start();
        try {
            slowAndroid(new Handler(queue.getLooper()));
            hit(R.id.capture_pause);
            until("paused", 10_000, () -> said(R.id.capture_pause, R.string.capture_ui_resume));
            Log.i(TAG, "paused, the notification: " + watchNotice(3000));
            hit(R.id.capture_pause);
            String end = watchNotice(8000);
            rig.shot(shot("carried_on"));
            stopTake(false, false);
            Log.i(TAG, "stopped with the button on Capture's page while the notification said: " + end);
            sleep(3000);
            assertEquals("and with the take the notification goes", "none", notice());
            assertTrue("the notification of a take that films ends up as: " + end,
                    end.startsWith(word(R.string.notification_video_recording_progress_description)) && end.contains("[" + word(R.string.button_stop) + "]"));
        } finally {
            queue.quitSafely();
        }
    }

    /** Paused from the notification, carried on, paused from the hover widget; Capture as it was left and Capture opened new say the same. */
    @Test public void g_screenPausedTwiceAndTheClockInCapture() {
        shell("appops set " + rig.app.getPackageName() + " SYSTEM_ALERT_WINDOW allow");
        prefs.setMenuAutoPauseEnabled(false);           // opening the widget's menu is no pause here
        rig.fan = com.fadcam.fadrec.ui.fan.FanLook.fan(rig.app);        // the menu a person gets who chose nothing
        rig.start();        // before the take: one switched on in the middle of a take is a matter of its own (CAP-widgetmid)
        try {
            screenTake();
            sleep(8000);
            press(word(R.string.button_resume));
            until("the notification offers Pause again", 15_000, () -> inShade(word(R.string.button_pause)) != null);
            closeShade();
            sleep(4000);
            rig.press(C.PAUSE);
            float filmed = (SystemClock.elapsedRealtime() - prefs.sharedPreferences.getLong("screen_recording_start_time", 0)) / 1000f;
            rig.shot(shot("widget"));
            rig.closeMenu();
            sleep(8000);
            comeBack();
            pausedAt(filmed, "Capture as it was left");
            walkIn();
            pausedAt(filmed, "Capture opened new");
        } finally {
            rig.stop();
        }
        int at = clock();
        hit(R.id.capture_pause);
        until("the clock goes on", 10_000, () -> clock() >= at + 2);
        assertTrue("a pause was added to the clock: " + at + " s, then " + clock() + " s", clock() <= at + 5);
    }

    private void pausedAt(float filmed, String where) {
        until(where + ": it is paused", 10_000, () -> said(R.id.capture_pause, R.string.capture_ui_resume));
        rig.shot(shot("paused"));
        Log.i(TAG, where + ": paused after " + filmed + " s, its clock says " + clock() + " s");
        assertTrue(where + ": paused after " + filmed + " s, and its clock says " + clock() + " s", Math.abs(clock() - filmed) <= PILL_NEAR);
        stands(where, 4000);
    }

    /** What the camera's recorder hands Android by startForeground arrives 600 ms later, one after the other. */
    private static void slowAndroid(Handler queue) throws Exception {
        Class<?> thread = Class.forName("android.app.ActivityThread");
        java.lang.reflect.Method current = thread.getDeclaredMethod("currentActivityThread");
        java.lang.reflect.Field services = thread.getDeclaredField("mServices");
        current.setAccessible(true);
        services.setAccessible(true);
        Service recorder = main(() -> {
            try {
                for (Object s : ((java.util.Map<?, ?>) services.get(current.invoke(null))).values()) if (s instanceof RecordingService) return (Service) s;
                return null;
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        });
        assertNotNull("the camera's recorder runs", recorder);
        java.lang.reflect.Field line = Service.class.getDeclaredField("mActivityManager");
        line.setAccessible(true);
        Object android = line.get(recorder);
        line.set(recorder, java.lang.reflect.Proxy.newProxyInstance(StateWalkNoticeTest.class.getClassLoader(),
                new Class<?>[]{Class.forName("android.app.IActivityManager")}, (me, what, with) -> {
                    if (!what.getName().equals("setServiceForeground")) {
                        try {
                            return what.invoke(android, with);
                        } catch (java.lang.reflect.InvocationTargetException e) {
                            throw e.getCause();
                        }
                    }
                    queue.postDelayed(() -> {
                        try {
                            what.invoke(android, with);
                        } catch (ReflectiveOperationException e) {
                            Log.e(TAG, "Android refused it", e);
                        }
                    }, 600);
                    return null;
                }));
    }

    /** Back in the app, which knows that the take is over. */
    private void over() {
        closeShade();
        comeBack();
        until("Capture says it is over", 15_000, () -> !shown(byId(R.id.capture_time_pill)));
        rig.shot(shot("stopped"));
    }

    private void toTheFilm(Stop stop) throws Exception {
        File film = only();
        int length = finished(film, stop);
        library(R.string.library_kind_recordings);
        open(bare(film));
        plays(length, true);
    }
}
