package cc.joycreator.portal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Where a finger on the picture lands over there, and what each gesture sends. */
public class PortalSightTest {

    private final List<String> sent = new ArrayList<>();
    private final PortalSight sight = new PortalSight(new PortalSight.Out() {
        @Override public void point(double u, double v) {
            sent.add(String.format(Locale.ROOT, "to %.2f %.2f", u, v));
        }

        @Override public void button(String name, boolean down) {
            sent.add(name + (down ? " down" : " up"));
        }

        @Override public void scroll(int dx, int dy) {
            sent.add("scroll " + Integer.signum(dx) + " " + Integer.signum(dy));
        }

        @Override public void moved() { }
    }, 1);

    private void fit() {
        sight.view(1000, 1000);
        sight.picture(2000, 1000);                 // sits 1000 x 500 in the middle
    }

    @Test
    public void aTapLandsWhereItIsSeenAndNotOnTheBlackEdge() {
        fit();
        sight.down(1, 250, 375, 0);
        sight.up(1, 250, 375, 100);
        assertEquals("[to 0.25 0.25, left down, left up]", sent.toString());
        sent.clear();
        sight.down(1, 250, 100, 1000);
        sight.up(1, 250, 100, 1100);
        assertTrue(sent.isEmpty());
    }

    @Test
    public void holdingStillRightClicksOnce() {
        fit();
        sight.down(1, 500, 500, 0);
        assertTrue(!sight.held(200));
        assertTrue(sight.held(500));
        sight.up(1, 500, 500, 600);
        assertEquals("[to 0.50 0.50, right down, right up]", sent.toString());
    }

    @Test
    public void oneFingerMovesTheMouseAtAnyZoomAndTapThenDragDrags() {
        for (int zoom = 1; zoom <= 2; zoom++) {
            fit();
            if (zoom > 1) sight.zoomAt(2, 500, 500);
            sent.clear();
            double left = sight.left();
            sight.down(1, 500, 500, 0 + 10000L * zoom);
            sight.move(1, 560, 500);
            sight.up(1, 560, 500, 900 + 10000L * zoom);
            assertEquals(1, sent.size());
            assertTrue(sent.get(0).startsWith("to "));
            assertEquals(left, sight.left(), 0.01);
            sight.down(1, 500, 500, 2000 + 10000L * zoom);
            sight.up(1, 500, 500, 2050 + 10000L * zoom);
            sent.clear();
            sight.down(1, 500, 500, 2150 + 10000L * zoom);
            sight.move(1, 560, 500);
            sight.up(1, 560, 500, 2600 + 10000L * zoom);
            assertEquals("left down", sent.get(1));
            assertEquals("left up", sent.get(sent.size() - 1));
        }
    }

    @Test
    public void twoFingersSlidingScrollAndSpreadingZoom() {
        fit();
        sight.down(1, 400, 500, 0);
        sight.down(2, 600, 500, 10);
        for (int i = 1; i <= 5; i++) {
            sight.move(1, 400, 500 - 10 * i);
            sight.move(2, 600, 500 - 10 * i);
            sight.moveDone();
        }
        assertTrue(sent.contains("scroll 0 -1"));
        assertEquals(1, sight.zoom(), 0.001);
        sight.up(1, 400, 450, 400);
        sight.up(2, 600, 450, 400);
        sent.clear();
        sight.down(1, 400, 500, 1000);
        sight.down(2, 600, 500, 1010);
        for (int i = 1; i <= 5; i++) {
            sight.move(1, 400 - 20 * i, 500);
            sight.move(2, 600 + 20 * i, 500);
            sight.moveDone();
        }
        assertTrue(sight.zoom() > 1.5);
        assertTrue(sent.isEmpty());
    }

    @Test
    public void aPenLeaningRightAndTowardsThePersonReadsThatWay() {
        // Tip pointing up and to the left: the body leans right and towards the person.
        double[] t = PortalStylus.tilt(Math.PI / 4, -Math.PI / 4);
        assertTrue(t[0] > 20 && t[1] > 20);
        double[] upright = PortalStylus.tilt(0, 1);
        assertEquals(0, upright[0], 0.001);
        assertEquals(0, upright[1], 0.001);
        StringBuilder pts = new StringBuilder();
        PortalStylus.point(pts, 5, 0.5, 0.25, 0.7, null, PortalStylus.ERASER);
        assertEquals("[5,0.50000,0.25000,0.0000,0.00,0.00,0,8]", pts.toString());
    }

    @Test
    public void aPenBecomesAMouseOnlyWhenTheFarSideCannotDraw() {
        assertTrue(PortalStylus.cannotDraw("That device does not let this one draw on it."));
        assertTrue(PortalStylus.cannotDraw("This version of Joy Portal cannot do that."));
        assertFalse(PortalStylus.cannotDraw("That device cannot be reached right now."));
        assertFalse(PortalStylus.cannotDraw("That device is not keeping up."));
    }

