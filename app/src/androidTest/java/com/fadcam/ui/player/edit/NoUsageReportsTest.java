package com.fadcam.ui.player.edit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Instrumentation;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.TrafficStats;
import android.os.ParcelFileDescriptor;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.ui.faditor.avatar.MediaPipeTrackingSource;

import org.junit.Before;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.ByteArrayOutputStream;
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
 * tracking, face blur and the live face camera still work.
 */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class NoUsageReportsTest {
    private static final String TAG = "AvatarEmu";
    private static final String STORE = "com.google.android.datatransport.events";
    private static final String CARRIER = "com.google.android.datatransport";
    private final Instrumentation ins = InstrumentationRegistry.getInstrumentation();
    private final Context app = ins.getTargetContext().getApplicationContext();
    private File clip;
    private MediaFacts facts;

    @Before public void aDrawnFace() throws Exception {
        clip = new File(app.getCacheDir(), "reports-face.mp4");
        try (InputStream in = app.getAssets().open("ptk/synthetic-face.mp4"); OutputStream o = new FileOutputStream(clip)) {
            byte[] b = new byte[1 << 16];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
        }
        facts = MediaProbe.read(clip.getPath(), clip.getName(), clip.length());
        assertTrue("the face clip reads", facts != null && facts.hasVideo);
    }

    @Test public void a_aDetectorReportsToNobody() throws Exception {
        long sentBefore = TrafficStats.getUidTxBytes(Process.myUid());
        double seen = faces(clip);
        Log.i(TAG, "face tracking: a face in " + Math.round(seen * 100) + " % of the looks");
        assertTrue("the detector really ran: " + seen, seen > 0.9);
        SystemClock.sleep(3000);
        int kept = kept(), jobs = 0;
        for (JobInfo j : ((JobScheduler) app.getSystemService(Context.JOB_SCHEDULER_SERVICE)).getAllPendingJobs()) {
            if (!j.getService().getClassName().startsWith(CARRIER)) continue;
            jobs++;
            // Half a minute is what it waits by itself; the system may take longer, so it is asked to start now.
            Log.i(TAG, "a job to send: waits " + j.getMinLatencyMillis() + " ms; " + shell("cmd jobscheduler run -f " + app.getPackageName() + " " + j.getId()).trim());
        }
        int asked = 0;
        for (long end = SystemClock.uptimeMillis() + 60_000; SystemClock.uptimeMillis() < end && asked == 0; SystemClock.sleep(2000)) asked = lines("CctTransportBackend", "Making request to").length;
        SystemClock.sleep(asked > 0 ? 8000 : 0);
        for (String l : lines("CctTransportBackend", "Making request to")) Log.i(TAG, "carrier: " + l);
        for (String l : lines("CctTransportBackend", "Status Code")) Log.i(TAG, "carrier: " + l);
        int nowhere = lines("BackendRegistry", "").length;
        long sent = TrafficStats.getUidTxBytes(Process.myUid()) - sentBefore;
        Log.i(TAG, "usage reports: " + kept + " kept, " + jobs + " jobs to send them, " + asked + " requests made, " + sent
                + " bytes sent by the app in all, " + kept() + " kept at the end, " + nowhere + " lines that there is nowhere to send");
        assertEquals("reports kept on the phone", 0, kept);
        assertEquals("jobs waiting to send them", 0, jobs);
        assertEquals("requests made by the carrier", 0, asked);
        assertEquals("bytes sent by the app", 0, sent);
        assertTrue("the library tried, so the silence means something", nowhere > 0);
    }

    @Test public void b_facesAreStillBlurred() throws Exception {
        File made = new File(app.getCacheDir(), "reports-blurred.mp4");
        Method blur = null;
        for (Method m : QuickEditRunner.class.getDeclaredMethods()) if (m.getName().equals("blurFaces")) blur = m;
        blur.setAccessible(true);
        Supplier<String> src = clip::getPath;
        Map<String, Double> values = new HashMap<>();
        Object said = blur.invoke(null, app, src, facts, values, app.getCacheDir(), 1L, made, null);
        MediaFacts f = MediaProbe.read(made.getPath(), made.getName(), made.length());
        double left = f == null ? 1 : faces(made);
        Log.i(TAG, "face blur: " + made.length() + " bytes, said " + said + ", a face in " + Math.round(left * 100) + " % of the looks afterwards");
        assertTrue("a blurred film: " + f, f != null && Math.abs(f.seconds() - facts.seconds()) < 0.4);
        assertTrue("no face is found in it: " + left, left < 0.1);
    }

    /** What the floating webcam's character and the Avatar room use: the front camera into the live detector. */
    @Test public void c_theFaceCameraStillReads() {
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

    /** Reports in the carrier's store; 0 when it has none. */
    private int kept() {
        File f = app.getDatabasePath(STORE);
        if (!f.exists()) return 0;
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(f.getPath(), null, SQLiteDatabase.OPEN_READONLY);
             Cursor c = db.rawQuery("SELECT count(*) FROM events", null)) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        }
    }

    /** This app's own log lines of one part of the carrier (never the lines that hold its address book). */
    private String[] lines(String part, String with) throws Exception {
        String tag = part.equals("BackendRegistry") ? part : "TransportRuntime." + part;
        StringBuilder out = new StringBuilder();
        for (String l : shell("logcat -d -v time -s " + tag + ":V").split("\n")) {
            if (l.contains(tag) && l.contains(with) && l.contains(String.valueOf(Process.myPid()))) out.append(l.trim()).append('\n');
        }
        return out.length() == 0 ? new String[0] : out.toString().split("\n");
    }

    private String shell(String cmd) throws Exception {
        try (ParcelFileDescriptor p = ins.getUiAutomation().executeShellCommand(cmd);
             InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(p)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            return o.toString("UTF-8");
        }
    }
}
