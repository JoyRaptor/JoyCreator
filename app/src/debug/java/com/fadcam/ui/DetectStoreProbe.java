package com.fadcam.ui;

import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.util.Log;

import com.fadcam.SharedPreferencesManager;
import com.fadcam.forensics.data.local.ForensicsDatabase;
import com.fadcam.forensics.service.DigitalForensicsEventRecorder;
import com.fadcam.forensics.service.DigitalForensicsIndexer;
import com.fadcam.motion.domain.detector.EfficientDetLite1Detector.DetectionResult;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.function.IntConsumer;

import cc.joycreator.takes.TakeFile;

/**
 * DEBUG BUILDS ONLY, throwaway emulator only. Detect's store: opened with the app killed at a chosen step of a move, and films
 * renamed before the Library ever listed them. {@code tools/cloud/emulator/scripts/detect_store.sh} walks it.
 * {@code -e room detect-store --es do open|renamed [--ei stop <step>]}; answers under tag DetectStore.
 */
final class DetectStoreProbe {
    private static final String TAG = "DetectStore";

    private DetectStoreProbe() {}

    static void run(Context c, Intent i) {
        String step = String.valueOf(i.getStringExtra("do"));
        int stop = i.getIntExtra("stop", 0);
        new Thread(() -> {
            try {
                if (stop > 0) killAt(stop);
                if ("open".equals(step)) Log.i(TAG, "opened: " + count(c, "SELECT COUNT(*) FROM ai_event") + " moments");
                if ("renamed".equals(step)) renamed(c);
            } catch (Throwable e) {
                Log.e(TAG, "CHECK " + step + ": FAIL " + e, e);
            }
            Log.i(TAG, "done " + step);
        }, TAG).start();
    }

    /** By name, so that this file also builds against the store as it was before it had steps. */
    private static void killAt(int stop) throws Exception {
        try {
            Field f = Class.forName("com.fadcam.forensics.data.local.StoreMove").getDeclaredField("atStep");
            f.setAccessible(true);
            f.set(null, (IntConsumer) n -> {
                if (n != stop) return;
                Log.i(TAG, "killed at step " + n);
                android.os.SystemClock.sleep(150);
                android.os.Process.killProcess(android.os.Process.myPid());
                android.os.SystemClock.sleep(10_000);
            });
        } catch (ClassNotFoundException e) {
            Log.i(TAG, "this build's store has no steps");
        }
    }

    private static int count(Context c, String sql, Object... with) {
        try (Cursor q = ForensicsDatabase.getInstance(c).getOpenHelper().getReadableDatabase().query(sql, with)) {
            return q.moveToFirst() && !q.isNull(0) ? q.getInt(0) : -1;
        }
    }

    private static int moments(Context c, File film) {
        return count(c, "SELECT COUNT(*) FROM ai_event e JOIN media_asset m ON m.media_uid=e.media_uid WHERE m.current_uri=?", link(film));
    }

    private static String link(File f) { return Uri.fromFile(f).toString(); }

    private static void check(String what, boolean ok, String more) {
        Log.i(TAG, "CHECK " + what + ": " + (ok ? "PASS" : "FAIL") + " (" + more + ")");
    }

    private static List<TakeFile> list(File... films) {
        TakeFile[] v = new TakeFile[films.length];
        for (int k = 0; k < v.length; k++) v[k] = new TakeFile(Uri.fromFile(films[k]), films[k].getName(), films[k].length(), films[k].lastModified());
        return Arrays.asList(v);
    }

