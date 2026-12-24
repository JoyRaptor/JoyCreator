package com.fadcam.services;

import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.media.FileLine;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The storage takes six seconds to give each next file of a take: the picture does not stand still for it. */
@RunWith(AndroidJUnit4.class)
public class SlowCardTest {
    private TakeTrouble t;

    @Before public void ready() {
        t = new TakeTrouble();
        FileLine.slowOpenForTest = 6000;
    }

    @After public void back() {
        FileLine.slowOpenForTest = 0;
        if (t != null) t.back();
    }

    @Test public void camera() throws Exception {
        long began = System.currentTimeMillis();
        List<TakeTrouble.Piece> all = film(true, 120);
        // Detect is told where the second file begins: at the cut, not six seconds later when the card has opened it.
        double at = -1;
        Process p = Runtime.getRuntime().exec(new String[]{"logcat", "-d", "-v", "epoch", "-s", "RecordingService:D"});
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
            for (String l; (l = r.readLine()) != null; ) {
                Matcher m = Pattern.compile("^\\s*(\\d+)\\..*File 2 begins at (\\d+) ms").matcher(l);
                if (m.find() && Long.parseLong(m.group(1)) * 1000 >= began) at = Long.parseLong(m.group(2)) / 1000.0;
            }
        }
        assertTrue("the second file is said to begin at " + at + ": " + all, Math.abs(at - all.get(0).length()) < 3);
    }

    @Test public void screen() throws Exception { film(false, 80); }

    private List<TakeTrouble.Piece> film(boolean camera, int seconds) throws Exception {
        List<TakeTrouble.Piece> all = LongTakeTest.many(t, camera, seconds, 2);
        for (TakeTrouble.Piece p : all) {
            // A slow emulator draws its own screen only every second or two; standing still for the card is six.
            assertTrue("the picture stood still in " + p, p.pictureHole < 4);
        }
        return all;
    }
}
