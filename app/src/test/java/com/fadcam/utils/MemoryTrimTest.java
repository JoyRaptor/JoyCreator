package com.fadcam.utils;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.ComponentCallbacks2;

import org.junit.Test;

/** The app lets go of cached pictures when the screen hides it or the phone runs short, and not for a mild ask. */
public class MemoryTrimTest {

    @Test
    public void trimsWhenTheScreenHidesTheApp() {
        assertTrue(MemoryTrim.shouldTrim(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN));
    }

    @Test
    public void trimsWhenCachedInTheBackground() {
        assertTrue(MemoryTrim.shouldTrim(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND));
        assertTrue(MemoryTrim.shouldTrim(ComponentCallbacks2.TRIM_MEMORY_MODERATE));
        assertTrue(MemoryTrim.shouldTrim(ComponentCallbacks2.TRIM_MEMORY_COMPLETE));
    }

    @Test
    public void trimsWhenThePhoneRunsShortWhileShown() {
        assertTrue(MemoryTrim.shouldTrim(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW));
        assertTrue(MemoryTrim.shouldTrim(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL));
    }

    @Test
    public void ignoresTheMildAsk() {
        assertFalse(MemoryTrim.shouldTrim(ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE));
        assertFalse(MemoryTrim.shouldTrim(0));
    }
}
