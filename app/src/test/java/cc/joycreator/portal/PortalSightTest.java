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

    /** Another phone's screen, 1080 x 2160, in a view of 1000 x 1000: it stands 500 wide in the middle. */
    private void phone() {
        sight.finger = true;
        sight.view(1000, 1000);
        sight.picture(1080, 2160);
    }

    @Test
    public void onAPhoneATapIsATapHowLongEverItTookToSayAndNeverOnTheWall() {
        phone();
        sight.down(1, 375, 250, 0);
        assertTrue(sent.isEmpty());                 // it may still become a pinch
        sight.up(1, 378, 250, 100);
        assertEquals("[to 0.26 0.25, left down, left up]", sent.toString());
        sent.clear();
        sight.down(1, 100, 250, 1000);
        assertFalse(sight.held(1200));
        sight.move(1, 400, 250);                    // from the wall onto the picture: still nothing
        sight.up(1, 400, 250, 1300);
        assertTrue(sent.isEmpty());
    }

    @Test
    public void onAPhoneADragGoesDownWhereItBeganAndFollowsTheFinger() {
        phone();
        sight.down(1, 500, 750, 0);
        sight.move(1, 500, 745);
        assertTrue(sent.isEmpty());
        sight.move(1, 500, 500);
        sight.move(1, 500, 2000);                   // past the edge it stays on the edge
        sight.up(1, 500, 250, 400);
        assertEquals("[to 0.50 0.75, left down, to 0.50 0.50, to 0.50 1.00, to 0.50 0.25, left up]", sent.toString());
    }

    @Test
    public void onAPhoneAHeldFingerStaysDownStillAndMayThenDrag() {
        phone();
        sight.down(1, 500, 500, 0);
        assertFalse(sight.held(100));
        assertTrue(sight.held(PortalSight.PRESS_MS));
        assertEquals("[to 0.50 0.50, left down]", sent.toString());
        sight.move(1, 504, 503);                    // trembling is no drag
        assertFalse(sight.held(900));
        assertEquals(2, sent.size());
        sight.up(1, 504, 503, 1000);
        assertEquals("[to 0.50 0.50, left down, left up]", sent.toString());
        sent.clear();
        sight.down(1, 500, 500, 2000);
        sight.held(2200);
        sight.move(1, 600, 500);
        sight.up(1, 600, 500, 3000);
        assertEquals("[to 0.50 0.50, left down, to 0.70 0.50, to 0.70 0.50, left up]", sent.toString());
    }

    @Test
    public void onAPhoneTwoFingersOnlyChangeWhatIsSeenHere() {
        phone();
        sight.down(1, 450, 500, 0);
        sight.down(2, 550, 500, 60);
        assertFalse(sight.held(300));
        for (int i = 1; i <= 5; i++) {
            sight.move(1, 450 - 20 * i, 500);
            sight.move(2, 550 + 20 * i, 500);
            sight.moveDone();
        }
        assertTrue(sight.zoom() > 1.5);
        double top = sight.top();
        sight.up(1, 350, 500, 400);
        sight.up(2, 650, 500, 410);
        sight.down(1, 450, 500, 1000);              // side by side they pan, and turn no wheel
        sight.down(2, 550, 500, 1010);
        for (int i = 1; i <= 5; i++) {
            sight.move(1, 450, 500 + 20 * i);
            sight.move(2, 550, 500 + 20 * i);
            sight.moveDone();
        }
        assertTrue(sight.top() > top);
        sight.up(2, 550, 600, 1200);
        sight.up(1, 450, 600, 1210);
        sight.down(1, 450, 500, 2000);              // two fingers tapping are no right click
        sight.down(2, 550, 500, 2010);
        sight.up(1, 450, 500, 2050);
        sight.up(2, 550, 500, 2060);
        assertTrue(sent.toString(), sent.isEmpty());
        double u = sight.u(500), v = sight.v(400);  // near, a tap still lands where it is seen
        sight.down(1, 500, 400, 3000);
        sight.up(1, 500, 400, 3050);
        assertEquals(String.format(Locale.ROOT, "to %.2f %.2f", u, v), sent.get(0));
    }

    @Test
    public void onAPhoneASecondFingerDoesNotPullTheFirstAwayAndNothingStaysDown() {
        phone();
        sight.down(1, 500, 500, 0);
        sight.move(1, 500, 400);
        sight.down(2, 600, 800, 100);
        sent.clear();
        sight.move(2, 700, 900);
        sight.moveDone();
        assertTrue(sent.isEmpty());
        sight.up(1, 500, 400, 200);
        assertEquals("left up", sent.get(sent.size() - 1));
        sent.clear();
        sight.move(2, 600, 700);
        sight.up(2, 600, 700, 300);
        assertTrue(sent.isEmpty());
        sight.down(1, 500, 500, 1000);
        sight.move(1, 500, 400);
        sight.cancel();                             // it was turned, or a call came
        sight.move(1, 500, 300);
        sight.up(1, 500, 300, 1100);
        assertEquals("[to 0.50 0.50, left down, to 0.50 0.40, left up]", sent.toString());
    }

    @Test
    public void aPhonesPictureIsHitRightWhicheverWayEitherIsHeld() {
        sight.finger = true;
        int[][] shapes = {{1080, 2340}, {2340, 1080}, {1600, 2560}, {2560, 1600}};
        long t = 0;
        for (int[] view : shapes) {
            for (int[] far : shapes) {
                sight.view(view[0], view[1]);
                sight.picture(far[0], far[1]);
                sight.whole();
                sight.arrive();
                assertEquals((double) far[0] / far[1], sight.width() / sight.height(), 1e-9);
                assertTrue(sight.left() >= -1e-9 && sight.top() >= -1e-9);
                sent.clear();
                double x = sight.left() + .25 * sight.width(), y = sight.top() + .75 * sight.height();
                sight.down(1, x, y, t += 1000);
                sight.up(1, x, y, t + 50);
                assertEquals("[to 0.25 0.75, left down, left up]", sent.toString());
            }
        }
    }

    @Test
    public void aPhonesPictureIsAskedForAsLargeAsItCanBeSeen() {
        assertEquals(1080, PortalSight.askWidth(1080, 2340, 1440, 3120));
        assertEquals(1080, PortalSight.askWidth(2340, 1080, 1440, 3120));   // turned here: sharp when turned back
        assertEquals(1920, PortalSight.askWidth(1080, 2340, 3120, 1440));
        assertEquals(720, PortalSight.askWidth(1600, 2560, 720, 1280));     // never larger than it is
        assertEquals(1080, PortalSight.askWidth(1080, 2340, 0, 0));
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
        assertEquals("[5,0.500000,0.250000,0.00000,0.00,0.00,0,8]", pts.toString());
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
        s.arrive();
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

    @Test
    public void aSlideThatBeginsOnAnEdgeTakesHoldOfIt() {
        fit();
        sight.down(1, 250, 375, 0);
        sight.grip(0.26, 0.25, 40);                 // the edge is a little beside the finger
        sight.move(1, 350, 375);
        sight.up(1, 450, 375, 400);
        assertEquals("[to 0.26 0.25, left down, to 0.36 0.25, to 0.46 0.25, left up]", sent.toString());
    }

    @Test
    public void aTapOnAnEdgeStaysATapWhereTheFingerIs() {
        fit();
        sight.down(1, 250, 375, 0);
        sight.grip(0.26, 0.25, 40);
        sight.up(1, 250, 375, 100);
        assertEquals("[to 0.25 0.25, left down, left up]", sent.toString());
    }

    @Test
    public void anAnswerThatComesLateTakesHoldOnlyAtTheVeryStart() {
        fit();
        sight.down(1, 250, 375, 0);
        sight.move(1, 270, 375);
        sight.grip(0.25, 0.25, 100);
        assertEquals("[to 0.27 0.25, to 0.25 0.25, left down, to 0.27 0.25]", sent.toString());
        sight.up(1, 270, 375, 200);
        sent.clear();
        sight.down(1, 250, 375, 1000);
        sight.move(1, 270, 375);
        sight.grip(0.25, 0.25, 1300);
        assertTrue(sight.points());
        assertFalse(sight.holds());
        sight.up(1, 270, 375, 1400);
        sight.grip(0.25, 0.25, 1410);               // nobody is there any longer
        assertEquals("[to 0.27 0.25]", sent.toString());
    }

    @Test
    public void aFingerThatHoldsAnEdgeMayTakeItsTime() {
        fit();
        sight.down(1, 250, 375, 0);
        sight.grip(0.26, 0.25, 160);
        assertFalse(sight.held(900));
        sight.move(1, 350, 375);
        assertTrue(sight.holds());
        assertEquals("[to 0.26 0.25, left down, to 0.36 0.25]", sent.toString());
    }

    @Test
    public void whatOneFingerFoundIsNotTheNextOnes() {
        fit();
        sight.down(1, 250, 375, 0);
        sight.grip(0.26, 0.25, 40);
        sight.up(1, 250, 375, 100);
        sent.clear();
        sight.down(1, 600, 500, 2000);
        sight.move(1, 700, 500);
        assertEquals("[to 0.70 0.50]", sent.toString());
    }

    // ---------------------------------------------------------------- the spring, and what two fingers mean

    private long clock;

    private void come() {
        for (int i = 0; i < 400 && sight.moving(); i++) sight.step(1 / 60.0);
        assertFalse(sight.moving());
    }

    /** Two fingers from here to there in ten steps of 8 ms: x and y of one, then of the other. */
    private void two(double[] from, double[] to, boolean lift) {
        clock += 1000;
        sight.down(1, from[0], from[1], clock);
        sight.down(2, from[2], from[3], clock);
        go(from, to);
        if (lift) lift(to);
    }

    private void go(double[] from, double[] to) {
        for (int i = 1; i <= 10; i++) {
            double k = i / 10.0;
            sight.move(1, from[0] + (to[0] - from[0]) * k, from[1] + (to[1] - from[1]) * k);
            sight.move(2, from[2] + (to[2] - from[2]) * k, from[3] + (to[3] - from[3]) * k);
            sight.moveDone(clock += 8);
        }
    }

    private void lift(double[] to) {
        sight.up(1, to[0], to[1], clock);
        sight.up(2, to[2], to[3], clock);
    }

    @Test
    public void pinchedSmallerThanWholeItGivesAndComesBackWithoutAJump() {
        fit();
        double[] wide = {200, 500, 800, 500}, close = {440, 500, 560, 500};
        two(wide, close, false);
        assertTrue(sight.zoom() < 0.95 && sight.zoom() > 0.65);
        double was = sight.zoom(), most = 0;
        lift(close);
        assertEquals(was, sight.zoom(), 0.0001);            // the finger leaves: nothing jumps
        int frames = 0;
        while (sight.moving()) {
            double before = sight.zoom();
            sight.step(1 / 60.0);
            most = Math.max(most, Math.abs(sight.zoom() - before));
            assertTrue(sight.zoom() < 1.06);
            assertTrue(++frames < 60);
        }
        assertTrue(most < 0.12);
        assertEquals(1, sight.zoom(), 0);
        assertEquals(0, sight.left(), 0.01);
        assertEquals(250, sight.top(), 0.01);
        assertTrue(sent.isEmpty());
    }

    @Test
    public void pastTheLargestItGivesToo() {
        fit();
        sight.zoomAt(100, 500, 500);
        two(new double[]{400, 500, 600, 500}, new double[]{100, 500, 900, 500}, false);
        assertTrue(sight.zoom() > PortalSight.MAX_ZOOM && sight.zoom() < PortalSight.MAX_ZOOM * 1.31);
        lift(new double[]{100, 500, 900, 500});
        come();
        assertEquals(PortalSight.MAX_ZOOM, sight.zoom(), 0);
    }

    @Test
    public void whoeverWantsNoMovementHasItThereAtOnce() {
        fit();
        two(new double[]{200, 500, 800, 500}, new double[]{440, 500, 560, 500}, true);
        sight.arrive();
        assertFalse(sight.moving());
        assertEquals(1, sight.zoom(), 0);
        assertEquals(0, sight.left(), 0.01);
    }

    @Test
    public void whatIsUnderThePinchStaysUnderIt() {
        fit();
        two(new double[]{450, 480, 550, 520}, new double[]{350, 440, 650, 560}, true);
        come();
        assertTrue(sight.zoom() > 2);
        assertEquals(0.5, sight.u(500), 0.06);
        assertEquals(0.5, sight.v(500), 0.06);
    }

    @Test
    public void aSmallWobbleOfTheFingersIsNotAZoom() {
        fit();
        two(new double[]{400, 600, 600, 600}, new double[]{395, 480, 610, 470}, true);   // 15 further apart, 125 up
        come();
        assertEquals(1, sight.zoom(), 0);
        assertTrue(sent.contains("scroll 0 -1"));
        for (String s : sent) assertFalse(s, s.startsWith("scroll 1") || s.startsWith("scroll -1"));   // straight up
    }

    @Test
    public void aPinchThatDriftsIsNotAWheel() {
        fit();
        two(new double[]{450, 500, 550, 500}, new double[]{370, 470, 670, 470}, true);
        assertTrue(sent.toString(), sent.isEmpty());
        assertTrue(sight.zoom() > 1.5);
    }

    @Test
    public void aWheelMayBecomeAPinchWithoutLifting() {
        fit();
        double[] a = {450, 600, 550, 600}, b = {450, 500, 550, 500}, c = {300, 500, 700, 500};
        two(a, b, false);
        assertTrue(sent.contains("scroll 0 -1"));
        int then = sent.size();
        go(b, c);
        lift(c);
        assertTrue(sight.zoom() > 1.5);
        assertTrue(sent.size() - then <= 1);
    }

    @Test
    public void atWholeAPinchThatTurnsIntoASlideIsTheWheel() {
        fit();
        double[] a = {400, 600, 600, 600}, b = {385, 600, 615, 600}, back = {400, 600, 600, 600}, up = {400, 400, 600, 400};
        two(a, b, false);
        go(b, back);
        assertTrue(sent.isEmpty());
        go(back, up);
        assertTrue(sent.contains("scroll 0 -1"));
        lift(up);
        sight.arrive();
        assertEquals(1, sight.zoom(), 0);
    }

    @Test
    public void aFlickedWheelRollsOnAndATouchStopsIt() {
        fit();
        double[] a = {450, 700, 550, 700}, b = {450, 300, 550, 300};
        two(a, b, true);
        assertTrue(sight.moving());
        sent.clear();
        for (int i = 0; i < 10; i++) sight.step(1 / 60.0);
        assertTrue(sent.contains("scroll 0 -1"));
        sent.clear();
        sight.down(3, 500, 500, clock + 200);
        assertFalse(sight.moving());
        sight.up(3, 500, 500, clock + 210);
        sent.clear();
        two(a, b, false);                                   // it came to rest before the fingers left: no roll
        clock += 300;
        lift(b);
        assertFalse(sight.moving());
    }

    @Test
    public void aFingerDuringTheSpringIsAnsweredAtOnce() {
        fit();
        two(new double[]{200, 500, 800, 500}, new double[]{440, 500, 560, 500}, true);
        sight.step(1 / 60.0);
        sight.down(1, 300, 500, clock + 30);
        sight.up(1, 300, 500, clock + 80);
        assertTrue(sent.contains("left down") && sent.contains("left up"));
        come();
        assertEquals(1, sight.zoom(), 0);
    }

    @Test
    public void itLeansToOneSideAndTapsStillLandRight() {
        PortalSight s = sight;
        s.view(2000, 1000);
        s.picture(1000, 1000);
        assertEquals(1000, s.beside(), 0.01);
        s.lean(1, false);
        assertEquals(500, s.left(), 0.01);
        for (int i = 0; i < 200 && s.moving(); i++) s.step(1 / 60.0);
        assertEquals(1000, s.left(), 0.01);
        s.down(1, 1250, 250, 0);
        s.up(1, 1250, 250, 50);
        assertEquals("[to 0.25 0.25, left down, left up]", sent.toString());
        s.zoomAt(4, 1500, 500);                             // wider than the glass: there is no side to lean to
        assertEquals(0.5, s.u(1500), 0.01);
        s.lean(0, true);
        s.whole();
        s.arrive();
        assertEquals(500, s.left(), 0.01);
    }
}
