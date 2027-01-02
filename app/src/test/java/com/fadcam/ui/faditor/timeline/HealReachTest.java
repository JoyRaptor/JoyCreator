package com.fadcam.ui.faditor.timeline;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** How near a cut counts as on it: a width on the screen, a quarter of a second at most, one picture at least. */
public class HealReachTest {

    @Test public void goesByTheZoom() {
        assertEquals(80, HealReach.ms(5, 2f, 30));
        assertEquals(160, HealReach.ms(10, 2f, 30));
    }

    @Test public void theSameWidthOnEveryScreen() {
        assertEquals(HealReach.ms(10, 2f, 30), HealReach.ms(5, 4f, 30));
    }

    @Test public void neverOverAQuarterSecond() {
        assertEquals(250, HealReach.ms(500, 3f, 30));
    }

    @Test public void neverUnderOnePicture() {
        assertEquals(34, HealReach.ms(0.1, 3f, 30));
        assertEquals(42, HealReach.ms(0.1, 3f, 24));
    }
}
