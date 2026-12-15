import com.fadcam.ui.faditor.player.BlendRest;

/**
 * STU-8d: a film that stops inside a blend rests on the blend moment that was on screen, and play from inside a
 * blend goes on from there. The old rule is the control: the blend ran on to the next clip after a pause, and a
 * blend met part-way started over.
 *
 *   bash tools/jvm-harness/run-blendrest.sh
 */
public class BlendRestTest {
    static int pass = 0, fail = 0;

    static void check(String name, boolean ok) {
        if (ok) { pass++; System.out.println("ok   " + name); }
        else { fail++; System.out.println("FAIL " + name); }
    }

    static final long[] STARTS = {0L, 2000L, 6000L, 54321L};
    static final long[] LENGTHS = {300L, 600L, 1200L, 4000L, 8000L};
    static final float[] SHOWN = {0f, 0.01f, 0.1f, 0.25f, 0.5f, 0.75f, 0.9f, 0.99f, 1f};

    /** How far (ms of the blend) the picture moved on after the pause: from what was shown to where it rests. */
    static long ranOn(long start, long len, float shown, boolean oldRule) {
        long clock = start + Math.round(len * (double) shown);
        long rest = oldRule ? BlendRest.oldRestAt(start, len, shown, clock) : BlendRest.restAt(start, len, shown, clock);
        return rest - clock;
    }

    /** How much of the blend (ms of its whole length) plays a second time when play is pressed at restMs. */
    static long replayed(long start, long len, long restMs, float speed, long wholeMs, boolean oldRule) {
        float from = oldRule ? BlendRest.oldStartProgress(restMs, start, len, speed)
                : BlendRest.startProgress(restMs, start, len, speed);
        return Math.round((BlendRest.clockProgress(restMs, start, len) - from) * (double) wholeMs);
    }

