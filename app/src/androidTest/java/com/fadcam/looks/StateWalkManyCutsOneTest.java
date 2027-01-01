package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** {@link StateWalkManyCuts}: one word in the middle cut out by Joybot. */
@RunWith(AndroidJUnit4.class)
public final class StateWalkManyCutsOneTest extends StateWalkManyCuts {
    @Test public void joybotCutsOneInTheMiddle() throws Exception { joybot("walk-many-cuts-joybot-one", false, ONE); }
}
