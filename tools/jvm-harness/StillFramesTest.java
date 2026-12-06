import cc.joycreator.avatar.draw.RingPlace;
import cc.joycreator.avatar.ui.Changes;

import java.util.ArrayList;
import java.util.List;

/**
 * Item 43 (lane O): the room's per-frame updates redraw a view only when what it shows changed (Changes), and the quiet rings,
 * now drawn on the GPU stage, land where the view drew them (RingPlace). Run: bash tools/jvm-harness/run-avatar-still.sh
 * Planted fault: FAULT=everyframe is the old room (every frame redrew the strip, the meter and the scene's overlay).
 */
public class StillFramesTest {
    static int pass, fail;

    static void ok(boolean c, String what) {
        if (c) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what);
        }
    }

    /** The room's way of asking: the old room redrew every frame, the new one only on a change. */
    static boolean redraw(Changes c, double[] now) {
        if ("everyframe".equals(System.getProperty("fault"))) return true;
        return c.changed(now);
    }

    public static void main(String[] a) {
        // a still take strip (no take, not playing) asked every frame for 3 s: drawn once, then never again
        {
            Changes strip = new Changes();
            int draws = 0;
            for (int f = 0; f < 180; f++) if (redraw(strip, new double[]{0, 0, 0, 0, -1, 0, 900, 0})) draws++;
            ok(draws == 1, "a still strip asked 180 times redraws once, not " + draws);
        }
        // a playing take: the clock moves every frame, so every frame redraws (nothing is lost)
        {
            Changes strip = new Changes();
            int draws = 0;
            for (int f = 0; f < 60; f++) if (redraw(strip, new double[]{0, 1, 4, f / 60.0, 7, 120, 900, 0})) draws++;
            ok(draws == 60, "a playing take redraws every frame (" + draws + " of 60)");
        }
        // the numbers are kept as a copy: changing the array handed in afterwards is still seen as a change
        {
            Changes c = new Changes();
            double[] v = {1, 2, 3};
            c.changed(v);
            v[1] = 5;
            ok(c.changed(v), "a change made to the same array is seen");
            ok(!c.changed(new double[]{1, 5, 3}), "equal numbers in a new array are no change");
            c.reset();
            ok(c.changed(new double[]{1, 5, 3}), "after reset the next ask redraws");
        }
        // the scene overlay's box: a scene left alone (same view, nothing picked) redraws once in 3 s
        {
            Changes touch = new Changes();
            int draws = 0;
            for (int f = 0; f < 180; f++) if (redraw(touch, new double[]{0.62, 40, 120, 3, 0, 0, 0, 0, 0, Double.NaN, Double.NaN})) draws++;
            ok(draws == 1, "a scene left alone redraws its overlay once, not " + draws + " (NaN numbers count as equal)");
        }
        // the rings: where the view drew them (canvas translate(ox, oy) scale(s), circle at q with radius q.r * dp / s) is
        // ox + q.x * s, oy + q.y * s on the glass, with q.r * dp pixels of radius whatever the zoom
        {
            List<float[]> rings = new ArrayList<>();
            rings.add(new float[]{100, 200, 13});
            rings.add(new float[]{-40, 10, 9});
            rings.add(null);
            float s = 0.5f, ox = 30, oy = 60, dp = 2.75f;
            float[] c = RingPlace.place(rings, s, ox, oy, dp);
            ok(c.length == 6, "two rings placed (a missing one skipped): " + c.length / 3);
            ok(near(c[0], 30 + 100 * 0.5f) && near(c[1], 60 + 200 * 0.5f), "the first ring at the view's place");
            ok(near(c[2], 13 * 2.75f), "a hand ring's radius is 13 dp on the glass");
            ok(near(c[3], 30 - 40 * 0.5f) && near(c[4], 60 + 10 * 0.5f) && near(c[5], 9 * 2.75f), "a pin ring at its place, 9 dp");
            float[] z = RingPlace.place(rings, 2f, ox, oy, dp);
            ok(near(z[2], c[2]), "zooming in moves the rings but keeps their size");
            ok(RingPlace.place(null, 1, 0, 0, dp).length == 0, "no rings, no circles");
        }
        System.out.println("StillFramesTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }

    static boolean near(float x, float y) {
        return Math.abs(x - y) < 1e-3f;
    }
}
