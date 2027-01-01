package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.projection.MediaProjection;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import com.fadcam.Constants;
import com.fadcam.fadrec.MediaProjectionHelper;
import com.fadcam.fadrec.encoding.DualEncoderCapabilityChecker;
import com.fadcam.fadrec.services.ScreenRecordingService;
import com.fadcam.fadrec.ui.FloatingWebcamService;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * CAP-startrefused: however a take of the screen ends, nothing of it stays: no service, no notification, nothing that keeps the
 * phone awake. And an error made on purpose while it ends costs neither the film nor the app.
 */
abstract class TakeEndsCase {
    private static final String TAG = "TakeEnds";
    private TakeTrouble t;
    private int encodersWere = -1;
    private boolean webcamWas;
    private final List<String> told = new CopyOnWriteArrayList<>(), closed = new CopyOnWriteArrayList<>();
    private Thread.UncaughtExceptionHandler was;
    private final BroadcastReceiver ears = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { told.add(String.valueOf(i.getStringExtra("recordingState"))); }
    };

    /** Which recorder. */
    abstract boolean old();

    @Before public void ready() {
        t = new TakeTrouble();
        t.rig.recorder.want(old());
        webcamWas = t.rig.prefs.sharedPreferences.getBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, false);
        MediaProjectionHelper.setStayReady(t.rig.app, false);
        ScreenRecordingService.brokeForTest.clear();
        LocalBroadcastManager.getInstance(t.rig.app).registerReceiver(ears,
                new IntentFilter(Constants.BROADCAST_ON_SCREEN_RECORDING_STATE_CALLBACK));
        was = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, e) -> {
            Log.e(TAG, "THE APP WOULD HAVE CLOSED, thread " + thread.getName(), e);
            if (thread.getName().equals("main")) was.uncaughtException(thread, e);
            else closed.add(thread.getName() + ": " + e);
        });
    }

    @After public void back() throws Exception {
        if (t == null) return;
        try {
            ScreenRecordingService.breakForTest = null;
            LocalBroadcastManager.getInstance(t.rig.app).unregisterReceiver(ears);
            MediaProjectionHelper.setStayReady(t.rig.app, false);
            t.rig.app.stopService(new Intent(t.rig.app, FloatingWebcamService.class));
            t.rig.prefs.sharedPreferences.edit().putBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, webcamWas).commit();
            if (encodersWere != -1) encoders().setInt(null, encodersWere);
            t.back();
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(was);
        }
    }

    /** Ten takes one after the other, each begun as soon as the one before has ended. */
    @Test public void tenInARow() throws Exception {
        for (int i = 1; i <= 10; i++) {
            final int files = i;
            t.go(false, true);
            assertTrue("take " + i + " never began", t.until(40, () -> t.rig.fresh().size() >= files && t.rig.take().length() > 5000));
            SystemClock.sleep(1000);
            t.go(false, false);
            gone("take " + i);
        }
        List<TakeTrouble.Piece> all = t.kept();
        assertEquals("ten films: " + all, 10, all.size());
        for (TakeTrouble.Piece p : all) assertTrue("LOST: " + p, p.pictures > 0);
        assertEquals("nothing broke", "[]", ScreenRecordingService.brokeForTest.toString());
    }

    /** The person said no to Android's question. */
    @Test public void refused() throws Exception {
        t.rig.app.startForegroundService(new Intent(t.rig.app, ScreenRecordingService.class)
                .setAction(Constants.INTENT_ACTION_START_SCREEN_RECORDING).putExtra("resultCode", Activity.RESULT_CANCELED));
        SystemClock.sleep(1500);
        gone("refused");
        assertEquals("nothing filmed", 0, t.rig.fresh().size());
    }

    /** It stays ready after the take, and is turned off in its notification. */
    @Test public void stayReadyTurnedOff() throws Exception {
        staysReady();
        t.rig.app.startService(new Intent(t.rig.app, ScreenRecordingService.class).setAction(ScreenRecordingService.ACTION_END_READY));
        gone("turned off");
    }

    /** It stays ready, and Android takes the screen back. */
    @Test public void stayReadyTakenBack() throws Exception {
        staysReady();
        android().stop();
        gone("taken back while ready");
    }

    private void staysReady() throws Exception {
        MediaProjectionHelper.setStayReady(t.rig.app, true);
        begin();
        t.go(false, false);
        assertTrue("the take does not end", t.until(20, () -> !t.rig.prefs.isScreenRecordingInProgress()));
        SystemClock.sleep(2000);
        assertEquals("it stays ready", "the service, its notification", left());
        whole(1);
    }

    /** Android takes the screen back in the middle of a take, as with the chip in the status bar. */
    @Test public void androidEndsIt() throws Exception {
        begin();
        android().stop();
        gone("ended by Android");
        whole(1);
        assertTrue("nobody was told: " + told, told.contains("NONE"));
    }

    /** Closing the webcam's film breaks: the screen's is whole. */
    final void webcamBreaks() throws Exception {
        t.rig.shell("appops set " + t.rig.app.getPackageName() + " SYSTEM_ALERT_WINDOW allow");
        t.rig.prefs.sharedPreferences.edit().putBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, true).commit();
        DualEncoderCapabilityChecker.maxHardwareAvcEncoderInstances();
        encodersWere = encoders().getInt(null);
        encoders().setInt(null, 2);     // the emulator has none of hardware, and its own can do two
        t.rig.app.startForegroundService(new Intent(t.rig.app, FloatingWebcamService.class));
        assertTrue("no webcam", t.until(20, () -> FloatingWebcamService.isPlainWebcamActive() && FloatingWebcamService.getActivePreviewSize() != null));
        SystemClock.sleep(3000);
        breaks("webcam");
    }

    /** The end of the take itself breaks, before the film is closed. */
    @Test public void takeBreaksAsItStops() throws Exception { breaks("take"); }

    private void breaks(String where) throws Exception {
        begin();
        told.clear();
        ScreenRecordingService.breakForTest = where;
        t.go(false, false);
        gone("broken: " + where);
        List<Throwable> broke = new ArrayList<>(ScreenRecordingService.brokeForTest);
        assertEquals("the recorder knows of it: " + broke, 1, broke.size());
        assertEquals("made by the test: " + where, broke.get(0).getMessage());
        assertTrue("nobody was told: " + told, told.contains("NONE"));
        List<TakeTrouble.Piece> all = t.kept();
        TakeTrouble.Piece screen = null;
        for (TakeTrouble.Piece p : all) if (!p.name.contains("webcam")) screen = p;
        assertTrue("LOST, the screen's film up to there: " + all, screen != null && screen.pictures > 3 && screen.length() > 5);
    }

    // ----

    private void begin() throws Exception {
        t.go(false, true);
        t.filming();
        for (int i = 0; i < 3; i++) {       // a still screen sends no pictures
            t.rig.ins.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS);
            SystemClock.sleep(1500);
            t.rig.ins.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);
            SystemClock.sleep(1000);
        }
    }

    private void whole(int files) throws Exception {
        List<TakeTrouble.Piece> all = t.kept();
        assertEquals("films: " + all, files, all.size());
        for (TakeTrouble.Piece p : all) assertTrue("LOST: " + p, p.pictures > 3 && p.length() > 5);
    }

    /** Android's own hand on the screen, as the recorder has it. */
    private MediaProjection android() throws Exception {
        Object work = TakeTrouble.field(TakeTrouble.service(ScreenRecordingService.class), "work");
        return (MediaProjection) (old() ? TakeTrouble.field(work, "mediaProjection") : TakeTrouble.field(TakeTrouble.field(work, "yes"), "screen"));
    }

    private void gone(String how) throws Exception {
        t.until(20, () -> left().isEmpty());
        assertEquals(how + ": what is left of it", "", left());
        assertEquals(how + ": the app holds it for recording", "NONE", t.rig.prefs.getScreenRecordingState());
        assertTrue(how + ": the app holds it for recording", !t.rig.prefs.isScreenRecordingInProgress());
        assertEquals(how + ": the app would have closed", "[]", closed.toString());
    }

    /** What of the recorder is still there. */
    private String left() throws Exception {
        List<String> out = new ArrayList<>();
        try {
            TakeTrouble.service(ScreenRecordingService.class);
            out.add("the service");
        } catch (AssertionError gone) { /* as it should be */ }
        for (StatusBarNotification n : t.rig.app.getSystemService(NotificationManager.class).getActiveNotifications()) {
            if (n.getId() == 2 && n.getTag() == null) out.add("its notification");
        }
        for (String l : read("dumpsys power")) {
            if (l.contains("WAKE_LOCK") && (l.contains("FadCam:ScreenRecordingWakeLock") || l.contains("JoyCreator:ScreenSession"))) {
                out.add("a wake lock");
            }
        }
        return String.join(", ", out);
    }

    private List<String> read(String command) throws Exception {
        List<String> out = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new ParcelFileDescriptor.AutoCloseInputStream(
                t.rig.ins.getUiAutomation().executeShellCommand(command))))) {
            for (String l = r.readLine(); l != null; l = r.readLine()) out.add(l);
        }
        return out;
    }

    private static Field encoders() throws Exception {
        Field f = DualEncoderCapabilityChecker.class.getDeclaredField("cachedMaxInstances");
        f.setAccessible(true);
        return f;
    }
}