    @Test
    public void anEndedWatchSaysWhoEndedIt() {
        assertEquals("Someone at Laptop took it back.", PortalSight.ended("stopped there", "Laptop"));
        assertEquals("It stopped.", PortalSight.ended("", "Laptop"));
        assertEquals("It ended: not allowed.", PortalSight.ended("not allowed", "Laptop"));
    }

    @Test
    public void aCutFetchKeepsTheEngineForHalfAnHour() {
        PortalJobs jobs = new PortalJobs();
        jobs.put("a", "Art", 1, 10, "waiting", "in", 1000);
        assertTrue(jobs.fetchWaiting(1000 + PortalJobs.WAIT_GRACE_MS * 2));
        assertFalse(jobs.fetchWaiting(1000 + PortalJobs.FETCH_HELD_MS));
        jobs.put("a", "Art", 1, 10, "done", "in", 2000);
        assertFalse(jobs.fetchWaiting(2000));
    }

    @Test
    public void onlyAnUnexplainedEndBeforeAnyPictureIsAskedAgain() {
        assertTrue(PortalSight.askAgain("", false));
        assertTrue(PortalSight.askAgain("connection lost", false));
        assertFalse(PortalSight.askAgain("", true));
        assertFalse(PortalSight.askAgain("stopped there", false));
        assertFalse(PortalSight.askAgain("not allowed", false));
    }

    @Test
    public void zoomedInEveryCornerCanBePulledWellIntoTheView() {
        PortalSight s = new PortalSight(silent(), 1);
        s.view(1000, 2000);
        s.picture(1600, 900);
        s.pan(500, 500);
        assertEquals(0, s.left(), 0.01);                    // whole: it stays put
        s.zoomAt(3, 500, 1000);
        s.pan(9999, 9999);
        assertEquals(400, s.left(), 0.01);
        assertTrue(s.top() > 700);
        s.pan(-9999, -9999);
        assertEquals(600, s.left() + s.width(), 0.01);
        s.whole();
        assertEquals(0, s.left(), 0.01);
    }

    @Test
    public void aKeyboardLiftsThePictureOnlyAsFarAsNeededAndGivesItBack() {
        PortalSight s = new PortalSight(silent(), 1);
        s.view(2000, 1000);
        s.picture(2000, 1000);
        s.focus(0.1);
        s.cover(500);
        assertEquals(0, s.top(), 0.01);                     // already in sight
        s.cover(0);
        s.focus(0.9);
        s.cover(500);
        assertEquals(500 - 48, s.top() + 0.9 * s.height(), 0.01);
        assertEquals(2000, s.width(), 0.01);                // never made smaller
        s.cover(0);
        assertEquals(0, s.top(), 0.01);
        s.zoomAt(2, 1000, 500);
        s.pan(0, 100);
        double was = s.top();
        s.focus(0.6);
        s.cover(500);
        assertTrue(s.top() < was);
        s.cover(0);
        assertEquals(was, s.top(), 0.01);
    }

    @Test
    public void heldUprightTheWholePictureStandsAboveTheKeyboard() {
        PortalSight s = new PortalSight(silent(), 1);
        s.view(1000, 2000);
        s.picture(1600, 900);
        double was = s.top();
        for (int again = 0; again < 2; again++) {
            s.focus(0);
            for (int px = 0; px <= 1000; px += 100) s.cover(px);    // it slides in, from nothing
            assertEquals(1000, s.top() + s.height(), 0.01);
            for (int px = 1000; px >= 0; px -= 100) s.cover(px);
            assertEquals(was, s.top(), 0.01);
        }
        s.zoomAt(2, 500, 1000);
        s.pan(0, 80);
        double moved = s.top();
        s.focus(0);
        s.cover(0);
        assertEquals(moved, s.top(), 0.01);
    }

    @Test
    public void whileTheLinkIsBusyMovementAndWheelAddUpAndAClickKeepsItsPlace() {
        java.util.List<Runnable> lane = new java.util.ArrayList<>();
        java.util.List<String> got = new java.util.ArrayList<>();
        PortalPad.Queue q = new PortalPad.Queue(lane::add, e -> got.add(e.t + " " + (int) e.dx + " " + (int) e.dy));
        q.point(0, 1, 1);
        q.point(0, 5, 6);
        for (int i = 0; i < 100; i++) q.scroll(0, 3);
        q.point(0, 7, 7);
        q.button("left", true);
        q.point(0, 8, 8);
        assertEquals(1, lane.size());
        lane.get(0).run();
        assertEquals("[to 5 6, scroll 0 300, to 7 7, button 0 0, to 8 8]", got.toString());
    }

    private static PortalSight.Out silent() {
        return new PortalSight.Out() {
            @Override public void point(double u, double v) { }
            @Override public void button(String name, boolean down) { }
            @Override public void scroll(int dx, int dy) { }
            @Override public void moved() { }
        };
    }
}
