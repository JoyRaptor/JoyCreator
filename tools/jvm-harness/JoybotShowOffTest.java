package com.fadcam.ui.lobby;

import com.fadcam.ui.lobby.arrival.CornerSwoop;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * BOT5-d (owner's picks of 12-10, options page section B): Joybot's swoop to his corner, his show-off moves, three quick
 * taps and the firsts he shows off for, off device. Usage: {@code bash tools/jvm-harness/run-joybot-showoff.sh}
 */
public class JoybotShowOffTest {
    private static int fails = 0, checks = 0;

    private static void check(boolean ok, String what) {
        checks++;
        if (!ok) { fails++; if (fails < 40) System.out.println("FAIL " + what); }
    }

    public static void main(String[] a) {
        picks();
        swoopPage();
        swoops();
        stunts();
        picker();
        triple();
        milestones();
        System.out.println(checks + " checks, " + fails + " failed");
        if (fails > 0) System.exit(1);
        System.out.println("JoybotShowOffTest OK");
    }

    // The owner's numbers, pinned: B3 2.5x, B8 1.8 s; the show-off at least twice his size (big moves toward you).
    static void picks() {
        check(CornerSwoop.PEAK == 2.5f, "B3: 2.5 times at the top of the swoop");
        check(CornerSwoop.FLY_MS == 1800L, "B8: the swoop takes 1.8 s");
        check(CornerSwoop.WIND_MS >= 200L, "a visible wind-up before he goes");
        check(JoybotStunts.PEAK >= 2f && JoybotStunts.PEAK <= 3f, "show-off moves come toward you at 2 to 3 times");
        check(JoybotStunts.Move.values().length == 4, "B5: loop, barrel roll, spin, salute (backflip stays a tap's)");
    }

    // The options page's own swoop: start (180,330), seat (48,668) on a 360 x 740 phone; inner points (330,150) (250,420).
    static void swoopPage() {
        CornerSwoop s = new CornerSwoop(180, 330, 48, 668, 360, 740, 1f, .62f);
        CornerSwoop.Pose p = new CornerSwoop.Pose();
        float worst = 0f;
        for (int i = 0; i <= 100; i++) {
            float k = i / 100f, u = k < .5f ? 4 * k * k * k : 1 - (float) Math.pow(-2 * k + 2, 3) / 2;
            s.at(CornerSwoop.WIND_MS + Math.round(k * CornerSwoop.FLY_MS), p);
            float x = bez(180, 330, 250, 48, u), y = bez(330, 150, 420, 668, u);
            worst = Math.max(worst, (float) Math.hypot(p.x - x, p.y - y));
        }
        check(worst < 6f, "the swoop follows the options page's arc (worst " + worst + " px)");
    }

    static float bez(float a, float b, float c, float d, float u) {
        float m = 1 - u;
        return m * m * m * a + 3 * m * m * u * b + 3 * m * u * u * c + u * u * u * d;
    }

    // Any phone, any start and seat: from where he is to the seat, smooth, on screen, 2.5x at the top, seat size at the end.
    static void swoops() {
        Random r = new Random(7);
        CornerSwoop.Pose p = new CornerSwoop.Pose();
        float[][] screens = {{1080, 2220, 2.75f}, {1440, 2960, 4f}, {1848, 2960, 2.6f}, {2560, 1600, 2f}, {720, 1520, 2f}};
        int n = 0;
        for (float[] sc : screens) for (int i = 0; i < 40; i++, n++) {
            float w = sc[0], h = sc[1], dp = sc[2];
            float fx = w * (.08f + .84f * r.nextFloat()), fy = h * (.15f + .8f * r.nextFloat());
            float tx = w * (.04f + .92f * r.nextFloat()), ty = h * (.03f + .94f * r.nextFloat());
            float end = .3f + .7f * r.nextFloat();
            CornerSwoop s = new CornerSwoop(fx, fy, tx, ty, w, h, dp, end);
            String tag = "swoop " + n + " (" + Math.round(fx) + "," + Math.round(fy) + ")->(" + Math.round(tx) + "," + Math.round(ty) + ") ";
            s.at(0, p);
            check(near(p.x, fx) && near(p.y, fy) && p.scale == 1f && p.phase == CornerSwoop.WIND, tag + "starts where he is");
            s.at(CornerSwoop.landsAtMs(), p);
            check(near(p.x, tx) && near(p.y, ty) && near(p.scale, end) && p.phase == CornerSwoop.PLOP, tag + "lands on the seat at its size");
            check(p.sx > 1.15f && p.sy < .85f, tag + "plop: squashed as he touches down");
            s.at(CornerSwoop.totalMs(), p);
            check(p.phase == CornerSwoop.DONE && near(p.x, tx) && near(p.y, ty) && p.sx == 1f && p.sy == 1f && p.rot == 0f && near(p.scale, end),
                    tag + "settled on the seat, round and upright");
            // the wind-up crouches back, away from the way he sets off
            s.at(CornerSwoop.WIND_MS / 2, p);
            float bx = p.x - fx, by = p.y - fy;
            s.at(CornerSwoop.WIND_MS + 60, p);
            float gx = p.x - fx, gy = p.y - fy;
            check(bx * gx + by * gy < 0f || Math.hypot(gx, gy) < 1f, tag + "wind-up goes back before he goes");
            float maxS = 0f, maxJump = 0f, maxSJump = 0f, maxRJump = 0f, lastX = fx, lastY = fy, lastS = 1f, lastR = 0f;
            boolean onScreen = true, ringOutside = false, flipped = false;
            for (long t = 0; t <= CornerSwoop.totalMs(); t += 4) {
                s.at(t, p);
                maxS = Math.max(maxS, p.scale);
                maxJump = Math.max(maxJump, (float) Math.hypot(p.x - lastX, p.y - lastY) / dp);
                maxSJump = Math.max(maxSJump, Math.abs(p.scale - lastS));
                if (t != CornerSwoop.landsAtMs()) maxRJump = Math.max(maxRJump, Math.abs(p.rot - lastR));
                lastX = p.x; lastY = p.y; lastS = p.scale; lastR = p.rot;
                if (p.x < -1f || p.x > w + 1f || p.y < -1f || p.y > h + 1f) onScreen = false;
                if (Math.abs(p.rot) > CornerSwoop.MAX_LEAN + .01f) flipped = true;
                if (p.sx <= 0f || p.sy <= 0f) flipped = true;
                if ((p.ring >= 0f) != (p.phase == CornerSwoop.PLOP)) ringOutside = true;
            }
            check(Math.abs(maxS - CornerSwoop.PEAK) < .02f, tag + "2.5x at the top (" + maxS + ")");
            check(maxJump < 14f, tag + "no jump in place (" + maxJump + " dp in 4 ms)");
            check(maxSJump < .03f, tag + "size never jumps (" + maxSJump + ")");
            check(maxRJump < 2f, tag + "lean never snaps (" + maxRJump + " deg)");
            check(onScreen, tag + "stays on screen");
            check(!flipped, tag + "leans like a clock hand only, never flipped");
            check(!ringOutside, tag + "the ring shows only for the plop");
        }
        // B8: a tap skips the flight to the landing; after it, nothing changes
        check(CornerSwoop.skipTo(0) == CornerSwoop.landsAtMs(), "a tap in the wind-up skips to the landing");
        check(CornerSwoop.skipTo(900) == CornerSwoop.landsAtMs(), "a tap mid-flight skips to the landing");
        check(CornerSwoop.skipTo(CornerSwoop.landsAtMs() + 100) == CornerSwoop.landsAtMs() + 100, "a tap during the plop leaves it be");
    }

    static boolean near(float a, float b) { return Math.abs(a - b) < .5f; }

    // Each move, either side, with lots of room and with little: back exactly where he was, inside the room, never a flip.
    static void stunts() {
        JoybotStunts.Pose p = new JoybotStunts.Pose();
        float dp = 2.75f;
        float[][] rooms = {{600, 700}, {300, 260}, {120, 90}, {0, 0}, {40, 500}, {500, 30}};
        for (JoybotStunts.Move m : JoybotStunts.Move.values()) for (float dir : new float[]{1f, -1f}) for (float[] room : rooms) {
            JoybotStunts s = new JoybotStunts(m, dir, room[0], room[1], dp);
            String tag = m + " dir " + dir + " room " + room[0] + "/" + room[1] + " ";
            s.at(0, p);
            check(p.dx == 0f && p.dy == 0f && p.scale == 1f && p.phase == JoybotStunts.CROUCH, tag + "starts on his seat");
            s.at(JoybotStunts.CROUCH_MS - 10, p);
            check(p.sy < .92f, tag + "crouches to wind up");
            s.at(JoybotStunts.TOTAL_MS, p);
            check(p.phase == JoybotStunts.DONE && p.dx == 0f && p.dy == 0f && p.rot == 0f && p.scale == 1f && p.sx == 1f && p.sy == 1f
                    && p.sheet == JoybotStunts.Sheet.NONE, tag + "ends exactly as he started");
            float lastX = 0, lastY = 0, lastS = 1, lastR = 0, maxS = 0, maxJ = 0, maxSJ = 0, maxRJ = 0;
            boolean inside = true, flip = false, cellsOk = true, landed = false;
            int backs = 0;
            boolean wasBack = false;
            for (long t = 0; t <= JoybotStunts.TOTAL_MS; t += 4) {
                s.at(t, p);
                maxS = Math.max(maxS, p.scale);
                maxJ = Math.max(maxJ, (float) Math.hypot(p.dx - lastX, p.dy - lastY) / dp);
                maxSJ = Math.max(maxSJ, Math.abs(p.scale - lastS));
                float dr = Math.abs(p.rot - lastR) % 360f;
                maxRJ = Math.max(maxRJ, Math.min(dr, 360f - dr));
                lastX = p.dx; lastY = p.dy; lastS = p.scale; lastR = p.rot;
                if (-p.dy > room[0] + .5f || p.dx * dir > room[1] + .5f || p.dx * dir < -.5f) inside = false;
                if (p.sx <= 0f || p.sy <= 0f) flip = true;
                if (p.sheet == JoybotStunts.Sheet.SPIN && (p.cell < 1 || p.cell > 8)) cellsOk = false;
                if (p.sheet == JoybotStunts.Sheet.SALUTE && (p.cell < 0 || p.cell > 9)) cellsOk = false;
                boolean back = p.sheet == JoybotStunts.Sheet.SPIN && p.cell == 5;
                if (back && !wasBack) backs++;
                wasBack = back;
                if (p.land >= 0f) landed = true;
            }
            check(inside, tag + "stays inside what he is in, never behind his seat");
            check(!flip, tag + "squash and stretch never through zero (a card only turns like a clock hand)");
            check(maxS <= JoybotStunts.PEAK + .001f, tag + "never past " + JoybotStunts.PEAK + "x");
            if (room[0] >= 600) check(maxS >= JoybotStunts.PEAK - .01f, tag + "comes toward you at " + JoybotStunts.PEAK + "x");
            check(maxJ < 6f, tag + "smooth: no jump (" + maxJ + " dp in 4 ms)");
            check(maxSJ < .03f, tag + "size never jumps (" + maxSJ + ")");
            check(maxRJ < 12f, tag + "roll never snaps (" + maxRJ + " deg)");
            check(cellsOk, tag + "only his own drawings of the turn and the salute");
            check(landed, tag + "plops back onto his seat");
            if (m == JoybotStunts.Move.SPIN) check(backs == 2, tag + "twice round (his back shows twice, " + backs + ")");
            if (m == JoybotStunts.Move.BARREL) check(backs == 1, tag + "once round (" + backs + ")");
            if (m == JoybotStunts.Move.SALUTE) {
                s.at(JoybotStunts.CROUCH_MS, p);
                int first = p.cell;
                s.at(JoybotStunts.CROUCH_MS + JoybotStunts.AIR_MS - 1, p);
                check(first == 0 && p.cell == 0 && p.sheet == JoybotStunts.Sheet.SALUTE, tag + "salute starts and ends on his home drawing");
            }
            if (m == JoybotStunts.Move.LOOP && room[0] >= 600) {
                float minRot = 0f;
                for (long t = 0; t <= JoybotStunts.TOTAL_MS; t += 4) { s.at(t, p); minRot = Math.min(minRot, p.rot * dir); }
                check(minRot <= -350f, tag + "goes all the way round the loop");
            }
        }
    }

    static void picker() {
        JoybotStunts.Picker pk = new JoybotStunts.Picker(new Random(3));
        JoybotStunts.Move last = null;
        Set<JoybotStunts.Move> seen = new HashSet<>();
        boolean repeat = false;
        for (int i = 0; i < 1000; i++) {
            JoybotStunts.Move m = pk.next(true, true);
            if (m == last) repeat = true;
            seen.add(m);
            last = m;
        }
        check(!repeat, "never the same move twice running");
        check(seen.size() == 4, "all four moves come up");
        boolean bad = false;
        for (int i = 0; i < 200; i++) {
            JoybotStunts.Move m = pk.next(false, false);
            if (m != null && m != JoybotStunts.Move.LOOP) bad = true;
        }
        check(!bad, "with no drawings open only the loop plays");
        JoybotStunts.Picker solo = new JoybotStunts.Picker(new Random(1));
        check(solo.next(false, false) == JoybotStunts.Move.LOOP && solo.next(false, false) == null,
                "nothing (not the loop again) when the loop was last and nothing else is open");
        boolean salute = false;
        for (int i = 0; i < 200; i++) if (pk.next(true, false) == JoybotStunts.Move.SALUTE) salute = true;
        check(!salute, "no salute until its drawings are open");
    }

    static void triple() {
        JoybotTriple t = new JoybotTriple();
        check(!t.tap(0) && !t.tap(200) && t.tap(400), "three quick taps show off");
        check(!t.tap(500), "a fourth tap does not fire again");
        t = new JoybotTriple();
        check(!t.tap(0) && !t.tap(600) && !t.tap(1200), "three slow taps do not");
        t = new JoybotTriple();
        check(!t.tap(0) && !t.tap(1000) && !t.tap(1300) && t.tap(1600), "a slow tap, then three quick ones");
        t = new JoybotTriple();
        check(!t.tap(0) && !t.tap(450) && t.tap(900), "gaps of 450 ms, 900 ms in all: still quick");
        t = new JoybotTriple();
        check(!t.tap(0) && !t.tap(100) && t.tap(200) && !t.tap(300) && !t.tap(400) && t.tap(500), "six quick taps: two show-offs");
        t = new JoybotTriple();
        t.tap(0); t.tap(100); t.reset();
        check(!t.tap(200), "reset forgets the taps so far");
    }

    static void milestones() {
        final Map<String, String> m = new HashMap<>();
        JoybotMilestones.Store s = new JoybotMilestones.Store() {
            @Override public String get(String key) { return m.get(key); }
            @Override public void put(String key, String value) { if (value == null) m.remove(key); else m.put(key, value); }
        };
        check(JoybotMilestones.take(s) == null, "nothing waits at first");
        check(JoybotMilestones.reach(s, JoybotMilestones.FIRST_DRAWING), "first drawing: shows off");
        check(!JoybotMilestones.reach(s, JoybotMilestones.FIRST_DRAWING), "second drawing: does not");
        check(JoybotMilestones.reach(s, JoybotMilestones.FIRST_EXPORT), "first export: shows off");
        check(JoybotMilestones.reach(s, "first,project"), "a key with a comma is cleaned, not split");
        check(JoybotMilestones.FIRST_DRAWING.equals(JoybotMilestones.take(s)), "oldest first");
        JoybotMilestones.putBack(s, JoybotMilestones.FIRST_DRAWING);
        check(JoybotMilestones.FIRST_DRAWING.equals(JoybotMilestones.take(s)), "put back goes to the front");
        JoybotMilestones.shown(s, JoybotMilestones.FIRST_EXPORT);
        check("first-project".equals(JoybotMilestones.take(s)), "shown as it happened: no longer waits");
        check(JoybotMilestones.take(s) == null, "then nothing waits");
        check(!JoybotMilestones.reach(s, JoybotMilestones.FIRST_EXPORT), "a first counts once ever");
        check(!JoybotMilestones.reach(s, "  "), "a blank key is nothing");
    }
}
