import com.fadcam.ui.faditor.layers.DrawerToggle;
import com.fadcam.ui.faditor.tools.DoubleTapDrawer;

/** W1-P009: a second double-tap on the picture closes the drawer the first one opened, and only that one. */
public class DoubleTapDrawerTest {
    static int failed = 0;
    static void check(String n, boolean ok) { if (!ok) { failed++; System.out.println("FAIL " + n); } else System.out.println("ok   " + n); }

    /** A drawer that opens on show() and counts its closes. */
    static final class FakeDrawer implements DoubleTapDrawer.Panel {
        boolean showing; int closes; int shows;
        void show() { showing = true; shows++; }
        @Override public boolean isShowing() { return showing; }
        @Override public int closeCount() { return closes; }
        @Override public void hide() { if (showing) { showing = false; closes++; } }
    }

    public static void main(String[] a) {
        long settled = DrawerToggle.GRACE_MS + 1;
        long justSelected = 100;

        FakeDrawer d = new FakeDrawer();
        DoubleTapDrawer t = new DoubleTapDrawer();
        check("first double-tap opens", !t.doubleTap("text:A", settled, () -> d, d::show) && d.showing);
        check("second double-tap on the same object closes", t.doubleTap("text:A", settled, () -> d, d::show) && !d.showing);
        check("third opens again", !t.doubleTap("text:A", settled, () -> d, d::show) && d.showing);

        // The drawer rebuilding after an edit (shown again, never closed) still closes on the next double-tap.
        d.show();
        check("after an edit rebuilt the drawer, a double-tap still closes", t.doubleTap("text:A", settled, () -> d, d::show) && !d.showing);

        // Another object's double-tap retargets: a double-tap back on the first one opens it.
        t.doubleTap("text:A", settled, () -> d, d::show);
        t.doubleTap("sprite:B", justSelected, () -> d, d::show);
        check("B's double-tap opened (drawer up)", d.showing);
        int shows = d.shows;
        check("double-tap back on A opens, never closes", !t.doubleTap("text:A", justSelected, () -> d, d::show) && d.showing && d.shows == shows + 1);

        // Closed by its X (or anything else) since: the next double-tap opens.
        FakeDrawer e = new FakeDrawer();
        DoubleTapDrawer u = new DoubleTapDrawer();
        u.doubleTap("viz:C", settled, () -> e, e::show);
        e.hide();
        e.show();   // reopened by a tap, not by this double-tap
        check("closed and reopened by something else: double-tap opens", !u.doubleTap("viz:C", settled, () -> e, e::show) && e.showing);

        // The first tap of the double-tap just selected it: open, as on the timeline.
        FakeDrawer f = new FakeDrawer();
        DoubleTapDrawer w = new DoubleTapDrawer();
        w.doubleTap("pip:D", settled, () -> f, f::show);
        check("selection just changed: double-tap opens", !w.doubleTap("pip:D", justSelected, () -> f, f::show) && f.showing);

        // A target whose open does nothing: never "closes" anything later.
        FakeDrawer g = new FakeDrawer();
        DoubleTapDrawer x = new DoubleTapDrawer();
        x.doubleTap("spine:E", settled, () -> g, () -> { });
        g.show();
        check("a no-op open is not remembered", !x.doubleTap("spine:E", settled, () -> g, () -> { }) && g.showing);

        // A drawer made by the first open (null before it).
        FakeDrawer[] lazy = { null };
        DoubleTapDrawer y = new DoubleTapDrawer();
        y.doubleTap("text:F", settled, () -> lazy[0], () -> { lazy[0] = new FakeDrawer(); lazy[0].show(); });
        check("lazily made drawer: second double-tap closes", y.doubleTap("text:F", settled, () -> lazy[0], () -> lazy[0].show()) && !lazy[0].showing);

        System.out.println(failed == 0 ? "ALL PASS" : failed + " FAILED");
        if (failed > 0) System.exit(1);
    }
}
