package com.fadcam.fadrec.ui.fan;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** Wherever the tab is put, every button of the fan is on the screen and none lies on another. */
public class FanRingTest {

    private static final float[][] SCREENS = {{360, 700}, {411, 800}, {800, 1200}};
    // buttons, distance, spread, room each: FanPanel.layRing's own numbers
    private static final float[][] REST = {{5, 96, 150, 49}};
    private static final float[][] TAKE = {{1, 50, 104, 0}, {6, 104, 158, 49}};
    private static final float[][] DRAW = {{3, 52, 104, 40}, {6, 104, 158, 49}, {10, 164, 158, 41}};

    @Test public void nothingOverlapsAnywhere() {
        for (float[] s : SCREENS) for (float[][] rings : new float[][][]{REST, TAKE, DRAW}) {
            for (FanEdge e : new FanEdge[]{FanEdge.LEFT, FanEdge.TOP, FanEdge.RIGHT, FanEdge.BOTTOM}) {
                float length = e.upright() ? s[1] : s[0];
                for (float p = 24; p <= length - 24; p += 6) {
                    float x = e == FanEdge.LEFT ? 0 : e == FanEdge.RIGHT ? s[0] : p;
                    float y = e == FanEdge.TOP ? 0 : e == FanEdge.BOTTOM ? s[1] : p;
                    check(rings, e, x, y, s[0], s[1]);
                }
            }
        }
    }

    private static void check(float[][] rings, FanEdge e, float x, float y, float w, float h) {
        List<float[]> all = new ArrayList<>();
        float before = 0;
        for (int i = 0; i < rings.length; i++) {
            float[] r = rings[i];
            FanRing ring = FanRing.place((int) r[0], Math.max(r[1], before + (i == 1 ? 46 : i == 2 ? 54 : 0)), r[2], r[3], e, x, y, w, h);
            before = ring.radius;
            for (float[] p : ring.at) all.add(p);
        }
        String where = e + " " + x + "," + y + " on " + w + "x" + h;
        for (int i = 0; i < all.size(); i++) {
            float[] a = all.get(i);
            assertTrue(where + ": off the screen", a[0] >= 27 && a[0] <= w - 27 && a[1] >= 27 && a[1] <= h - 27);
            for (int j = 0; j < i; j++) {
                double far = Math.hypot(a[0] - all.get(j)[0], a[1] - all.get(j)[1]);
                assertTrue(where + ": " + j + " and " + i + " only " + far + " apart", far >= 39.5);
            }
        }
    }
}
