package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** STATE walk (STU-strikefreeze), the films that go the plain way through the export: see {@link StateWalkLateSound}. */
@RunWith(AndroidJUnit4.class)
public final class StateWalkLateSoundTest extends StateWalkLateSound {
    @Test public void oldOrder() throws Exception { walk("walk-sound-old-order", true, false, 4, 0.6, (h, f) -> { }); }

    @Test public void wordsStruck() throws Exception {
        walk("walk-sound-struck", true, true, 4, 0.6, (h, f) -> StateWalkStrikeFreeze.struck(h, f, StateWalkStrikeFreeze.THREE));
    }

    /** What the others are held against. */
    @Test public void noWebcam() throws Exception { walk("walk-sound-alone", false, true, 4, 0.6, (h, f) -> { }); }
}
