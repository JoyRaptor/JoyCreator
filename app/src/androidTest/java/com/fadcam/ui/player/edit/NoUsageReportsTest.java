package com.fadcam.ui.player.edit;

import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.ui.faditor.avatar.MediaPipeTrackingSource;

import org.junit.After;
import org.junit.Before;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * The face library (MediaPipe) writes a usage report whenever a detector starts and ends, and brings a carrier that keeps
 * the reports in a store of its own and sends them to Google half a minute later. Here a detector is used for real and the
 * store, the system's list of jobs, the carrier's own log lines and the bytes the app sends are watched. Then: face
 * tracking, face blur and the live face camera still work. A real phone only; {@link ReportCarrierTest} is the part an emulator can do.
 */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class NoUsageReportsTest {
    private static final String TAG = "AvatarEmu";
    private final Context app = InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();
    private final File dir = new File(app.getCacheDir(), "usage-report-test");     // all it writes, gone at the end
    private File clip;
    private MediaFacts facts;

    @Before public void aDrawnFace() throws Exception {
        // FFmpeg and the face engine are ARM libraries; a PC emulator's translator ends the app on them (SIGILL, run 51791159944).
        assumeTrue("SKIPPED: needs a real phone", Build.SUPPORTED_ABIS[0].startsWith("arm"));
        clear();
        assertTrue(dir.mkdirs());
        clip = new File(dir, "face.mp4");
        try (InputStream in = app.getAssets().open("ptk/synthetic-face.mp4"); OutputStream o = new FileOutputStream(clip)) {
            byte[] b = new byte[1 << 16];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
        }
        facts = MediaProbe.read(clip.getPath(), clip.getName(), clip.length());
        assertTrue("the face clip reads", facts != null && facts.hasVideo);
    }

    @After public void clear() {
        File[] mine = dir.listFiles();
        if (mine != null) for (File f : mine) f.delete();
        dir.delete();
    }

    @Test public void a_aDetectorReportsToNobody() throws Exception {
        ReportWatch watch = new ReportWatch();
        double seen = faces(clip);
        Log.i(TAG, "face tracking: a face in " + Math.round(seen * 100) + " % of the looks");
        watch.watch();                                          // told in the log first, so a red run says all it saw
        assertTrue("the detector really ran: " + seen, seen > 0.9);
        watch.nothingIsSent();
    }

    @Test public void b_facesAreStillBlurred() throws Exception {
        File made = new File(dir, "blurred.mp4");
        Method blur = null;
        for (Method m : QuickEditRunner.class.getDeclaredMethods()) if (m.getName().equals("blurFaces")) blur = m;
        blur.setAccessible(true);
        Supplier<String> src = clip::getPath;
        Map<String, Double> values = new HashMap<>();
        Object said = blur.invoke(null, app, src, facts, values, dir, 1L, made, null);
        MediaFacts f = MediaProbe.read(made.getPath(), made.getName(), made.length());
        double left = f == null ? 1 : faces(made);
        Log.i(TAG, "face blur: " + made.length() + " bytes, said " + said + ", a face in " + Math.round(left * 100) + " % of the looks afterwards");
        assertTrue("a blurred film as long as the clip", f != null && Math.abs(f.seconds() - facts.seconds()) < 0.4);
        assertTrue("no face is found in it: " + left, left < 0.1);
    }

    /** What the floating webcam's character and the Avatar room use: the front camera into the live detector. */
    @Test public void c_theFaceCameraStillReads() {
        assumeTrue("SKIPPED: the camera is not allowed yet, and it is never asked for here",
                app.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED);
        AtomicInteger looks = new AtomicInteger();
        MediaPipeTrackingSource s = new MediaPipeTrackingSource(app, null);
        s.setPreviewSink((picture, outline, found) -> { if (picture != null) looks.incrementAndGet(); }, true);
        s.start(frame -> { });
        try {
            for (long end = SystemClock.uptimeMillis() + 40_000; SystemClock.uptimeMillis() < end
                    && (looks.get() < 10 || Float.isNaN(s.inferenceMs())); ) SystemClock.sleep(300);
            Log.i(TAG, "face camera: " + looks.get() + " pictures, " + s.inferenceMs() + " ms a look");
            assertTrue("pictures from the camera: " + looks.get(), looks.get() >= 10);
            assertTrue("the detector answers", !Float.isNaN(s.inferenceMs()));
        } finally {
            s.stop();
            SystemClock.sleep(1500);
        }
    }

    /** The share of looks in which the app's own reader finds a face. */
    private double faces(File film) throws Exception {
        MediaFacts f = MediaProbe.read(film.getPath(), film.getName(), film.length());
        int n = Math.max(1, (int) Math.round(f.seconds() * f.fps));
        double[] times = new double[n];
        for (int i = 0; i < n; i++) times[i] = i / f.fps;
        List<FaceBlur.Frame> all = FaceTracker.boxes(app, film.getPath(), f, times, null);
        int seen = 0;
        for (FaceBlur.Frame x : all) if (!x.boxes.isEmpty()) seen++;
        assertTrue("pictures read", all.size() > 30);
        return seen / (double) all.size();
    }
}
