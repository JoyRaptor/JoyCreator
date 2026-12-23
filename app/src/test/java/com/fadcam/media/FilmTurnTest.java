package com.fadcam.media;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The turn is checked against the rule Android gives for a camera's raw picture: turned clockwise by the hint, it is level. */
public class FilmTurnTest {
    private static final float WIDE = 16f / 9f;
    /** The transforms phones hand over: a back camera (sensor turned 90), a front one (270), mirrored and not. */
    private static final float[] BACK = {0, -1, 0, 0, -1, 0, 0, 0, 0, 0, 1, 0, 1, 1, 0, 1};
    private static final float[] FRONT = {0, -1, 0, 0, 1, 0, 0, 0, 0, 0, 1, 0, 0, 1, 0, 1};
    private static final float[] FRONT_PLAIN = {0, 1, 0, 0, 1, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};

    @Test public void uprightIsAsItWas() {
        for (int hold : new int[]{0, 90, 180, 270}) {
            assertArrayEquals(new float[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1},
                    FilmTurn.matrix(WIDE, false, 1 / WIDE, hold, false), 1e-6f);
        }
    }

    @Test public void onItsSideTheWholePictureLevel() {
        for (int hold : new int[]{90, 270}) {
            assertArrayEquals(new float[]{1, 1}, FilmTurn.keeps(WIDE, false, WIDE, hold), 1e-6f);
            level(BACK, 90, false, hold);
            level(FRONT, 270, true, hold);
            level(FRONT_PLAIN, 270, true, hold);
        }
    }

    @Test public void heldUprightASidewaysFilmIsTheMiddleNotSquashed() {
        float[] k = FilmTurn.keeps(WIDE, false, WIDE, 0);
        assertArrayEquals(new float[]{1, 1 / (WIDE * WIDE)}, k, 1e-5f);
        // One step across and one step down the film are the same length in the camera's picture.
        float[] m = FilmTurn.matrix(WIDE, false, WIDE, 0, false);
        float across = Math.abs(m[0]) * 1f / WIDE, down = Math.abs(m[5]) * WIDE;     // of film widths and heights
        assertEquals(WIDE, across / down * WIDE / WIDE * WIDE, 1e-4f * WIDE + Math.abs(WIDE - across / down * WIDE));
        assertEquals(1f / WIDE / WIDE, m[5], 1e-5f);
        assertEquals("about the middle", 0.5f, m[5] * 0.5f + m[13], 1e-6f);
    }

    @Test public void anotherCamerasShapeIsCutNotStretched() {
        assertArrayEquals(new float[]{0.75f, 1}, FilmTurn.keeps(4f / 3f, false, 9f / 16f, 0), 1e-5f);
        assertArrayEquals(new float[]{1, 0.75f}, FilmTurn.keeps(4f / 3f, false, 1f, 0), 1e-5f);
    }

    @Test public void aCameraThatSitsSideways() {
        assertArrayEquals("a tablet on its side", new float[]{1, 1}, FilmTurn.keeps(WIDE, true, WIDE, 0), 1e-6f);
        assertArrayEquals("a tablet on its end", new float[]{1, 1}, FilmTurn.keeps(WIDE, true, 1 / WIDE, 90), 1e-6f);
    }

    @Test public void theHandIsReadWithoutFlicker() {
        assertEquals(0, FilmTurn.hold(355, 90));
        assertEquals("its right side up: the top to the left", 90, FilmTurn.hold(270, 0));
        assertEquals(270, FilmTurn.hold(95, 0));
        assertEquals("between two: as before", 90, FilmTurn.hold(315, 90));
        assertEquals("flat: as before", 270, FilmTurn.hold(-1, 270));
    }

    @Test public void theLivePictureIsLevelInTheHand() {
        assertEquals("upright", 0, FilmTurn.shown(false, true, 0, 0));
        assertEquals("on its side, the screen locked", 90, FilmTurn.shown(false, true, 90, 0));
        assertEquals("on its side, the screen turned too", 0, FilmTurn.shown(false, true, 90, 90));
        assertEquals("an upright film stays as the phone is", 0, FilmTurn.shown(false, false, 90, 0));
    }

    @Test public void mirrorsIsRead() {
        assertFalse(FilmTurn.mirrors(BACK));
        assertTrue(FilmTurn.mirrors(FRONT));
        assertFalse(FilmTurn.mirrors(FRONT_PLAIN));
    }

    /** The film's corners fall on the raw picture's corners that Android's rule names. */
    private static void level(float[] transform, int sensorTurn, boolean front, int hold) {
        boolean mirrored = FilmTurn.mirrors(transform);
        float[] m = FilmTurn.matrix(WIDE, false, WIDE, hold, front && !mirrored);
        int hint = FilmTurn.hint(sensorTurn, front, hold);
        for (float u : new float[]{0, 1}) {
            for (float v : new float[]{0, 1}) {
                float[] got = at(transform, at(m, new float[]{u, v}));
                // Where Android's rule finds this corner: undo the turn on the raw picture, rows counted from its top.
                float x = mirrored ? 1 - u : u, down = 1 - v;
                float[] want;
                switch (hint) {
                    case 0: want = new float[]{x, down}; break;
                    case 90: want = new float[]{down, 1 - x}; break;
                    case 180: want = new float[]{1 - x, 1 - down}; break;
                    default: want = new float[]{1 - down, x}; break;
                }
                assertArrayEquals("front " + front + " mirrored " + mirrored + " hold " + hold + " corner " + u + "," + v,
                        want, got, 1e-5f);
            }
        }
    }

    private static float[] at(float[] m, float[] p) {
        return new float[]{m[0] * p[0] + m[4] * p[1] + m[12], m[1] * p[0] + m[5] * p[1] + m[13]};
    }
}
