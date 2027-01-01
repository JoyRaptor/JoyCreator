package com.fadcam.services;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Locale;

/** CAP-stillscreen: what a kill leaves of half a minute of a still screen. See {@link StillScreenTake}. */
@RunWith(AndroidJUnit4.class)
public class StillScreenKillTest extends StillScreenTake {
    /** With sound the pieces were two seconds long, and ten where no picture came. */
    private static final double MOST_GONE = 6;

    @Test public void oldWithSound() throws Exception { killed(true, true, false); }

    @Test public void oldWithoutSound() throws Exception { killed(true, false, false); }

    @Test public void oldMuted() throws Exception { killed(true, true, true); }

    @Test public void oursWithSound() throws Exception { killed(false, true, false); }

    @Test public void oursWithoutSound() throws Exception { killed(false, false, false); }

    @Test public void oursMuted() throws Exception { killed(false, true, true); }

    private void killed(boolean old, boolean sound, boolean muted) throws Exception {
        begin(old, sound, muted);
        SystemClock.sleep(30_000);
        double ran = filmed();
        long drawn = TakeTrouble.pictures(film);
        Kept k = asItStands();
        String what = (old ? "old" : "ours") + (sound ? muted ? " muted" : " with sound" : " without sound");
        Log.i(TAG, String.format(Locale.US, "%s: %.1f s filmed, %d pictures made; a kill now leaves %s", what, ran, drawn, k));

        // The same take goes on: whole pictures asked for, nothing moving.
        for (int i = 0; i < 5; i++) {
            ask(old);
            SystemClock.sleep(2000);
        }
        double later = filmed();
        Kept asked = asItStands();
        Log.i(TAG, String.format(Locale.US, "%s: asked five times in 10 s, %d pictures made; after %.1f s a kill leaves %s", what, TakeTrouble.pictures(film), later, asked));
        t.go(false, false);
        boolean ended = t.until(30, () -> !t.rig.prefs.isScreenRecordingInProgress());
        SystemClock.sleep(4000);
        Kept all = read(t.rig.take());
        Log.i(TAG, what + ": stopped as it should be, " + all);
        assertTrue("the take does not end", ended);
        assertFalse("another take than was meant: " + what + ", " + all, sound ? all.sounds == 0 : all.sounds > 0);
        // the emulator's encoder makes only the first by itself; each costs room
        if (sound) assertTrue("whole pictures are asked for though sound comes in: " + what + ", " + k, k.whole <= 2);
        assertTrue(String.format(Locale.US, "%s: of %.1f s of film a kill left %.1f s of picture", what, ran, k.to), k.to > ran - MOST_GONE);
    }
}
