package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.media.OldRecorder;
import com.fadcam.opengl.EngineWait;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

/** A phone that is so busy that it draws only four pictures a second: the film is less smooth, and every word is in it. */
@RunWith(AndroidJUnit4.class)
public class SlowPicturesTest {
    private TakeTrouble t;
    private boolean old;

    @Before public void ready() {
        t = new TakeTrouble();
        old = OldRecorder.on(t.rig.app);
        EngineWait.slowForTestMs = 250;
    }

    @After public void back() {
        EngineWait.slowForTestMs = 0;
        if (t == null) return;
        OldRecorder.set(t.rig.app, old);
        t.back();
    }

    @Test public void everyWordIsInIt() throws Exception {
        OldRecorder.set(t.rig.app, false);
        TakeTrouble.Piece p = film();
        assertTrue("words lost at the end: " + p, p.soundTo > p.pictureTo - 1);
        assertTrue("words lost in it: " + p, p.soundHole < 0.3 && p.soundFrom < 0.3);
        assertTrue("it is that slow: " + p, p.pictures > 20 && p.pictures < 150);
        assertEquals("nothing", t.rig.heard());
    }

    /** What the recorder before ours makes of it: for the log only, it is not to be mended. */
    @Test public void whatTheOldOneMadeOfIt() throws Exception {
        OldRecorder.set(t.rig.app, true);
        Log.i("SlowPicturesTest", "old recorder: " + film());
    }

    private TakeTrouble.Piece film() throws Exception {
        t.go(true, true);
        t.filming();
        long began = SystemClock.elapsedRealtime();
        SystemClock.sleep(20_000);
        double asked = (SystemClock.elapsedRealtime() - began) / 1000.0;
        t.go(true, false);
        SystemClock.sleep(15_000);
        List<TakeTrouble.Piece> all = t.kept();
        assertEquals("one file: " + all, 1, all.size());
        assertTrue("LOST: " + all + " of " + asked, all.get(0).pictureTo > asked - 3);
        return all.get(0);
    }
}
