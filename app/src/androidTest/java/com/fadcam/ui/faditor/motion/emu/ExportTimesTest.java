package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.UiAutomation;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.SystemClock;

import androidx.core.content.FileProvider;
import androidx.lifecycle.Lifecycle;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.export.ExportService;
import com.fadcam.ui.faditor.export.ExportSheetParts;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;

import cc.joycreator.avatar.emu.PiecedSound;

/**
 * STU-aacindex: ten seconds cut from a picked film of three hours as our recorders write them. It has no table of times, so its sound is
 * read from end to end before the export begins; that was done on the export's main thread, and Cancel waited for it.
 */
@RunWith(AndroidJUnit4.class)
public class ExportTimesTest extends ExportWalk {
    private static final String READER = "faditor-audio-t";   // as Linux keeps it: fifteen letters
    private static final int HOURS = 3;

    private FaditorProject cut(File f) {
        Uri picked = FileProvider.getUriForFile(app, app.getPackageName() + ".provider", f);
        assertEquals("content", picked.getScheme());
        Clip c = new Clip(picked, HOURS * 3_600_000L);
        c.setInPointMs(0);
        c.setOutPointMs(10_000);
        FaditorProject p = new FaditorProject("TEST export times");
        p.getTimeline().addClip(c);
        return p;
    }

    /** A new one each time: the export's process lives on between two exports, and what it has read once it knows. */
    private File longFilm() throws Exception {
        File[] old = app.getFilesDir().listFiles((d, n) -> n.startsWith("TEST_latesound_hours"));
        if (old != null) for (File f : old) f.delete();
        long t0 = SystemClock.uptimeMillis();
        File f = PiecedSound.make(app, "hours" + t0, HOURS * 60, true);
        MotionEmu.log("export-times: " + HOURS + " hours in pieces, " + f.length() / 1024 + " KB, made in " + (SystemClock.uptimeMillis() - t0) + " ms");
        return f;
    }

    /** The sound alone, by the service, in its own process. */
    private void ask(FaditorProject p, String name) throws Exception {
        File copy = new File(app.getFilesDir(), "faditor/export_snapshot_" + System.nanoTime() + ".json");
        try (FileOutputStream o = new FileOutputStream(copy)) { o.write(new ProjectStorage(app).toJson(p).getBytes(StandardCharsets.UTF_8)); }
        app.startForegroundService(new Intent(app, ExportService.class).setAction(ExportService.ACTION_START_EXPORT)
                .putExtra(ExportService.EXTRA_PROJECT_SNAPSHOT_PATH, copy.getPath()).putExtra(ExportService.EXTRA_AUDIO_ONLY, true)
                .putExtra(ExportService.EXTRA_OUTPUT_FILE_NAME, name));
    }

    private boolean reading() {
        File[] all = new File("/proc/" + exportPid() + "/task").listFiles();
        if (all == null) return false;
        for (File t : all) {
            try { if (READER.equals(text(new File(t, "comm")).trim())) return true; } catch (java.io.IOException gone) { }
        }
        return false;
    }

    /** Since when it reads. */
    private long readingNow() throws Exception {
        waitUntil("the times are read on a thread of their own", 30, this::reading);
        assertEquals("the export has not begun", 0, count(STARTED));
        assertTrue("its notice is there:\n" + notices(), !notices().isEmpty());
        return SystemClock.uptimeMillis();
    }

    private void readToTheEnd(String who, long since) throws Exception {
        waitUntil("the reading ends", 240, () -> !reading());
        MotionEmu.log("export-times: " + who + ": read for " + (SystemClock.uptimeMillis() - since) + " ms");
    }

    private void tenSeconds(Intent done) throws Exception {
        File f = new File(done.getStringExtra(ExportService.EXTRA_OUTPUT_PATH));
        assertEquals("ten seconds of sound", 10_000, lengthOf(f), 150);
    }

    @Test public void cancelledWhileItReads() throws Exception {
        FaditorProject p = cut(longFilm());
        String before = notices();
        ask(p, "TEST_times_cancelled");
        long since = readingNow(), asked = SystemClock.uptimeMillis();
        ExportSheetParts.stop(app);
        waitFor(CANCELLED, 30);
        long took = SystemClock.uptimeMillis() - asked;
        boolean still = reading();
        MotionEmu.log("export-times: Cancel was told after " + took + " ms, still reading: " + still);
        assertTrue("Cancel did not wait for the reading", still);
        readToTheEnd("cancelled", since);
        Thread.sleep(3000);
        assertEquals("no export begins", 0, count(STARTED) + count(COMPLETED) + count(ERROR));
        assertEquals("nothing waits to be carried on", 0, jobsOnTheList());
        assertNoHalfFilm(exportsFolder());
        assertEquals("no notice is left", before, notices());

        ask(p, "TEST_times_next");
        tenSeconds(waitFor(COMPLETED, 240));
        assertEquals("one export", 1, count(COMPLETED));
    }

