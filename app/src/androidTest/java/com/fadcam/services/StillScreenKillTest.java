package com.fadcam.services;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.file.Files;
import java.util.Locale;

/**
 * CAP-stillscreen: a screen that stands still is filmed, and the app is ended by Android half a minute later. What a person then has
 * is the file as it is at that moment. With sound, without, and muted by the person, by both screen recorders. And what it takes to
 * have more of it: whether a whole picture comes when it is asked for while nothing moves, and what one costs.
 */
@RunWith(AndroidJUnit4.class)
public class StillScreenKillTest {
    private static final String TAG = "StillScreen";
    /** With sound the pieces were two seconds long, and ten where no picture came. */
    private static final double MOST_GONE = 6;
    private TakeTrouble t;
    private File copy;
    private Object film;
    private long began;

    @Before public void ready() {
        t = new TakeTrouble();
        copy = new File(t.rig.app.getCacheDir(), "TEST_still_killed.mp4");
    }

    @After public void back() {
        if (copy != null) copy.delete();
        if (t != null) t.back();
    }

    @Test public void oldWithSound() throws Exception { killed(true, true, false); }

    @Test public void oldWithoutSound() throws Exception { killed(true, false, false); }

    @Test public void oldMuted() throws Exception { killed(true, true, true); }

    @Test public void oursWithSound() throws Exception { killed(false, true, false); }

    @Test public void oursWithoutSound() throws Exception { killed(false, false, false); }

    @Test public void oursMuted() throws Exception { killed(false, true, true); }

    @Test public void oldWholePictures() throws Exception { price(true); }

    @Test public void oursWholePictures() throws Exception { price(false); }

    private void begin(boolean old, boolean sound, boolean muted) throws Exception {
        t.rig.recorder.want(old);
        t.rig.sound(sound);
        t.rig.prefs.setScreenRecordingAudioSource(sound ? Constants.AUDIO_SOURCE_MIC : Constants.AUDIO_SOURCE_NONE);
        t.rig.prefs.setScreenRecordingMuted(muted);
        t.rig.ins.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);
        SystemClock.sleep(2000);
        t.go(false, true);
        assertTrue("the take never began", t.until(40, () -> {
            try {
                film = TakeTrouble.film(false);
                return film != null && TakeTrouble.pictures(film) > 0;
            } catch (AssertionError | NullPointerException | NoSuchFieldException notYet) { return false; }
        }));
        began = SystemClock.elapsedRealtime();
    }

    private double filmed() { return (SystemClock.elapsedRealtime() - began) / 1000.0; }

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
        assertTrue(String.format(Locale.US, "%s: of %.1f s of film a kill left %.1f s of picture", what, ran, k.to), k.to > ran - MOST_GONE);
    }

    /** One take without sound: a still screen, the same with a whole picture every 2 s, then a moving one, and that with them. */
    private void price(boolean old) throws Exception {
        begin(old, false, false);
        double[] at = new double[5];
        at[0] = filmed();
        for (int part = 0; part < 4; part++) {
            boolean moving = part >= 2, asks = part % 2 == 1;
            long end = SystemClock.elapsedRealtime() + 20_000, next = 0;
            while (SystemClock.elapsedRealtime() < end) {
                if (asks && SystemClock.elapsedRealtime() >= next) {
                    next = SystemClock.elapsedRealtime() + 2000;
                    ask(old);
                }
                if (moving) shade();
                else SystemClock.sleep(200);
            }
            at[part + 1] = filmed();
        }
        t.go(false, false);
        t.until(30, () -> !t.rig.prefs.isScreenRecordingInProgress());
        SystemClock.sleep(4000);
        File f = t.rig.take();
        String[] name = {"still", "still, asked", "moving", "moving, asked"};
        int[] whole = new int[4];
        for (int part = 0; part < 4; part++) {
            Kept k = read(f, at[part] + 1, at[part + 1]);
            whole[part] = k.whole;
            Log.i(TAG, String.format(Locale.US, "%s, %s: %.0f kbit/s; %s", old ? "old" : "ours", name[part], k.bytes * 8 / 1000.0 / (at[part + 1] - at[part] - 1), k));
        }
        assertTrue("a whole picture asked for on a still screen does not come: " + whole[1] + " in 19 s", whole[1] >= 7);
    }

    private void shade() {
        t.rig.ins.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS);
        SystemClock.sleep(900);
        t.rig.ins.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);
        SystemClock.sleep(700);
    }

    /** The app's own way to ask for one. */
    private void ask(boolean old) throws Exception {
        if (old) TakeTrouble.call(film, "askForWhole", new Class<?>[0]);
        else TakeTrouble.call(TakeTrouble.field(film, "pictures"), "askWhole", new Class<?>[0]);
    }

    /** What is in a film: its pictures, how many are whole, and what they weigh. */
    private static final class Kept {
        int pictures, whole, sounds;
        long bytes, wholeBytes, size;
        double from = -1, to, soundTo;

        @Override public String toString() {
            return String.format(Locale.US, "%d pictures %.1f to %.1f s, %d of them whole (%d kB each, the others %.1f kB), %d sounds to %.1f s, file %d kB",
                    pictures, from, to, whole, whole == 0 ? 0 : wholeBytes / whole / 1024, pictures == whole ? 0 : (bytes - wholeBytes) / 1024.0 / (pictures - whole), sounds, soundTo, size / 1024);
        }
    }

    private Kept asItStands() throws Exception {
        copy.delete();
        Files.copy(t.rig.take().toPath(), copy.toPath());
        return read(copy);
    }

    private static Kept read(File f) { return read(f, -1, 1e9); }

    private static Kept read(File f, double from, double to) {
        Kept k = new Kept();
        k.size = f.length();
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(f.getAbsolutePath());
            for (int i = 0; i < x.getTrackCount(); i++) x.selectTrack(i);
            while (x.getSampleTime() >= 0) {
                double at = x.getSampleTime() / 1e6;
                String mime = x.getTrackFormat(x.getSampleTrackIndex()).getString(MediaFormat.KEY_MIME);
                if (at >= from && at < to) {
                    if (mime != null && mime.startsWith("video/")) {
                        k.pictures++;
                        if (k.from < 0) k.from = at;
                        k.to = Math.max(k.to, at);
                        k.bytes += x.getSampleSize();
                        if ((x.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                            k.whole++;
                            k.wholeBytes += x.getSampleSize();
                        }
                    } else {
                        k.sounds++;
                        k.soundTo = Math.max(k.soundTo, at);
                    }
                }
                if (!x.advance()) break;
            }
        } catch (java.io.IOException e) {
            Log.w(TAG, "does not open: " + f.getName() + ", " + f.length() + " bytes");
        } finally {
            x.release();
        }
        return k;
    }
}