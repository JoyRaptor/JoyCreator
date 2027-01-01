import com.fadcam.ui.faditor.compositor.PlayingSeek;

/**
 * STU-pipwaits: a small film that plays is left to load, plays from the moment it is there, and runs a little faster until it is level.
 * The app's rule before it is the control: sent on every tick while it loads or is 150 ms off.
 *
 *   bash tools/jvm-harness/run-playingseek.sh
 */
public class PlayingSeekTest {
    static int pass = 0, fail = 0;

    static void check(String name, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("ok   " + name + "  (" + detail + ")"); }
        else { fail++; System.out.println("FAIL " + name + "  " + detail); }
    }

    /** One player and the playhead over it, 16 ms a tick. Opening takes {@code opens} ms, each sending {@code loads}. */
    static final class Film {
        PlayingSeek seek = new PlayingSeek(150);
        long end;
        float speed, has;
        long opens, loads, now = 1000, from = 1000, readyAt;
        double want, pos;
        boolean plays, clockRuns = true, old, refuses;
        int sent, whileLoading, waited, changes;
        long heard, due, late, lateMost, firstPlay = -1, aheadMost, level = -1, stood, offAfterLevel;
        float fastest;

        Film(long opens, long loads, long end, float speed) {
            this.opens = opens;
            this.loads = loads;
            this.end = end;
            this.speed = has = speed;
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
            if (clockRuns) want += 16 * speed;
            if (want < end) due += 16;
            if (plays && !loading() && pos < end) {
                pos += 16 * has;
                if (want < end) heard += 16;
                if (firstPlay < 0) firstPlay = now;
            } else if (firstPlay >= 0 && want < end) stood += 16;
            if (old) {
                plays = true;
                if (loading() || Math.abs(pos - want) > 150) send((long) want);
                return;
            }
            boolean before = plays;
            long to = seek.tick(now, (long) want, (long) pos, loading(), pos >= end, end, speed);
            if (to != PlayingSeek.STAY) send(to);
            float is = seek.speed(speed, has);
            if (is != has) { changes++; has = refuses ? speed : is; }
            fastest = Math.max(fastest, has);
            plays = seek.plays();
            if (before && !plays) waited++;
            if (!loading()) {
                late = Math.round((want - pos) / speed);
                lateMost = Math.max(lateMost, late);
                aheadMost = Math.max(aheadMost, -late);
                if (level < 0 && Math.abs(late) <= 34) level = now;
                if (level >= 0) offAfterLevel = Math.max(offAfterLevel, Math.abs(late));
            }
        }

        void run(long ms) { for (long t = 0; t < ms; t += 16) tick(); }

        /** As the host does it: the exact place once, its own speed, and no more. */
        void pause() {
            seek.rest();
            plays = false;
            has = speed;
            pos = want;
            readyAt = now + loads;
        }

        public String toString() {
            return "sent " + sent + ", " + whileLoading + " while loading, waited " + waited + ", late by " + late + ", first played after " + (firstPlay - from) + " ms, level after "
                    + (level < 0 ? "never" : level - from + "") + ", stood " + stood + ", speed changed " + changes + " times, fastest " + fastest + ", now " + has;
        }
    }

    public static void main(String[] a) {
        // What the emulators took (53148485516, 53143683001): opening, one exact jump, and how long the small film is due.
        long[][] measured = {{1253, 3674, 4000}, {789, 3128, 4000}, {1390, 5069, 4000}, {1340, 4469, 4000}, {1005, 4940, 4000}, {1443, 5121, 4000}, {608, 1500, 2000}, {393, 1745, 3000}, {232, 1870, 3000}};
        for (long[] m : measured) {
            Film was = new Film(m[0], m[1], m[2], 1), is = new Film(m[0], m[1], m[2], 1);
            was.old = true;
            was.run(m[2]);
            is.run(m[2]);
            check("as measured, opens in " + m[0] + ", jumps in " + m[1] + ", due " + m[2] + ": plays from when it is there to the end, more than by the old rule (" + was.heard + ")",
                    is.sent == 0 && is.stood == 0 && is.heard >= m[2] - m[0] - 48 && is.heard > was.heard, "played " + is.heard + "; " + is);
        }
        {
            Film f = new Film(700, 700, 60_000, 1);
            f.old = true;
            f.run(5000);
            check("CONTROL: the old rule sends it on every tick and it never plays", f.firstPlay < 0 && f.sent > 250, f.toString());
        }
        for (long opens : new long[]{30, 200, 300, 700, 1500, 2900}) for (float speed : new float[]{0.25f, 0.5f, 1, 2, 3}) {
            Film f = new Film(opens, 700, 120_000, speed);
            f.run(30_000);
            check("opens in " + opens + ", speed " + speed + ": comes at once, never sent, never stands, level at last and at its own speed",
                    f.firstPlay - f.from <= opens + 32 && f.sent == 0 && f.waited == 0 && f.stood <= 16 && Math.abs(f.late) <= 150 && f.has == speed && f.changes <= 4 && f.fastest <= 4.01f, f.toString());
        }
        {   // the commonest: a phone, a film with the face in the corner
            Film f = new Film(300, 120, 60_000, 1);
            f.run(5000);
            check("a phone that opens it in 0.3 s: level about a second after that", f.level >= 0 && f.level - f.firstPlay <= 1100 && f.stood == 0, f.toString());
            Film g = new Film(60, 60, 60_000, 1);
            g.run(60_000);
            check("there from the start: never sent, never another speed", g.sent == 0 && g.waited == 0 && g.changes == 0, g.toString());
        }
        {   // no to and fro: what the player says of its place jumps by 20 ms
            Film f = new Film(900, 300, 120_000, 1);
            java.util.Random r = new java.util.Random(7);
            for (int i = 0; i < 6000; i++) {
                double shake = r.nextInt(41) - 20;
                f.pos += shake;
                f.tick();
                f.pos -= shake;
            }
            check("its place told 20 ms wrong to and fro, 96 s: the speed changes three times and no more", f.changes == 3 && f.has == 1 && Math.abs(f.late) <= 60, f.toString());
        }
        {   // too fast to be run faster
            Film f = new Film(900, 300, 600_000, 4);
            f.run(20_000);
            check("at four times its speed it is not run faster still: it plays on, late", f.changes == 0 && f.fastest == 4 && f.sent == 0 && f.stood == 0, f.toString());
            Film g = new Film(900, 300, 600_000, 0.1f);
            g.run(20_000);
            check("at a tenth it catches up too", g.sent == 0 && Math.abs(g.late) <= 150 && g.has == 0.1f, g.toString());
        }
        {   // the phone cannot
            Film f = new Film(900, 300, 60_000, 1);
            f.refuses = true;
            f.run(20_000);
            check("the phone keeps its speed when asked for another: asked once, plays on, never sent", f.changes == 1 && f.sent == 0 && f.stood == 0 && f.has == 1, f.toString());
        }
        {   // paused in the middle of catching up
            Film f = new Film(1200, 300, 60_000, 1);
            f.run(2000);
            check("in the middle of catching up it is fast", f.has == 1.5f, f.toString());
            f.pause();
            f.now += 2000;
            f.tick();
            check("paused there and played on: its own speed again, in its place", f.has == 1 && f.sent == 0 && Math.abs(f.late) <= 16, f.toString());
            f.run(3000);
            check("...and so it stays", f.has == 1 && f.sent == 0 && Math.abs(f.late) <= 150, f.toString());
        }
        {   // the person changes its speed in the middle of catching up
            Film f = new Film(1200, 300, 120_000, 1);
            f.run(2000);
            f.speed = 2;
            f.want *= 2;     // the same moment of the film is another place in the file now
            f.run(8000);
            check("its speed is changed in the middle of catching up: to there, and at the new speed in the end", f.has == 2 && f.sent == 1 && Math.abs(f.late) <= 150, f.toString());
            f.speed = 0.5f;
            f.run(8000);
            check("...and slower again", f.has == 0.5f && Math.abs(f.late) <= 150, f.toString());
        }
        {   // undone and cut in the middle of catching up
            for (long by : new long[]{-1500, -400, 400, 1500}) {
                Film f = new Film(1200, 300, 60_000, 1);
                f.want = f.pos = 2000;
                f.run(2000);
                boolean fast = f.has > 1;
                f.want += by;       // its move is undone: the same moment is another place in its file
                f.run(6000);
                check("a move of " + -by + " ms undone in the middle of catching up: sent there once, its own speed in the end", fast && f.sent == 1 && f.has == 1 && Math.abs(f.late) <= 150, f.toString());
            }
            Film f = new Film(1200, 300, 60_000, 1);
            f.run(2000);
            f.end = 2500;           // cut: the piece it plays ends sooner
            f.run(480);
            check("cut in the middle of catching up: the first piece plays on to its end", f.sent == 0 && f.stood == 0 && f.has > 1, f.toString());
            f.seek = new PlayingSeek(150);      // the second piece is loaded into the same player
            f.end = 60_000;
            f.pos = f.want;
            f.readyAt = f.now + 300;
            f.tick();
            check("...the second piece begins at its own speed", f.has == 1, f.toString());
            f.run(4000);
            check("...and is level at its own speed", f.sent == 0 && f.has == 1 && Math.abs(f.late) <= 150, f.toString());
            Film g = new Film(1200, 300, 60_000, 1);
            g.run(2000);
            g.end = 30_000;         // cut further on, the same player goes on
            g.run(4000);
            check("cut further on: nothing of it is seen, its own speed in the end", g.sent == 0 && g.stood == 0 && g.has == 1 && Math.abs(g.late) <= 150, g.toString());
        }
        {   // the film under it hangs
            Film f = new Film(60, 60, 60_000, 1);
            f.run(2000);
            f.clockRuns = false;
            double at = f.pos;
            f.run(3000);
            check("the playhead stands for 3 s: it stands after half a second too", f.pos - at <= 500 && !f.plays && f.sent == 0, "ran on " + (f.pos - at) + " ms; " + f);
            f.clockRuns = true;
            f.run(3000);
            check("...and goes on with the playhead, not sent anew, at its own speed", f.plays && f.sent == 0 && f.waited == 1 && f.has == 1 && Math.abs(f.late) <= 150, f.toString());
        }
        {   // the film under it hangs: heard beyond the standing playhead is wrong, catching up with it is not
            Film f = new Film(60, 60, 60_000, 1);
            f.run(2000);
            f.clockRuns = false;
            f.run(600);
            check("level as the playhead comes to stand: after 0.6 s it stands too, 0.3 s ahead at the most", !f.plays && f.pos - f.want <= 300 && f.sent == 0, "ahead by " + (f.pos - f.want) + "; " + f);
            double at = f.pos;
            f.run(3000);
            check("...and stays there", f.pos == at && !f.plays && f.sent == 0, f.toString());
            f.clockRuns = true;
            f.run(3000);
            check("...until the playhead goes on", f.plays && f.sent == 0 && Math.abs(f.late) <= 150 && f.has == 1, f.toString());
            Film g = new Film(1400, 60, 60_000, 1);
            g.run(1700);
            g.clockRuns = false;
            double behind = g.want - g.pos, most = 0;
            boolean played = g.plays;
            for (int i = 0; i < 180; i++) { g.tick(); if (g.plays) most = Math.max(most, g.pos - g.want); }
            check("1.3 s late as the playhead comes to stand: it plays on until it is there, and no further than 0.1 s", played && behind > 1000 && Math.abs(g.pos - g.want) <= 100 && most <= 100 && !g.plays && g.sent == 0,
                    "was behind by " + behind + ", played up to " + most + " beyond; " + g);
        }
        {   // at a seam the playhead stands while the next clip comes, then leaps by the time that passed (run 53163015816: 0.6 s)
            for (long stands : new long[]{300, 400, 600, 1000, 2000}) for (boolean late : new boolean[]{false, true}) {
                Film f = new Film(late ? 1400 : 60, 4700, 60_000, 1);
                f.run(late ? 1700 : 2000);
                f.clockRuns = false;
                f.run(stands);
                f.want += stands + 100;
                f.clockRuns = true;
                f.run(8000);
                check("the playhead stands for " + stands + " ms, then leaps to where it should be" + (late ? ", the small film still late" : "") + ": not loaded anew, in step again",
                        f.sent == 0 && Math.abs(f.late) <= 150 && f.has == 1, f.toString());
            }
            Film g = new Film(60, 300, 60_000, 1);
            g.run(2000);
            g.clockRuns = false;
            g.run(300);
            g.want += 5000;
            g.clockRuns = true;
            g.tick();
            check("it stands for 300 ms and is then moved by 5 s: sent at once", g.sent == 1, g.toString());
            g = new Film(60, 300, 60_000, 1);
            g.run(2000);
            g.clockRuns = false;
            g.run(600);
            g.want -= 1000;
            g.clockRuns = true;
            g.tick();
            check("it stands and is then moved back: sent at once", g.sent == 1, g.toString());
            g = new Film(60, 300, 120_000, 1);
            for (int i = 0; i < 40; i++) {      // a slow machine: it stands for 200 ms and leaps by 200, again and again
                g.clockRuns = false;
                g.run(192);
                g.want += 192;
            }
            g.clockRuns = true;
            g.run(2000);
            check("a playhead that goes in steps of 0.2 s: never sent, never waits", g.sent == 0 && g.waited == 0 && Math.abs(g.late) <= 150, g.toString());
        }
        {   // moved while it loads, and while it plays
            for (long by : new long[]{-900, 4000, -200, 700}) for (long after : new long[]{400, 4000}) {
                Film f = new Film(1000, 300, 60_000, 1);
                f.want = f.pos = 3000;
                f.run(after);
                int sent = f.sent;
                f.want += by;
                f.tick();
                check("the playhead is moved by " + by + " after " + after + " ms: sent at once", f.sent == sent + 1, f.toString());
                f.run(6000);
                check("...and in step after it, sent no more", Math.abs(f.late) <= 150 && f.sent == sent + 1 && f.has == 1, f.toString());
            }
        }
        {   // ahead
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
            check("...and goes on", f.plays && Math.abs(f.late) <= 150 && f.has == 1, f.toString());
            int waited = f.waited;
            f.pos = f.want + 300;
            f.tick();
            check("0.3 s ahead: it runs slower and does not stop", f.plays && f.has == 0.8f, f.toString());
            f.run(3000);
            check("...until it is level", f.waited == waited && f.has == 1 && Math.abs(f.late) <= 40, f.toString());
        }
        {   // seconds late
            Film f = new Film(3800, 300, 60_000, 1);
            f.run(8000);
            check("3.8 s late and much of it left: one jump, then level", f.sent == 1 && Math.abs(f.late) <= 150 && f.has == 1, f.toString());
            Film g = new Film(3800, 3000, 8000, 1);
            g.run(8000);
            check("3.8 s late and little of it left: it plays on", g.sent == 0 && g.stood == 0, g.toString());
        }
        {   // a machine that cannot keep up at all: each picture takes longer than it lasts
            Film f = new Film(500, 400, 600_000, 1);
            long played = 0;
            for (int i = 0; i < 3750; i++) {
                f.tick();
                if (f.plays && !f.loading()) f.pos -= 16 * f.has / 2;     // at half its speed
                if (!f.loading()) played += 16;
            }
            check("a player at half its speed for a minute: sent at most 7 times, plays late", f.sent <= 7 && played > 50_000, f + ", played " + played);
        }
        {   // the end of the file
            Film f = new Film(60, 60, 3000, 1);
            f.run(4000);
            check("at the end of its file it is not sent again", f.sent == 0, f.toString());
            f.want = 0;
            f.run(1000);
            check("...but from the front again when the film loops", f.sent == 1 && f.plays && f.has == 1 && Math.abs(f.late) <= 150, f.toString());
        }
        System.out.println((fail == 0 ? "PASS " : "FAIL ") + pass + "/" + (pass + fail));
        System.exit(fail == 0 ? 0 : 1);
    }
}