    @Test public void twoKeepTheirOrder() throws Exception {
        int[] queued = {0};
        BroadcastReceiver q = new BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) { queued[0]++; } };
        androidx.core.content.ContextCompat.registerReceiver(app, q, new IntentFilter(ExportService.ACTION_EXPORT_QUEUED), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);
        try {
            File own = PiecedSound.make(app, "minute", 1, false);
            ask(cut(longFilm()), "TEST_times_first");
            long since = readingNow();
            ask(cut(own), "TEST_times_second");
            waitUntil("the second waits", 20, () -> queued[0] == 1);
            assertEquals("neither has begun", 0, count(STARTED));
            readToTheEnd("the first of two", since);
            waitUntil("both are made", 240, () -> count(COMPLETED) == 2);
            StringBuilder order = new StringBuilder();
            synchronized (told) {
                for (Intent i : told) if (STARTED.equals(i.getAction()) || COMPLETED.equals(i.getAction())) {
                    String path = String.valueOf(i.getStringExtra(ExportService.EXTRA_OUTPUT_PATH));
                    order.append(STARTED.equals(i.getAction()) ? "began " : "made ").append(path.contains("TEST_times_first") ? "first" : path.contains("TEST_times_second") ? "second" : path).append("; ");
                    if (COMPLETED.equals(i.getAction())) tenSeconds(i);
                }
            }
            assertEquals("began first; made first; began second; made second; ", order.toString());
        } finally {
            app.unregisterReceiver(q);
        }
    }

    @Test public void leftAndTurnedWhileItReads() throws Exception {
        ask(cut(longFilm()), "TEST_times_left");
        long since = readingNow();
        sc.moveToState(Lifecycle.State.CREATED);
        sc.moveToState(Lifecycle.State.RESUMED);
        UiAutomation hand = MotionEmu.ins().getUiAutomation();
        try {
            hand.setRotation(UiAutomation.ROTATION_FREEZE_90);
            Thread.sleep(700);
            MotionEmu.log("export-times: left, back and turned after " + (SystemClock.uptimeMillis() - since) + " ms, still reading: " + reading());
            assertEquals("the export has not begun", 0, count(STARTED));
        } finally {
            hand.setRotation(UiAutomation.ROTATION_FREEZE_0);
            hand.setRotation(UiAutomation.ROTATION_UNFREEZE);
        }
        tenSeconds(waitFor(COMPLETED, 240));
        assertEquals("one export, and no fault", 1, count(STARTED) * count(COMPLETED) + count(ERROR));
        sc.onActivity(a -> ed = a);
    }

    /** A film cut off in the middle of a piece, and one that is gone: the export ends, made or with its words, and the next one works. */
    @Test public void brokenFilmsDoNotHoldIt() throws Exception {
        File torn = PiecedSound.make(app, "torn", 2, false), gone = PiecedSound.make(app, "gone", 1, false);
        try (RandomAccessFile f = new RandomAccessFile(torn, "rw")) { f.setLength(f.length() * 3 / 5 + 777); }
        FaditorProject without = cut(gone);
        assertTrue(gone.delete());
        for (FaditorProject p : new FaditorProject[]{cut(torn), without}) {
            synchronized (told) { told.clear(); }
            ask(p, "TEST_times_broken");
            waitUntil("it ends", 120, () -> count(COMPLETED) + count(ERROR) > 0);
            MotionEmu.log("export-times: " + (p == without ? "gone" : "torn") + ": " + (count(COMPLETED) > 0 ? "made" : "ended with its words"));
            if (p != without) tenSeconds(waitFor(COMPLETED, 1));
            waitUntil("nothing reads any more", 30, () -> !reading());
            Thread.sleep(1500);
        }
        synchronized (told) { told.clear(); }
        ask(cut(PiecedSound.make(app, "whole", 1, false)), "TEST_times_after");
        tenSeconds(waitFor(COMPLETED, 120));
    }
}