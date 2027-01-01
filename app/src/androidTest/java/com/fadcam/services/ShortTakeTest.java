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
import com.fadcam.media.FilmParts;
import com.fadcam.media.MicReader;
import com.fadcam.opengl.EngineWait;

import cc.joycreator.record.TakeTimes;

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
    /** The film against the time it filmed: this near, in seconds. */
    private static final double NEAR = 1;
    /**
     * Between two pictures where they wait for longer than a second. An encoder nobody empties is full after four, and then
     * the old recorder's drawing thread stands still, and the sound with it; the app itself empties it after every picture.
     */
    private static final long FEW = 800;
    private TakeTrouble t;

    @Before public void ready() {
        t = new TakeTrouble();
        EngineWait.picturesLateForTest = true;
        EngineWait.slowForTestMs = 200;         // few pictures: an encoder nobody empties takes only so many
    }

    @After public void back() {
        EngineWait.picturesLateForTest = false;
        EngineWait.slowForTestMs = 0;
        if (t != null) t.back();
    }

    @Test public void byHandOld() throws Exception { byHand(true); }

    @Test public void carriedOnOld() throws Exception { carriedOn(true); }

    /** The person wants no sound. */
    @Test public void withoutSoundOld() throws Exception { withoutSound(true); }

    /** Sound was wanted and the microphone gives none: the file never begins until the end. */
    @Test public void soundNeverComesOld() throws Exception { soundNeverComes(true); }

    /** Nothing slowed down: five takes of a second or two, five films. */
    @Test public void fiveQuickTakesOld() throws Exception { fiveQuickTakes(true); }

    /** The camera's first picture reaches the film late, while the microphone already hears: 2.5 s, as at a carry-on. */
    @Test public void firstPictureLateOld() throws Exception { firstPictureLate(true); }

    /** The encoder gives nothing for 2.5 s with two pictures waiting in it, and then works as always. */
    @Test public void encoderWakesLateOld() throws Exception { encoderWakesLate(true); }

    /** CAP-oldsound: a picture only every 1.1 s, and nothing else is wrong. The sound goes on beside it all the same. */
    @Test public void slowPicturesOld() throws Exception {
        t.rig.recorder.want(true);
        EngineWait.picturesLateForTest = false;
        EngineWait.slowForTestMs = 1100;
        double filmed = take(8500);
        List<TakeTrouble.Piece> all = t.kept();
        Log.i(TAG, "slow pictures: filmed " + filmed + " s, kept " + all);
        assertEquals("the app filmed " + filmed + " s and kept " + all, 1, all.size());
        goesOnLikeAnyOther("slow pictures", all.get(0));
        toTheStop("slow pictures", filmed, all.get(0));
        inOrder(t.rig.take());
    }

    /** CAP-oldsound: the drawing stands for the last three seconds before Stop. What is said in them is in the film. */
    @Test public void standsAtTheStopOld() throws Exception {
        t.rig.recorder.want(true);
        EngineWait.picturesLateForTest = false;
        EngineWait.slowForTestMs = 0;
        begin();
        long from = drawn();
        SystemClock.sleep(5000);
        EngineWait.slowForTestMs = 3500;
        SystemClock.sleep(3000);
        double filmed = stop(from);
        List<TakeTrouble.Piece> all = t.kept();
        Log.i(TAG, "stands at the Stop: filmed " + filmed + " s, kept " + all);
        assertEquals("the app filmed " + filmed + " s and kept " + all, 1, all.size());
        TakeTrouble.Piece p = all.get(0);
        assertTrue("the drawing did not stand, so this shows nothing: " + p, p.pictureTo < filmed - 1.5);
        assertTrue("a hole in the sound: " + p, p.soundHole < 0.3);
        toTheStop("stands at the Stop", filmed, p);
        inOrder(t.rig.take());
    }

    /**
     * CAP-oldsound: the file is full while the drawing stands four seconds for every picture, so the cut comes with seconds of sound
     * waiting. None of it goes missing or is there twice, and the next file begins with a whole picture.
     */
    @Test public void fileChangeWithSoundWaitingOld() throws Exception {
        t.rig.recorder.want(true);
        EngineWait.picturesLateForTest = false;
        EngineWait.slowForTestMs = 0;
        t.pieces(100);
        begin();
        long from = drawn();
        SystemClock.sleep(5000);
        Object film = TakeTrouble.film(true);
        Object zero = TakeTrouble.field(TakeTrouble.field(film, "mediaMuxer"), "zero");      // the first file's own
        EngineWait.slowForTestMs = 4000;
        SystemClock.sleep(1000);
        full(film, 1000);
        assertTrue("the next file never came", t.until(40, () -> {      // its number comes before the file itself
            Object muxer = TakeTrouble.field(film, "mediaMuxer");
            return muxer != null && TakeTrouble.field(muxer, "zero") != zero;
        }));
        full(film, 100L << 20);
        Object zeroOfNext = TakeTrouble.field(TakeTrouble.field(film, "mediaMuxer"), "zero");
        EngineWait.slowForTestMs = 0;
        SystemClock.sleep(5000);
        double filmed = stop(from);
        List<TakeTrouble.Piece> all = t.kept();
        long out = (long) TakeTrouble.field(film, "soundsOut"), written = (long) TakeTrouble.field(film, "audioSamplesWritten"), dropped = (long) TakeTrouble.field(film, "soundsDropped");
        Log.i(TAG, "file change: filmed " + filmed + " s, sound out " + out + ", written " + written + ", dropped " + dropped + ", kept " + all);
        assertEquals("the files: " + all, 2, all.size());
        assertEquals("sound went missing: dropped " + dropped, out, written);
        everyPieceByItsTime(film, zero, zeroOfNext, written);
        assertEquals("the sound of both files against the take: " + all, filmed, all.get(0).soundTo + all.get(1).soundTo, 1);
        for (TakeTrouble.Piece p : all) assertTrue("a hole in the sound: " + p, p.soundHole < 0.3);
        TakeTrouble.Piece next = all.get(1);
        assertTrue("the next file does not begin with picture and sound: " + next, next.pictureFrom < 0.3 && next.soundFrom < 0.3);
        for (File f : t.rig.fresh()) {
            inOrder(f);
            assertEquals("sound stands before the first picture in " + f.getName(), 0, FilmParts.of(f).picturelessFirst);
            assertTrue("the first picture is no whole one in " + f.getName(), beginsWhole(f));
        }
    }

    /**
     * Every piece of sound in the two files, at its own time in the take. Android's reader lets a file's sound begin at 0, so the time
     * of a file's last piece is the one the app gave it ({@link com.fadcam.media.TakeZero}), and the others stand before it as the file
     * says. They follow each other piece by piece across the file change, to the last one written. What is not there lies before the
     * take's first picture, all of it; the encoder's run-up lies there too, whose pieces all have the time 0.
     */
    private void everyPieceByItsTime(Object film, Object zero, Object zeroOfNext, long written) throws Exception {
        double piece = 1024e6 / (int) TakeTrouble.field(film, "audioSampleRate");
        long firstPicture = (long) TakeTrouble.field(zero, "firstPicture"), lastWritten = (long) TakeTrouble.field(film, "lastAudioPts");
        long runUp = Math.round((long) TakeTrouble.field(film, "soundRunUpUs") / piece);
        assertEquals("the first file begins at the take's first picture", firstPicture, (long) TakeTrouble.field(zero, "zero"));
        List<File> files = new java.util.ArrayList<>(t.rig.fresh());
        files.sort(java.util.Comparator.comparingLong(File::lastModified));
        Object[] zeros = {zero, zeroOfNext};
        List<Long> at = new java.util.ArrayList<>();
        int inFirst = 0;
        for (int i = 0; i < 2; i++) {
            List<Long> times = soundTimes(files.get(i));
            long last = (long) TakeTrouble.field(zeros[i], "zero") + (long) TakeTrouble.field(zeros[i], "lastSound");
            for (long us : times) at.add(last - times.get(times.size() - 1) + us);
            if (i == 0) inFirst = times.size();
        }
        long early = Math.round(at.get(0) / piece);
        Log.i(TAG, "pieces of sound: written " + written + " = in the files " + inFirst + " + " + (at.size() - inFirst) + ", before the first picture " + early
                + ", run-up " + runUp + " | first picture " + firstPicture + " us, first kept " + at.get(0) + ", across the file change "
                + (at.get(inFirst) - at.get(inFirst - 1)) + " us, last kept " + at.get(at.size() - 1) + ", last written " + lastWritten);
        for (int i = 1; i < at.size(); i++) {
            assertEquals("piece " + i + " of " + at.size() + " does not follow the one before it", piece, at.get(i) - at.get(i - 1), piece * 0.1);
        }
        assertTrue("a piece from after the first picture is missing: the first kept is " + (at.get(0) - firstPicture) + " us after it",
                at.get(0) >= firstPicture - 1000 && at.get(0) - firstPicture < piece + 1000);
        assertEquals("the last piece", lastWritten, at.get(at.size() - 1), 100);
        assertEquals("pieces left out that do not lie before the first picture, or some there twice", written, at.size() + early + runUp);
    }

    private static List<Long> soundTimes(File f) throws Exception {
        List<Long> out = new java.util.ArrayList<>();
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(f.getAbsolutePath());
            for (int i = 0; i < x.getTrackCount(); i++) {
                if (!x.getTrackFormat(i).getString(MediaFormat.KEY_MIME).startsWith("audio/")) continue;
                x.selectTrack(i);
                for (long us; (us = x.getSampleTime()) >= 0; x.advance()) out.add(us);
                break;
            }
        } finally {
            x.release();
        }
        return out;
    }

    private static boolean beginsWhole(File f) throws Exception {
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(f.getAbsolutePath());
            for (int i = 0; i < x.getTrackCount(); i++) {
                if (!x.getTrackFormat(i).getString(MediaFormat.KEY_MIME).startsWith("video/")) continue;
                x.selectTrack(i);
                return (x.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0;
            }
            return false;
        } finally {
            x.release();
        }
    }

    private static void full(Object film, long bytes) throws Exception {
        java.lang.reflect.Field f = film.getClass().getDeclaredField("maxFileSizeBytes");
        f.setAccessible(true);
        f.setLong(film, bytes);
    }

    /** The sound goes as far as the person filmed, whether pictures came or not. */
    private static void toTheStop(String what, double filmed, TakeTrouble.Piece p) {
        assertTrue(what + ": of " + filmed + " s the sound ends at " + p.soundTo + ": " + p, p.soundTo > filmed - 1);
    }

    /** Not one picture ever comes: the end does not wait for anything, and the empty file goes. */
    @Test public void noPictureEndsInTimeOld() throws Exception { noPictureEndsInTime(true); }

    /** Our camera recorder as it is today: what it counted no picture in goes, with seconds of sound in the file. */
    @Test public void noPictureEndsInTimeOurs() throws Exception { noPictureEndsInTime(false); }

    /** The old recorder: no piece of sound goes missing between its encoder and the file, in a short take and a long one. */
    @Test public void everySoundIsWrittenOrNamed() throws Exception {
        EngineWait.picturesLateForTest = false;
        EngineWait.slowForTestMs = 0;
        t.rig.recorder.want(true);
        for (int s : new int[]{1, 30}) {
            begin();
            long from = drawn();
            SystemClock.sleep(s * 1000L);
            Object film = TakeTrouble.film(true);
            stop(from);
            long out = (long) TakeTrouble.field(film, "soundsOut"), written = (long) TakeTrouble.field(film, "audioSamplesWritten"),
                    dropped = (long) TakeTrouble.field(film, "soundsDropped");
            Log.i(TAG, s + " s: sound out " + out + ", written " + written + ", dropped " + dropped);
            assertTrue("no sound at all", out > 0);
            assertEquals("sound is missing in a take of " + s + " s", out, written + dropped);
        }
        t.kept();       // for the log: how long the sound is beside the picture
    }

    private void byHand(boolean old) throws Exception {
        t.rig.recorder.want(old);
        double filmed = take(1000);
        TakeTrouble.Piece p = film("by hand", filmed);
        assertTrue("sound and picture do not begin together: " + p, p.sounds > 0 && p.soundFrom < 0.3);
        assertTrue("of " + filmed + " s there is less picture: " + p, p.pictureTo > filmed - 0.7);
        assertTrue("of " + filmed + " s there is less sound: " + p, p.soundTo > filmed - 0.7);
    }

    private void firstPictureLate(boolean old) throws Exception {
        t.rig.recorder.want(old);
        EngineWait.picturesLateForTest = false;
        EngineWait.slowForTestMs = 2500;
        begin();
        assertTrue("the camera gives no picture", t.until(20, () -> TakeTimes.at("first picture from the camera") >= 0));
        SystemClock.sleep(500);
        EngineWait.slowForTestMs = 0;           // the first one is on its way by now; those after it are not held up
        long from = drawn();
        SystemClock.sleep(6000);
        goesOnLikeAnyOther("the first picture late", stop(from));
    }

    private void encoderWakesLate(boolean old) throws Exception {
        t.rig.recorder.want(old);
        EngineWait.slowForTestMs = 1600;        // at 0 and 1.6 s: with three in it the next one found the encoder full and stood four seconds
        begin();
        long from = drawn();
        SystemClock.sleep(2500);
        EngineWait.picturesLateForTest = false;
        EngineWait.slowForTestMs = 0;
        SystemClock.sleep(6000);
        goesOnLikeAnyOther("the encoder awake late", stop(from));
    }

    private void goesOnLikeAnyOther(String what, double filmed) throws Exception {
        goesOnLikeAnyOther(what, film(what, filmed));
    }

    private static void goesOnLikeAnyOther(String what, TakeTrouble.Piece p) {
        assertTrue(what + ": sound and picture do not begin together: " + p, p.sounds > 0 && p.soundFrom < 0.3);
        assertTrue("a hole in the sound: " + p, p.soundHole < 0.3);
        assertTrue("the sound ends before the picture: " + p, p.soundTo > p.pictureTo - 1);
    }

    private void noPictureEndsInTime(boolean old) throws Exception {
        t.rig.recorder.want(old);
        com.fadcam.media.FilmWatch.filmlessForTest.set(1);
        begin();
        SystemClock.sleep(3000);
        long stopped = SystemClock.elapsedRealtime();
        t.go(true, false);
        boolean gone = t.until(20, () -> t.rig.fresh().isEmpty());
        long ms = SystemClock.elapsedRealtime() - stopped;
        Log.i(TAG, "no picture: over after " + ms + " ms, file gone " + gone);
        assertTrue("a file with nothing in it stays", gone);
        assertTrue("it took " + ms + " ms to end", ms < 8000);
    }

    private void carriedOn(boolean old) throws Exception {
        t.rig.recorder.want(old);
        EngineWait.slowForTestMs = FEW;
        begin();
        tell(Constants.INTENT_ACTION_PAUSE_RECORDING);
        SystemClock.sleep(3000);
        tell(Constants.INTENT_ACTION_RESUME_RECORDING);
        long from = drawn();
        SystemClock.sleep(2000);
        double filmed = (SystemClock.elapsedRealtime() - from) / 1000.0;
        tell(Constants.INTENT_ACTION_PAUSE_RECORDING);
        SystemClock.sleep(1500);
        stop(from);
        TakeTrouble.Piece p = film("carried on", filmed);
        // Said, not claimed: where pictures come slowly the old recorder loses sound. Its check comes with that mend.
        Log.i(TAG, String.format(java.util.Locale.US, "sound %.1f of %.1f s: CAP-oldsound", p.soundTo - p.soundFrom, filmed));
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
        EngineWait.slowForTestMs = 0;
        t.rig.recorder.want(old);
        for (int i = 0; i < 5; i++) take(i % 2 == 0 ? 1000 : 2000);
        List<TakeTrouble.Piece> all = t.kept();
        assertEquals("five takes, five films: " + all, 5, all.size());
        for (TakeTrouble.Piece p : all) assertTrue("no picture in " + p, p.pictures > 0);
    }

    /** Record, so long from the first picture on, Stop, and time to close it. How long it filmed, in seconds. */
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

    /**
     * When the first picture was given to the encoder. An emulator's camera needs up to two seconds for it, and what lies
     * before is not in a film: a take stopped before it rightly holds nothing.
     */
    private static long drawn() {
        long end = SystemClock.elapsedRealtime() + 20_000;
        while (TakeTimes.at("first picture drawn into the film") < 0) {
            assertTrue("no picture ever reached the encoder", SystemClock.elapsedRealtime() < end);
            SystemClock.sleep(20);
        }
        return SystemClock.elapsedRealtime();
    }

    private void begin() throws Exception {
        t.go(true, true);
        assertTrue("the take never began", t.until(40, () -> t.rig.prefs.isRecordingInProgress() && began() > 0));
    }

    private long began() { return t.rig.prefs.sharedPreferences.getLong(Constants.PREF_RECORDING_START_TIME, 0); }

    private void tell(String action) {
        t.rig.app.startService(new Intent(t.rig.app, RecordingService.class).setAction(action));
    }

    private TakeTrouble.Piece film(String what, double filmed) throws Exception {
        List<TakeTrouble.Piece> all = t.kept();
        Log.i(TAG, what + ": filmed " + filmed + " s, kept " + all);
        assertEquals(what + ": the app filmed " + filmed + " s and kept " + all, 1, all.size());
        TakeTrouble.Piece p = all.get(0);
        assertTrue(what + ": no picture in it: " + p, p.pictures > 0);
        assertEquals(what + ": it does not begin with its first picture: " + p, 0, p.pictureFrom, 0.01);
        assertTrue(what + ": " + filmed + " s were filmed: " + p, Math.abs(p.length() - filmed) <= NEAR);
        inOrder(t.rig.take());
        return p;
    }

    /** Each picture and each sound comes after the one before it, and the film does not begin with parts that have no sound: Android's own reader found none in such a film. */
    private static void inOrder(File f) throws Exception {
        FilmParts parts = FilmParts.of(f);
        Log.i(TAG, "parts of " + f.getName() + ": " + parts);
        assertTrue("the film begins with parts without sound: " + parts, parts.soundlessFirst < 2);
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
