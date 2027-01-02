package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** STATE walk, STU-maskwhere piece 1: {@link StateWalkMaskVisualizerRoadsTest} for a see-through look; a class of its own for the time it takes. */
@RunWith(AndroidJUnit4.class)
public final class StateWalkMaskVisualizerRoadsGlowTest {
    @Test public void aSeeThroughLook() throws Exception { StateWalkMaskVisualizerRoadsTest.roads("walk-mask-roads-glow", "neon-bars", true); }
}
