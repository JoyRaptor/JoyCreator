package com.fadcam.services;

import static org.junit.Assert.assertTrue;

import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.SystemClock;
import android.util.Log;

import com.fadcam.Constants;

import org.junit.After;
import org.junit.Before;

import java.io.File;
import java.nio.file.Files;
import java.util.Locale;

/**
 * CAP-stillscreen: a screen that stands still is filmed, and the app is ended by Android half a minute later. What a person then has
 * is the file as it is at that moment. With sound, without, and muted by the person, by both screen recorders. And what it takes to
 * have more of it: whether a whole picture comes when it is asked for while nothing moves, and what one costs.
 */
abstract class StillScreenTake {
    static final String TAG = "StillScreen";
    TakeTrouble t;
    private File copy;
    Object film;
    private long began;

    @Before public void ready() {
        t = new TakeTrouble();
        copy = new File(t.rig.app.getCacheDir(), "TEST_still_killed.mp4");
    }

    @After public void back() {
        if (copy != null) copy.delete();
        if (t != null) t.back();
    }

    void begin(boolean old, boolean sound, boolean muted) throws Exception {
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

    /** Our camera's film, or the old one's. */
    void beginCamera(boolean old, boolean sound) throws Exception {
        t.rig.recorder.want(old);
        t.rig.sound(sound);
        t.go(true, true);
        assertTrue("the take never began", t.until(40, () -> {
            try {
                film = TakeTrouble.film(true);
                return film != null && TakeTrouble.pictures(film) > 0;
            } catch (AssertionError | NullPointerException | NoSuchFieldException notYet) { return false; }
        }));
        began = SystemClock.elapsedRealtime();
    }

    double filmed() { return (SystemClock.elapsedRealtime() - began) / 1000.0; }

    /** The app's own way to ask for one. */
    void ask(boolean old) throws Exception {
        if (old) TakeTrouble.call(film, "askForWhole", new Class<?>[0]);
        else TakeTrouble.call(TakeTrouble.field(film, "pictures"), "askWhole", new Class<?>[0]);
    }

    /** The screen as it is, drawn once more: the recorder's own way with a still one. */
    void again(boolean old) throws Exception {
        Object drawing = old ? null : TakeTrouble.field(film, "drawing");
        com.fadcam.opengl.FilmPainter p = (com.fadcam.opengl.FilmPainter) (old ? TakeTrouble.field(film, "glWatermarkRenderer") : made(drawing, "painter"));
        android.os.Handler h = (android.os.Handler) (old ? TakeTrouble.field(film, "glRenderHandler") : made(drawing, "handler"));
        h.post(() -> p.renderFrame(true));
    }

    private static Object made(Object of, String name) throws Exception {
        java.lang.reflect.Method m = of.getClass().getDeclaredMethod(name);
        m.setAccessible(true);
        return m.invoke(of);
    }

    /** What is in a film: its pictures, how many are whole, and what they weigh. */
    static final class Kept {
        int pictures, whole, pieces, sounds;
        long bytes, wholeBytes, size;
        double from = -1, to, soundTo;
        /** How many pictures lie from one whole one to the next, each time. */
        final java.util.List<Integer> between = new java.util.ArrayList<>();
        private int since = -1;

        @Override public String toString() {
            return String.format(Locale.US, "%d pictures %.1f to %.1f s in %d pieces, %d of them whole (%d kB each, the others %.1f kB), %d sounds to %.1f s, file %d kB, from whole to whole %s",
                    pictures, from, to, pieces, whole, whole == 0 ? 0 : wholeBytes / whole / 1024, pictures == whole ? 0 : (bytes - wholeBytes) / 1024.0 / (pictures - whole), sounds, soundTo, size / 1024, between);
        }
    }

    Kept asItStands() throws Exception { return asItStands(t.rig.take()); }

    Kept asItStands(File f) throws Exception {
        copy.delete();
        Files.copy(f.toPath(), copy.toPath());
        return read(copy);
    }

    private static java.nio.ByteBuffer data = java.nio.ByteBuffer.allocate(1 << 20);

    private static boolean isWhole(MediaExtractor x, String mime) {
        if (x.getSampleSize() > data.capacity()) data = java.nio.ByteBuffer.allocate((int) x.getSampleSize() * 2);
        int n = x.readSampleData(data, 0);
        byte[] b = data.array();
        for (int i = 0; i + 3 < n; i++) {
            if (b[i] != 0 || b[i + 1] != 0 || b[i + 2] != 1) continue;
            int kind = mime.endsWith("hevc") ? b[i + 3] >> 1 & 63 : b[i + 3] & 31;
            if (mime.endsWith("hevc") ? kind >= 16 && kind <= 21 : kind == 5) return true;
        }
        return false;
    }

    static Kept read(File f) { return read(f, -1, 1e9); }

    static Kept read(File f, double from, double to) {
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
                        // Android's reader marks the first picture of every piece of the file, whatever it is: that counts the
                        // pieces. Whether a picture is whole is said in the picture.
                        if ((x.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0) k.pieces++;
                        if (isWhole(x, mime)) {
                            if (k.since >= 0) k.between.add(k.since + 1);
                            k.since = 0;
                            k.whole++;
                            k.wholeBytes += x.getSampleSize();
                        } else if (k.since >= 0) k.since++;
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