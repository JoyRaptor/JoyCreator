package cc.joycreator.portal;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.List;

public class PortalLookTest {
    /** The circuits under a finger are the pages' own: what `lattice(360, 740)` of portal/ui/kit.js gives. */
    @Test public void theSameMazeAsOnThePages() {
        List<float[]> all = PortalTouchLight.lattice(360, 740);
        assertEquals(257, all.size());
        assertArrayEquals(new float[]{5.5f, 335.5f, 5.5f, 434.5f}, all.get(0), 0);
        long sum = 7;
        for (float[] p : all) for (float v : p) sum = (sum * 31 + (long) (v * 2)) % 1000003;
        assertEquals(HASH, sum);
    }

    @Test public void lightRunsAlongBendsOf45Degrees() {
        float[] p = PortalTouchLight.route(0, 0, 30, 100);
        assertArrayEquals(new float[]{0, 0, 0, 35, 30, 65, 30, 100}, p, .01f);
        assertArrayEquals(new float[]{30, 100}, PortalTouchLight.along(p, 1000), .01f);
        assertArrayEquals(new float[]{0, 10}, PortalTouchLight.along(p, 10), .01f);
    }

    private static final long HASH = 505160L;
}
