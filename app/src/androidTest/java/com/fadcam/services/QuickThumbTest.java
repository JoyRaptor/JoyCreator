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
import com.fadcam.opengl.EngineWait;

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

/**
 * Start, Stop and Start again within two seconds. The second Start is turned away, and Android ended the whole app for it:
 * "startForegroundService() did not then call startForeground()". The test lives in the app, so that crash ends the test too.
 */
@RunWith(AndroidJUnit4.class)
public class QuickThumbTest {
    private final Context app = InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();
    private final SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(app);
    private final RecorderChoice recorder = new RecorderChoice(app);

    @After public void recorderBack() { recorder.back(); }
    private final List<String> heard = new CopyOnWriteArrayList<>();
    private final BroadcastReceiver ear = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { heard.add(i.getAction()); }
    };

    @Before public void ready() {
        Assume.assumeTrue("SKIPPED: emulators only", Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish"));
        for (String p : new String[]{"CAMERA", "RECORD_AUDIO"}) {
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                    .grantRuntimePermission(app.getPackageName(), "android.permission." + p);
        }
        IntentFilter f = new IntentFilter(Constants.BROADCAST_ON_RECORDING_STARTED);
        f.addAction(Constants.BROADCAST_ON_RECORDING_STOPPED);
        ContextCompat.registerReceiver(app, ear, f, ContextCompat.RECEIVER_EXPORTED);
    }

    @After public void back() {
        EngineWait.lateForTestMs = 0;
        try { app.unregisterReceiver(ear); } catch (IllegalArgumentException ignored) { }
        app.stopService(new Intent(app, RecordingService.class));
        prefs.setRecordingInProgress(false);
    }

    @Test public void startStopStart() {
        EngineWait.lateForTestMs = 3000;     // the first take is still being put away when Start comes again
        for (int gap : new int[]{250, 400, 550}) {
            heard.clear();
            send(Constants.INTENT_ACTION_START_RECORDING);
            SystemClock.sleep(650);
            send(Constants.INTENT_ACTION_STOP_RECORDING);
            SystemClock.sleep(gap);
            send(Constants.INTENT_ACTION_START_RECORDING);
            SystemClock.sleep(12_000);
            assertFalse("gap " + gap + ": the app still says it is recording", prefs.isRecordingInProgress());
            assertEquals("gap " + gap + ": the last word is that it stopped: " + heard, Constants.BROADCAST_ON_RECORDING_STOPPED,
                    heard.isEmpty() ? "nothing" : heard.get(heard.size() - 1));
        }
    }

    /** Start pressed while the last take is still being closed: that take is kept whole, nothing sticks, and the next one films. */
    @Test public void startWhileTheLastTakeIsClosed() {
        Set<File> old = videos();
        send(Constants.INTENT_ACTION_START_RECORDING);
        SystemClock.sleep(9000);
        for (int gap : new int[]{100, 900}) {
            send(Constants.INTENT_ACTION_STOP_RECORDING);
            SystemClock.sleep(gap);
            send(Constants.INTENT_ACTION_START_RECORDING);
        }
        SystemClock.sleep(3000);
        send(Constants.INTENT_ACTION_STOP_RECORDING);
        SystemClock.sleep(15_000);
        assertFalse("the app still says it is recording", prefs.isRecordingInProgress());
        assertEquals("the last word is that it stopped: " + heard, Constants.BROADCAST_ON_RECORDING_STOPPED, heard.get(heard.size() - 1));
        send(Constants.INTENT_ACTION_START_RECORDING);
        SystemClock.sleep(12_000);
        send(Constants.INTENT_ACTION_STOP_RECORDING);
        SystemClock.sleep(15_000);
        Set<File> made = videos();
        made.removeAll(old);
        int film = 0;
        for (File f : made) {
            assertTrue("no empty file: " + made, f.length() > 0);
            if (f.length() > 5000) film++;
            f.delete();         // filmed by this test
        }
        assertTrue("the first take and the last one film: " + made, film >= 2);
    }

    /**
     * A Start that crosses the end of the last take: Android has it, the recorder has not seen it yet, and the recorder is
     * closing itself down. It used to go down with the Start unanswered, and Android ended the app.
     */
    @Test public void startCrossesTheEndOfTheLastTake() {
        for (int i = 0; i < 3; i++) {
            send(Constants.INTENT_ACTION_START_RECORDING);
            SystemClock.sleep(6000);
            send(Constants.INTENT_ACTION_STOP_RECORDING);
            SystemClock.sleep(400);
            // Hold the main thread until the take is closed and "shut down" waits in its queue; the Start is sent just before it runs.
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                SystemClock.sleep(4000);
                send(Constants.INTENT_ACTION_START_RECORDING);
            });
            SystemClock.sleep(8000);
            send(Constants.INTENT_ACTION_STOP_RECORDING);
            SystemClock.sleep(5000);
            assertFalse("round " + i + ": the app still says it is recording", prefs.isRecordingInProgress());
            assertEquals("round " + i + ": the last word is that it stopped: " + heard, Constants.BROADCAST_ON_RECORDING_STOPPED,
                    heard.get(heard.size() - 1));
        }
    }

    private Set<File> videos() {
        Set<File> out = new HashSet<>();
        walk(app.getExternalFilesDir(null), out);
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

    private void send(String action) {
        Intent i = new Intent(app, RecordingService.class).setAction(action);
        if (Constants.INTENT_ACTION_START_RECORDING.equals(action)) ContextCompat.startForegroundService(app, i);
        else app.startService(i);
    }
}
