package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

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

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Start, Stop and Start again within two seconds. The second Start is turned away, and Android ended the whole app for it:
 * "startForegroundService() did not then call startForeground()". The test lives in the app, so that crash ends the test too.
 */
@RunWith(AndroidJUnit4.class)
public class QuickThumbTest {
    private final Context app = InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();
    private final SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(app);
    private final List<String> heard = new CopyOnWriteArrayList<>();
    private final BroadcastReceiver ear = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { heard.add(i.getAction()); }
    };

    @Before public void ready() {
        Assume.assumeTrue("emulator only", Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish"));
        for (String p : new String[]{"CAMERA", "RECORD_AUDIO"}) {
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                    .grantRuntimePermission(app.getPackageName(), "android.permission." + p);
        }
        IntentFilter f = new IntentFilter(Constants.BROADCAST_ON_RECORDING_STARTED);
        f.addAction(Constants.BROADCAST_ON_RECORDING_STOPPED);
        ContextCompat.registerReceiver(app, ear, f, ContextCompat.RECEIVER_EXPORTED);
    }

    @After public void back() {
        GLRecordingPipeline.engineLateForTestMs = 0;
        try { app.unregisterReceiver(ear); } catch (IllegalArgumentException ignored) { }
        app.stopService(new Intent(app, RecordingService.class));
        prefs.setRecordingInProgress(false);
    }

    @Test public void startStopStart() {
        GLRecordingPipeline.engineLateForTestMs = 3000;     // the first take is still being put away when Start comes again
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

    private void send(String action) {
        Intent i = new Intent(app, RecordingService.class).setAction(action);
        if (Constants.INTENT_ACTION_START_RECORDING.equals(action)) ContextCompat.startForegroundService(app, i);
        else app.startService(i);
    }
}
