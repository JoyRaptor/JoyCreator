package com.fadcam.looks;

import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** STATE walk, STU-maskwhere piece 1: what a mask on a visualizer costs in time when the film is made. See {@link StateWalkMaskVisualizerRoadsTest}. */
@RunWith(AndroidJUnit4.class)
public final class StateWalkMaskVisualizerTimeTest {
    /** No limit here: the figures are read by a person. Two lengths of each, so that starting and finishing do not count. */
    @Test public void whatTheCutCostsInTime() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-mask-roads-time")) {
            timed(h, false, 2);   // the first one of all also warms up
            long[] plain = {timed(h, false, 2), timed(h, false, 8)}, masked = {timed(h, true, 2), timed(h, true, 8)};
            h.look.info("a minute of film, reckoned from 6 s: " + (plain[1] - plain[0]) / 100 + " s without the mask, " + (masked[1] - masked[0]) / 100 + " s with it");
            h.end();
        }
    }

    private static long timed(StateWalkMaskHand h, boolean masked, int seconds) throws Exception {
        h.open(StateWalkMaskVisualizerRoadsTest.film("time", "hypno", false, seconds, masked ? 0.4f : 0, 0.36f));
        long from = SystemClock.elapsedRealtime();
        h.export();
        long took = SystemClock.elapsedRealtime() - from;
        h.look.info(seconds + " s of film " + (masked ? "with" : "without") + " the mask: " + took + " ms");
        return took;
    }
}
