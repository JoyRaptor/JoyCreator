import com.fadcam.ui.faditor.pick.EndGrab;

/**
 * STF-b: a finger that comes down on a clip's end. Flicks never move it, however they gather speed and however often the
 * screen reports; drags take hold within the first moment, whatever they do after it.
 *
 * Run: bash tools/jvm-harness/run-endgrab.sh
 */
public class EndGrabTest {
    static int fails = 0, checks = 0;

    static void check(boolean c, String n) {
        checks++;
        if (!c) { fails++; System.out.println("FAIL  " + n); } else System.out.println("PASS  " + n);
    }

    interface Way { double at(double part); }
    static final Way EVEN = p -> p, GATHERING = p -> p * p, PLACED = p -> p * p * p * (10 - 15 * p + 6 * p * p);

    /** What became of the end: "flick", "tap" or "trim@ms" (when it took hold). */
    static String play(double dp, long stillMs, long moveMs, long stopMs, Way way, int everyMs) {
        EndGrab g = new EndGrab();
        g.begin(1000);
        long hold = -1, total = stillMs + moveMs + stopMs;
        double speed = 0, last = 0;
        for (long t = everyMs; t <= stillMs + moveMs; t += everyMs) {
            if (t <= stillMs) continue;     // a finger that lies still reports nothing
            double at = dp * way.at((t - stillMs) / (double) moveMs);
            speed = (at - last) * 1000 / everyMs;
            last = at;
            if (hold >= 0) continue;
            EndGrab.Is is = g.move(1000 + t, (float) at);
            if (is == EndGrab.Is.LOOK) return "flick";
            if (is == EndGrab.Is.GRAB) hold = t;
        }
        if (stopMs > 40) speed = 0;
        if (hold < 0) return g.lift((float) last, 8f) == EndGrab.Is.LOOK ? "flick" : "tap";
        return g.wasFlick(1000 + total, (float) speed) ? "flick" : "trim@" + hold;
    }

    public static void main(String[] args) {
        for (int every : new int[]{4, 8, 16, 33}) {
            String hz = ", seen every " + every + " ms";
            for (Way w : new Way[]{EVEN, GATHERING}) {
                String how = (w == EVEN ? " (even)" : " (gathering speed)") + hz;
                is("flick", play(233, 0, 160, 0, w, every), "the flick from the film walk" + how);
                is("flick", play(120, 0, 100, 0, w, every), "a short flick" + how);
                is("flick", play(100, 0, 180, 0, w, every), "a gentle flick" + how);
                is("flick", play(300, 20, 120, 0, w, every), "a hard flick after a blink" + how);
                is("flick", play(40, 0, 60, 0, w, every), "a flick over before it was judged" + how);
            }
            is("flick", play(300, 0, 500, 300, EVEN, every), "a quick sweep along the film that stops" + hz);
            for (double dp : new double[]{8, 40, 90}) {
                trims(play(dp, 0, 1200, 0, EVEN, every), 1200, "a slow drag of " + dp + " dp" + hz);
                trims(play(dp, 0, 450, 80, PLACED, every), 450, "an ordinary drag of " + dp + " dp" + hz);
                trims(play(dp, 100, 130, 60, PLACED, every), 230, "a pro: lands, darts " + dp + " dp, stops" + hz);
                trims(play(dp, 0, 280, 60, PLACED, every), 280, "a pro who never paused, " + dp + " dp" + hz);
            }
            trims(play(400, 120, 200, 60, EVEN, every), 160, "after a still moment any speed trims" + hz);
            String s = play(200, 100, 400, 0, EVEN, every);
            trims(s, 100 + 2 * every + 8, "after a still moment it follows at once" + hz);
            is("tap", play(2, 0, 60, 0, EVEN, every), "a tap" + hz);
            is("tap", play(2, 0, 400, 0, EVEN, every), "a long wavering tap" + hz);
        }
        EndGrab g = new EndGrab();
        g.begin(0);
        check(g.isTooSoonToShow(40) && !g.isTooSoonToShow(95), "held still, the end shows as held after the moment, without being moved");
        g.move(100, 10);
        check(!g.isWaiting() && !g.isTooSoonToShow(50), "and from there it is held");
        System.out.println(fails == 0 ? "ALL PASS (" + checks + ")" : fails + " FAILED of " + checks);
        System.exit(fails == 0 ? 0 : 1);
    }

    static void is(String want, String got, String what) { check(want.equals(got), what + (want.equals(got) ? "" : " [" + got + "]")); }

    /** It trims, and holds the end no later than this. */
    static void trims(String got, long by, String what) {
        boolean ok = got.startsWith("trim@") && Long.parseLong(got.substring(5)) <= by;
        check(ok, what + " [" + got + "]");
    }
}
