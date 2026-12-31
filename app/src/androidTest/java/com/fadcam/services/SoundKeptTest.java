package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.accessibilityservice.AccessibilityService;
import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.media.SoundFeed;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.file.Files;
import java.util.List;
import java.util.Locale;

/** CAP-soundkeep: the sound's encoder takes nothing for a while. Our recorder keeps what was said, says that it is saving, and leaves a film whatever happens. */
@RunWith(AndroidJUnit4.class)
public class SoundKeptTest {
    private static final String TAG = "SoundKept";
    private TakeTrouble t;
    private File copy;

    @Before public void ready() {
        SoundFeed.busyForTest = false;
        t = new TakeTrouble();
        copy = new File(t.rig.app.getCacheDir(), "TEST_killed.mp4");
    }

    @After public void back() {
        SoundFeed.busyForTest = false;
        if (copy != null) copy.delete();
        if (t != null) t.back();
    }

    @Test public void cameraKeepsItThroughAStall() throws Exception { through(true); }

    @Test public void screenKeepsItThroughAStall() throws Exception { through(false); }

    private void through(boolean camera) throws Exception {
        t.go(camera, true);
        t.filming();
        SystemClock.sleep(3000);
        SoundFeed.busyForTest = true;
        SystemClock.sleep(5000);
        SoundFeed.busyForTest = false;
        SystemClock.sleep(5000);
        t.go(camera, false);
        assertTrue("the take does not end", t.until(30, () -> !runs(camera)));
        SystemClock.sleep(4000);
        TakeTrouble.Piece p = only();
        assertFalse("sound was lost: " + t.rig.heard(), t.heard("sound_has_gaps"));
        assertTrue("LOST: " + p, p.soundTo > 11 && p.soundHole < 0.1);
    }

    /** Stop while the sound still waits: it is said, the film opens as it stands, and what waited gets in. */
    @Test public void cameraStoppedInAStall() throws Exception {
        t.go(true, true);
        t.filming();
        SystemClock.sleep(6000);
        SoundFeed.busyForTest = true;
        SystemClock.sleep(2500);
        t.go(true, false);
        SystemClock.sleep(4000);
        assertTrue("nobody was told that it is saving: " + t.rig.heard(), t.heard("sound_still_saving"));
        TakeTrouble.Piece killed = asItStands();
        SoundFeed.busyForTest = false;
        SystemClock.sleep(8000);
        whole(killed);
    }

    /** The same for the screen; and a take asked for meanwhile begins only when the first film is closed. */
    @Test public void screenStoppedInAStallAndAskedAgain() throws Exception {
        t.go(false, true);
        t.filming();
        move();
        SystemClock.sleep(4000);
        SoundFeed.busyForTest = true;
        move();
        t.go(false, false);
        SystemClock.sleep(2000);
        assertTrue("nobody was told that it is saving: " + t.rig.heard(), t.heard("sound_still_saving"));
        assertEquals("the time does not stand still", "STOPPING", t.rig.prefs.getScreenRecordingState());
        TakeTrouble.Piece killed = asItStands();
        File first = t.rig.take();
        t.go(false, true);
        SystemClock.sleep(2500);
        assertEquals("the second take began before the first was closed", 1, t.rig.fresh().size());
        assertEquals("STOPPING", t.rig.prefs.getScreenRecordingState());
        SoundFeed.busyForTest = false;
        assertTrue("the second take was lost", t.until(30, () -> t.rig.fresh().size() == 2));
        long closed = first.length();
        SystemClock.sleep(6000);
        move();
        assertEquals("the first film went on after the second began", closed, first.length());
        t.go(false, false);
        assertTrue("the take does not end", t.until(30, () -> !runs(false)));
        SystemClock.sleep(3000);
        List<TakeTrouble.Piece> all = t.kept();
        assertEquals("two films: " + all, 2, all.size());
        better(killed, all.get(0));
        assertTrue("the second begins with nothing of the first: " + all, all.get(1).pictures > 3 && all.get(1).soundTo > 4 && all.get(1).soundFrom < 1 && all.get(1).soundHole < 0.1);
    }

    /** An encoder that never comes back: the film is closed all the same, and that the end is silent is told. */
    @Test public void aStallWithoutEnd() throws Exception {
        t.go(true, true);
        t.filming();
        SystemClock.sleep(6000);
        SoundFeed.busyForTest = true;
        SystemClock.sleep(2000);
        long stop = SystemClock.elapsedRealtime();
        t.go(true, false);
        assertTrue("nobody was told: " + t.rig.heard(), t.until(25, () -> t.heard("sound_has_gaps")));
        long took = SystemClock.elapsedRealtime() - stop;
        Log.i(TAG, "given up on after " + took + " ms");
        SystemClock.sleep(6000);
        TakeTrouble.Piece p = only();
        assertTrue("it waits too long: " + took, took > 8000 && took < 16_000);
        assertTrue("LOST: " + p, p.pictures > 3 && p.pictureTo > p.soundTo && p.soundTo > 4);
    }

    private boolean runs(boolean camera) { return camera ? t.rig.prefs.isRecordingInProgress() : t.rig.prefs.isScreenRecordingInProgress(); }

    private TakeTrouble.Piece only() throws Exception {
        List<TakeTrouble.Piece> all = t.kept();
        assertEquals("one film: " + all, 1, all.size());
        return all.get(0);
    }

    /** What a person would have if Android ended the app now: the file as it is this moment. */
    private TakeTrouble.Piece asItStands() throws Exception {
        copy.delete();
        Files.copy(t.rig.take().toPath(), copy.toPath());
        TakeTrouble.Piece p = TakeTrouble.read("killed", copy.length(), x -> x.setDataSource(copy.getAbsolutePath()));
        Log.i(TAG, "killed now: " + p);
        assertTrue("it does not open, or has no picture or no sound: " + p, p.pictures > 0 && p.sounds > 0);
        return p;
    }

    private void whole(TakeTrouble.Piece killed) throws Exception { better(killed, only()); }

    private void better(TakeTrouble.Piece killed, TakeTrouble.Piece whole) {
        Log.i(TAG, String.format(Locale.US, "a kill in the wait costs %.1f s of picture and %.1f s of sound",
                whole.pictureTo - killed.pictureTo, whole.soundTo - killed.soundTo));
        assertFalse("sound was lost: " + t.rig.heard(), t.heard("sound_has_gaps"));
        assertTrue("LOST: " + whole, whole.soundTo > killed.soundTo + 2 && whole.soundHole < 0.1);
        assertTrue("more than the last pieces would be gone: " + killed + " of " + whole, killed.pictureTo > whole.pictureTo - 6);
    }

    /** A still screen sends no pictures. */
    private void move() {
        t.rig.ins.getUiAutomation().performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS);
        SystemClock.sleep(1500);
        t.rig.ins.getUiAutomation().performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
        SystemClock.sleep(1000);
    }
}
