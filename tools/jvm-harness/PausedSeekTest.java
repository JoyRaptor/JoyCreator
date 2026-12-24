import com.fadcam.ui.faditor.compositor.PausedSeek;

/**
 * STU-8 B-2: a paused picture-in-picture follows the playhead frame by frame.
 *
 *   bash tools/jvm-harness/run-pausedseek.sh
 */
public class PausedSeekTest {
    static int pass = 0, fail = 0;

    static void check(String name, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("ok   " + name); }
        else { fail++; System.out.println("FAIL " + name + "  " + detail); }
    }

    /**
     * A stand-in for one paused player: a seek moves its reported position to the time asked for at once (as the
     * real player does), clamped to the length of its file.
     */
    static final class Player {
        final long fileMs;
        long pos;
        long lastAsked = PausedSeek.NEVER;
        int seeks = 0;
        boolean dropNext = false;     // a seek lost while the clip is still loading

        Player(long fileMs, long pos) { this.fileMs = fileMs; this.pos = pos; }

        /** One paused tick with the new rule. */
        void tick(long want) {
            if (PausedSeek.shouldSeek(pos, want, lastAsked)) ask(want);
        }

        /** One paused tick with the rule before 12-15. */
        void tickOld(long want) {
            if (PausedSeek.shouldSeekOld(pos, want)) ask(want);
        }

        void ask(long want) {
            seeks++;
            lastAsked = want;
            if (dropNext) { dropNext = false; return; }
            pos = Math.min(want, fileMs);
        }
    }

    public static void main(String[] a) {
        // ── the owner's case: one frame at a time ──────────────────────────────────────────
        {
            Player old = new Player(60_000, 5_000);
            old.tickOld(5_000);
            old.tickOld(5_033);           // one frame of 30 fps later
            check("CONTROL: the old rule leaves the picture on the old frame after a one-frame move",
                    old.pos == 5_000 && old.seeks == 0, "pos " + old.pos + " seeks " + old.seeks);
            old.tickOld(5_066);
            check("CONTROL: the old rule catches up only on the second frame",
                    old.pos == 5_066 && old.seeks == 1, "pos " + old.pos + " seeks " + old.seeks);

            Player p = new Player(60_000, 5_000);
            p.tick(5_000);
            p.tick(5_033);
            check("a one-frame move is followed", p.pos == 5_033 && p.seeks == 2, "pos " + p.pos + " seeks " + p.seeks);
            p.tick(5_034);
            check("a one-millisecond move is followed", p.pos == 5_034 && p.seeks == 3, "pos " + p.pos);
            p.tick(5_001);
            check("a move backwards is followed", p.pos == 5_001 && p.seeks == 4, "pos " + p.pos);
        }

        // ── at rest: nothing is asked ─────────────────────────────────────────────────────
        {
            Player p = new Player(60_000, 5_000);
            for (int i = 0; i < 500; i++) p.tick(5_000);
            check("500 ticks from a pause on the time it reports: asked exactly once (it may show the whole frame before it)",
                    p.seeks == 1, "seeks " + p.seeks);
            p.tick(7_000);
            for (int i = 0; i < 500; i++) p.tick(7_000);
            check("after one move, 500 ticks at rest: one more seek in all", p.seeks == 2 && p.pos == 7_000, "seeks " + p.seeks);
        }

        // ── just paused: the player was playing and is a few ms off ───────────────────────
        {
            Player p = new Player(60_000, 4_988);       // 12 ms behind the playhead when the pause came
            p.tick(5_000);
            check("on pause the picture lands on the exact frame (it stayed up to 40 ms off)",
                    p.pos == 5_000 && p.seeks == 1, "pos " + p.pos + " seeks " + p.seeks);
            Player old = new Player(60_000, 4_988);
            old.tickOld(5_000);
            check("CONTROL: the old rule left it 12 ms off", old.pos == 4_988 && old.seeks == 0, "pos " + old.pos);
        }

        // ── the playhead past the end of the file: asked once, not on every tick ──────────
        {
            Player p = new Player(11_990, 11_000);      // the file is 10 ms shorter than the object's out point
            for (int i = 0; i < 300; i++) p.tick(12_000);
            check("a player that cannot reach the time is asked once (10 ms short)",
                    p.seeks == 1 && p.pos == 11_990, "seeks " + p.seeks + " pos " + p.pos);
            Player far = new Player(11_000, 10_000);     // a full second short: the old band re-asked every tick too
            for (int i = 0; i < 300; i++) far.tick(12_000);
            check("a second short of the time: asked on every tick, as before (nothing new)",
                    far.seeks == 300, "seeks " + far.seeks);
        }

        // ── a seek lost while the clip loads is asked again ───────────────────────────────
        {
            Player p = new Player(60_000, 0);
            p.dropNext = true;
            p.tick(9_000);
            check("the first seek was lost", p.pos == 0 && p.seeks == 1, "pos " + p.pos);
            p.tick(9_000);
            check("the next tick asks again and lands", p.pos == 9_000 && p.seeks == 2, "pos " + p.pos + " seeks " + p.seeks);
            Player near = new Player(60_000, 8_990);
            near.dropNext = true;
            near.tick(9_000);
            near.tick(9_000);
            check("a lost seek within 40 ms is not asked again (the old band; it is asked on the next move)",
                    near.seeks == 1 && near.pos == 8_990, "seeks " + near.seeks);
            near.tick(9_001);
            check("...and the next move lands it", near.pos == 9_001 && near.seeks == 2, "pos " + near.pos);
        }

        // ── after playing, the memory is cleared ──────────────────────────────────────────
        {
            Player p = new Player(60_000, 5_000);
            p.tick(5_500);
            p.lastAsked = PausedSeek.NEVER;        // played on from 5.5 s; the host clears it
            p.pos = 8_020;                         // where playing left it
            p.tick(8_000);
            check("paused again after playing: the exact frame is asked for", p.pos == 8_000 && p.seeks == 2, "pos " + p.pos);
        }

        // ── a scrub: every tick of a slow drag is followed, a rest costs nothing ──────────
        {
            Player p = new Player(60_000, 0);
            Player old = new Player(60_000, 0);
            int wrongNew = 0, wrongOld = 0;
            long t = 0;
            java.util.Random r = new java.util.Random(8);
            for (int i = 0; i < 20_000; i++) {
                if (r.nextInt(4) != 0) t = Math.max(0, Math.min(59_000, t + r.nextInt(81) - 40));   // moves of up to 40 ms either way
                p.tick(t);
                old.tickOld(t);
                if (p.pos != t) wrongNew++;
                if (old.pos != t) wrongOld++;
            }
            check("20,000 small moves: the picture is on the playhead's frame after every tick", wrongNew == 0, "off on " + wrongNew);
            check("CONTROL: with the old rule it was off after most of them", wrongOld > 10_000, "off on " + wrongOld);
        }

        System.out.println((fail == 0 ? "PASS " : "FAIL ") + pass + "/" + (pass + fail));
        System.exit(fail == 0 ? 0 : 1);
    }
}
