package com.fadcam.ui.player.edit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Instrumentation;
import android.app.UiAutomation;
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

import androidx.test.platform.app.InstrumentationRegistry;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;

/** Watches the carrier of the face library's usage reports: its store, its jobs and its log lines; the app's bytes are told, not judged. */
final class ReportWatch {
    private static final String TAG = "AvatarEmu";
    private static final String STORE = "com.google.android.datatransport.events";
    private static final String CARRIER = "com.google.android.datatransport";
    private final Instrumentation ins = InstrumentationRegistry.getInstrumentation();
    private final Context app = ins.getTargetContext().getApplicationContext();

    private final long sentBefore = TrafficStats.getUidTxBytes(Process.myUid());
    private final int keptBefore = kept();
    private int kept, jobs, asked, nowhere;

    /** After the last report was handed over: a little over a minute. What was seen goes to the log; nothing is judged yet. */
    void watch() throws Exception {
        SystemClock.sleep(3000);
        kept = kept();
        for (JobInfo j : ((JobScheduler) app.getSystemService(Context.JOB_SCHEDULER_SERVICE)).getAllPendingJobs()) {
            if (!j.getService().getClassName().startsWith(CARRIER)) continue;
            jobs++;
            // Half a minute is what it waits by itself; the system may take longer, so it is asked to start now.
            Log.i(TAG, "a job to send: waits " + j.getMinLatencyMillis() + " ms; " + shell("cmd jobscheduler run -f " + app.getPackageName() + " " + j.getId()).trim());
        }
        for (long end = SystemClock.uptimeMillis() + 60_000; SystemClock.uptimeMillis() < end && asked == 0; SystemClock.sleep(2000)) asked = lines("CctTransportBackend", "Making request to").length;
        String[] answers = {};
        for (long end = SystemClock.uptimeMillis() + 30_000; asked > 0 && answers.length == 0 && SystemClock.uptimeMillis() < end; SystemClock.sleep(2000)) answers = lines("CctTransportBackend", "Status Code");
        SystemClock.sleep(asked > 0 ? 3000 : 0);                // (the sent reports are taken out of the store)
        for (String l : lines("CctTransportBackend", "Making request to")) Log.i(TAG, "carrier: " + l.replaceAll("\\?.*", ""));
        for (String l : answers) Log.i(TAG, "carrier: " + l);
        nowhere = lines("BackendRegistry", "").length;
        Log.i(TAG, "usage reports: " + keptBefore + " kept before, " + kept + " kept after the detector, " + jobs + " jobs to send them, " + asked
                + " requests made, " + answers.length + " answers, " + kept() + " kept at the end, " + nowhere + " lines that there is nowhere to send, "
                + (TrafficStats.getUidTxBytes(Process.myUid()) - sentBefore) + " bytes sent by the app in all");
    }

    void nothingIsSent() {
        assertEquals("reports kept on the phone", 0, kept);
        assertEquals("jobs waiting to send them", 0, jobs);
        assertEquals("requests made by the carrier", 0, asked);
        assertTrue("the library tried, so the silence means something", nowhere > 0);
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
        try (ParcelFileDescriptor p = ins.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).executeShellCommand(cmd);
             InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(p)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            return o.toString("UTF-8");
        }
    }
}
