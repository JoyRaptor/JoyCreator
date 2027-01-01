import com.fadcam.ui.faditor.compositor.PlayingSeek;

/**
 * STU-pipwaits: a small film that plays is sent once, left to load, mended once, and waits when it is ahead.
 *
 *   bash tools/jvm-harness/run-playingseek.sh
 */
public class PlayingSeekTest {
    static int pass = 0, fail = 0;

    static void check(String name, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("ok   " + name + "  (" + detail + ")"); }
        else { fail++; System.out.println("FAIL " + name + "  " + detail); }
    }

    /** One player and the playhead over it, 16 ms a tick. A sending takes {@code loads} ms before anything plays. */
    static final class Film {
        final PlayingSeek seek = new PlayingSeek(150);
        final long end;
        final float speed;
        long opens, loads;
        long now = 1000, want, pos, readyAt;
        boolean plays, clockRuns = true, old;
        int sent, whileLoading, waited;
        long heard, late, lateMost, firstPlay = -1, aheadMost;

        Film(long opens, long loads, long end, float speed) {
            this.opens = opens;
            this.loads = loads;
            this.end = end;
            this.speed = speed;
            readyAt = now + opens;
        }

        boolean loading() { return now < readyAt; }

        void send(long to) {
            sent++;
            if (loading()) whileLoading++;
            pos = to;
            readyAt = now + (firstPlay < 0 && sent == 1 ? opens : loads);
        }

        void tick() {
            now += 16;
            if (clockRuns) want += Math.round(16 * speed);
            if (plays && !loading() && pos < end) {
                pos += Math.round(16 * speed);
                heard += 16;
                if (firstPlay < 0) firstPlay = now;
            }
            if (old) {
                plays = true;
                if (loading() || Math.abs(pos - want) > 150) send(want);
                return;
            }
            boolean before = plays;
            long to = seek.tick(now, want, pos, loading(), pos >= end, end, speed);
            if (to != PlayingSeek.STAY) send(to);
            plays = seek.plays();
            if (before && !plays) waited++;
            if (!loading()) {
                late = want - pos;
                lateMost = Math.max(lateMost, late);
                aheadMost = Math.max(aheadMost, -late);
            }
        }

        void run(long ms) { for (long t = 0; t < ms; t += 16) tick(); }

        /** As the host does it: the exact place once, and no more. */
        void pause() {
            seek.rest();
            plays = false;
            pos = want;
            readyAt = now + loads;
        }

        public String toString() {
            return "sent " + sent + ", " + whileLoading + " while loading, waited " + waited + ", late by " + late + ", first played after " + (firstPlay - 1000) + " ms";
        }
    }

    public static void main(String[] a) {
        {
            Film f = new Film(700, 700, 60_000, 1);
            f.old = true;
            f.run(5000);
            check("CONTROL: the old rule sends it on every tick and it never plays", f.firstPlay < 0 && f.sent > 250, f.toString());
        }
        for (long opens : new long[]{30, 200, 700, 1500, 3000}) for (long loads : new long[]{30, 200, 700}) for (float speed : new float[]{0.5f, 1, 2, 4}) {
            if (loads > opens) continue;
            Film f = new Film(opens, loads, 60_000, speed);
            f.run(12_000);
            check("opens in " + opens + ", loads in " + loads + ", speed " + speed + ": comes at once, one or two corrections, in step at the end",
                    f.firstPlay >= 0 && f.firstPlay - 1000 <= opens + 32 && f.whileLoading == 0 && f.sent <= 3 && Math.abs(f.late) <= 150 && f.waited <= 1, f.toString());
        }
        {
            Film f = new Film(60, 60, 60_000, 1);
            f.run(60_000);
            check("in step: never sent, never waits", f.sent == 0 && f.waited == 0, f.toString());
        }
        {
            Film f = new Film(700, 200, 60_000, 1);
            f.want = 5000;
            f.run(3000);
            check("begun in its middle: sent once to there, then mended once", f.sent == 2 && f.whileLoading == 1 && Math.abs(f.late) <= 150, f.toString());
        }
        {   // whole frames 10 s apart on a slow machine: a loading takes 2.5 s, now more, now less
            Film f = new Film(3000, 2500, 120_000, 1);
            java.util.Random r = new java.util.Random(4);
            for (int i = 0; i < 60; i++) {
                f.loads = 1500 + r.nextInt(2500);
                f.run(1000);
            }
            check("a minute with loadings of 1.5 to 4 s: it plays most of the time, and is sent seldom",
                    f.heard > 40_000 && f.sent <= 8 && f.whileLoading == 0, f + ", played " + f.heard + " of 60000 ms");
        }
        {   // a machine that cannot keep up at all: each picture takes longer than it lasts
            Film f = new Film(500, 400, 600_000, 1);
            long played = 0;
            for (int i = 0; i < 3750; i++) {
                f.tick();
                if (i % 2 == 0 && f.plays && !f.loading()) f.pos -= 16;     // at half its speed
                if (!f.loading()) played += 16;
            }
            check("a player at half its speed for a minute: sent at most 7 times, plays late", f.sent <= 7 && played > 50_000, f + ", played " + played);
        }
        {   // the film under it hangs
            Film f = new Film(60, 60, 60_000, 1);
            f.run(2000);
            f.clockRuns = false;
            long at = f.pos, heard = f.heard;
            f.run(3000);
            check("the playhead stands for 3 s: it stands within half a second too", f.heard - heard <= 300 && f.pos - at <= 300 && !f.plays && f.sent == 0,
                    "ran on " + (f.pos - at) + " ms");
            f.clockRuns = true;
            f.run(3000);
            check("...and goes on with the playhead, not sent anew", f.plays && f.sent == 0 && f.waited == 1 && Math.abs(f.late) <= 150, f.toString());
        }
        {   // moved while it loads, and while it plays
            for (long by : new long[]{-900, 4000, -200, 700}) for (long after : new long[]{400, 4000}) {
                Film f = new Film(1000, 300, 60_000, 1);
                f.want = 3000;
                f.run(after);
                int sent = f.sent;
                f.want += by;
                f.tick();
                check("the playhead is moved by " + by + " after " + after + " ms: sent at once", f.sent == sent + 1, f.toString());
                f.run(6000);
                check("...and in step after it", Math.abs(f.late) <= 150 && f.sent <= sent + 3, f.toString());
            }
        }
        {   // far ahead
            Film f = new Film(60, 60, 60_000, 1);
            f.run(1000);
            f.pos = f.want + 2000;
            f.tick();
            check("2 s ahead: sent back, no wait", f.sent == 1 && f.plays, f.toString());
            f.run(500);
            f.pos = f.want + 1000;
            f.tick();
            check("1 s ahead: it waits", f.sent == 1 && !f.plays, f.toString());
            f.run(2000);
            check("...and goes on", f.plays && Math.abs(f.late) <= 150, f.toString());
        }
        {   // paused and played on, in step and while loading
            Film f = new Film(800, 300, 60_000, 1);
            f.run(3000);
            int sent = f.sent;
            f.pause();
            f.now += 2000;
            f.run(2000);
            check("played on from a pause: it is in its place, not sent again", f.sent == sent && Math.abs(f.late) <= 150, f.toString());
            f.pause();
            f.now += 100;       // the pause's own place still loads
            f.run(3000);
            check("played on at once, the pause's place still loading: not sent while it loads", f.whileLoading == 0 && Math.abs(f.late) <= 350, f.toString());
            f.pause();
            f.want += 5000;
            f.now += 2000;
            f.run(3000);
            check("dragged while paused, then played on: sent to there", Math.abs(f.late) <= 150, f.toString());
        }
        {   // the end of the file
            Film f = new Film(60, 60, 3000, 1);
            f.run(4000);
            check("at the end of its file it is not sent again", f.sent == 0, f.toString());
            f.want = 0;
            f.run(1000);
            check("...but from the front again when the film loops", f.sent == 1 && f.plays && Math.abs(f.late) <= 150, f.toString());
            Film g = new Film(1500, 700, 2000, 1);
            g.run(4000);
            check("a short one that loads long is left to play late: a correction would end it", g.sent == 0 && g.heard >= 1900, g + ", played " + g.heard);
        }
        System.out.println((fail == 0 ? "PASS " : "FAIL ") + pass + "/" + (pass + fail));
        System.exit(fail == 0 ? 0 : 1);
    }
}
