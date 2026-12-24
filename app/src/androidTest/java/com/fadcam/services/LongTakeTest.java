package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.accessibilityservice.AccessibilityService;
import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.SharedPreferencesManager;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

/** A lecture: a long take in many files. Every second is in one of them, and a file that cannot be made costs nothing filmed before. */
@RunWith(AndroidJUnit4.class)
public class LongTakeTest {
    private TakeTrouble t;

    @Before public void ready() { t = new TakeTrouble(); }

    @After public void back() { if (t != null) t.back(); }

    @Test public void cameraInManyFiles() throws Exception { many(true, 240); }

    @Test public void screenInManyFiles() throws Exception { many(false, 150); }

    /** The chosen folder goes away (a card pulled out) before the second file: the first stays whole and the take goes on. */
    @Test public void theFolderGoesAway() throws Exception {
        t.pieces(3);
        t.go(true, true);
        t.filming();
        long began = SystemClock.elapsedRealtime();
        t.rig.prefs.setCustomStorageUri(null);
        t.rig.prefs.setStorageMode(SharedPreferencesManager.STORAGE_MODE_CUSTOM);
        SystemClock.sleep(60_000);
        t.go(true, false);
        double asked = (SystemClock.elapsedRealtime() - began) / 1000.0;
        SystemClock.sleep(12_000);
        List<TakeTrouble.Piece> all = t.kept();
        assertTrue("LOST: " + TakeTrouble.seconds(all) + " s kept of " + asked + ": " + all, TakeTrouble.seconds(all) > asked - 3);
        assertTrue("nobody was told: " + t.rig.heard(), t.heard("record_folder_unreachable_kept_inside"));
    }

    private void many(boolean camera, int seconds) throws Exception {
        t.pieces(camera ? 4 : 1);
        t.go(camera, true);
        t.filming();
        long began = SystemClock.elapsedRealtime();
        for (int s = 0; s < seconds; s += 5) {
            if (!camera) t.rig.ins.getUiAutomation().performGlobalAction(s % 10 == 0
                    ? AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS : AccessibilityService.GLOBAL_ACTION_HOME);
            SystemClock.sleep(5000);
        }
        double asked = (SystemClock.elapsedRealtime() - began) / 1000.0;
        t.go(camera, false);
        SystemClock.sleep(15_000);
        List<TakeTrouble.Piece> all = t.kept();
        assertTrue("it was not split: " + all, all.size() >= 3);
        for (TakeTrouble.Piece p : all) {
            assertTrue("no picture in " + p, p.pictures > 0);
            assertTrue("no sound in " + p, p.sounds > 0);
            assertTrue("a hole in the sound of " + p, p.soundHole < 0.3);
        }
        assertTrue("LOST: " + TakeTrouble.seconds(all) + " s kept of " + asked, TakeTrouble.seconds(all) > asked - 3);
        assertEquals("nothing to say", "nothing", t.rig.heard());
    }
}
