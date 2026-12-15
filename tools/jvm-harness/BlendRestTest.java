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

        // ── a running shader blend follows the film's own clock ───────────────────────────────────────────────
        // A film: an 8 s blend opening 6 s into the outgoing clip. Its clock is played frame by frame (16 ms) with
        // whatever happens to it, and the blend's progress is compared with the film's own.
        final long S = 6000, L = 8000;
        check("animations off (scale 0), one frame in: the blend is 0.002 of the way, as the film is",
                BlendRest.frame(true, false, S + 16, S, L) == BlendRest.Frame.DRAW
                        && Math.abs(BlendRest.clockProgress(S + 16, S, L) - 0.002f) < 1e-6);
        check("control, the old rule with animations off: the blend is over at its first frame, the whole 8 s unseen",
                BlendRest.oldWallProgress(16, L, 0f) == 1f && BlendRest.oldWallProgress(0, L, 0f) == 1f);
        check("control, the old rule with animations at half length: over half-way through the film's blend",
                BlendRest.oldWallProgress(4000, L, 0.5f) == 1f && BlendRest.clockProgress(S + 4000, S, L) == 0.5f);
        check("control, the old rule with normal animations and a film that never waits: the same as the clock",
                Math.abs(BlendRest.oldWallProgress(2000, L, 1f) - BlendRest.clockProgress(S + 2000, S, L)) < 1e-6);

        // the film waits 2 s for data, 3 s into the blend (its clock stands; the wall clock does not)
        float worstNew = 0f, worstOld = 0f; int drawn = 0; boolean overEarly = false;
        for (long wall = 0; wall <= 10000; wall += 16) {
            long film = wall < 3000 ? wall : wall < 5000 ? 3000 : wall - 2000;     // ms into the blend
            if (film >= L) break;
            BlendRest.Frame f = BlendRest.frame(true, false, S + film, S, L);
            if (f != BlendRest.Frame.DRAW) overEarly = true; else drawn++;
            float truth = film / (float) L;
            worstNew = Math.max(worstNew, Math.abs(BlendRest.clockProgress(S + film, S, L) - truth));
            worstOld = Math.max(worstOld, Math.abs(BlendRest.oldWallProgress(wall, L, 1f) - truth));
        }
        check("a film that waits 2 s inside the blend: the blend waits with it (" + drawn + " frames drawn, worst "
                + worstNew + " apart)", !overEarly && drawn > 600 && worstNew < 1e-6);
        check("control, the old rule: the blend ran " + Math.round(worstOld * L) + " ms ahead of the film",
                Math.round(worstOld * L) == 2000);

        check("the film was paused: the blend rests", BlendRest.frame(false, false, S + 3000, S, L) == BlendRest.Frame.REST);
        check("paused at the very end: it rests, it does not hand over", BlendRest.frame(false, true, S + L, S, L) == BlendRest.Frame.REST);
        check("one millisecond short of the end: still drawn", BlendRest.frame(true, false, S + L - 1, S, L) == BlendRest.Frame.DRAW);
        check("the clock reaches the blend's end: over", BlendRest.frame(true, false, S + L, S, L) == BlendRest.Frame.OVER);
        check("the outgoing clip stopped 60 ms early (its file is that much short): over, not stuck",
                BlendRest.frame(true, true, S + L - 60, S, L) == BlendRest.Frame.OVER);
        check("a blend of no length is over at once", BlendRest.frame(true, false, S, S, 0) == BlendRest.Frame.DRAW
                && BlendRest.frame(true, false, S + 1, S, 0) == BlendRest.Frame.OVER);
        check("a clip at double speed: the blend is 16 s of the clip, and half-way after 8 s of it",
                BlendRest.clockProgress(S + 8000, S, 16000) == 0.5f && BlendRest.frame(true, false, S + 15999, S, 16000) == BlendRest.Frame.DRAW);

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
