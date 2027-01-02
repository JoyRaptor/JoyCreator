package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.BlendModes;

import org.junit.Test;
import org.junit.runner.RunWith;

/** STATE walk, STU-maskwhere piece 1: a visualizer with a mask, and two pictures over it that stay as they were. See {@link StateWalkMaskVisualizerTest}; a class of its own for the time it takes. */
@RunWith(AndroidJUnit4.class)
public final class StateWalkMaskVisualizerStackTest {
    @Test public void whatLiesOverItStaysAsItWas() throws Exception { StateWalkMaskVisualizerTest.stacked("walk-mask-viz-stack", BlendModes.NORMAL); }
}
