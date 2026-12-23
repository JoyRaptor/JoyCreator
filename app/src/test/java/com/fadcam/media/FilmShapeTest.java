package com.fadcam.media;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.fadcam.media.FilmShape.Shape;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class FilmShapeTest {
    /** A phone of 1440 by 2960, and what such a camera offers. */
    private static final int SW = 1440, SH = 2960;
    private static final List<int[]> PHONE = Arrays.asList(new int[][]{{4032, 3024}, {4032, 2268}, {4032, 1960}, {3024, 3024},
            {3840, 2160}, {2560, 1440}, {2224, 1080}, {1920, 1080}, {1440, 1080}, {1088, 1088}, {1280, 720}, {960, 720}, {640, 480}});
    private static final List<int[]> SMALL = Arrays.asList(new int[][]{{640, 480}, {1280, 720}, {1856, 1392}});

    @Test public void eachShapeHasItsSizes() {
        assertEquals("[3840x2160, 2560x1440, 1920x1080, 1280x720]", say(FilmShape.sizes(PHONE, Shape.WIDE, SW, SH)));
        assertEquals("[1440x1080, 960x720, 640x480]", say(FilmShape.sizes(PHONE, Shape.CLASSIC, SW, SH)));
        assertEquals("[1088x1088]", say(FilmShape.sizes(PHONE, Shape.SQUARE, SW, SH)));
        assertEquals("[2224x1080]", say(FilmShape.sizes(PHONE, Shape.FULL, SW, SH)));
    }

    @Test public void aShapeTheCameraLacksIsNotThere() {
        assertTrue(FilmShape.sizes(SMALL, Shape.SQUARE, SW, SH).isEmpty());
        assertNull(FilmShape.in(SMALL, Shape.FULL, 1080, SW, SH));
        assertTrue("a 16:9 screen is not a shape of its own", FilmShape.sizes(PHONE, Shape.FULL, 1080, 1920).isEmpty());
        assertEquals("only an odd size: the biggest", "[3024x3024]",
                say(FilmShape.sizes(Arrays.asList(new int[]{900, 900}, new int[]{3024, 3024}), Shape.SQUARE, SW, SH)));
    }

    @Test public void anotherShapeKeepsTheQuality() {
        assertArrayEquals(new int[]{1440, 1080}, FilmShape.in(PHONE, Shape.CLASSIC, 1080, SW, SH));
        assertArrayEquals(new int[]{1440, 1080}, FilmShape.in(PHONE, Shape.CLASSIC, 2160, SW, SH));
        assertArrayEquals(new int[]{960, 720}, FilmShape.in(PHONE, Shape.CLASSIC, 720, SW, SH));
    }

    @Test public void whatACameraLacksIsNeverAskedOfIt() {
        assertArrayEquals(new int[]{1920, 1080}, FilmShape.fit(PHONE, 1920, 1080));
        assertArrayEquals("same shape, nearest quality", new int[]{1280, 720}, FilmShape.fit(SMALL, 1920, 1080));
        assertArrayEquals("no such shape: the nearest one", new int[]{640, 480}, FilmShape.fit(SMALL, 480, 480));
        assertArrayEquals("nothing known: as asked", new int[]{1920, 1080}, FilmShape.fit(null, 1920, 1080));
    }

    @Test public void howMuchOfTheSensorIsKept() {
        assertTrue(FilmShape.whole(4032, 3024, 1440, 1080));
        assertFalse(FilmShape.whole(4032, 3024, 1920, 1080));
        assertArrayEquals(new float[]{1f, 0.75f}, FilmShape.keeps(4000, 3000, 1920, 1080), 0.001f);
        assertArrayEquals(new float[]{0.75f, 1f}, FilmShape.keeps(4000, 3000, 1080, 1080), 0.001f);
    }

    @Test public void watchedUprightOrSideways() {
        assertArrayEquals(new int[]{1080, 1920}, FilmShape.watched(1920, 1080, true));
        assertArrayEquals(new int[]{1920, 1080}, FilmShape.watched(1920, 1080, false));
    }

    private static String say(List<int[]> l) {
        StringBuilder b = new StringBuilder("[");
        for (int[] s : l) b.append(b.length() > 1 ? ", " : "").append(s[0]).append('x').append(s[1]);
        return b.append(']').toString();
    }
}
