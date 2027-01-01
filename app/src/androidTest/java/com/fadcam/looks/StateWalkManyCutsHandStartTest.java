package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** {@link StateWalkManyCuts}: five words struck out by hand, the first from the beginning of the clip. */
@RunWith(AndroidJUnit4.class)
public final class StateWalkManyCutsHandStartTest extends StateWalkManyCuts {
    @Test public void fiveStruckByHandFromTheBeginning() throws Exception { byHand("walk-many-cuts-hand-start", true); }
}
