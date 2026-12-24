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

    @Test public void cameraInManyFiles() throws Exception { many(t, true, 200, 3); }

    @Test public void screenInManyFiles() throws Exception { many(t, false, 100, 3); }

    /** The chosen folder goes away (a card pulled out) before the second file: the first stays whole and the take goes on. */
    @Test public void theFolderGoesAway() throws Exception {
        t.pieces(2);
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

    /** The same for the screen, which keeps to the choice it began with: the folder cannot be reached when the next file is due. */
    @Test public void theScreensFolderGoesAway() throws Exception {
        t.rig.prefs.setCustomStorageUri(null);
        t.rig.prefs.setStorageMode(SharedPreferencesManager.STORAGE_MODE_CUSTOM);
        many(t, false, 60, 3, "record_folder_unreachable_kept_inside");
    }

    /** A file takes no more in the middle of a take (its card is out, or it is as big as the card allows): on in another one. */
    @Test public void theCamerasFileTakesNoMore() throws Exception { fileGone(true); }

    @Test public void theScreensFileTakesNoMore() throws Exception { fileGone(false); }

    private void fileGone(boolean camera) throws Exception {
        t.go(camera, true);
        t.filming();
        Object s = camera ? TakeTrouble.service(RecordingService.class)
                : TakeTrouble.service(com.fadcam.fadrec.services.ScreenRecordingService.class);
        Object recorder = TakeTrouble.field(s, camera ? "glRecordingPipeline" : "recordingPipeline");
        assertTrue("it films", t.until(60, () -> {
            t.rig.ins.getUiAutomation().performGlobalAction(SystemClock.elapsedRealtime() / 1000 % 2 == 0
                    ? AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS : AccessibilityService.GLOBAL_ACTION_HOME);
            return (long) recorder.getClass().getMethod("picturesWritten").invoke(recorder) >= 60;
        }));
        ((Runnable) TakeTrouble.field(recorder, "writeFailureListener")).run();
        SystemClock.sleep(20_000);
        t.go(camera, false);
        SystemClock.sleep(14_000);
        List<TakeTrouble.Piece> all = t.kept();
        assertEquals("before and after: " + all, 2, all.size());
        assertTrue("the second films: " + all, all.get(1).pictures > 3 && all.get(1).length() > 10);
        assertTrue("nobody was told: " + t.rig.heard(), t.heard("record_new_file"));
    }

    /** Films so long and stops; every file of it, each with picture and sound and nothing lost. */
    static List<TakeTrouble.Piece> many(TakeTrouble t, boolean camera, int seconds, int files) throws Exception {
        return many(t, camera, seconds, files, "nothing");
    }

    private static List<TakeTrouble.Piece> many(TakeTrouble t, boolean camera, int seconds, int files, String says) throws Exception {
        t.pieces(camera ? 3 : 1);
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
        assertTrue("it was not split: " + all, all.size() >= files);
        for (TakeTrouble.Piece p : all) {
            assertTrue("no picture in " + p, p.pictures > 0);
            assertTrue("no sound in " + p, p.sounds > 0);
            assertTrue("a hole in the sound of " + p, p.soundHole < 0.3);
        }
        assertTrue("LOST: " + TakeTrouble.seconds(all) + " s kept of " + asked, TakeTrouble.seconds(all) > asked - 3);
        assertEquals("what it says", says, t.rig.heard());
        return all;
    }
}
