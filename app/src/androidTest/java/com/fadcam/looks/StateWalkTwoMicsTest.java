package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** STATE walk (STU-botlanes), two people and music: see {@link StateWalkTwoMics}. */
@RunWith(AndroidJUnit4.class)
public final class StateWalkTwoMicsTest extends StateWalkTwoMics {
    @Test public void aTalkOfTwo() throws Exception {
        walk("walk-mics", 1f, 5500, new Mic("one", 0, 6500, 1f, false, 650, 1650, 3200, 4700), new Mic("two", 0, 6500, 1f, false, 1150, 2150, 3700, 5600));
    }
}
