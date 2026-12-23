package com.fadcam.ui.capture;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The full-screen picture: which taps focus and which only bring the buttons. */
public class CaptureRuleTapTest {
    @Test public void theMiddleFocuses() {
        assertFalse(CaptureRule.tapIsForButtons(true, false, 0.5f, 0.4f));
        assertFalse(CaptureRule.tapIsForButtons(true, true, 0.5f, 0.4f));
        assertFalse("upright, the right edge is picture", CaptureRule.tapIsForButtons(true, false, 0.95f, 0.4f));
    }

    @Test public void whereTheButtonsStandItNeverRefocuses() {
        assertTrue("where Stop is, upright", CaptureRule.tapIsForButtons(true, false, 0.5f, 0.92f));
        assertTrue("where Stop is, sideways", CaptureRule.tapIsForButtons(true, true, 0.94f, 0.5f));
        assertTrue("the corner buttons", CaptureRule.tapIsForButtons(true, false, 0.1f, 0.05f));
    }

    @Test public void switchedOffNothingFocuses() {
        assertTrue(CaptureRule.tapIsForButtons(false, false, 0.5f, 0.4f));
    }
}
