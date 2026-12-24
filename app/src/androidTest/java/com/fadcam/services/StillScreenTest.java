package com.fadcam.services;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.file.Files;

/**
 * AUD-rec: a film of a screen on which hardly anything moves, read by Android's own reader. It adds up how long each sample
 * lasts and never looks at where a piece of the film says it begins, so with one guessed length in every piece the pictures
 * ended long before the sound (a take of 47 s: at 28.8 s).
 */
@RunWith(AndroidJUnit4.class)
public final class StillScreenTest {
    private TakeRig rig;

    @Before public void ready() { rig = new TakeRig(); }

    @After public void back() { if (rig != null) rig.back(); }

    @Test public void picturesAndSoundEndTogether() throws Exception {
        rig.screen(true);
        long until = SystemClock.elapsedRealtime() + 30_000;
        while (rig.take() == null && SystemClock.elapsedRealtime() < until) SystemClock.sleep(100);
        assertNotNull("nothing is filmed", rig.take());
        long from = SystemClock.elapsedRealtime();
        SystemClock.sleep(40_000);
        // what would be left if the app were gone this moment
        File cut = new File(rig.app.getCacheDir(), "still-cut.mp4");
        double[] left;
        double ran;
        try {
            Files.copy(rig.take().toPath(), cut.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            ran = (SystemClock.elapsedRealtime() - from) / 1000.0;
            left = TakeRig.track(cut, "video/");
        } finally {
            Files.deleteIfExists(cut.toPath());
        }
        rig.screen(false);
        SystemClock.sleep(12_000);
        File f = rig.take();
        double[] film = TakeRig.track(f, "video/"), sound = TakeRig.track(f, "audio/");
        String said = film[0] + " pictures to " + film[1] + " s, " + sound[0] + " sounds to " + sound[1] + " s; cut off after " + ran + " s: pictures to " + left[1] + " s";
        Log.i("StillScreen", said);
        assertTrue("the film is there to the end: " + said, sound[1] > 30);
        assertTrue("pictures and sound end together: " + said, Math.abs(film[1] - sound[1]) < 1.5);
        assertTrue("cut off, all but the last few seconds is there: " + said, ran - left[1] < 8);
    }
}
