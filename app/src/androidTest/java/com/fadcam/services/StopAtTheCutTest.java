package com.fadcam.services;

import static org.junit.Assert.assertTrue;

import android.accessibilityservice.AccessibilityService;
import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.media.FileLine;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

/**
 * Stop is pressed while the take's next file is still being opened by a slow card. What was filmed since the cut is in that
 * file. Before, the screen's recorder had let go of its film by then, so the next file was never asked for and those
 * seconds were lost.
 */
@RunWith(AndroidJUnit4.class)
public class StopAtTheCutTest {
    private static final int SLOW_MS = 9000, AFTER_THE_CUT_MS = 5000;
    private TakeTrouble t;

    @Before public void ready() {
        t = new TakeTrouble();
    }

    @After public void back() {
        FileLine.slowOpenForTest = 0;
        if (t != null) t.back();
    }

    @Test public void screen() throws Exception { stopAtTheCut(false); }

    @Test public void camera() throws Exception { stopAtTheCut(true); }

    private void stopAtTheCut(boolean camera) throws Exception {
        t.pieces(camera ? 3 : 1);
        // The card is slow from the second file on. With the first file slow too the camera's take is given up before it
        // begins: it waits 8 s for its first picture and this card needs 9 to open a file (run 52613771529). That is
        // another matter than the cut, and is written down in tasks/FR1_ENGINE_NOTES.md.
        if (!camera) FileLine.slowOpenForTest = SLOW_MS;
        t.go(camera, true);
        t.filming();
        FileLine.slowOpenForTest = SLOW_MS;
        long began = SystemClock.elapsedRealtime();
        Object takeFilm = TakeTrouble.field(TakeTrouble.film(camera), "film");
        assertTrue("the first file never got full", t.until(240, () -> {
            if (!camera) t.rig.ins.getUiAutomation().performGlobalAction(SystemClock.elapsedRealtime() / 1000 % 2 == 0
                    ? AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS : AccessibilityService.GLOBAL_ACTION_HOME);
            return (Integer) TakeTrouble.field(takeFilm, "number") >= 2;
        }));
        SystemClock.sleep(AFTER_THE_CUT_MS);       // filmed into the file the card has not opened yet
        double asked = (SystemClock.elapsedRealtime() - began) / 1000.0;
        t.go(camera, false);
        SystemClock.sleep(SLOW_MS + 12_000);
        List<TakeTrouble.Piece> all = t.kept();
        assertTrue("the file after the cut is missing: " + all, all.size() >= 2);
        TakeTrouble.Piece last = all.get(all.size() - 1);
        assertTrue("nothing of the seconds after the cut: " + last, last.length() > AFTER_THE_CUT_MS / 1000.0 - 2.5);
        assertTrue("LOST: " + TakeTrouble.seconds(all) + " s kept of " + asked + ": " + all, TakeTrouble.seconds(all) > asked - 3);
    }
}
