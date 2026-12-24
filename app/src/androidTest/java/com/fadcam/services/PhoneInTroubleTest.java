package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.os.SystemClock;
import android.system.Os;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.RandomAccessFile;
import java.util.List;

/** The phone gets hot, runs out of battery or fills up in the middle of a take. */
@RunWith(AndroidJUnit4.class)
public class PhoneInTroubleTest {
    private TakeTrouble t;

    @Before public void ready() { t = new TakeTrouble(); }

    @After public void back() { if (t != null) t.back(); }

    @Test public void cameraGetsHot() throws Exception { warned(true, "cmd thermalservice override-status 3", "record_phone_hot"); }

    @Test public void screenGetsHot() throws Exception { warned(false, "cmd thermalservice override-status 3", "record_phone_hot"); }

    @Test public void cameraLowOnPower() throws Exception { low(true); }

    @Test public void screenLowOnPower() throws Exception { low(false); }

    @Test public void cameraPhoneFillsUp() throws Exception { full(true); }

    @Test public void screenPhoneFillsUp() throws Exception { full(false); }

    /** The phone is switched off: the file is finished first. */
    @Test public void switchedOff() throws Exception {
        t.go(true, true);
        t.filming();
        SystemClock.sleep(8000);
        Object care = TakeTrouble.field(TakeTrouble.service(RecordingService.class), "phoneCare");
        android.content.BroadcastReceiver ears = (android.content.BroadcastReceiver) TakeTrouble.field(care, "ears");
        t.rig.ins.runOnMainSync(() -> ears.onReceive(t.rig.app, new android.content.Intent(android.content.Intent.ACTION_SHUTDOWN)));
        assertTrue("it is still recording", t.until(8, () -> !t.rig.prefs.isRecordingInProgress()));
        SystemClock.sleep(5000);
        List<TakeTrouble.Piece> all = t.kept();
        assertTrue("LOST: " + all, all.size() == 1 && all.get(0).length() > 7);
    }

    private void low(boolean camera) throws Exception {
        t.rig.shell("dumpsys battery unplug");
        t.rig.shell("dumpsys battery set level 40");
        warned(camera, "dumpsys battery set level 4", "record_battery_low");
    }

    /** Said once, and the take goes on: only the person decides to stop. */
    private void warned(boolean camera, String trouble, String words) throws Exception {
        t.go(camera, true);
        t.filming();
        SystemClock.sleep(5000);
        assertFalse("too early", t.heard(words));
        t.rig.shell(trouble);
        boolean told = t.until(15, () -> t.heard(words));
        SystemClock.sleep(8000);
        t.go(camera, false);
        SystemClock.sleep(12_000);
        List<TakeTrouble.Piece> all = t.kept();
        assertEquals("one take: " + all, 1, all.size());
        assertTrue("LOST: " + all, all.get(0).length() > 11);
        assertTrue("nobody was told: " + t.rig.heard(), told);
        assertEquals("told once", t.rig.heard().indexOf(words), t.rig.heard().lastIndexOf(words));
    }

    private void full(boolean camera) throws Exception {
        t.go(camera, true);
        t.filming();
        SystemClock.sleep(8000);
        File filler = new File(t.rig.app.getExternalFilesDir(null), "TEST_fill.bin");
        try {
            long room = filler.getParentFile().getUsableSpace() - 40L * 1024 * 1024;
            try (RandomAccessFile f = new RandomAccessFile(filler, "rw")) {
                Os.posix_fallocate(f.getFD(), 0, room);
            }
            boolean stopped = t.until(25, () -> !(camera ? t.rig.prefs.isRecordingInProgress() : t.rig.prefs.isScreenRecordingInProgress()));
            SystemClock.sleep(8000);
            assertTrue("it goes on with no room", stopped);
            List<TakeTrouble.Piece> all = t.kept();
            assertEquals("the take is kept: " + all, 1, all.size());
            assertTrue("LOST: " + all, all.get(0).length() > 6);
            assertTrue("nobody was told: " + t.rig.heard(), t.heard("record_stopped_low_space"));
        } finally {
            filler.delete();
        }
    }
}
