package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** STATE walk (STU-strikefreeze), the same cut with the blade: see {@link StateWalkStrikeFreeze}. */
@RunWith(AndroidJUnit4.class)
public final class StateWalkStrikeBladeTest extends StateWalkStrikeFreeze {
    @Test public void alone() throws Exception { walk("walk-strike-blade", false, THREE_LONGER, StateWalkStrikeFreeze::blade); }

    @Test public void underAWebcam() throws Exception { walk("walk-strike-cam-blade", true, THREE_LONGER, StateWalkStrikeFreeze::blade); }
}
