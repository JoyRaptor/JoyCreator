package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.fadrec.encoding.ScreenFilm;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.util.List;

/**
 * CAP-soundhole: the thread that carries the sound stands still for fourteen seconds, as on a phone that is too busy, and the film
 * has a hole in its sound. Whoever filmed is told, once, by the end of the take at the latest. And what was said after the hole is
 * in the film, for Android's own reader too, at the moment it was said (CAP-soundafterhole): silence stands for the hole.
 * That reader loses the sound only behind a whole piece of the file without any, so the hole is longer than the longest piece.
 */
@RunWith(AndroidJUnit4.class)
public class SoundHoleTest extends SoundHoleTake {
    @Test public void cameraOld() throws Exception { held(true, true, 1); }

    @Test public void cameraOurs() throws Exception { held(true, false, 1); }

    @Test public void screenOld() throws Exception { held(false, true, 1); }

    @Test public void screenOurs() throws Exception { held(false, false, 1); }

    /** It still stands when Stop comes: the film's sound ends long before its pictures. */
    @Test public void cameraOldUntilStop() throws Exception { untilStop(true, true); }

    @Test public void cameraOursUntilStop() throws Exception { untilStop(true, false); }

    @Test public void screenOldUntilStop() throws Exception { untilStop(false, true); }

    @Test public void screenOursUntilStop() throws Exception { untilStop(false, false); }

    @Test public void quietOld() throws Exception { quiet(true); }

    @Test public void quietOurs() throws Exception { quiet(false); }

    /** The take goes on in a second file while the sound is missing: what is said after it has its true time there. */
    @Test public void cameraOldNextFile() throws Exception { nextFile(true, true); }

    @Test public void cameraOursNextFile() throws Exception { nextFile(true, false); }

    @Test public void screenOldNextFile() throws Exception { nextFile(false, true); }

    @Test public void screenOursNextFile() throws Exception { nextFile(false, false); }

    private void nextFile(boolean camera, boolean old) throws Exception {
        t.pieces(50);       // it may be split; how full the file is, the test says itself
        t.rig.recorder.want(old);
        Beeps beeps = new Beeps();
        com.fadcam.media.MicReader.feedForTest = beeps;
        t.go(camera, true);
        t.filming();
        SystemClock.sleep(2000);
        long before = beeps.in(200);
        SystemClock.sleep(1500);
        listensAlong(camera, old);
        assertTrue("the sound's thread was never held", t.until(20, began::get));
        SystemClock.sleep(4000);
        Object film = TakeTrouble.film(camera);
        if (!old) film = TakeTrouble.field(film, "film");
        Field most = film.getClass().getDeclaredField(old ? "maxFileSizeBytes" : "most");
        most.setAccessible(true);
        long had = most.getLong(film);
        most.setLong(film, 1);
        // One new file, not one at each picture: the limit goes back as soon as it is there. The old recorder's is empty until its first
        // piece is closed, so its own number is asked: a third file would hold one picture, and no file says how long that one stood.
        boolean[] down = {false};
        Object of = film;
        Field number = !camera && old ? film.getClass().getDeclaredField("segmentNumber") : null;
        if (number != null) number.setAccessible(true);
        assertTrue("no second file", t.until(20, () -> {
            if (!camera) t.rig.ins.getUiAutomation().performGlobalAction((down[0] = !down[0])
                    ? android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS : android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);
            for (long end = SystemClock.elapsedRealtime() + 1500; SystemClock.elapsedRealtime() < end; SystemClock.sleep(10)) {
                if (number != null ? number.getInt(of) > 1 : t.rig.fresh().size() > 1) return true;
            }
            return false;
        }));
        most.setLong(film, had);
        if (!camera) move();
        assertTrue("the sound came back before the second file began", !stood.get());
        assertTrue("the sound's thread stands for ever", t.until(40, stood::get));
        double apart = (beeps.in(2500) - before) / 1000.0;
        SystemClock.sleep(5000);
        if (!camera) move();
        t.go(camera, false);
        ended(camera);
        List<TakeTrouble.Piece> all = t.kept();
        Log.i(TAG, (camera ? "camera, " : "screen, ") + (old ? "old, next file: " : "ours, next file: ") + all + ", said " + t.rig.heard());
        assertTrue("the sound's encoder broke, so this shows nothing: " + all + ", said " + t.rig.heard(), !t.heard("sound_stopped"));
        inThem();
        double from = 0, between = 0;       // from the last picture of one file to the first of the next: no file says it
        List<Double> at = new java.util.ArrayList<>();
        for (TakeTrouble.Piece p : all) {       // the older first
            for (java.io.File f : t.rig.fresh()) {
                if (!f.getName().equals(p.name)) continue;
                for (double b : Beeps.in(f)) at.add(from + b);
            }
            from += p.pictureTo;
            if (p != all.get(all.size() - 1)) between += p.pictureHole;
        }
        TakeTrouble.Piece last = all.get(all.size() - 1);
        assertTrue("LOST or out of place: beeps at " + at + " of the take, and they were " + apart + " s apart; " + all, at.size() == 2 && at.get(1) - at.get(0) < apart + 0.3 && at.get(1) - at.get(0) > apart - 0.3 - between);
        assertTrue("LOST: the sound ends before the pictures: " + all, last.soundTo > last.pictureTo - 0.8);
        assertEquals("told that sound is missing: " + t.rig.heard() + "; " + all, 1, told());
    }

