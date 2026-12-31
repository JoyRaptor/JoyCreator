package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.media.MicReader;
import com.fadcam.opengl.EngineWait;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.List;

/**
 * CAP-shortlost: a take so short, or an encoder so slow, that every picture comes out only while the take is being closed.
 * The old recorder wrote them, counted none, and the file was deleted unread. The film has to be there, open, begin at its
 * first picture and have its length.
 */
@RunWith(AndroidJUnit4.class)
public class ShortTakeTest {
    private static final String TAG = "ShortTakeTest";
    /** The film against what the app had counted: this near, in seconds. */
    private static final double NEAR = 1;
    private TakeTrouble t;

    @Before public void ready() {
        t = new TakeTrouble();
        EngineWait.picturesLateForTest = true;
    }

    @After public void back() {
        EngineWait.picturesLateForTest = false;
        if (t != null) t.back();
    }

    @Test public void byHandOld() throws Exception { byHand(true); }

    @Test public void byHandOurs() throws Exception { byHand(false); }

    @Test public void carriedOnOld() throws Exception { carriedOn(true); }

    @Test public void carriedOnOurs() throws Exception { carriedOn(false); }

    /** The person wants no sound. */
    @Test public void withoutSoundOld() throws Exception { withoutSound(true); }

    @Test public void withoutSoundOurs() throws Exception { withoutSound(false); }

    /** Sound was wanted and the microphone gives none: the file never begins until the end. */
    @Test public void soundNeverComesOld() throws Exception { soundNeverComes(true); }

    @Test public void soundNeverComesOurs() throws Exception { soundNeverComes(false); }

    /** Nothing slowed down: five takes of a second or two, five films. */
    @Test public void fiveQuickTakesOld() throws Exception { fiveQuickTakes(true); }

    @Test public void fiveQuickTakesOurs() throws Exception { fiveQuickTakes(false); }

    private void byHand(boolean old) throws Exception {
        t.rig.recorder.want(old);
        double counted = take(1000);
        TakeTrouble.Piece p = film("by hand", counted);
        assertTrue("sound and picture do not begin together: " + p, p.sounds > 0 && p.soundFrom < 0.5);
    }

    private void carriedOn(boolean old) throws Exception {
        t.rig.recorder.want(old);
        begin();
        tell(Constants.INTENT_ACTION_PAUSE_RECORDING);
        SystemClock.sleep(3000);
        tell(Constants.INTENT_ACTION_RESUME_RECORDING);
        SystemClock.sleep(2500);
        tell(Constants.INTENT_ACTION_PAUSE_RECORDING);
        SystemClock.sleep(1500);
        double counted = counted();
        t.go(true, false);
        SystemClock.sleep(12_000);
        film("carried on", counted);
    }

    private void withoutSound(boolean old) throws Exception {
        t.rig.recorder.want(old);
        t.rig.sound(false);
        TakeTrouble.Piece p = film("without sound", take(1000));
        assertEquals("a sound track nobody asked for: " + p, 0, p.sounds);
    }

    private void soundNeverComes(boolean old) throws Exception {
        t.rig.recorder.want(old);
        MicReader.forTest = MicReader.DEAD;
        film("no sound comes", take(1000));
    }

    private void fiveQuickTakes(boolean old) throws Exception {
        EngineWait.picturesLateForTest = false;
        t.rig.recorder.want(old);
        for (int i = 0; i < 5; i++) take(i % 2 == 0 ? 1000 : 2000);
        List<TakeTrouble.Piece> all = t.kept();
        assertEquals("five takes, five films: " + all, 5, all.size());
        for (TakeTrouble.Piece p : all) assertTrue("no picture in " + p, p.pictures > 0);
    }

    /** Record, so long, Stop, and time to close it. What the app had counted at Stop, in seconds. */
    private double take(long ms) throws Exception {
        begin();
        SystemClock.sleep(ms);
        double counted = counted();
        t.go(true, false);
        SystemClock.sleep(12_000);
        return counted;
    }

    private void begin() throws Exception {
        t.go(true, true);
        assertTrue("the take never began", t.until(40, () -> t.rig.prefs.isRecordingInProgress() && began() > 0));
    }

    private long began() { return t.rig.prefs.sharedPreferences.getLong(Constants.PREF_RECORDING_START_TIME, 0); }

    private double counted() {
        long now = SystemClock.elapsedRealtime();
        long pausedAt = t.rig.prefs.sharedPreferences.getLong(Constants.PREF_RECORDING_PAUSE_STARTED_AT, 0);
        long rested = t.rig.prefs.sharedPreferences.getLong(Constants.PREF_RECORDING_ACCUMULATED_PAUSED_DURATION, 0);
        return ((pausedAt > 0 ? pausedAt : now) - began() - rested) / 1000.0;
    }

    private void tell(String action) {
        t.rig.app.startService(new Intent(t.rig.app, RecordingService.class).setAction(action));
    }

    private TakeTrouble.Piece film(String what, double counted) throws Exception {
        List<TakeTrouble.Piece> all = t.kept();
        Log.i(TAG, what + ": counted " + counted + " s, kept " + all);
        assertEquals(what + ": the app filmed " + counted + " s and kept " + all, 1, all.size());
        TakeTrouble.Piece p = all.get(0);
        assertTrue(what + ": no picture in it: " + p, p.pictures > 0);
        assertEquals(what + ": it does not begin with its first picture: " + p, 0, p.pictureFrom, 0.01);
        assertTrue(what + ": " + counted + " s were counted: " + p, Math.abs(p.length() - counted) <= NEAR);
        inOrder(t.rig.take());
        return p;
    }

    /** Each picture and each sound comes after the one before it. */
    private static void inOrder(File f) throws Exception {
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(f.getAbsolutePath());
            for (int i = 0; i < x.getTrackCount(); i++) {
                x.selectTrack(i);
                long last = -1;
                do {
                    long at = x.getSampleTime();
                    if (at < 0) break;
                    assertTrue(x.getTrackFormat(i).getString(MediaFormat.KEY_MIME) + " goes back from " + last + " to " + at, at > last);
                    last = at;
                } while (x.advance());
                x.unselectTrack(i);
                x.seekTo(0, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            }
        } finally {
            x.release();
        }
    }
}
