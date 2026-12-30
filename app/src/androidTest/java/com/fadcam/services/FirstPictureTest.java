package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.media.OldRecorder;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * How long a camera take waits for its first picture, ours and the old recorder's by turns, the same number of times.
 * The times of each take's first moments are in the log under "TakeTimes".
 */
@RunWith(AndroidJUnit4.class)
public class FirstPictureTest {
    private static final String TAG = "FirstPictureTest";
    private static final int ROUNDS = 16, WAIT_S = 14, LATE_MS = 3000;
    private TakeTrouble t;
    private Boolean was;

    @After public void back() {
        if (t != null) {
            if (was != null) OldRecorder.set(t.rig.app, was);
            OldRecorder.read(t.rig.app);
            t.back();
        }
    }

    /** On purpose, not by chance: the camera's first picture is there before the take says it films. It must still be drawn. */
    @Test public void thePictureIsThereFirst() throws Exception { thereFirst(true); }

    /** The same for the screen. Its still-screen drawing would take the waiting picture a second later; it must not need that. */
    @Test public void theScreenIsThereFirst() throws Exception { thereFirst(false); }

    private void thereFirst(boolean camera) throws Exception {
        t = new TakeTrouble();
        was = OldRecorder.on(t.rig.app);
        OldRecorder.set(t.rig.app, false);
        OldRecorder.read(t.rig.app);
        cc.joycreator.record.TakeTimes.slowStartForTest = 1500;
        try {
            t.go(camera, true);
            t.until(12, () -> cc.joycreator.record.TakeTimes.at("the take says it films") >= 0);
            SystemClock.sleep(3000);
            long films = cc.joycreator.record.TakeTimes.at("the take says it films");
            long came = cc.joycreator.record.TakeTimes.at("first picture from the camera");
            long file = cc.joycreator.record.TakeTimes.at("first picture in the file");
            String times = "the take says it films at " + films + " ms, first picture came at " + came + " ms, in the file at " + file + " ms; heard: " + t.rig.heard();
            Log.i(TAG, (camera ? "camera: " : "screen: ") + times);
            t.go(camera, false);
            SystemClock.sleep(6000);
            assertTrue("the take never said it films: " + times, films >= 0);
            assertTrue("NOT SHOWN: the picture was not there first, so this proves nothing: " + times, came >= 0 && came < films);
            assertTrue("the picture that was there first was not drawn at once: " + times, file >= 0 && file - films < 700);
        } finally {
            cc.joycreator.record.TakeTimes.slowStartForTest = 0;
        }
    }

    @Test public void byTurns() throws Exception {
        StringBuilder all = new StringBuilder();
        int oursLate = 0, oldLate = 0;
        for (int i = 0; i < ROUNDS * 2; i++) {
            boolean old = i % 2 == 1;
            t = new TakeTrouble();
            if (was == null) was = OldRecorder.on(t.rig.app);
            OldRecorder.set(t.rig.app, old);
            OldRecorder.read(t.rig.app);
            long began = SystemClock.elapsedRealtime();
            t.go(true, true);
            boolean came = t.until(WAIT_S, () -> {
                try {
                    Object film = TakeTrouble.film(true);
                    return film != null && TakeTrouble.pictures(film) > 0;
                } catch (Exception | AssertionError notYet) {
                    return false;
                }
            });
            long ms = SystemClock.elapsedRealtime() - began;
            boolean again = t.heard("record_starting_again");
            boolean late = !came || again || ms > LATE_MS;
            if (late && old) oldLate++;
            if (late && !old) oursLate++;
            String line = (old ? "old" : "ours") + " " + (i / 2 + 1) + ": " + (came ? "first picture after " + ms + " ms" : "no picture in " + WAIT_S + " s")
                    + (again ? ", the take was started again" : "") + "; heard: " + t.rig.heard();
            Log.i(TAG, line);
            all.append('\n').append(line);
            SystemClock.sleep(2000);
            t.go(true, false);
            SystemClock.sleep(6000);
            t.back();
        }
        String sum = "late or missing first picture: ours " + oursLate + " of " + ROUNDS + ", old " + oldLate + " of " + ROUNDS + all;
        Log.i(TAG, sum);
        assertEquals(sum, 0, oursLate + oldLate);
    }
}
