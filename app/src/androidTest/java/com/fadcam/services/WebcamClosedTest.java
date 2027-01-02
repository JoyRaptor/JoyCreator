package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.fadrec.encoding.DualEncoderCapabilityChecker;
import com.fadcam.fadrec.services.ScreenRecordingService;
import com.fadcam.fadrec.ui.FloatingWebcamService;
import com.fadcam.media.FileLine;
import com.fadcam.media.FragmentFileWriter;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/**
 * CAP-oldfilmstopsnew: the person closes the webcam in the middle of a take of the screen, and the last pieces of the webcam's own
 * film do not get onto the card. That film belongs to the take that runs, so it is said, and the screen is filmed to Stop.
 */
@RunWith(AndroidJUnit4.class)
public class WebcamClosedTest {
    private static final String TAG = "WebcamClosed";
    private TakeTrouble t;
    private boolean webcamWas;
    private int encodersWere = -1;
    private volatile boolean goesOn;

    @Before public void ready() {
        t = new TakeTrouble();
        webcamWas = t.rig.prefs.sharedPreferences.getBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, false);
    }

    @After public void back() throws Exception {
        goesOn = true;
        if (t == null) return;
        t.rig.app.stopService(new Intent(t.rig.app, FloatingWebcamService.class));
        t.rig.prefs.sharedPreferences.edit().putBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, webcamWas).commit();
        if (encodersWere != -1) encoders().setInt(null, encodersWere);
        t.back();
    }

    @Test public void old() throws Exception { closed(true); }

    @Test public void ours() throws Exception { closed(false); }

    private void closed(boolean old) throws Exception {
        t.smallScreen();
        t.rig.shell("appops set " + t.rig.app.getPackageName() + " SYSTEM_ALERT_WINDOW allow");
        t.rig.prefs.sharedPreferences.edit().putBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, true).commit();
        DualEncoderCapabilityChecker.maxHardwareAvcEncoderInstances();
        encodersWere = encoders().getInt(null);
        encoders().setInt(null, 2);     // the emulator has none of hardware, and its own can do two
        t.rig.app.startForegroundService(new Intent(t.rig.app, FloatingWebcamService.class));
        assertTrue("no webcam", t.until(20, () -> FloatingWebcamService.isPlainWebcamActive() && FloatingWebcamService.getActivePreviewSize() != null));
        SystemClock.sleep(3000);
        t.rig.recorder.want(old);
        t.go(false, true);
        t.filming();
        assertTrue("not two films", t.until(20, () -> t.rig.fresh().size() == 2));
        SystemClock.sleep(5000);

        Object work = TakeTrouble.field(TakeTrouble.service(ScreenRecordingService.class), "work");
        Object webcam = old ? TakeTrouble.field(work, "webcamPipeline") : TakeTrouble.field(TakeTrouble.field(work, "webcam"), "film");
        FileLine line = find(FileLine.class, webcam, 4);
        FragmentFileWriter file = find(FragmentFileWriter.class, webcam, 4);
        assertNotNull("the webcam's own file line", line);
        assertNotNull("the webcam's own writer", file);
        line.then(() -> {       // its last pieces wait until its recorder has let go of it
            long end = SystemClock.elapsedRealtime() + 60_000;
            while (!goesOn && SystemClock.elapsedRealtime() < end) SystemClock.sleep(20);
        });
        t.rig.app.stopService(new Intent(t.rig.app, FloatingWebcamService.class));
        // It waits for its file as long as it does; the take goes on meanwhile.
        assertTrue("the webcam's film is not let go of", t.until(50, () -> TakeTrouble.field(work, old ? "webcamPipeline" : "webcam") == null));
        SystemClock.sleep(15_000);
        assertTrue("its file failed too early", !file.hasFailed());
        assertEquals("said before anything failed", "nothing", t.rig.heard());
        breaks(file);
        goesOn = true;
        assertTrue("its last pieces were written after all", t.until(20, file::hasFailed));
        boolean said = t.until(8, () -> t.heard("record_stopped_write_problem") || t.heard("record_new_file"));
        SystemClock.sleep(5000);
        t.go(false, false);
        assertTrue("the take does not end", t.until(40, () -> !t.rig.prefs.isScreenRecordingInProgress()));
        SystemClock.sleep(4000);
        Log.i(TAG, (old ? "old: " : "ours: ") + t.kept() + ", said " + t.rig.heard());
        assertTrue("LOST: nobody was told of the webcam's last pieces: " + t.rig.heard(), said);
    }

    private static void breaks(FragmentFileWriter file) throws Exception {
        Field target = FragmentFileWriter.class.getDeclaredField("target");
        target.setAccessible(true);
        target.set(file, new FragmentFileWriter.Target() {
            @Override public void write(byte[] data) throws java.io.IOException { throw new java.io.IOException("broken, for a test"); }
            @Override public void flush() { }
            @Override public void truncate(long size) { }
        });
    }

    private static <T> T find(Class<T> what, Object in, int deep) throws Exception {
        if (what.isInstance(in)) return what.cast(in);
        if (in == null || deep == 0) return null;
        for (Class<?> c = in.getClass(); c != null && c.getName().startsWith("com.fadcam"); c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (f.getType().isPrimitive() || Modifier.isStatic(f.getModifiers())) continue;
                f.setAccessible(true);
                T found = find(what, f.get(in), deep - 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static Field encoders() throws Exception {
        Field f = DualEncoderCapabilityChecker.class.getDeclaredField("cachedMaxInstances");
        f.setAccessible(true);
        return f;
    }
}
