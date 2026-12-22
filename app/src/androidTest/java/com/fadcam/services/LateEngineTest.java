package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.SystemClock;

import androidx.core.content.ContextCompat;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.Constants;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.opengl.GLRecordingPipeline;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/** The picture engine starts late: the take still films; one that never can leaves no empty file and is not called saved. */
@RunWith(AndroidJUnit4.class)
public class LateEngineTest {
    private final Context app = InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();
    private final SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(app);
    private final long usualWait = GLRecordingPipeline.engineWaitMs;
    private final List<Intent> heard = new CopyOnWriteArrayList<>();
    private final BroadcastReceiver ear = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { heard.add(i); }
    };
    private Set<File> before = new HashSet<>();

    @Before public void ready() {
        Assume.assumeTrue("emulator only", Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish"));
        for (String p : new String[]{"CAMERA", "RECORD_AUDIO"}) {
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                    .grantRuntimePermission(app.getPackageName(), "android.permission." + p);
        }
        ContextCompat.registerReceiver(app, ear, new IntentFilter(Constants.BROADCAST_ON_RECORDING_STOPPED), ContextCompat.RECEIVER_EXPORTED);
        before = videos();
    }

    @After public void back() {
        GLRecordingPipeline.engineWaitMs = usualWait;
        GLRecordingPipeline.engineLateForTestMs = 0;
        try { app.unregisterReceiver(ear); } catch (IllegalArgumentException ignored) { }
        app.stopService(new Intent(app, RecordingService.class));
        prefs.setRecordingInProgress(false);
        for (File f : fresh()) f.delete();      // only what this test filmed, on a throwaway emulator
    }

    @Test public void aLateEngineStillFilms() {
        GLRecordingPipeline.engineLateForTestMs = 3000;
        send(Constants.INTENT_ACTION_START_RECORDING);
        SystemClock.sleep(25_000);
        send(Constants.INTENT_ACTION_STOP_RECORDING);
        SystemClock.sleep(15_000);
        assertEquals("one take, one file", 1, fresh().size());
        long bytes = fresh().iterator().next().length();
        assertTrue("the take holds film: " + bytes + " bytes", bytes > 5000);
        assertTrue("and is called saved", heard.get(0).getBooleanExtra(Constants.EXTRA_RECORDING_SUCCESS, true));
    }

    @Test public void aTakeThatNeverBeganLeavesNothing() {
        GLRecordingPipeline.engineWaitMs = 500;
        GLRecordingPipeline.engineLateForTestMs = 4000;
        send(Constants.INTENT_ACTION_START_RECORDING);
        SystemClock.sleep(25_000);
        assertFalse("the app still says it is recording", prefs.isRecordingInProgress());
        assertEquals("no empty file is left: " + fresh(), 0, fresh().size());
        assertFalse("nobody was told that it stopped", heard.isEmpty());
        assertFalse("nothing is called saved", heard.get(0).getBooleanExtra(Constants.EXTRA_RECORDING_SUCCESS, true));
        // The next take is an ordinary one: camera and encoder were let go.
        GLRecordingPipeline.engineWaitMs = Math.max(usualWait, 10_000);
        GLRecordingPipeline.engineLateForTestMs = 0;
        send(Constants.INTENT_ACTION_START_RECORDING);
        SystemClock.sleep(20_000);
        send(Constants.INTENT_ACTION_STOP_RECORDING);
        SystemClock.sleep(15_000);
        assertEquals("the next take films", 1, fresh().size());
        long bytes = fresh().iterator().next().length();
        assertTrue("the next take holds film: " + bytes + " bytes", bytes > 5000);
    }

    private void send(String action) {
        Intent i = new Intent(app, RecordingService.class).setAction(action);
        if (Constants.INTENT_ACTION_START_RECORDING.equals(action)) ContextCompat.startForegroundService(app, i);
        else app.startService(i);
    }

    private Set<File> fresh() {
        Set<File> now = videos();
        now.removeAll(before);
        return now;
    }

    private Set<File> videos() {
        Set<File> out = new HashSet<>();
        walk(app.getExternalFilesDir(null), out);
        walk(app.getFilesDir(), out);
        return out;
    }

    private static void walk(File dir, Set<File> out) {
        File[] all = dir == null ? null : dir.listFiles();
        if (all == null) return;
        for (File f : all) {
            if (f.isDirectory()) walk(f, out);
            else if (f.getName().endsWith(".mp4")) out.add(f);
        }
    }
}
