package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** STATE walk: {@link StateWalkMaskEffectTest} again with the green picture on top mixed in with Multiply. Two seconds: a class has fifteen minutes. */
@RunWith(AndroidJUnit4.class)
public final class StateWalkMaskEffectBlendTest {
    @Test public void underABlendedPicture() throws Exception { StateWalkMaskEffectTest.walk("blended", true, 2000, 500, 1500); }
}