package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

/** The cases of {@link SoundHoleTest} with the webcam's own film beside the screen's (CAP-soundafterhole). */
@RunWith(AndroidJUnit4.class)
public class SoundHoleWebcamTest extends SoundHoleTake {
    /** The screen's film and the webcam's own: both have the hole, and it is one trouble. */
    @Test public void withWebcamOld() throws Exception { webcam(); held(false, true, 2); }

    @Test public void withWebcamOurs() throws Exception { webcam(); held(false, false, 2); }

    /** An ordinary take with the webcam's own film: both have all of it, to the moment of Stop, whichever is closed first. */
    @Test public void webcamWholeOld() throws Exception { webcamWhole(true); }

    @Test public void webcamWholeOurs() throws Exception { webcamWhole(false); }

    private void webcamWhole(boolean old) throws Exception {
        webcam();
        t.rig.recorder.want(old);
        Beeps beeps = new Beeps();
        com.fadcam.media.MicReader.feedForTest = beeps;
        t.go(false, true);
        t.filming();
        assertTrue("not two films", t.until(20, () -> t.rig.fresh().size() == 2));
        SystemClock.sleep(2000);
        long first = beeps.in(200);
        SystemClock.sleep(8000);
        long last = beeps.in(1500);
        move();
        double after = (SystemClock.elapsedRealtime() - last) / 1000.0;
        long stop = SystemClock.elapsedRealtime();
        t.go(false, false);
        while (SystemClock.elapsedRealtime() - stop < 60_000 && (t.rig.prefs.isScreenRecordingInProgress() || !com.fadcam.media.FileLine.allWritten())) SystemClock.sleep(20);
        Log.i(TAG, (old ? "old" : "ours") + ", with the webcam: both films were closed " + (SystemClock.elapsedRealtime() - stop) + " ms after Stop");
        ended(false);
        assertTrue("the films are still being written", t.until(20, com.fadcam.media.FileLine::allWritten));
        List<TakeTrouble.Piece> all = t.kept();
        Log.i(TAG, (old ? "old" : "ours") + ", ordinary, Stop " + after + " s after the last beep: " + all + ", said " + t.rig.heard());
        assertEquals("films: " + all, 2, all.size());
        assertTrue("the sound's encoder broke, so this shows nothing: " + all + ", said " + t.rig.heard(), !t.heard("sound_stopped") && !t.heard("webcam_sound_stopped"));
        StringBuilder wrong = new StringBuilder();
        for (java.io.File f : t.rig.fresh()) {
            List<Double> at = Beeps.in(f);
            for (TakeTrouble.Piece p : all) {
                if (!p.name.equals(f.getName())) continue;
                if (at.size() != 2 || Math.abs(at.get(1) - at.get(0) - (last - first) / 1000.0) > 0.2) wrong.append("beeps at ").append(at).append(" in ").append(p).append("; ");
                else if (p.soundTo < at.get(1) + after - 0.5 || p.pictureTo < at.get(1) + after - 0.8) wrong.append("ends before Stop, last beep at ").append(at.get(1)).append(": ").append(p).append("; ");
            }
        }
        assertEquals("LOST, with Stop " + after + " s after the last beep", "", wrong.toString());
        assertEquals("told of sound that is not missing: " + t.rig.heard(), 0, told());
    }
}
