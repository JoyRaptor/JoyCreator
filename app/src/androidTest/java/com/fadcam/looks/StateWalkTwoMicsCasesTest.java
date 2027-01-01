package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** STATE walk (STU-botlanes), microphones that do not lie as the film does: see {@link StateWalkTwoMics}. */
@RunWith(AndroidJUnit4.class)
public final class StateWalkTwoMicsCasesTest extends StateWalkTwoMics {
    /** One begins after the first cut and runs past the film's end; one is muted. */
    @Test public void laterAndLongerAndMuted() throws Exception {
        walk("walk-mics-late", 1f, 0, new Mic("late", 600, 9000, 1f, false, 650, 1650, 3200, 6500, 8000), new Mic("muted", 0, 6500, 1f, true, 200, 1150, 3700));
    }

    @Test public void withAFastFilm() throws Exception {
        walk("walk-mics-fast", 1.5f, 0, new Mic("fast", 0, 5500, 1.5f, false, 650, 1650, 3200, 3700, 4700));
    }
}
