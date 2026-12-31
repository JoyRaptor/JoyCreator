package cc.joycreator.portal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class PortalPaceTest {

    @Test
    public void aLargeScreenStartsFasterOnTheTouchpadAndSlowerInThePicture() {
        assertEquals(1, PortalPace.start(1920, false), 0);
        assertEquals(1, PortalPace.start(1366, true), 0);
        assertTrue(PortalPace.start(4500, false) > 1.5);
        assertTrue(PortalPace.start(4500, true) < .7);
    }

    @Test
    public void slidingThereAndBackIsTheSameAndItStaysWithinItsEnds() {
        assertEquals(1, PortalPace.slid(PortalPace.slid(1, 60), -60), 1e-9);
        assertEquals(PortalPace.MOST, PortalPace.slid(1, 5000), 0);
        assertEquals(PortalPace.LEAST, PortalPace.slid(1, -5000), 0);
        assertEquals(100, PortalPace.percent(1.02));
    }

    @Test
    public void threeFingersOnThePictureOnlySetTheSpeed() {
        List<String> did = new ArrayList<>();
        PortalSight s = new PortalSight(new PortalSight.Out() {
            @Override public void point(double u, double v) { did.add("point"); }
            @Override public void button(String name, boolean down) { did.add("button"); }
            @Override public void scroll(int dx, int dy) { did.add("scroll"); }
            @Override public void moved() { did.add("moved"); }
            @Override public void move(double du, double dv) { did.add("move"); }
            @Override public void pace(Double dx) { did.add(dx == null ? "kept" : "pace"); }
        }, 1);
        s.pad = true;
        for (int i = 1; i <= 3; i++) s.down(i, i * 100, 100, 0);
        did.clear();
        for (int i = 1; i <= 3; i++) s.move(i, i * 100 + 60, 100);
        s.moveDone();
        for (int i = 1; i <= 3; i++) s.up(i, i * 100 + 60, 100, 100);
        assertEquals("[pace, pace, pace, kept]", did.toString());
    }
}
