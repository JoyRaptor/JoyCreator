package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** STATE walk (STU-strikefreeze), words struck under a webcam: see {@link StateWalkStrikeFreeze}. */
@RunWith(AndroidJUnit4.class)
public final class StateWalkStrikeCamTest extends StateWalkStrikeFreeze {
    @Test public void one() throws Exception { walk("walk-strike-cam-1", true, ONE, StateWalkStrikeFreeze::struck); }

    @Test public void three() throws Exception { walk("walk-strike-cam-3", true, THREE, StateWalkStrikeFreeze::struck); }
}
