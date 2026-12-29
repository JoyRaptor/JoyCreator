package cc.joycreator.ffmpegplan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.Arrays;

/**
 * P105: the app's hard FFmpeg calls done without FFmpeg ({@link AndroidRoute}). The files stay in the run's results, to be
 * measured on the PC beside today's (tools/ffmpeg-plan/calls.py measure).
 */
@RunWith(AndroidJUnit4.class)
public class AndroidRouteTest {

    private static Film.Facts made(String what, File f, long since) throws Exception {
        long ms = SystemClock.elapsedRealtime() - since;
        Film.Facts a = Film.read(f);
        Film.say("android " + what + " (" + ms + " ms): " + a);
        return a;
    }

    private static void standardCopy(String name) throws Exception {
        File in = Film.asset(name + ".mp4"), out = Film.out(name + "-standard-android.mp4");
        Film.Facts was = Film.read(in);
        Film.say("source " + name + ": " + was);
        long t = SystemClock.elapsedRealtime();
        AndroidRoute.standardCopy(in, out);
        Film.Facts is = made("standard copy of " + name, out, t);
        assertTrue("every frame, in order: " + is, is.forward());
        assertTrue("the index comes first: " + is, is.indexFirst);
        assertEquals("the sound against the picture, ms", was.lateMs(), is.lateMs(), 1.0);
        assertEquals("seconds of sound", was.soundSeconds, is.soundSeconds, 0.03);
    }

    @Test
    public void aRecordingInFragmentsBecomesAnOrdinaryFile() throws Exception { standardCopy("film"); }

    @Test
    public void soDoesAFilmWithBFrames() throws Exception { standardCopy("bfilm"); }

    @Test
    public void aLongExportsPartsAndSoundAreJoined() throws Exception {
        File a = Film.asset("part1.mp4"), b = Film.asset("part2.mp4"), sound = Film.asset("sound.m4a"), out = Film.out("joined-android.mp4");
        long t = SystemClock.elapsedRealtime();
        AndroidRoute.join(AndroidRoute.list(a, b), Arrays.asList(0L, 3_000_000L), sound, out);
        Film.Facts is = made("join", out, t);
        assertTrue("every frame, in order: " + is, is.forward());
        assertTrue("the index comes first: " + is, is.indexFirst);
        assertEquals("the sound against the picture, ms", 0, is.lateMs(), 5.0);
        // the check can fail: the parts the other way round
        File wrong = Film.out("joined-wrong.mp4");
        AndroidRoute.join(AndroidRoute.list(b, a), Arrays.asList(0L, 3_000_000L), sound, wrong);
        assertFalse("parts swapped must not pass", Film.read(wrong).forward());
        wrong.delete();
    }

    @Test
    public void aClipIsTurnedRound() throws Exception {
        File in = Film.asset("film.mp4"), out = Film.out("reversed-android.mp4");
        long t = SystemClock.elapsedRealtime();
        AndroidRoute.reverse(in, out, 60);
        Film.Facts is = made("backward copy", out, t);
        assertTrue("every frame, last first: " + is, is.backward());
        assertTrue("the index comes first: " + is, is.indexFirst);
        assertEquals("the sound against the picture, ms", 0, is.lateMs(), 40.0);
    }

    @Test
    public void loudnessIsMeasured() throws Exception {
        long t = SystemClock.elapsedRealtime();
        double l = AndroidRoute.loudness(Film.sound(Film.asset("film.mp4")));
        Film.say("android loudness of film (" + (SystemClock.elapsedRealtime() - t) + " ms): " + l + " LUFS");
        assertEquals("FFmpeg's ebur128 says -11.0 (PC, 9.1)", -11.0, l, 0.2);
    }
}