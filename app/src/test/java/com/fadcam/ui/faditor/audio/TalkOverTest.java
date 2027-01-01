package com.fadcam.ui.faditor.audio;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Does somebody talk into the other microphone while the film says "um"? (STU-botlanes) */
public class TalkOverTest {
    private static final List<int[]> UM = Collections.singletonList(new int[]{500, 540});

    /** The film talks from 0 to 20 s, the other one from 25 to 30 s; the room brings {@code bleed} of the film. */
    private static int[] other(int bleed, int atUm) {
        int[] l = new int[3000];
        Arrays.fill(l, 0, 2000, bleed);
        Arrays.fill(l, 2500, 3000, 800);
        if (atUm > 0) Arrays.fill(l, 495, 545, atUm);
        return l;
    }

    private static int[] film() {
        int[] l = new int[3000];
        Arrays.fill(l, 0, 2000, 900);
        return l;
    }

    private static boolean talks(int[] film, int[] other) { return TalkOver.at(film, other, other, UM)[0]; }

    @Test public void theRoomAloneIsNobody() {
        for (int bleed : new int[]{0, 80, 200, 400, 600}) assertFalse("bleed " + bleed, talks(film(), other(bleed, 0)));
    }

    @Test public void somebodyTalkingOverItIsHeard() {
        for (int bleed : new int[]{0, 80, 200, 400}) assertTrue("bleed " + bleed, talks(film(), other(bleed, 800)));
    }

    @Test public void aSoftSoundIsNobody() { assertFalse(talks(film(), other(80, 200))); }

    @Test public void withoutTheFilmsSoundTheLoudnessDecidesAndInDoubtItStays() {
        assertTrue(talks(new int[0], other(600, 0)));
        assertFalse(talks(new int[0], other(200, 0)));
    }

    @Test public void whereItDoesNotPlayNobodyTalks() {
        int[] there = other(200, 800);
        Arrays.fill(there, 0, 1000, -1);
        assertFalse(TalkOver.at(film(), there, other(200, 800), UM)[0]);
    }

    @Test public void anEmptyOrSilentOneIsNobody() {
        assertFalse(talks(film(), new int[3000]));
        assertFalse(TalkOver.at(film(), new int[0], new int[0], UM)[0]);
    }
}
