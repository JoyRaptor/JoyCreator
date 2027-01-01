package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Log;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.SharedPreferencesManager;
import com.fadcam.VideoCodec;
import com.fadcam.media.OldRecorder;
import com.fadcam.opengl.CameraFilm;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.Arrays;
import java.util.Collections;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * CAP-oldsound on a real phone: the old recorder films the room twice, a short take and one of a minute with a rest in it, and the
 * films say where their first picture, their sound and its holes lie. Started by tools/phone-queue/entries/cap-oldsound-note9.ps1 alone.
 *
 * <p>It films without the app's recording service, so nothing of it reaches the Library or the Joy Creator folder: the two films lie in
 * the app's cache and are deleted when they are measured. It asks for no permission and changes no setting. What the service itself
 * does at a start and a Stop is not shown here.</p>
 */
@RunWith(AndroidJUnit4.class)
public class OldSoundPhoneTest {
    private static final String TAG = "oldsound-phone";
    private static final int W = 1280, H = 720;

    private Context app;
    private File folder;
    private HandlerThread thread;
    private CameraDevice camera;
    private volatile int loudest;

    @Before public void mayFilm() {
        Assume.assumeTrue("SKIPPED: only its entry starts it", "yes".equals(InstrumentationRegistry.getArguments().getString("film")));
        app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        for (String p : new String[] {Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO}) {
            need("the app may not use " + p, app.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED);
        }
        need("sound is switched off in the app", SharedPreferencesManager.getInstance(app).isRecordAudioEnabled());
        say("the phone's own choice of recorder: " + (OldRecorder.on(app) ? "the old one" : "ours") + "; this test films with the old one");
        need("the old recorder would not film", RecorderChoice.oldFilmsAsItIs());
        folder = new File(app.getCacheDir(), "TEST_oldsound");
        assertTrue("no folder", folder.isDirectory() || folder.mkdir());
        thread = new HandlerThread(TAG);
        thread.start();
    }

    @After public void away() {
        if (camera != null) camera.close();
        if (thread != null) thread.quitSafely();
        if (folder == null) return;
        for (String n : new String[] {"short.mp4", "minute.mp4"}) new File(folder, n).delete();
        folder.delete();
        say("its films are " + (folder.exists() ? "STILL THERE" : "gone"));
    }

    @Test public void theRoom() throws Exception {
        String wrong = take("short", 3, 0) + take("minute", 30, 30);
        say("DONE");
        assertEquals("", wrong);
    }

    /** Films, rests for five seconds when there is something to film after it, and measures. What is wrong with the film, or nothing. */
    private String take(String name, int before, int after) throws Exception {
        File file = new File(folder, name + ".mp4");
        CameraManager m = app.getSystemService(CameraManager.class);
        String id = null;
        for (String i : m.getCameraIdList()) {
            Integer faces = m.getCameraCharacteristics(i).get(CameraCharacteristics.LENS_FACING);
            if (id == null && faces != null && faces == CameraCharacteristics.LENS_FACING_BACK) id = i;
        }
        assertNotNull("no camera at the back", id);
        Integer turn = m.getCameraCharacteristics(id).get(CameraCharacteristics.SENSOR_ORIENTATION);
        CameraFilm film = CameraFilm.make(new CameraFilm.Plan(app, () -> "")
                .picture(W, H, 30, VideoCodec.AVC, "portrait", turn == null ? 90 : turn).into(file.getAbsolutePath(), null));
        try {
            film.getClass().getDeclaredField("heldSound");
        } catch (NoSuchFieldException e) {
            need("the app on this phone does not have the mend (" + film.getClass().getSimpleName() + " without heldSound)", false);
        }
        loudest = 0;
        film.setSoundListener((pcm, length) -> {
            for (int i = 0; i + 1 < length; i += 2) loudest = Math.max(loudest, Math.abs((short) ((pcm[i] & 0xff) | (pcm[i + 1] << 8))));
        });
        boolean[] failed = {false};
        long filmed;
        film.prepareSurfaces();
        film.setWriteFailureListener(() -> failed[0] = true);
        film.setCameraSize(W, H);
        try {
            look(m, id, film.getCameraInputSurface());
            film.startRecording();
            long wait = SystemClock.elapsedRealtime() + 10_000;
            while (film.picturesWritten() == 0 && SystemClock.elapsedRealtime() < wait) SystemClock.sleep(5);
            long from = SystemClock.elapsedRealtime();
            SystemClock.sleep(before * 1000L);
            filmed = SystemClock.elapsedRealtime() - from;
            if (after > 0) {
                film.pauseRecording();
                SystemClock.sleep(5000);
                film.resumeRecording();
                from = SystemClock.elapsedRealtime();
                SystemClock.sleep(after * 1000L);
                filmed += SystemClock.elapsedRealtime() - from;
            }
        } finally {
            long stop = SystemClock.elapsedRealtime();
            film.stopRecording();
            say(name + ": closing took " + (SystemClock.elapsedRealtime() - stop) + " ms");
            film.setSoundListener(null);
            if (camera != null) camera.close();
            camera = null;
        }
        SystemClock.sleep(1500);        // the camera is free again before the next take asks for it
        return measure(name, file, filmed / 1000.0, failed[0]);
    }

