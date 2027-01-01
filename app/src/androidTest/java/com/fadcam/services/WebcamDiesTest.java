package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.graphics.SurfaceTexture;
import android.media.MediaCodec;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.util.Log;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.fadrec.MediaProjectionHelper;
import com.fadcam.fadrec.encoding.DualEncoderCapabilityChecker;
import com.fadcam.fadrec.services.ScreenRecordingService;
import com.fadcam.fadrec.ui.FloatingWebcamService;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * CAP-webcamdies: the encoder that makes the PICTURES of the webcam's own film breaks in the middle of a take. It is stopped behind
 * the recorder's back, so whoever asks it for pictures gets Android's own error. The app stays, the webcam's film ends there and
 * opens, the screen's film goes on to Stop with its sound, and the person is told once.
 */
@RunWith(AndroidJUnit4.class)
public class WebcamDiesTest {
    private static final String TAG = "WebcamDies", WORDS = "webcam_stopped";
    private TakeTrouble t;
    private File copy;
    /** What would have closed the app, and what it would have left; held back, so that the test can go on and look. */
    private volatile String closed;
    private Thread.UncaughtExceptionHandler was;
    private int encodersWere = -1;
    private boolean webcamWas;
    private String began;

    @Before public void ready() throws Exception {
        t = new TakeTrouble();
        long now = System.currentTimeMillis();
        began = String.format(Locale.ROOT, "%d.%03d", now / 1000, now % 1000);
        copy = new File(t.rig.app.getCacheDir(), "TEST_webcam_dies.mp4");
        was = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, e) -> {
            String left = asTheyStand();
            Log.e(TAG, "THE APP WOULD HAVE CLOSED, thread " + thread.getName() + "; " + left, e);
            if (closed == null) closed = thread.getName() + ": " + e + "; " + left;
        });
        webcamWas = t.rig.prefs.sharedPreferences.getBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, false);
    }

    @After public void back() throws Exception {
        if (t == null) return;
        try {
            copy.delete();
            t.rig.app.stopService(new Intent(t.rig.app, FloatingWebcamService.class));
            t.rig.prefs.sharedPreferences.edit().putBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, webcamWas).commit();
            if (encodersWere != -1) encoders().setInt(null, encodersWere);
            t.back();
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(was);
        }
    }

    @Test public void atOnceOld() throws Exception { atOnce(true); }

    @Test public void atOnceOurs() throws Exception { atOnce(false); }

    @Test public void inTheMiddleOld() throws Exception { inTheMiddle(true); }

    @Test public void inTheMiddleOurs() throws Exception { inTheMiddle(false); }

    @Test public void pausedOld() throws Exception { paused(true); }

    @Test public void pausedOurs() throws Exception { paused(false); }

    @Test public void asItStopsOld() throws Exception { asItStops(true); }

    @Test public void asItStopsOurs() throws Exception { asItStops(false); }

    @Test public void draggedOld() throws Exception { dragged(true); }

    @Test public void draggedOurs() throws Exception { dragged(false); }

    @Test public void stoppedAtOnceOld() throws Exception { stoppedAtOnce(true); }

    @Test public void stoppedAtOnceOurs() throws Exception { stoppedAtOnce(false); }

    /** Nothing is broken here: Stop comes as soon as the webcam's film is there, while the camera is still getting its surface. */
    private void stoppedAtOnce(boolean old) throws Exception {
        webcam();
        for (int i = 0; i < 3; i++) {
            t.rig.recorder.want(old);
            t.go(false, true);
            assertTrue("the webcam's film never began, round " + i, soon(old) != null);
            assertTrue("the take does not end, round " + i, t.until(30, () -> {     // a Stop that comes before the take has begun is lost
                t.go(false, false);
                return now(old) == null && !t.rig.prefs.isScreenRecordingInProgress();
            }));
            SystemClock.sleep(2000);
            Log.i(TAG, (old ? "old" : "ours") + ", stopped at once, round " + i + ": " + t.kept() + ", said " + t.rig.heard());
            assertEquals("the app would have closed, round " + i, null, closed);
            moves();
        }
        again(old);
    }

    /** A surface that is gone, twice: each is tried once and no more, and the next session without it shows the webcam again. */
    @Test public void goneTwice() throws Exception {
        webcam();
        for (int i = 1; i <= 2; i++) {
            SurfaceTexture over = new SurfaceTexture(0);
            Surface gone = new Surface(over);
            over.release();
            assertTrue("no webcam to film", FloatingWebcamService.attachRecordingSurface(gone));
            SystemClock.sleep(4000);
            assertEquals("the app would have closed", null, closed);
            assertEquals("tried so many times after " + i, i, logged("No session with what was there a moment ago"));
            gone.release();
        }
        FloatingWebcamService.detachRecordingSurface();
        moves();
        assertEquals("said", "nothing", t.rig.heard());
    }

    /** How often the webcam's page wrote this since the test began. */
    private int logged(String words) throws Exception {
        int n = 0;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(new ParcelFileDescriptor.AutoCloseInputStream(
                t.rig.ins.getUiAutomation().executeShellCommand("logcat -d -T " + began + " -s FloatingWebcamService"))))) {
            for (String l; (l = in.readLine()) != null; ) if (l.contains(words)) n++;
        }
        return n;
    }

    /** Before its first picture: there is no film of the webcam, and no empty file is left of it either. */
    private void atOnce(boolean old) throws Exception {
        webcam();
        t.rig.recorder.want(old);
        t.go(false, true);
        Object film = soon(old);
        assertTrue("the webcam's film never began", film != null);
        breakIt(film);
        t.filming();
        onAndEnd(old, 0, 1);
    }

    private void inTheMiddle(boolean old) throws Exception {
        webcam();
        begin(old);
        SystemClock.sleep(4000);
        breakIt(webcamFilm(old));
        onAndEnd(old, 4, 1);
        again(old);
    }

    private void paused(boolean old) throws Exception {
        webcam();
        begin(old);
        SystemClock.sleep(4000);
        new MediaProjectionHelper(t.rig.app).pauseScreenRecording();
        SystemClock.sleep(2000);
        breakIt(webcamFilm(old));
        SystemClock.sleep(2000);
        new MediaProjectionHelper(t.rig.app).resumeScreenRecording();
        SystemClock.sleep(1000);
        onAndEnd(old, 4, 1);
    }

    /** Stop has begun, and the encoder is asked for its last pictures. Nothing worth a word is lost then. */
    private void asItStops(boolean old) throws Exception {
        webcam();
        begin(old);
        SystemClock.sleep(4000);
        Object film = webcamFilm(old);
        synchronized (TakeTrouble.field(film, "encoderDrainLock")) {     // so that it cannot be over before it breaks
            t.go(false, false);
            assertTrue("Stop does not reach the webcam", t.until(20, () -> ending(film)));
            breakIt(film);
        }
        ended();
        look(old, 4, 0, false);
        again(old);
    }

    /** The webcam's page moves about under a finger all the while. */
    private void dragged(boolean old) throws Exception {
        webcam();
        begin(old);
        Object page = page();
        View all = (View) TakeTrouble.field(page, "overlayView");
        lifted = false;
        Thread finger = new Thread(() -> {
            long down = SystemClock.uptimeMillis();
            touch(all, down, MotionEvent.ACTION_DOWN, 300, 500);
            for (int i = 0; !lifted; i++) {
                touch(all, down, MotionEvent.ACTION_MOVE, 300 + 100 * (float) Math.sin(i / 10.0), 500 + 200 * (float) Math.cos(i / 10.0));
                SystemClock.sleep(30);
            }
            touch(all, down, MotionEvent.ACTION_UP, 300, 500);
        });
        finger.start();
        try {
            SystemClock.sleep(4000);
            breakIt(webcamFilm(old));
            SystemClock.sleep(3000);
        } finally {
            lifted = true;
            finger.join();
        }
        assertTrue("the webcam is gone from the screen", FloatingWebcamService.isPlainWebcamActive());
        onAndEnd(old, 4, 1);
    }

    private volatile boolean lifted;

    private void touch(View v, long down, int what, float x, float y) {
        t.rig.ins.runOnMainSync(() -> {
            MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), what, x, y, 0);
            v.dispatchTouchEvent(e);
            e.recycle();
        });
    }

    // ---- what is done

    private void webcam() throws Exception {
        t.smallScreen();
        t.rig.shell("appops set " + t.rig.app.getPackageName() + " SYSTEM_ALERT_WINDOW allow");
        t.rig.prefs.sharedPreferences.edit().putBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, true).commit();
        DualEncoderCapabilityChecker.maxHardwareAvcEncoderInstances();
        encodersWere = encoders().getInt(null);
        encoders().setInt(null, 2);     // the emulator has none of hardware, and its own can do two
        t.rig.app.startForegroundService(new Intent(t.rig.app, FloatingWebcamService.class));
        assertTrue("no webcam", t.until(20, () -> FloatingWebcamService.isPlainWebcamActive() && FloatingWebcamService.getActivePreviewSize() != null));
        SystemClock.sleep(3000);
    }

    private void begin(boolean old) throws Exception {
        t.rig.recorder.want(old);
        t.go(false, true);
        t.filming();
        move();
    }

    private static Object webcamFilm(boolean old) throws Exception {
        Object work = TakeTrouble.field(TakeTrouble.service(ScreenRecordingService.class), "work");
        if (old) return TakeTrouble.field(work, "webcamPipeline");
        Object webcam = TakeTrouble.field(work, "webcam");
        return webcam == null ? null : TakeTrouble.field(webcam, "film");
    }

    /** Null while there is none. */
    private static Object now(boolean old) throws Exception {
        try {
            return webcamFilm(old);
        } catch (AssertionError | NoSuchFieldException | NullPointerException none) {
            return null;
        }
    }

    private static Object soon(boolean old) throws Exception {
        long end = SystemClock.elapsedRealtime() + 40_000;
        Object film = null;
        while (film == null && SystemClock.elapsedRealtime() < end) {
            film = now(old);
            if (film == null) SystemClock.sleep(5);
        }
        return film;
    }

    /** The person still sees the webcam live, not its last picture. */
    private void moves() throws Exception {
        SurfaceTexture shown = ((TextureView) TakeTrouble.field(page(), "previewView")).getSurfaceTexture();
        long[] last = {shown.getTimestamp()};
        for (int i = 1; i <= 3; i++) {
            assertTrue("the webcam's picture stands still on the screen after " + (i - 1) + " more; the app would have been closed by " + closed,
                    t.until(10, () -> shown.getTimestamp() != last[0]));
            last[0] = shown.getTimestamp();
        }
    }

    /** CAP-webcamtail has another word for it. */
    private static boolean ending(Object film) throws Exception {
        if ((boolean) TakeTrouble.field(film, "isStopped")) return true;
        try {
            return (boolean) TakeTrouble.field(film, "ending");
        } catch (NoSuchFieldException e) {
            return false;
        }
    }

    private void breakIt(Object film) throws Exception {
        assertEquals("it broke before", null, closed);
        MediaCodec encoder = (MediaCodec) TakeTrouble.field(film, "videoEncoder");
        try {
            encoder.stop();
        } catch (IllegalStateException e) {     // the app's own thread was in it: it is broken all the same
            Log.i(TAG, "the encoder broke as it was stopped", e);
        }
        Log.i(TAG, "the webcam's picture encoder is broken; on disk: " + asTheyStand());
    }

    private void onAndEnd(boolean old, double webcam, int told) throws Exception {
        boolean heard = told == 0 || t.until(3, () -> t.heard(WORDS));
        for (int i = 0; i < 4; i++) move();
        moves();
        t.go(false, false);
        ended();
        moves();
        assertTrue("nobody was told at once: " + t.rig.heard() + "; closed by " + closed + "; " + t.kept(), heard);
        look(old, webcam, told, true);
    }

    private void ended() throws Exception {
        boolean yes = t.until(30, () -> !t.rig.prefs.isScreenRecordingInProgress());
        SystemClock.sleep(4000);
        assertTrue("the take does not end; closed by " + closed, yes);
    }

    /** @param webcam this many seconds of it at least, 0 = it has none; @param on the screen's film is to go on well after it */
    private void look(boolean old, double webcam, int told, boolean on) throws Exception {
        List<TakeTrouble.Piece> all = t.kept();
        Log.i(TAG, (old ? "old" : "ours") + ": " + all + ", said " + t.rig.heard());
        assertEquals("the app would have closed; " + all, null, closed);
        TakeTrouble.Piece cam = null, screen = null;
        for (TakeTrouble.Piece p : all) {
            if (p.name.contains("webcam")) cam = p;
            else screen = p;
        }
        assertTrue("LOST, the screen's: " + all, screen != null && screen.pictures > 3 && goesTo(screen) > (on ? 8 : 4) && (deaf() || screen.soundHole < 1));
        if (webcam == 0) assertEquals("an empty file of the webcam is left: " + all, 1, all.size());
        else {
            assertEquals("two films: " + all, 2, all.size());
            assertTrue("LOST, the webcam's: " + cam, cam != null && cam.pictures > 10 && cam.pictureTo > webcam - 1);
            if (on) assertTrue("the screen's film did not go on: " + all, goesTo(screen) > cam.pictureTo + 4);
        }
        assertEquals("told: " + t.rig.heard(), told, times(WORDS));
    }

    /** The emulator's sound encoders break by themselves when it stands still. The app says so and films on: then its pictures count. */
    private boolean deaf() { return t.heard("sound_stopped"); }

    private double goesTo(TakeTrouble.Piece screen) {
        if (deaf()) Log.w(TAG, "the screen's own sound broke as well, at " + screen.soundTo + " s");
        return deaf() ? screen.pictureTo : screen.soundTo;
    }

    /** A take like any other after it. */
    private void again(boolean old) throws Exception {
        int had = t.rig.fresh().size();
        SystemClock.sleep(2000);
        t.go(false, true);
        assertTrue("the next take has not two films", t.until(40, () -> t.rig.fresh().size() == had + 2));
        move();
        SystemClock.sleep(5000);
        move();
        t.go(false, false);
        ended();
        List<TakeTrouble.Piece> all = t.kept();
        for (TakeTrouble.Piece p : all.subList(had, all.size())) assertTrue("LOST in the next take: " + p + " of " + all, p.pictures > 3 && p.soundTo > 3);
        assertEquals("the app would have closed in the next take", null, closed);
    }

    // ---- what there is

    /** Every film of this test as it lies on the disk now: what a crash at this moment leaves. */
    private synchronized String asTheyStand() {
        List<String> out = new ArrayList<>();
        List<File> all = new ArrayList<>(t.rig.fresh());
        all.sort(Comparator.comparing(File::getName));
        for (File f : all) {
            try {
                copy.delete();
                Files.copy(f.toPath(), copy.toPath());
                out.add(TakeTrouble.read(f.getName(), copy.length(), x -> x.setDataSource(copy.getAbsolutePath())).toString());
            } catch (java.io.IOException | RuntimeException e) {
                out.add(f.getName() + " does not open: " + e);
            }
        }
        return "a crash now leaves " + out;
    }

    private static Object page() throws Exception {
        Field it = FloatingWebcamService.class.getDeclaredField("instance");
        it.setAccessible(true);
        return it.get(null);
    }

    private static Field encoders() throws Exception {
        Field f = DualEncoderCapabilityChecker.class.getDeclaredField("cachedMaxInstances");
        f.setAccessible(true);
        return f;
    }

    private int times(String words) {
        int n = 0;
        for (String w : t.rig.heard().split(" ")) if (w.equals(words)) n++;
        return n;
    }

    /** A still screen sends no pictures. */
    private void move() {
        t.rig.ins.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS);
        SystemClock.sleep(1500);
        t.rig.ins.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);
        SystemClock.sleep(1000);
    }
}
