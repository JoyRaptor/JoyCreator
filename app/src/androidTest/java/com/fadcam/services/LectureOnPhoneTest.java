package com.fadcam.services;

import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.net.Uri;
import android.os.SystemClock;
import android.util.Log;

import androidx.documentfile.provider.DocumentFile;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.SharedPreferencesManager;
import com.fadcam.utils.RecordingStoragePaths;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A real lecture on a real phone, by name only: {@code -e phoneTakes true} (and {@code -e minutes 22}). At the phone's own quality, in files of
 * 500 MB, kept inside the app, or in files of 150 MB in the chosen folder (the second test); it allows nothing, puts the app's choices back and takes away only the files it filmed itself.
 */
@RunWith(AndroidJUnit4.class)
public class LectureOnPhoneTest {
    private TakeTrouble t;
    /** What this test filmed in the chosen folder: not there when it began, a camera film, written since. */
    private final List<DocumentFile> mine = new ArrayList<>();

    @Before public void ready() {
        assumeTrue("SKIPPED: a take on a real phone, only when asked for with phoneTakes", "true".equals(InstrumentationRegistry.getArguments().getString("phoneTakes")));
        t = new TakeTrouble();
        t.rig.prefs.setStorageMode(SharedPreferencesManager.STORAGE_MODE_INTERNAL);
    }

    @After public void back() {
        for (DocumentFile f : mine) f.delete();
        if (t != null) t.back();
    }

    @Test public void aLectureInTheFolder() throws Exception {
        String folder = t.rig.prefs.getCustomStorageUri();
        assumeTrue("SKIPPED: needs a chosen folder", folder != null);
        t.rig.prefs.setStorageMode(SharedPreferencesManager.STORAGE_MODE_CUSTOM);
        Set<Uri> before = new HashSet<>();
        for (DocumentFile f : inFolder(folder)) before.add(f.getUri());
        long wall = System.currentTimeMillis();
        int minutes = Integer.parseInt(InstrumentationRegistry.getArguments().getString("minutes", "8"));
        t.pieces(150);
        t.go(true, true);
        assertTrue("it never began", t.until(40, () -> t.rig.prefs.isRecordingInProgress()));
        SystemClock.sleep(5000);        // the camera is still opening when the app says it films (2.7 s on the Note 9)
        long began = SystemClock.elapsedRealtime();
        double asked;
        try {
            for (int m = 1; m <= minutes; m++) {
                SystemClock.sleep(60_000);
                assertTrue("it stopped after " + m + " minutes: " + t.rig.heard(), t.rig.prefs.isRecordingInProgress());
            }
        } finally {
            asked = (SystemClock.elapsedRealtime() - began) / 1000.0;
            t.go(true, false);
            SystemClock.sleep(15_000);
            for (DocumentFile f : inFolder(folder)) {
                String name = f.getName();
                if (!before.contains(f.getUri()) && name != null && name.matches("(Camera|Front camera|Dual camera) 20.*\\.mp4")
                        && f.lastModified() >= wall) mine.add(f);
            }
        }
        mine.sort(Comparator.comparingLong(DocumentFile::lastModified));
        List<TakeTrouble.Piece> all = new ArrayList<>();
        for (DocumentFile f : mine) {
            TakeTrouble.Piece p = TakeTrouble.read(f.getName(), f.length(), x -> x.setDataSource(t.rig.app, f.getUri(), null));
            Log.i("TakeTrouble", "kept " + p);
            all.add(p);
        }
        assertTrue("it was not split in the folder: " + all, all.size() >= 3);
        for (TakeTrouble.Piece p : all) assertTrue("a hole in " + p, p.soundHole < 0.3 && p.pictureHole < 0.3);
        assertTrue("LOST: " + TakeTrouble.seconds(all) + " s kept of " + asked + ": " + all, TakeTrouble.seconds(all) > asked - 3);
        assertTrue("nothing to say but that it is hot: " + t.rig.heard(), t.rig.heard().equals("nothing") || t.rig.heard().equals("record_phone_hot"));
    }

    private DocumentFile[] inFolder(String folder) {
        DocumentFile dir = RecordingStoragePaths.getSafCategoryDir(t.rig.app, folder, RecordingStoragePaths.Category.CAMERA, false);
        return dir == null ? new DocumentFile[0] : dir.listFiles();
    }

    @Test public void aLecture() throws Exception {
        int minutes = Integer.parseInt(InstrumentationRegistry.getArguments().getString("minutes", "22"));
        t.pieces(500);
        t.go(true, true);
        t.filming();
        long began = SystemClock.elapsedRealtime();
        for (int m = 1; m <= minutes; m++) {
            SystemClock.sleep(60_000);
            assertTrue("it stopped after " + m + " minutes: " + t.rig.heard(), t.rig.prefs.isRecordingInProgress());
            Log.i("Lecture", "minute " + m + ", " + t.rig.fresh().size() + " files, heard " + t.rig.heard());
        }
        double asked = (SystemClock.elapsedRealtime() - began) / 1000.0;
        t.go(true, false);
        SystemClock.sleep(15_000);
        List<TakeTrouble.Piece> all = t.kept();
        for (TakeTrouble.Piece p : all) {
            assertTrue("a hole in " + p, p.soundHole < 0.3 && p.pictureHole < 0.5);
            assertTrue("picture and sound do not end together in " + p, Math.abs(p.pictureTo - p.soundTo) < 0.5);
        }
        assertTrue("LOST: " + TakeTrouble.seconds(all) + " s kept of " + asked + ": " + all, TakeTrouble.seconds(all) > asked - 3);
        assertTrue("nothing to say but that it is hot: " + t.rig.heard(), t.rig.heard().equals("nothing") || t.rig.heard().equals("record_phone_hot"));
    }
}
