import com.fadcam.ui.faditor.move.ObjectTimeMover.Span;
import com.fadcam.ui.faditor.move.TimeMoveController;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Move-in-time for any object kind (sprite, sound, picture-in-picture), not only text. */
public class TimeMoveControllerTest {
    static int pass = 0, fail = 0;
    static void eq(String what, Object want, Object got) {
        if (String.valueOf(want).equals(String.valueOf(got))) { pass++; System.out.println("PASS  " + what + " -> " + got); }
        else { fail++; System.out.println("FAIL  " + what + " want=" + want + " got=" + got); }
    }

    /** Stands in for a sprite / sound clip / PiP: a start, a length, and a lane of neighbours. */
    static final class Thing implements TimeMoveController.Subject {
        long start, dur; List<Span> sibs = new ArrayList<>(); long max = 100000;
        int refreshes = 0; List<String> undo = new ArrayList<>();
        List<Runnable> redos = new ArrayList<>(), undos = new ArrayList<>();
        Thing(long s, long d) { start = s; dur = d; }
        public long startMs() { return start; }
        public long durationMs() { return dur; }
        public long maxStartMs() { return max; }
        public List<Span> siblingSpans() { return sibs; }
        public void setStart(long ms) { start = ms; }
        public void onMoved(long ms) { refreshes++; }
        public void onCommitted(long from, long to, Runnable redo, Runnable undoR) {
            undo.add(from + ">" + to); redos.add(redo); undos.add(undoR);
        }
    }

    public static void main(String[] a) {
        // free move: one undo step for many ticks
        Thing t = new Thing(1000, 2000);
        TimeMoveController c = new TimeMoveController(t, () -> 0L);
        c.begin(); c.tick(500); c.tick(500); c.tick(300); c.end();
        eq("moved", 2300, t.start);
        eq("one undo step", 1, t.undo.size());
        eq("undo label", "1000>2300", t.undo.get(0));
        eq("live refreshes", true, t.refreshes >= 3);
        t.undos.get(0).run(); eq("undo restores", 1000, t.start);
        t.redos.get(0).run(); eq("redo reapplies", 2300, t.start);

        // locks flush against a neighbour in its own lane
        Thing s = new Thing(0, 1000); s.sibs = Arrays.asList(new Span(3000, 4000));
        TimeMoveController c2 = new TimeMoveController(s, () -> 0L);
        c2.begin(); c2.tick(1500); c2.tick(400); c2.tick(200); c2.end();
        eq("locks flush before neighbour", 2000, s.start);

        // no move = no undo step
        Thing n = new Thing(500, 100);
        TimeMoveController c3 = new TimeMoveController(n, () -> 0L);
        c3.begin(); c3.end();
        eq("no change, no undo", 0, n.undo.size());

        // jump to typed time, snapping
        Thing j = new Thing(0, 100);
        TimeMoveController c4 = new TimeMoveController(j, () -> 100L);
        c4.begin(); c4.jumpTo(1234); c4.end();
        eq("jump snaps", 1200, j.start);
        eq("jump one step", 1, j.undo.size());

        // cannot run past the end cap
        Thing m = new Thing(0, 100); m.max = 5000;
        TimeMoveController c5 = new TimeMoveController(m, () -> 0L);
        c5.begin(); c5.tick(99999); c5.end();
        eq("capped at end", 5000, m.start);

        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
