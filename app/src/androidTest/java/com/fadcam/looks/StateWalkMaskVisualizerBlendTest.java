package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.BlendModes;

import org.junit.Test;
import org.junit.runner.RunWith;

/** STATE walk, STU-maskwhere piece 1: a visualizer mixed in with Difference, with a mask, and two pictures over it. See {@link StateWalkMaskVisualizerTest}; a class of its own for the time it takes. */
@RunWith(AndroidJUnit4.class)
public final class StateWalkMaskVisualizerBlendTest {
    @Test public void mixedInWithDifference() throws Exception { StateWalkMaskVisualizerTest.stacked("walk-mask-viz-blend", BlendModes.DIFFERENCE); }
}
