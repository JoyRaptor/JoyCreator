package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** STATE walk (STU-strikefreeze), the same cut by Joybot, no webcam: see {@link StateWalkStrikeFreeze}. */
@RunWith(AndroidJUnit4.class)
public final class StateWalkStrikeJoybotTest extends StateWalkStrikeFreeze {
    @Test public void three() throws Exception { walk("walk-strike-joybot-3", false, THREE, StateWalkStrikeFreeze::joybot); }

    @Test public void eightCuts() throws Exception { walk("walk-strike-joybot-8", false, eight(), StateWalkStrikeFreeze::joybot); }
}
