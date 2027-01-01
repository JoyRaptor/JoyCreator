package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** STATE walk (STU-strikefreeze): a webcam over a film without one cut, in a project from before layers had their true order, and in one of today. */
@RunWith(AndroidJUnit4.class)
public final class StateWalkLateOldOrderTest extends StateWalkStrikeFreeze {
    private static final long[][] NONE = {};

    @Test public void oldOrder() throws Exception { walk("walk-late-old-order", true, false, NONE, (h, f, cuts) -> { }); }

    @Test public void trueOrder() throws Exception { walk("walk-late-true-order", true, true, NONE, (h, f, cuts) -> { }); }
}
