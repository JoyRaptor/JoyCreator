package com.fadcam.services;

import static org.junit.Assert.assertTrue;

import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.opengl.EngineWait;

import cc.joycreator.record.TakeTimes;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Locale;

/**
 * For the log only: how much sound the old camera recorder keeps when pictures come slowly, the same file on today's app and on
 * CAP-shortlost. A film that the recorder deletes is measured too: the numbers are the recorder's own, from the first picture on.
 */
@RunWith(AndroidJUnit4.class)
public class SoundLengthTest {
    private static final String TAG = "SoundLength";
    private TakeTrouble t;

    @Before public void ready() { t = new TakeTrouble(); }

    @After public void back() {
        quick();
        if (t != null) t.back();
    }

    private static void quick() {
        EngineWait.picturesLateForTest = false;
        EngineWait.slowForTestMs = 0;
    }

    /** ShortTakeTest.byHandOld. */
    @Test public void aSecondByHand() throws Exception {
        for (int i = 1; i <= 6; i++) one("by hand, pictures held back", i, 200, true, 1000, 0);
    }

    /** ShortTakeTest.encoderWakesLateOld. */
    @Test public void encoderWakesLate() throws Exception {
        for (int i = 1; i <= 4; i++) one("encoder awake late", i, 1100, true, 2500, 6000);
    }

    /** Nothing held back, pictures 0.2 s slower each. */
    @Test public void slowSecond() throws Exception {
        for (int i = 1; i <= 6; i++) one("one second, only slow", i, 200, false, 1000, 0);
    }

    /** Nothing held back, a picture every 1.1 s. */
    @Test public void slowLong() throws Exception {
        for (int i = 1; i <= 4; i++) one("8.5 seconds, only slow", i, 1100, false, 8500, 0);
    }

    private void one(String what, int round, long slow, boolean late, long first, long then) throws Exception {
        t.rig.recorder.want(true);
        EngineWait.picturesLateForTest = late;
        EngineWait.slowForTestMs = slow;
        int before = t.rig.fresh().size();
        t.go(true, true);
        assertTrue("the take never began", t.until(40, () -> t.rig.prefs.isRecordingInProgress()
                && t.rig.prefs.sharedPreferences.getLong(Constants.PREF_RECORDING_START_TIME, 0) > 0));
        long end = SystemClock.elapsedRealtime() + 20_000;
        while (TakeTimes.at("first picture drawn into the film") < 0) {
            assertTrue("no picture ever reached the encoder", SystemClock.elapsedRealtime() < end);
            SystemClock.sleep(20);
        }
        long from = SystemClock.elapsedRealtime();
        double zero = TakeTimes.at("first picture drawn into the film") / 1000.0;
        Object film = TakeTrouble.film(true);
        SystemClock.sleep(first);
        if (then > 0) {
            quick();
            SystemClock.sleep(then);
        }
        double filmed = (SystemClock.elapsedRealtime() - from) / 1000.0;
        t.go(true, false);
        SystemClock.sleep(12_000);
        quick();
        long sounds = (long) TakeTrouble.field(film, "audioSamplesWritten");
        double to = sounds == 0 ? 0 : Math.max(0, (long) TakeTrouble.field(film, "lastAudioPts") / 1e6 - zero);
        Log.i(TAG, String.format(Locale.US, "%s | %d | filmed %.2f s | sound to %.2f s | pieces %d | film %s", what, round, filmed, to, sounds,
                t.rig.fresh().size() > before ? "kept" : "DELETED"));
    }
}