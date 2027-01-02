package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** STATE walk (STU-strikefreeze), films with a webcam that go by their layers, as made today: see {@link StateWalkLateSound}. */
@RunWith(AndroidJUnit4.class)
public final class StateWalkLateSoundLanesTest extends StateWalkLateSound {
    @Test public void noCut() throws Exception { walk("walk-sound-webcam", true, true, 4, 0.6, (h, f) -> { }); }

    @Test public void twiceAsFast() throws Exception { walk("walk-sound-fast", true, true, 4, 1.6, (h, f) -> f.speed(0, "2x", 2f)); }
}
