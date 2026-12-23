package com.fadcam.ui.capture;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import com.fadcam.dualcam.DualCameraConfig.PipPosition;
import com.fadcam.dualcam.DualCameraConfig.PipSize;

import org.junit.Test;

public class BothRuleTest {
    /** The recorder's own sums: a share of the width, the same share of the height, the margin as a share of each side. */
    @Test public void theBoxLiesWhereTheFilmHasIt() {
        assertArrayEquals(new float[]{1080 - 108 - 324, 1920 - 192 - 576, 1080 - 108, 1920 - 192},
                BothRule.seat(1080, 1920, 1080, 1920, PipPosition.BOTTOM_RIGHT, PipSize.MEDIUM, 108), 0.5f);
        assertArrayEquals(new float[]{108, 192, 108 + 216, 192 + 384},
                BothRule.seat(1080, 1920, 1080, 1920, PipPosition.TOP_LEFT, PipSize.SMALL, 108), 0.5f);
    }

    @Test public void barsRoundTheFilmAreNotTheFilm() {
        assertArrayEquals(new float[]{648, 180, 1080, 180 + 768},
                BothRule.seat(1080, 2280, 1080, 1920, PipPosition.TOP_RIGHT, PipSize.LARGE, 0), 0.5f);
        assertArrayEquals(new float[]{180, 648, 180 + 768, 1080},
                BothRule.seat(2280, 1080, 1920, 1080, PipPosition.BOTTOM_LEFT, PipSize.LARGE, 0), 0.5f);
    }

    @Test public void aFingerPutsItInACorner() {
        assertEquals(PipPosition.TOP_LEFT, BothRule.corner(100, 100, 1000, 2000));
        assertEquals(PipPosition.TOP_RIGHT, BothRule.corner(900, 900, 1000, 2000));
        assertEquals(PipPosition.BOTTOM_LEFT, BothRule.corner(400, 1100, 1000, 2000));
        assertEquals(PipPosition.BOTTOM_RIGHT, BothRule.corner(600, 1900, 1000, 2000));
    }

    @Test public void aPinchSizesIt() {
        assertEquals(PipSize.LARGE, BothRule.size(PipSize.SMALL, 3f));
        assertEquals(PipSize.MEDIUM, BothRule.size(PipSize.SMALL, 1.5f));
        assertEquals(PipSize.SMALL, BothRule.size(PipSize.LARGE, 0.4f));
        assertEquals("a trembling finger changes nothing", PipSize.MEDIUM, BothRule.size(PipSize.MEDIUM, 1.1f));
    }
}
