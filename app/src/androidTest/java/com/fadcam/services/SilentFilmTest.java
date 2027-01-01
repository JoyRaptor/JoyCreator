package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.NotificationManager;
import android.os.Build;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.media.FragmentFileWriter;
import com.fadcam.media.RecorderSays;
import com.fadcam.media.SoundFeed;
import com.fadcam.opengl.EngineWait;
import com.fadcam.ui.livestrip.LiveStrip;

import cc.joycreator.record.TakeTimes;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Collection;
import java.util.Collections;
import java.util.List;

/**
 * CAP-oldsound: a film in which no sound is at all, though sound was wanted (two such films were found on the emulator). First that the
 * mend keeps it from happening; then that the person is told where it happens all the same, after "saved", once, and never for nothing.
 * The old recorder. It asks for the words by their name, so that it can be built with the app that has no such words.
 */
@RunWith(AndroidJUnit4.class)
public class SilentFilmTest {
    private static final String TAG = "SilentFilm";
    private TakeTrouble t;
    private int silent;

    @Before public void ready() {
        t = new TakeTrouble();
        t.rig.recorder.want(true);
        if (Build.VERSION.SDK_INT >= 33 && t.rig.emulator) t.rig.shell("pm grant " + t.rig.app.getPackageName() + " android.permission.POST_NOTIFICATIONS");
        silent = t.rig.app.getResources().getIdentifier("film_has_no_sound", "string", t.rig.app.getPackageName());
        normal();
    }

    @After public void back() {
        normal();
        if (t != null) t.back();
    }

    private static void normal() {
        EngineWait.slowForTestMs = 0;
        SoundFeed.busyForTest = false;
        FragmentFileWriter.fullAfterForTest = -1;
    }

    /** The drawing stands three seconds for every picture from the first one on, so the sound encoder is full before there is a picture. */
    @Test public void stuckBeforeTheFirstPicture() throws Exception {
        EngineWait.slowForTestMs = 3000;
        double filmed = take(2500);
        TakeTrouble.Piece p = one("stuck before the first picture", filmed);
        assertTrue("LOST: the film has no sound at all: " + p, p.sounds > 0);
        assertTrue("LOST: of " + filmed + " s the sound ends at " + p.soundTo + ": " + p, p.soundTo > filmed - 1);
        assertEquals("told that there is no sound", 0, told());
    }

    /** The sound encoder takes nothing for the whole take. Gaps are told while it films; at the end it is the one sentence, and that one stays. */
    @Test public void noSoundComesAtAll() throws Exception {
        SoundFeed.busyForTest = true;
        begin();
        long from = drawn();
        SystemClock.sleep(6000);
        assertTrue("nobody heard of gaps, so this does not show that the sentence takes their place: " + t.rig.heard(), t.heard("sound_has_gaps"));
        assertTrue("there is no notice of them", notice(R.string.sound_has_gaps));
        double filmed = (SystemClock.elapsedRealtime() - from) / 1000.0;
        t.go(true, false);
        Integer closing = null;
        long end = SystemClock.elapsedRealtime() + 20_000;
        while (closing == null && SystemClock.elapsedRealtime() < end) {
            if (told() > 0) closing = ((Collection<?>) TakeTrouble.field(LiveStrip.JOBS, "closing")).size();
            SystemClock.sleep(10);
        }
        SystemClock.sleep(5000);
        TakeTrouble.Piece p = one("no sound comes at all", filmed);
        assertEquals("there is sound, so this shows nothing: " + p, 0, p.sounds);
        assertTrue("the app has no such words", silent != 0);
        assertEquals("told that there is no sound", 1, told());
        assertEquals("told before the film was called saved", Integer.valueOf(0), closing);
        assertTrue("its notice is not there", notice(silent));
        assertTrue("the notice of gaps is still there beside it", !notice(R.string.sound_has_gaps));
    }

    /** The person wants no sound. */
    @Test public void soundSwitchedOff() throws Exception {
        t.rig.sound(false);
        TakeTrouble.Piece p = one("sound switched off", take(3000));
        assertEquals("a sound nobody asked for: " + p, 0, p.sounds);
        assertEquals("told that there is no sound", 0, told());
    }

