package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** STATE walk (STU-strikefreeze), eight words struck under a webcam, and three cut by Joybot: see {@link StateWalkStrikeFreeze}. */
@RunWith(AndroidJUnit4.class)
public final class StateWalkStrikeCamEightTest extends StateWalkStrikeFreeze {
    @Test public void eightWords() throws Exception { walk("walk-strike-cam-8", true, eight(), StateWalkStrikeFreeze::struck); }

    @Test public void byJoybot() throws Exception { walk("walk-strike-cam-joybot", true, THREE, StateWalkStrikeFreeze::joybot); }
}
