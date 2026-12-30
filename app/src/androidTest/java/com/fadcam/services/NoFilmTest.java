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
import com.fadcam.media.FragmentFileWriter;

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

/** The phone fills up in a take's first seconds: no film got in, so no file stays and nothing is called saved. */
@RunWith(AndroidJUnit4.class)
public class NoFilmTest {
    private final Context app = InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();
    private final SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(app);
    private final RecorderChoice recorder = new RecorderChoice(app);

    @After public void recorderBack() { recorder.back(); }
    private final List<Intent> heard = new CopyOnWriteArrayList<>();
    private final BroadcastReceiver ear = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { heard.add(i); }
    };
    private Set<File> before = new HashSet<>();

    @Before public void ready() {
        Assume.assumeTrue("SKIPPED: emulators only", Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish"));
        for (String p : new String[]{"CAMERA", "RECORD_AUDIO"}) {
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                    .grantRuntimePermission(app.getPackageName(), "android.permission." + p);
        }
        ContextCompat.registerReceiver(app, ear, new IntentFilter(Constants.ACTION_RECORDING_COMPLETE), ContextCompat.RECEIVER_EXPORTED);
        before = videos();
    }

    @After public void back() {
        FragmentFileWriter.fullAfterForTest = -1;
        try { app.unregisterReceiver(ear); } catch (IllegalArgumentException ignored) { }
        app.stopService(new Intent(app, RecordingService.class));
        prefs.setRecordingInProgress(false);
        for (File f : fresh()) f.delete();      // only what this test filmed, on a throwaway emulator
    }

    @Test public void fullBeforeTheFirstFilm() {
        FragmentFileWriter.fullAfterForTest = 4000;     // the file's opening fits, the first two seconds do not
        start();
        SystemClock.sleep(30_000);
        assertFalse("the app still says it is recording", prefs.isRecordingInProgress());
        assertEquals("a file with no film is left: " + fresh(), 0, fresh().size());
        assertFalse("nobody was told that it stopped", heard.isEmpty());
        assertFalse("nothing is called saved", heard.get(0).getBooleanExtra(Constants.EXTRA_RECORDING_SUCCESS, true));
    }

    @Test public void fullLaterKeepsWhatIsThere() {
        start();
        long end = SystemClock.elapsedRealtime() + 40_000;
        while (SystemClock.elapsedRealtime() < end && bytes() < 50_000) SystemClock.sleep(500);
        FragmentFileWriter.fullAfterForTest = 1;        // from now on nothing fits
        SystemClock.sleep(20_000);
        assertEquals("the take stays", 1, fresh().size());
        assertTrue("with its film: " + bytes(), bytes() >= 50_000);
        assertFalse("nobody was told that it stopped", heard.isEmpty());
        assertTrue("and is called saved", heard.get(0).getBooleanExtra(Constants.EXTRA_RECORDING_SUCCESS, true));
    }

    private void start() {
        ContextCompat.startForegroundService(app, new Intent(app, RecordingService.class).setAction(Constants.INTENT_ACTION_START_RECORDING));
    }

    private long bytes() {
        long n = 0;
        for (File f : fresh()) n += f.length();
        return n;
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