    private void untilStop(boolean camera, boolean old) throws Exception {
        t.rig.recorder.want(old);
        t.go(camera, true);
        t.filming();
        if (!camera) move();
        SystemClock.sleep(3000);
        holdMs = 15_000;
        listensAlong(camera, old);
        assertTrue("the sound's thread was never held", t.until(20, began::get));
        if (!camera) move();
        SystemClock.sleep(5000);
        if (!camera) move();
        // What Android would leave of it if it ended the app now, in the middle of the hole
        java.io.File as = new java.io.File(t.rig.app.getCacheDir(), "TEST_in_the_hole.mp4");
        as.delete();
        java.nio.file.Files.copy(t.rig.take().toPath(), as.toPath());
        TakeTrouble.Piece killed = TakeTrouble.read(as.getName(), as.length(), x -> x.setDataSource(as.getAbsolutePath()));
        as.delete();
        t.go(camera, false);
        ended(camera);
        assertTrue("the sound's thread stands for ever", t.until(30, stood::get));
        SystemClock.sleep(14_000);      // the old camera's recorder says it is over and waits up to ten seconds more for the sound
        assertTrue("the film is still being written", t.until(20, com.fadcam.media.FileLine::allWritten));
        List<TakeTrouble.Piece> all = t.kept();
        Log.i(TAG, (camera ? "camera, " : "screen, ") + (old ? "old, until Stop: " : "ours, until Stop: ") + all + "; a kill in the hole leaves " + killed + ", said " + t.rig.heard());
        assertEquals("films: " + all, 1, all.size());
        SoundInFile f = inThem().get(0);
        assertEquals("the sound's encoder broke, so this shows nothing: " + all, false, t.heard("sound_stopped"));
        assertTrue("LOST: the sound does not go to the last picture: " + f + "; " + all, f.hole < 0.5 && Math.abs(all.get(0).pictureTo - f.to) < 0.8 && Math.abs(all.get(0).soundTo - f.to) < 0.5);
        assertTrue("LOST by a kill in the hole: " + killed, killed.pictures > 0 && killed.soundTo > killed.pictureTo - 1.6 - killed.pictureHole);
        assertEquals("told that sound is missing: " + t.rig.heard() + "; " + all, 1, told());
    }

    /** The person rests, another app has the microphone, the sound is switched off: none of it is a phone that is too busy. */
    private void quiet(boolean old) throws Exception {
        t.rig.recorder.want(old);
        t.go(false, true);
        t.filming();
        SystemClock.sleep(3000);
        new com.fadcam.fadrec.MediaProjectionHelper(t.rig.app).pauseScreenRecording();
        SystemClock.sleep(5000);
        new com.fadcam.fadrec.MediaProjectionHelper(t.rig.app).resumeScreenRecording();
        SystemClock.sleep(3000);
        t.allow("RECORD_AUDIO", false);
        SystemClock.sleep(5000);
        t.allow("RECORD_AUDIO", true);
        SystemClock.sleep(3000);
        ScreenFilm film = (ScreenFilm) TakeTrouble.film(false);
        film.setAudioMuted(true);
        SystemClock.sleep(3000);
        film.setAudioMuted(false);
        SystemClock.sleep(3000);
        t.go(false, false);
        ended(false);
        List<TakeTrouble.Piece> all = t.kept();
        Log.i(TAG, "screen, " + (old ? "old, quiet: " : "ours, quiet: ") + all + ", said " + t.rig.heard());
        assertEquals("told of a hole that is none: " + t.rig.heard() + "; " + all, 0, told());
    }

}