    /** A take of six seconds: someone is seen while the file is still growing, and then it is finished. */
    private static File take(Context c, String name, boolean ended, int tail) throws Exception {
        File dir = new File(c.getExternalFilesDir(null), "Joy Creator/Camera/Back");
        dir.mkdirs();
        File f = new File(dir, name);
        byte[] whole = Files.readAllBytes(new File(c.getFilesDir(), "seed/take.mp4").toPath());
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(whole, 0, whole.length / 2); }
        DigitalForensicsEventRecorder r = new DigitalForensicsEventRecorder(c);
        long began = System.currentTimeMillis();
        for (int at = 500; at <= 5300; at += 1600) {
            while (System.currentTimeMillis() - began < at) Thread.sleep(20);
            r.onDetections(link(f), at, Collections.singletonList(new DetectionResult(1, "person", "PERSON", 0.8f, 0.5f, 0.5f, 0.3f, 0.6f)),
                    null, false, 0, "landscape", false);
        }
        while (System.currentTimeMillis() - began < 6000) Thread.sleep(20);
        try (FileOutputStream o = new FileOutputStream(f, true)) {
            o.write(whole, whole.length / 2, whole.length - whole.length / 2);
            byte[] free = new byte[8 + tail];            // a size of its own
            free[3] = (byte) free.length; free[4] = 'f'; free[5] = 'r'; free[6] = 'e'; free[7] = 'e';
            o.write(free);
        }
        if (ended) r.flush(6000);
        Field x = DigitalForensicsEventRecorder.class.getDeclaredField("ioExecutor");
        x.setAccessible(true);
        ((ExecutorService) x.get(r)).submit(() -> { }).get();
        return f;
    }

    private static File rename(File f, String to) {
        File now = new File(f.getParentFile(), to);
        if (!f.renameTo(now)) throw new IllegalStateException("not renamed");
        return now;
    }

    private static void renamed(Context c) throws Exception {
        SharedPreferencesManager p = SharedPreferencesManager.getInstance(c);
        p.setDigitalForensicsEnabled(true);
        p.setDfEvidenceCollectionEnabled(true);
        p.setDfCaptureScope("both");
        DigitalForensicsIndexer x = new DigitalForensicsIndexer(c);

        File a = take(c, "TEST a.mp4", true, 1);
        Thread.sleep(9000);                                // the app has seen the take end
        File a2 = rename(a, "TEST a renamed.mp4");
        x.index(list(a2));
        check("a film renamed before it was ever listed keeps its moments", moments(c, a2) == 1, moments(c, a2) + " of 1");

        File b = take(c, "TEST b.mp4", false, 2);          // as when the app is killed at the end
        File b2 = rename(b, "TEST b renamed.mp4");
        x.index(list(a2, b2));
        check("so does one the app never saw end", moments(c, b2) == 1, moments(c, b2) + " of 1");

        File d = take(c, "TEST d.mp4", false, 3);
        File d2 = rename(d, "TEST d renamed.mp4");
        ForensicsDatabase.getInstance(c).getOpenHelper().getWritableDatabase().execSQL(
                "INSERT INTO media_asset(media_uid,current_uri,display_name,size_bytes,duration_ms,first_seen_at,last_seen_at,link_status)"
                        + " VALUES('orphaned-before',?,'TEST d renamed.mp4',?,6000,1,1,'NEW')", new Object[]{link(d2), d2.length()});
        x.index(list(a2, b2, d2));
        check("one that lost them in an earlier version has them back", moments(c, d2) == 1, moments(c, d2) + " of 1");

        File e = take(c, "TEST e.mp4", false, 4);
        File other = new File(e.getParentFile(), "TEST other.mp4");
        try (FileInputStream in = new FileInputStream(a2); FileOutputStream o = new FileOutputStream(other)) {
            byte[] all = new byte[(int) a2.length()];
            if (in.read(all) != all.length) throw new IllegalStateException("short read");
            o.write(all);
        }
        other.setLastModified(e.lastModified() + 60_000);  // made a minute later: another film
        if (!e.delete()) throw new IllegalStateException("not deleted");
        x.index(list(a2, b2, d2, other));
        check("another film does not get a deleted film's moments", moments(c, other) == 0, moments(c, other) + " of 0");
        check("and nobody lost theirs", moments(c, a2) == 1 && moments(c, b2) == 1, moments(c, a2) + " and " + moments(c, b2));
        File f = take(c, "TEST f.mp4", true, 5);
        x.index(list(a2, b2, d2, other, f));
        check("a film nobody renamed keeps its own", moments(c, f) == 1, moments(c, f) + " of 1");
    }
}
