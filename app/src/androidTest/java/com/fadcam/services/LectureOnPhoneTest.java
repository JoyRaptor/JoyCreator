package com.fadcam.services;

import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.SharedPreferencesManager;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

/**
 * A real lecture on a real phone, by name only: {@code -e phoneTakes true} (and {@code -e minutes 22}). At the phone's own quality, in files of
 * 500 MB, kept inside the app; it allows nothing, puts the app's choices back and takes away only the files it filmed itself.
 */
@RunWith(AndroidJUnit4.class)
public class LectureOnPhoneTest {
    private TakeTrouble t;

    @Before public void ready() {
        assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("phoneTakes")));
        t = new TakeTrouble();
        t.rig.prefs.setStorageMode(SharedPreferencesManager.STORAGE_MODE_INTERNAL);
    }

    @After public void back() { if (t != null) t.back(); }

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