    private void look(CameraManager m, String id, Surface into) throws Exception {
        Handler h = new Handler(thread.getLooper());
        CountDownLatch runs = new CountDownLatch(1);
        String[] no = {"no answer in ten seconds"};
        m.openCamera(id, new CameraDevice.StateCallback() {
            @Override public void onOpened(@NonNull CameraDevice d) {
                camera = d;
                try {
                    CaptureRequest.Builder ask = d.createCaptureRequest(CameraDevice.TEMPLATE_RECORD);
                    ask.addTarget(into);
                    d.createCaptureSession(Collections.singletonList(into), new CameraCaptureSession.StateCallback() {
                        @Override public void onConfigured(@NonNull CameraCaptureSession s) {
                            try {
                                s.setRepeatingRequest(ask.build(), null, h);
                                no[0] = null;
                            } catch (Exception e) {
                                no[0] = e.toString();
                            }
                            runs.countDown();
                        }

                        @Override public void onConfigureFailed(@NonNull CameraCaptureSession s) {
                            no[0] = "it takes no such picture";
                            runs.countDown();
                        }
                    }, h);
                } catch (Exception e) {
                    no[0] = e.toString();
                    runs.countDown();
                }
            }

            @Override public void onDisconnected(@NonNull CameraDevice d) { d.close(); }

            @Override public void onError(@NonNull CameraDevice d, int error) {
                no[0] = "error " + error;
                d.close();
                runs.countDown();
            }
        }, h);
        runs.await(10, TimeUnit.SECONDS);
        assertEquals("the camera does not run", null, no[0]);
    }

    private String measure(String name, File file, double filmed, boolean failed) throws Exception {
        double[] v = track(file, "video/"), a = track(file, "audio/");
        say(String.format(Locale.US, "%s: filmed %.2f s | pictures %.0f from %.3f to %.3f s, longest step %.3f | sounds %.0f from %.3f to %.3f s, longest step %.3f, holes %.0f | loudest %d of 32767",
                name, filmed, v[0], v[1], v[2], v[3], a[0], a[1], a[2], a[3], a[4], loudest));
        if (loudest == 0) say(name + ": the microphone gave only silence, so this shows the times alone");
        StringBuilder wrong = new StringBuilder();
        if (failed) wrong.append(name).append(": the file could not be written. ");
        if (v[0] == 0) wrong.append(name).append(": no picture. ");
        if (a[0] == 0) return wrong.append(name).append(": no sound. ").toString();
        if (v[1] > 0.05) wrong.append(name).append(": the first picture does not stand at the beginning. ");
        if (a[1] > 0.3) wrong.append(name).append(": the sound begins late. ");
        if (a[3] > 0.15) wrong.append(name).append(": a hole in the sound. ");
        if (Math.abs(a[2] - v[2]) > 0.5) wrong.append(name).append(": sound and picture do not end together. ");
        if (Math.abs(a[2] - filmed) > 1) wrong.append(name).append(": the sound is not as long as the take. ");
        say(name + ": " + (wrong.length() == 0 ? "nothing wrong" : "WRONG: " + wrong));
        return wrong.toString();
    }

    /** How many pieces, the first and the last one's time, the longest step between two, and how many steps are longer than 0.05 s. */
    private static double[] track(File file, String kind) throws Exception {
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(file.getAbsolutePath());
            for (int i = 0; i < x.getTrackCount(); i++) {
                if (!String.valueOf(x.getTrackFormat(i).getString(MediaFormat.KEY_MIME)).startsWith(kind)) continue;
                x.selectTrack(i);
                long[] at = new long[20_000];
                int n = 0;
                while (x.getSampleTime() >= 0 && n < at.length) {
                    at[n++] = x.getSampleTime();
                    if (!x.advance()) break;
                }
                if (n == 0) return new double[5];
                Arrays.sort(at, 0, n);      // pictures may lie in another order than they are shown
                long step = 0;
                int holes = 0;
                for (int k = 1; k < n; k++) {
                    step = Math.max(step, at[k] - at[k - 1]);
                    if (at[k] - at[k - 1] > 50_000) holes++;
                }
                return new double[] {n, at[0] / 1e6, at[n - 1] / 1e6, step / 1e6, holes};
            }
            return new double[5];
        } finally {
            x.release();
        }
    }

    private static void need(String otherwise, boolean there) {
        if (!there) say("NOT FILMED: " + otherwise);
        Assume.assumeTrue("SKIPPED: " + otherwise, there);
    }

    private static void say(String what) { Log.i(TAG, what); }
}
