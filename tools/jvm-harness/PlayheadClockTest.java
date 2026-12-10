import com.fadcam.ui.faditor.PlayheadClock;

/** W1-P004: the smooth playhead live takes are written against. */
public class PlayheadClockTest {
    static int passed = 0, failed = 0;

    static void check(String n, boolean ok) {
        if (ok) passed++; else { failed++; System.out.println("FAIL " + n); }
    }

    public static void main(String[] a) {
        // Studio's playhead moves every 50 ms; frames come every ~16.7 ms.
        PlayheadClock c = new PlayheadClock();
        long prev = -1;
        boolean even = true, back = false;
        long[] at = new long[61];
        for (int f = 0; f <= 60; f++) {
            long now = 1000 + Math.round(f * 1000.0 / 60);
            long raw = ((now - 1000) / 50) * 50;            // the stepped value
            long t = c.now(raw, now, true);
            at[f] = t;
            if (prev >= 0 && t < prev) back = true;
            prev = t;
        }
        for (int f = 2; f <= 60; f++) {
            long step = at[f] - at[f - 1];
            if (step < 10 || step > 24) even = false;
        }
        check("never goes backwards while rolling", !back);
        check("frame steps stay near one frame, not 0/50 ms jumps", even);
        check("tracks the real time within a frame", Math.abs(at[60] - 1000) <= 17);

        // puppet keys: snapping the smooth clock to the 33 ms take grid gives every grid step, not 33/66 alternation
        PlayheadClock k = new PlayheadClock();
        java.util.TreeSet<Long> keys = new java.util.TreeSet<>();
        for (int f = 0; f <= 120; f++) {
            long now = Math.round(f * 1000.0 / 120);
            long raw = (now / 50) * 50;
            keys.add((k.now(raw, now, true) / 33) * 33);
        }
        boolean gap = false;
        Long last = null;
        for (long v : keys) { if (last != null && v - last != 33) gap = true; last = v; }
        check("puppet key grid is filled step by step (no 66 ms gaps)", !gap);

        // a stall: the picture stops ticking, the clock waits instead of running away
        PlayheadClock s = new PlayheadClock();
        s.now(5000, 0, true);
        long during = s.now(5000, 1000, true);
        check("a 1 s stall runs at most MAX_LEAD past the last tick", during == 5000 + PlayheadClock.MAX_LEAD_MS);
        long after = s.now(5050, 1010, true);
        check("after a stall it holds until the picture catches up", after == during);

        // paused: the clock stays put
        PlayheadClock p = new PlayheadClock();
        p.now(2000, 0, false);
        check("paused clock does not move", p.now(2000, 3000, false) == 2000);
        check("paused, a small scrub back is followed exactly", p.now(1980, 3100, false) == 1980);
        // the old way (the raw stepped value) is what these checks catch: frames 0 or 50 ms apart
        long r0 = (1000 / 50) * 50, r1 = (1017 / 50) * 50, r2 = (1034 / 50) * 50, r3 = (1051 / 50) * 50;
        check("(control: the raw playhead does step 0/50 ms)", r1 - r0 == 0 && r3 - r2 == 50);

        // a jump back is followed and reported once
        PlayheadClock j = new PlayheadClock();
        j.now(8000, 0, true);
        j.now(8050, 50, true);
        long jumpedTo = j.now(1000, 60, true);
        check("a scrub back is followed", jumpedTo == 1000);
        check("the jump is reported", j.takeJump());
        check("only once", !j.takeJump());
        // tick jitter a few ms behind is not a jump
        PlayheadClock t = new PlayheadClock();
        t.now(3000, 0, true);
        t.now(3000, 40, true);
        t.now(3020, 45, true);
        check("a tick slightly behind the clock is not a jump", !t.takeJump());

        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