    /** Android gives the app silence for the whole take, as when the phone's switch for the microphone is off: that silence is in the film. */
    @Test public void mutedFromStartToEnd() throws Exception {
        t.allow("RECORD_AUDIO", false);
        TakeTrouble.Piece p = one("muted", take(5000));
        assertTrue("its silence is not written: " + p, p.sounds > 0);
        assertEquals("told that there is no sound", 0, told());
    }

    /** Two files: in the first there is no sound, in the second there is. The take has sound. */
    @Test public void soundOnlyInTheSecondFile() throws Exception {
        t.pieces(100);
        EngineWait.slowForTestMs = 2500;
        begin();
        Object film = TakeTrouble.film(true);
        assertTrue("the sound never began", t.until(20, () -> (long) TakeTrouble.field(film, "soundsOut") > 0));
        SoundFeed.busyForTest = true;
        long from = drawn();
        EngineWait.slowForTestMs = 0;
        SystemClock.sleep(5000);
        most(film, 1000);
        assertTrue("the next file never came", t.until(40, () -> (int) TakeTrouble.field(film, "segmentNumber") > 1));
        most(film, 100L << 20);
        SoundFeed.busyForTest = false;
        SystemClock.sleep(5000);
        double filmed = stop(from);
        List<TakeTrouble.Piece> all = t.kept();
        Log.i(TAG, "FILM | sound only in the second file | filmed " + filmed + " s | " + all + " | heard " + t.rig.heard());
        assertEquals("the files: " + all, 2, all.size());
        assertEquals("there is sound in the first one, so this shows nothing: " + all, 0, all.get(0).sounds);
        assertTrue("no sound in the second: " + all, all.get(1).sounds > 0);
        assertEquals("told that there is no sound", 0, told());
    }

    /** A film without sound that is not kept either: one thing at a time. */
    @Test public void notKeptEither() throws Exception {
        SoundFeed.busyForTest = true;       // without sound the file begins only as the take ends
        begin();
        long from = drawn();
        SystemClock.sleep(2000);
        FragmentFileWriter.fullAfterForTest = 1;
        stop(from);
        Log.i(TAG, "FILM | not kept either | " + t.kept() + " | heard " + t.rig.heard());
        assertTrue("nobody was told that nothing is kept: " + t.rig.heard(), t.heard("record_stopped_nothing_kept"));
        assertEquals("told that there is no sound, of a film that is not there", 0, told());
    }

    // ----

    private int told() { return silent == 0 ? 0 : Collections.frequency(RecorderSays.saidForTest, silent); }

    private boolean notice(int words) {
        for (StatusBarNotification n : t.rig.app.getSystemService(NotificationManager.class).getActiveNotifications()) {
            if (n.getId() == words && "recorder_says".equals(n.getTag())) return true;
        }
        return false;
    }

    private TakeTrouble.Piece one(String what, double filmed) throws Exception {
        List<TakeTrouble.Piece> all = t.kept();
        Log.i(TAG, "FILM | " + what + " | filmed " + filmed + " s | " + all + " | heard " + t.rig.heard());
        assertEquals(what + ": " + all, 1, all.size());
        assertTrue(what + ": no picture in it: " + all, all.get(0).pictures > 0);
        return all.get(0);
    }

    private double take(long ms) throws Exception {
        begin();
        long from = drawn();
        SystemClock.sleep(ms);
        return stop(from);
    }

    private double stop(long from) {
        double filmed = (SystemClock.elapsedRealtime() - from) / 1000.0;
        t.go(true, false);
        SystemClock.sleep(12_000);
        return filmed;
    }

    private void begin() throws Exception {
        t.go(true, true);
        assertTrue("the take never began", t.until(40, () -> t.rig.prefs.isRecordingInProgress()
                && t.rig.prefs.sharedPreferences.getLong(Constants.PREF_RECORDING_START_TIME, 0) > 0));
    }

    /** From the first picture on: what lies before it is not in a film. */
    private static long drawn() {
        long end = SystemClock.elapsedRealtime() + 20_000;
        while (TakeTimes.at("first picture drawn into the film") < 0) {
            assertTrue("no picture ever reached the encoder", SystemClock.elapsedRealtime() < end);
            SystemClock.sleep(20);
        }
        return SystemClock.elapsedRealtime();
    }

    private static void most(Object film, long bytes) throws Exception {
        java.lang.reflect.Field f = film.getClass().getDeclaredField("maxFileSizeBytes");
        f.setAccessible(true);
        f.setLong(film, bytes);
    }
}
