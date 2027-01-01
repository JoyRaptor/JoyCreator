package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.os.Debug;
import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.CameraType;
import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.media.FileLine;

import cc.joycreator.record.TakeTimes;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;
import java.util.Locale;

/**
 * CAP-oldsound: everyday takes with the recorder that was there before ours, nothing slowed down. {@link LongTakeTest},
 * {@link StopAtTheCutTest} and {@link TakenAwayTest} film with ours. The lines "TAKE" are written before anything is judged, so that
 * the app without the mend can be laid beside it.
 */
@RunWith(AndroidJUnit4.class)
public class OldSoundTakesTest {
    private static final String TAG = "OldSoundTakes";
    private TakeTrouble t;

    @Before public void ready() {
        t = new TakeTrouble();
        t.rig.recorder.want(true);
    }

    @After public void back() {
        FileLine.slowOpenForTest = 0;
        if (t != null) t.back();
    }

    @Test public void ordinary() throws Exception {
        long from = begin();
        SystemClock.sleep(20_000);
        one("ordinary", stop(from));
    }

    @Test public void pausedAndGoneOn() throws Exception {
        long from = begin();
        SystemClock.sleep(6000);
        ask(Constants.INTENT_ACTION_PAUSE_RECORDING);
        double first = (SystemClock.elapsedRealtime() - from) / 1000.0;
        SystemClock.sleep(5000);
        ask(Constants.INTENT_ACTION_RESUME_RECORDING);
        long again = SystemClock.elapsedRealtime();
        SystemClock.sleep(8000);
        one("paused and gone on", first + stop(again));
    }

    /** The other camera in the same take. */
    @Test public void flipped() throws Exception {
        CameraType was = t.rig.prefs.getCameraSelection();
        t.rig.prefs.sharedPreferences.edit().putString(Constants.PREF_CAMERA_SELECTION, CameraType.BACK.toString()).commit();
        try {
            long from = begin();
            SystemClock.sleep(6000);
            t.rig.app.startService(new Intent(t.rig.app, RecordingService.class).setAction(Constants.INTENT_ACTION_SWITCH_CAMERA)
                    .putExtra(Constants.INTENT_EXTRA_CAMERA_TYPE_SWITCH, CameraType.FRONT.toString()));
            SystemClock.sleep(10_000);
            assertTrue("LOST: the take ended with the other camera", t.rig.prefs.isRecordingInProgress());
            double filmed = stop(from);
            assertEquals("the other camera films", CameraType.FRONT, t.rig.prefs.getCameraSelection());
            one("flipped", filmed);
        } finally {
            t.rig.prefs.sharedPreferences.edit().putString(Constants.PREF_CAMERA_SELECTION, was.toString()).commit();
        }
    }

    /** What the watch over the storage does when the phone is nearly full. */
    @Test public void theStorageIsFull() throws Exception {
        long from = begin();
        SystemClock.sleep(10_000);
        double filmed = (SystemClock.elapsedRealtime() - from) / 1000.0;
        TakeTrouble.call(TakeTrouble.camera(), "stopForStorage", new Class<?>[]{int.class}, R.string.record_stopped_low_space);
        SystemClock.sleep(12_000);
        one("storage full", filmed);
        assertTrue("nobody was told: " + t.rig.heard(), t.heard("record_stopped_low_space"));
    }

    @Test public void manyFiles() throws Exception {
        LongTakeTest.many(t, true, 150, 2);
    }

    /** Stop five seconds after a file change, while the card still has not opened the next file. */
    @Test public void stopRightAfterAFileChange() throws Exception {
        t.pieces(3);
        long from = begin();
        FileLine.slowOpenForTest = 9000;
        Object film = TakeTrouble.film(true);
        assertTrue("the first file never got full", t.until(240, () -> (int) TakeTrouble.field(film, "segmentNumber") > 1));
        SystemClock.sleep(5000);
        double filmed = stop(from);
        SystemClock.sleep(9000);
        List<TakeTrouble.Piece> all = t.kept();
        say("stop after a file change", filmed, all);
        assertTrue("the file after the change is missing: " + all, all.size() >= 2);
        double sound = 0;
        for (TakeTrouble.Piece p : all) {
            sound += p.soundTo;
            assertTrue("a hole in the sound: " + p, p.soundHole < 0.3);
        }
        assertEquals("the sound of all files against the take", filmed, sound, 1.5);
    }

    /** Ten minutes: sound and picture end together, nothing piles up in memory. */
    @Test public void tenMinutes() throws Exception {
        long from = begin();
        long early = 0, most = 0;
        for (int m = 1; m <= 10; m++) {
            SystemClock.sleep(60_000);
            long kb = Debug.getPss();
            if (m == 2) early = kb;
            if (m > 2) most = Math.max(most, kb);
            Log.i(TAG, "MEMORY minute " + m + ": " + kb / 1024 + " MB");
        }
        double filmed = stop(from);
        one("ten minutes", filmed);
        assertTrue("memory grows: " + early / 1024 + " MB after two minutes, later " + most / 1024, most < early + 60 * 1024);
    }

    // ----

    private void one(String what, double filmed) throws Exception {
        List<TakeTrouble.Piece> all = t.kept();
        say(what, filmed, all);
        assertEquals(what + ": " + all, 1, all.size());
        TakeTrouble.Piece p = all.get(0);
        assertTrue(what + ": no picture in it: " + p, p.pictures > 0);
        assertTrue(what + ": sound and picture do not begin together: " + p, p.sounds > 0 && p.soundFrom < 0.3);
        assertTrue(what + ": a hole in the sound: " + p, p.soundHole < 0.5);
        assertTrue(what + ": of " + filmed + " s the sound ends at " + p.soundTo + ": " + p, p.soundTo > filmed - 1);
        assertTrue(what + ": the sound goes on after the picture: " + p, p.soundTo < p.pictureTo + 1.5);
    }

    private static void say(String what, double filmed, List<TakeTrouble.Piece> all) {
        for (TakeTrouble.Piece p : all) {
            Log.i(TAG, String.format(Locale.US, "TAKE | %s | filmed %.1f s | pictures %d to %.1f s, %.1f a second, longest wait %.1f s | sound %d to %.1f s, longest hole %.2f s",
                    what, filmed, p.pictures, p.pictureTo, p.pictureTo > 0 ? p.pictures / p.pictureTo : 0, p.pictureHole, p.sounds, p.soundTo, p.soundHole));
        }
    }

    /** From the first picture on: what lies before it is not in a film. */
    private long begin() throws Exception {
        t.go(true, true);
        assertTrue("the take never began", t.until(40, () -> t.rig.prefs.isRecordingInProgress()
                && t.rig.prefs.sharedPreferences.getLong(Constants.PREF_RECORDING_START_TIME, 0) > 0));
        long end = SystemClock.elapsedRealtime() + 20_000;
        while (TakeTimes.at("first picture drawn into the film") < 0) {
            assertTrue("no picture ever reached the encoder", SystemClock.elapsedRealtime() < end);
            SystemClock.sleep(20);
        }
        return SystemClock.elapsedRealtime();
    }

    private double stop(long from) {
        double filmed = (SystemClock.elapsedRealtime() - from) / 1000.0;
        t.go(true, false);
        SystemClock.sleep(12_000);
        return filmed;
    }

    private void ask(String what) {
        t.rig.app.startService(new Intent(t.rig.app, RecordingService.class).setAction(what));
    }
}
