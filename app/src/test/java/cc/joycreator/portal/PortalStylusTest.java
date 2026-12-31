package cc.joycreator.portal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.Test;

public class PortalStylusTest {

    /** Android's own sum, from source.android.com "Touch devices". */
    private static double[] android(double x, double y) {
        double a = Math.toRadians(x), b = Math.toRadians(y);
        return new double[]{Math.acos(Math.cos(a) * Math.cos(b)), Math.atan2(-Math.sin(a), Math.sin(b))};
    }

    @Test
    public void theLeanComesOutAsThePenSaidIt() {
        for (int x = -65; x <= 65; x += 5) {
            for (int y = -65; y <= 65; y += 5) {
                double[] a = android(x, y), t = PortalStylus.tilt(a[0], a[1]);
                assertEquals(x + " " + y, x, t[0], 0.01);
                assertEquals(x + " " + y, y, t[1], 0.01);
            }
        }
    }

    @Test
    public void uprightTheDirectionMeansNothing() {
        for (double p = -3.1; p < 3.1; p += 0.3) {
            double[] t = PortalStylus.tilt(Math.toRadians(0.4), p);
            assertTrue(Math.hypot(t[0], t[1]) < 0.41);
        }
    }

    @Test
    public void aShiverIsEvenedOutAndATurnGoesThroughAtOnce() {
        PortalStylus.Steady s = new PortalStylus.Steady();
        Random r = new Random(1);
        double in = 0, out = 0, was = 30, before = 30;
        for (int i = 0; i < 400; i++) {
            double now = 30 + r.nextGaussian() * 0.5, got = s.next(new double[]{now, 0}, i * 4000L)[0];
            if (i > 0) {
                in += Math.abs(now - was);
                out += Math.abs(got - before);
            }
            was = now;
            before = got;
        }
        assertTrue("from " + in + " to " + out, out < in / 3);
        assertEquals(50, s.next(new double[]{50, 0}, 1_604_000)[0], 0);
        // A steady turn of 100 degrees a second is never more than 2.5 degrees behind.
        for (int i = 1; i < 50; i++) {
            assertEquals(50 + i * 0.4, s.next(new double[]{50 + i * 0.4, 0}, 1_604_000 + i * 4000L)[0], 2.5);
        }
    }

    @Test
    public void olderAndNewerAndroidNameTheSameButtons() {
        assertEquals(PortalStylus.SIDE, PortalStylus.buttons(32, false));
        assertEquals(PortalStylus.SIDE, PortalStylus.buttons(2, false));
        assertEquals(PortalStylus.SECOND, PortalStylus.buttons(64, false));
        assertEquals(PortalStylus.SECOND | PortalStylus.ERASER, PortalStylus.buttons(4, true));
        assertEquals(PortalStylus.THIRD | PortalStylus.FOURTH, PortalStylus.buttons(8 | 16, false));
        assertEquals("only the tip", 0, PortalStylus.buttons(1, false));
    }

    @Test
    public void pointsGatherWhileTheLaneIsBusyAndKeepTheirOrder() {
        List<Runnable> lane = new ArrayList<>();
        List<String> went = new ArrayList<>();
        PortalStylus.Lane pen = new PortalStylus.Lane(lane::add, went::add);
        pen.add("h[", "1");
        pen.add("h[", "2");
        pen.add("other[", "3");
        pen.seal();
        pen.add("other[", "4");
        lane.forEach(Runnable::run);
        pen.add("other[", "5");
        lane.get(3).run();
        assertEquals("[h[1,2]}}, other[3]}}, other[4]}}, other[5]}}]", went.toString());
    }

    @Test
    public void aPensNameCannotBreakTheCommand() {
        assertEquals("{\"id\":\"1:2:a b c\",\"name\":\"a b c\",\"tilt\":true,\"pressure\":false,\"hover\":true}",
                PortalStylus.about(1, 2, "a\"b\\c", true, false, true));
    }

    private static PortalPenCheck scribbled(java.util.function.IntPredicate shivers) {
        PortalPenCheck c = new PortalPenCheck();
        Random r = new Random(2);
        for (int cell = 0; cell < PortalPenCheck.ACROSS * PortalPenCheck.DOWN; cell++) {
            double x = (cell % PortalPenCheck.ACROSS + 0.5) / PortalPenCheck.ACROSS;
            double y = (cell / PortalPenCheck.ACROSS + 0.5) / PortalPenCheck.DOWN;
            for (int i = 0; i < 40; i++) {
                double by = shivers.test(cell) ? 4 : 0.1;
                c.touch(x, y, new double[]{20 + i * 0.5 + r.nextGaussian() * by, 10}, 0.5, cell * 1000L + i * 4L);
            }
        }
        return c;
    }

    @Test
    public void aFaultInOnePlaceIsTheGlassAndOneEverywhereIsThePen() {
        assertEquals(PortalPenCheck.Verdict.MORE, new PortalPenCheck().verdict());
        assertEquals(PortalPenCheck.Verdict.FINE, scribbled(i -> false).verdict());
        PortalPenCheck crack = scribbled(i -> i == 14 || i == 15);
        assertEquals(PortalPenCheck.Verdict.GLASS, crack.verdict());
        assertTrue(crack.bad(14) && crack.bad(15) && !crack.bad(16));
        assertEquals(PortalPenCheck.Verdict.PEN, scribbled(i -> true).verdict());
    }

    @Test
    public void aPenLostWhilePressingTwiceInOnePlaceIsTheGlass() {
        PortalPenCheck c = scribbled(i -> false);
        for (int n = 0; n < 2; n++) {
            c.touch(0.1, 0.1, new double[]{0, 0}, 0.6, 900_000 + n * 1000);
            c.lift();
        }
        assertEquals(PortalPenCheck.Verdict.GLASS, c.verdict());
    }
}
