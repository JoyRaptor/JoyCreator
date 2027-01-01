package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** STATE walk (STU-strikefreeze), words struck, no webcam: see {@link StateWalkStrikeFreeze}. */
@RunWith(AndroidJUnit4.class)
public final class StateWalkStrikeTest extends StateWalkStrikeFreeze {
    @Test public void one() throws Exception { walk("walk-strike-1", false, ONE, StateWalkStrikeFreeze::struck); }

    @Test public void three() throws Exception { walk("walk-strike-3", false, THREE, StateWalkStrikeFreeze::struck); }

    @Test public void eightWords() throws Exception { walk("walk-strike-8", false, eight(), StateWalkStrikeFreeze::struck); }
}
