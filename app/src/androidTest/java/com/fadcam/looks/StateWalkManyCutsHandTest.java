package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** {@link StateWalkManyCuts}: five words struck out by hand. */
@RunWith(AndroidJUnit4.class)
public final class StateWalkManyCutsHandTest extends StateWalkManyCuts {
    @Test public void fiveStruckByHand() throws Exception { byHand("walk-many-cuts-hand", false); }

    @Test public void fiveStruckByHandFromTheBeginning() throws Exception { byHand("walk-many-cuts-hand-start", true); }
}
