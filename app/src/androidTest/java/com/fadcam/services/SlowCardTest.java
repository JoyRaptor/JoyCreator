package com.fadcam.services;

import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.media.FileLine;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/** The storage takes three seconds to give each next file of a take: the picture does not stand still for it. */
@RunWith(AndroidJUnit4.class)
public class SlowCardTest {
    private TakeTrouble t;

    @Before public void ready() {
        t = new TakeTrouble();
        FileLine.slowOpenForTest = 3000;
    }

    @After public void back() {
        FileLine.slowOpenForTest = 0;
        if (t != null) t.back();
    }

    @Test public void camera() throws Exception { film(true, 120); }

    @Test public void screen() throws Exception { film(false, 80); }

    private void film(boolean camera, int seconds) throws Exception {
        for (TakeTrouble.Piece p : LongTakeTest.many(t, camera, seconds, 2)) {
            assertTrue("the picture stood still in " + p, p.pictureHole < 2);
        }
    }
}