    public static void main(String[] args) {
        // ── the rest is inside the blend, on what was shown ────────────────────────────────────────────────────
        int outside = 0, off = 0, cases = 0;
        for (long s : STARTS) for (long len : LENGTHS) for (float p : SHOWN) {
            cases++;
            long rest = BlendRest.restAt(s, len, p, s);            // the clock is ignored when a progress was shown
            long last = s + len - BlendRest.END_GUARD_MS;
            if (rest < s || rest > last) outside++;
            long want = Math.min(last, s + Math.round(len * (double) p));
            if (rest != want) off++;
        }
        check("the rest is inside the blend and short of its end, " + cases + " cases (outside: " + outside + ")", outside == 0);
        check("the rest is the progress that was on screen, to the millisecond (off: " + off + ")", off == 0);

        // ── the picture does not run on after the pause ───────────────────────────────────────────────────────
        int newRuns = 0, oldRuns = 0; long oldWorst = 0;
        for (long s : STARTS) for (long len : LENGTHS) for (float p : SHOWN) {
            if (ranOn(s, len, p, false) > 0) newRuns++;
            long o = ranOn(s, len, p, true);
            if (o > 0) oldRuns++;
            oldWorst = Math.max(oldWorst, o);
        }
        check("after a pause the picture never moves ON through the blend (" + newRuns + " of " + cases + ")", newRuns == 0);
        check("control, the old rule: it ran on to the next clip in " + oldRuns + " of " + cases
                + " cases, by up to " + oldWorst + " ms", oldRuns >= cases - STARTS.length * LENGTHS.length && oldWorst == 8000);
        check("paused half-way through a 4 s blend: the film rests 2 s in (the old rule: at the next clip, 4 s in)",
                BlendRest.restAt(6000, 4000, 0.5f, 0) == 8000 && BlendRest.oldRestAt(6000, 4000, 0.5f, 0) == 10000);

        // ── a blend that draws nothing of its own (a dissolve follows the film's clock) ───────────────────────
        check("nothing shown, the clock inside the blend: the rest is the clock",
                BlendRest.restAt(6000, 4000, BlendRest.NOT_SHOWN, 7234) == 7234);
        check("nothing shown, the clock before the blend: the rest is the blend's start",
                BlendRest.restAt(6000, 4000, BlendRest.NOT_SHOWN, 5990) == 6000);
        check("nothing shown, the clock at the clip's end: the rest stays short of the end",
                BlendRest.restAt(6000, 4000, BlendRest.NOT_SHOWN, 10000) == 10000 - BlendRest.END_GUARD_MS);
        check("a progress past the end counts as the end",
                BlendRest.restAt(6000, 4000, 1.7f, 0) == 10000 - BlendRest.END_GUARD_MS);
        check("a blend shorter than the guard rests on its start",
                BlendRest.restAt(500, 30, 0.5f, 0) == 500 && BlendRest.restAt(500, 0, 0.5f, 0) == 500);

        // ── the rest moves with what was shown, never backwards ───────────────────────────────────────────────
        boolean rising = true;
        for (long len : LENGTHS) {
            long before = Long.MIN_VALUE;
            for (int k = 0; k <= 1000; k++) {
                long r = BlendRest.restAt(1000, len, k / 1000f, 0);
                if (r < before) rising = false;
                before = r;
            }
        }
        check("a later picture never rests earlier (1001 steps on every length)", rising);

        // ── play pressed inside the blend goes on from there ──────────────────────────────────────────────────
        int newReplays = 0, oldReplays = 0; long oldWorstReplay = 0, newWorstReplay = 0; int resumes = 0;
        for (long s : STARTS) for (long len : LENGTHS) for (float p : SHOWN) {
            long rest = BlendRest.restAt(s, len, p, s);
            resumes++;
            long n = replayed(s, len, rest, 1f, len, false);
            long o = replayed(s, len, rest, 1f, len, true);
            newWorstReplay = Math.max(newWorstReplay, n);
            oldWorstReplay = Math.max(oldWorstReplay, o);
            if (n > BlendRest.OPENING_SLACK_MS) newReplays++;
            if (o > BlendRest.OPENING_SLACK_MS) oldReplays++;
        }
        check("play after a pause in a blend replays no more than the opening slack (worst " + newWorstReplay + " ms, "
                + newReplays + " of " + resumes + " over it)", newReplays == 0 && newWorstReplay <= BlendRest.OPENING_SLACK_MS);
        check("control, the old rule: " + oldReplays + " of " + resumes + " resumes replayed more, up to "
                + oldWorstReplay + " ms of blend", oldReplays > resumes / 2 && oldWorstReplay == 8000 - BlendRest.END_GUARD_MS);
        check("play at 2 s into a 4 s blend starts the animation half-way (the old rule: from its first frame)",
                Math.abs(BlendRest.startProgress(8000, 6000, 4000, 1f) - 0.5f) < 1e-6
                        && BlendRest.oldStartProgress(8000, 6000, 4000, 1f) == 0f);

        // ── a blend met at its opening plays whole, as it always did ──────────────────────────────────────────
        check("met one tick after it opens: from the first frame", BlendRest.startProgress(6050, 6000, 4000, 1f) == 0f);
        check("met at the slack exactly: from the first frame", BlendRest.startProgress(6150, 6000, 4000, 1f) == 0f);
        check("met one millisecond past the slack: from the clock's place",
                BlendRest.startProgress(6151, 6000, 4000, 1f) > 0.03f);
        check("at double speed the film runs twice as far in a tick: the slack is 300 ms of film",
                BlendRest.startProgress(6300, 6000, 8000, 2f) == 0f && BlendRest.startProgress(6301, 6000, 8000, 2f) > 0f);
        check("at half speed the slack is 75 ms of film",
                BlendRest.startProgress(6075, 6000, 2000, 0.5f) == 0f && BlendRest.startProgress(6076, 6000, 2000, 0.5f) > 0f);
        check("before the blend there is no progress", BlendRest.startProgress(5000, 6000, 4000, 1f) == 0f);

        // ── the part that is left ─────────────────────────────────────────────────────────────────────────────
        boolean adds = true;
        for (long whole : new long[] {100L, 600L, 1500L, 4000L, 10000L}) {
            for (int k = 0; k <= 100; k++) {
                float p = k / 100f;
                long left = BlendRest.remainingMs(whole, p);
                long played = Math.round(whole * (double) p);
                if (left < 1 || Math.abs(left + played - whole) > 1 && left != 1) adds = false;
            }
        }
        check("what was played and what is left make the whole blend (to 1 ms), and something is always left", adds);
        check("the whole blend from its first frame", BlendRest.remainingMs(4000, 0f) == 4000);
        check("a quarter left from three quarters in", BlendRest.remainingMs(4000, 0.75f) == 1000);
        check("a progress outside 0 to 1 is taken as the nearer end",
                BlendRest.remainingMs(4000, -3f) == 4000 && BlendRest.remainingMs(4000, 9f) == 1);

        // ── the clock's progress ──────────────────────────────────────────────────────────────────────────────
        check("the clock's progress runs 0 to 1 across the blend and stops at both ends",
                BlendRest.clockProgress(5000, 6000, 4000) == 0f && BlendRest.clockProgress(6000, 6000, 4000) == 0f
                        && Math.abs(BlendRest.clockProgress(7000, 6000, 4000) - 0.25f) < 1e-6
                        && BlendRest.clockProgress(10000, 6000, 4000) == 1f && BlendRest.clockProgress(99999, 6000, 4000) == 1f);
        check("a blend of no length does not divide by nothing", BlendRest.clockProgress(6000, 6000, 0) == 0f
                && BlendRest.clockProgress(6001, 6000, 0) == 1f);

        System.out.println();
        System.out.println("BlendRestTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
