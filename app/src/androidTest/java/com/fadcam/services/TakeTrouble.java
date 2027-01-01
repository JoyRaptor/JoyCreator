package com.fadcam.services;

import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.SystemClock;
import android.util.Log;

import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;

/** Breaks something real in the middle of a take, and adds up what was kept of it over all its files. */
final class TakeTrouble {
    private static final String TAG = "TakeTrouble";
    final TakeRig rig = new TakeRig();
    private boolean small;
    private final boolean split = rig.prefs.isVideoSplittingEnabled();
    private final int splitMb = rig.prefs.getVideoSplitSizeMb();
    private final String place = rig.prefs.getStorageMode(), folder = rig.prefs.getCustomStorageUri();

    /**
     * A quarter of the screen to film. The emulator draws and encodes in software: with the webcam's film beside the whole screen it
     * stands still for seconds, and then Android's own sound encoders break by themselves, on joy-creator too.
     */
    void smallScreen() {
        if (!rig.emulator) return;
        small = true;
        rig.shell("wm size 540x1140");
        rig.shell("wm density 220");
        SystemClock.sleep(3000);
    }

    void back() {
        if (small) {
            rig.shell("wm size reset");
            rig.shell("wm density reset");
        }
        if (rig.emulator) {
            allow("CAMERA", true);
            allow("RECORD_AUDIO", true);
            rig.shell("cmd thermalservice reset");
            rig.shell("dumpsys battery reset");
        }
        rig.back();
        rig.prefs.setStorageMode(place);
        rig.prefs.setCustomStorageUri(folder);
        pieces(split ? splitMb : 0);
    }

    /** The take is split into files of this many megabytes; 0 for one file. */
    void pieces(int mb) {
        rig.prefs.setVideoSplittingEnabled(mb > 0);
        if (mb > 0) rig.prefs.setVideoSplitSizeMb(mb);
        SystemClock.sleep(300);
    }

    void go(boolean camera, boolean on) {
        if (camera) rig.camera(on);
        else rig.screen(on);
    }

    /** What Android does when another app has the camera or the microphone, or the phone's switch for it is turned off. */
    void allow(String what, boolean yes) {
        rig.shell("appops set --uid " + rig.app.getPackageName() + " " + what + (yes ? " allow" : " ignore"));
    }

    boolean heard(String words) {
        return (" " + rig.heard() + " ").contains(" " + words + " ");
    }

    boolean until(int seconds, Callable<Boolean> it) throws Exception {
        long end = SystemClock.elapsedRealtime() + seconds * 1000L;
        while (SystemClock.elapsedRealtime() < end) {
            if (it.call()) return true;
            SystemClock.sleep(300);
        }
        return it.call();
    }

    /** Waits until a take has really begun to film: its file has film in it. */
    void filming() throws Exception {
        assertTrue("the take never began", until(40, () -> {
            File f = rig.take();
            return f != null && f.length() > 5000;
        }));
    }

    static Object field(Object of, String name) throws Exception {
        for (Class<?> c = of.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(of);
            } catch (NoSuchFieldException e) { /* further up */ }
        }
        throw new NoSuchFieldException(name);
    }

    static void set(Object of, String name, boolean to) throws Exception {
        Field f = of.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.setBoolean(of, to);
    }

    /** The recorder that is running now. */
    static <T> T service(Class<T> kind) throws Exception {
        Object thread = Class.forName("android.app.ActivityThread").getMethod("currentActivityThread").invoke(null);
        for (Object s : ((Map<?, ?>) field(thread, "mServices")).values()) if (kind.isInstance(s)) return kind.cast(s);
        throw new AssertionError("no " + kind.getSimpleName() + " is running");
    }

    /** What does the camera service's work now. */
    static Object camera() throws Exception {
        return field(service(RecordingService.class), "work");
    }

    /** What films in the take that is running now. */
    static Object film(boolean camera) throws Exception {
        if (camera) {
            Object work = camera();     // ours keeps it in its take
            return work.getClass().getSimpleName().equals("CameraSession") ? field(field(work, "take"), "film")
                    : field(work, "glRecordingPipeline");
        }
        Object work = field(service(com.fadcam.fadrec.services.ScreenRecordingService.class), "work");
        // the recorder before ours keeps it under another name
        return field(work, work.getClass().getSimpleName().equals("OldScreenWork") ? "recordingPipeline" : "film");
    }

    static long pictures(Object film) {
        return film instanceof com.fadcam.fadrec.encoding.ScreenFilm ? ((com.fadcam.fadrec.encoding.ScreenFilm) film).picturesWritten()
                : ((com.fadcam.opengl.CameraFilm) film).picturesWritten();
    }

    /** Calls something only the recorder itself, or Android, calls. */
    static void call(Object of, String name, Class<?>[] kinds, Object... with) throws Exception {
        java.lang.reflect.Method m = of.getClass().getDeclaredMethod(name, kinds);
        m.setAccessible(true);
        m.invoke(of, with);
    }

    /** One file of the take. */
    static final class Piece {
        String name;
        long bytes;
        int pictures, sounds;
        double pictureFrom, pictureTo, soundFrom, soundTo, pictureHole, soundHole;

        double length() { return Math.max(pictureTo, soundTo); }

        @Override public String toString() {
            return String.format(Locale.US, "%s: %d pictures %.1f to %.1f s (hole %.1f), %d sounds %.1f to %.1f s (hole %.2f), %d kB",
                    name, pictures, pictureFrom, pictureTo, pictureHole, sounds, soundFrom, soundTo, soundHole, bytes / 1024);
        }
    }

    /** Every file of this test, oldest first. */
    List<Piece> kept() throws Exception {
        List<File> all = new ArrayList<>(rig.fresh());
        all.sort(Comparator.comparingLong(File::lastModified));
        List<Piece> out = new ArrayList<>();
        for (File f : all) {
            Piece p = read(f);
            Log.i(TAG, "kept " + p);
            out.add(p);
        }
        Log.i(TAG, "heard " + rig.heard());
        return out;
    }

    static double seconds(List<Piece> all) {
        double s = 0;
        for (Piece p : all) s += p.length();
        return s;
    }

    private static Piece read(File f) {
        return read(f.getName(), f.length(), x -> x.setDataSource(f.getAbsolutePath()));
    }

    interface Source { void into(MediaExtractor x) throws java.io.IOException; }

    static Piece read(String name, long bytes, Source film) {
        Piece p = new Piece();
        p.name = name;
        p.bytes = bytes;
        for (int i = 0; i < 2; i++) {
            MediaExtractor x = new MediaExtractor();
            try {
                film.into(x);
                if (i >= x.getTrackCount()) continue;
                String mime = x.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                x.selectTrack(i);
                int n = 0;
                double from = 0, to = 0, hole = 0;
                do {
                    if (x.getSampleTime() < 0) break;
                    double at = x.getSampleTime() / 1e6;
                    if (n++ == 0) from = at;
                    else hole = Math.max(hole, at - to);
                    to = Math.max(to, at);
                } while (x.advance());
                if (mime != null && mime.startsWith("video/")) {
                    p.pictures = n;
                    p.pictureFrom = from;
                    p.pictureTo = to;
                    p.pictureHole = hole;
                } else {
                    p.sounds = n;
                    p.soundFrom = from;
                    p.soundTo = to;
                    p.soundHole = hole;
                }
            } catch (java.io.IOException e) {
                Log.w(TAG, "does not open: " + name);
            } finally {
                x.release();
            }
        }
        return p;
    }
}
