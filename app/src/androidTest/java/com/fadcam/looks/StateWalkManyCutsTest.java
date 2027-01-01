package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** {@link StateWalkManyCuts}: five words cut out by Joybot. */
@RunWith(AndroidJUnit4.class)
public final class StateWalkManyCutsTest extends StateWalkManyCuts {
    @Test public void joybotCutsFive() throws Exception { joybot("walk-many-cuts-joybot", false, cuts(false)); }

    @Test public void joybotCutsFiveFromTheBeginning() throws Exception { joybot("walk-many-cuts-joybot-start", true, cuts(true)); }
}
