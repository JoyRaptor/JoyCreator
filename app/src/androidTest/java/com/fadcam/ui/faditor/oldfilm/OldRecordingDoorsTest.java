package com.fadcam.ui.faditor.oldfilm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.net.Uri;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.core.content.FileProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** AUD-old: how an old recording comes in, without the editor (its FFmpeg does not run on the cloud emulator). */
@RunWith(AndroidJUnit4.class)
public final class OldRecordingDoorsTest {
    private final Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private final File folder = new File(app.getFilesDir(), "TEST-oldfilm-copies");
    private File film;
    private volatile Runnable offered;
    private volatile long worst;
    private volatile int busy;

    private final OldRecordings.Studio studio = new OldRecordings.Studio() {
        @Override public void offer(long worstMs, @NonNull Runnable putRight) { worst = worstMs; offered = putRight; }
        @Override public boolean swap(@NonNull Uri was, @NonNull Uri now) { return true; }
        @Override public void working(int percent) { busy++; }
        @Override public void failed(boolean noRoom) { }
        @Override public File folder() { return folder; }
    };

    @Before public void ready() throws Exception {
        film = new File(app.getCacheDir(), "TEST-old-recording.mp4");
        try (InputStream in = InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("oldfilm/still_screen_before_1224.mp4"); FileOutputStream out = new FileOutputStream(film)) {
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
        }
    }

    @After public void back() {
        work.shutdownNow();
        film.delete();
        File[] all = folder.listFiles();
        if (all != null) for (File f : all) f.delete();
        folder.delete();
    }

    private Runnable offer(long ms) {
        for (long until = SystemClock.elapsedRealtime() + ms; offered == null && SystemClock.elapsedRealtime() < until; ) SystemClock.sleep(50);
        return offered;
    }

    private void main(Runnable r) { InstrumentationRegistry.getInstrumentation().runOnMainSync(r); }

    /** A film from a folder or another app is a link Android opens for us, not a file. */
    @Test public void aLinkedFilmIsNoticed() {
        Uri link = FileProvider.getUriForFile(app, app.getPackageName() + ".provider", film);
        OldRecordings r = new OldRecordings(app, work, studio);
        main(() -> r.cameIn(link));
        assertNotNull("a linked film was not noticed", offer(8000));
        assertTrue("worst " + worst, worst > 1000);
        offered = null;
        main(() -> r.cameIn(link));
        assertNull("asked twice", offer(1500));
        main(r::close);
    }

    /** The note stands a few seconds, and the editor may be gone by then. */
    @Test public void aNoteOutlivesTheEditor() {
        OldRecordings r = new OldRecordings(app, work, studio);
        main(() -> r.cameIn(Uri.fromFile(film)));
        Runnable tap = offer(8000);
        assertNotNull(tap);
        main(r::close);
        work.shutdownNow();
        main(tap);
        main(() -> r.cameIn(Uri.parse("file:///nowhere.mp4")));
        SystemClock.sleep(500);
        assertEquals("a closed editor is told nothing", 0, busy);
        String[] left = folder.list();
        assertTrue("a copy was begun", left == null || left.length == 0);
    }
}
