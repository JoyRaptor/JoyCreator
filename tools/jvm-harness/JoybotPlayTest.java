package com.fadcam.ui.lobby;

import java.util.List;
import java.util.Random;

/**
 * Job 21 (owner, 12-03): Joybot's tumble, shouts left behind, wall words, lift and hover, scoot and glide, note-taking
 * trigger and hops on options, off device. Usage: {@code bash tools/jvm-harness/run-joybot-play.sh}
 */
public class JoybotPlayTest {
    private static int fails = 0, checks = 0;

    /** Neighbouring small seeds give alike first numbers in java.util.Random; scramble them. */
    private static Random rnd(long seed) { return new Random(seed * 0x9E3779B97F4A7C15L + 12345L); }

    private static void check(boolean ok, String what) {
        checks++;
        if (!ok) { fails++; if (fails < 40) System.out.println("FAIL " + what); }
    }

    public static void main(String[] a) {
        notes();
        shouts();
        wall();
        tumble();
        gesture();
        away();
        lift();
        hops();
        System.out.println(checks + " checks, " + fails + " failed");
        if (fails > 0) System.exit(1);
        System.out.println("JoybotPlayTest OK");
    }

    // 5. The regression: typing must start the notes from any calm mood, not only from IDLE.
    static void notes() {
        for (String m : new String[]{"IDLE", "TALK", "SHOW", "READ", "EXCITED", "OOPS"})
            check(JoybotNotes.shouldStart(m, false, true, false), "typing in mood " + m + " starts notes");
        for (String m : new String[]{"THINK", "WORK", "NERVOUS", "LISTEN"})
            check(!JoybotNotes.shouldStart(m, false, true, false), "typing in mood " + m + " leaves him be");
        check(!JoybotNotes.shouldStart("IDLE", true, true, false), "busy: no notes");
        check(!JoybotNotes.shouldStart("IDLE", false, false, false), "not typing: no notes");
        check(!JoybotNotes.shouldStart("IDLE", false, true, true), "already taking notes");
        check(JoybotNotes.shouldStop("LISTEN", true, false), "notes end when typing stopped and he still has the notepad");
        check(!JoybotNotes.shouldStop("TALK", true, false), "a mood that is not the notepad is not put away");
        check(!JoybotNotes.shouldStop("LISTEN", false, false), "voice listening is not ours to end");
        check(!JoybotNotes.shouldStop("LISTEN", true, true), "busy: the chat decides");
    }

    // 2. Shouts left behind.
    static void shouts() {
        Random r = new Random(3);
        boolean sawWhole = false, sawLong = false;
        String last = null;
        for (int i = 0; i < 300; i++) {
            String s = JoybotShouts.pick(r, last);
            check(!s.equals(last), "no shout twice running");
            last = s;
            if (JoybotShouts.isWhole(s)) sawWhole = true; else sawLong = true;
        }
        check(sawWhole && sawLong, "both whole and open-ended shouts occur");
        for (String s : new String[]{"Yeet!", "Oof"}) check(JoybotShouts.isWhole(s), s + " is whole");
        for (String s : new String[]{"Weeeeee", "Aghhhh", "Yeeeeeeeeeeeee", "Waaaaaa"}) check(!JoybotShouts.isWhole(s), s + " is open-ended");

        float dp = 3f;
        // letters are dropped one by one at the start, then spacing grows with speed
        for (String shout : JoybotShouts.LONG) {
            JoybotShouts.Trail t = new JoybotShouts.Trail(shout, dp);
            StringBuilder got = new StringBuilder();
            float x = 0f, slowGap = -1, fastGap = -1, lastX = 0f;
            float lastDropX = Float.NaN;
            long now = 0;
            for (int step = 0; step < 400; step++) {
                float speedDp = 300f + step * 6f;                       // keeps accelerating
                float moved = speedDp * dp * .016f;
                x += moved;
                now += 16;
                for (JoybotShouts.Drop d : t.advance(x, 100f, moved, speedDp * dp, now)) {
                    got.append(d.text);
                    check(d.x <= x + .01f && d.x >= 0f, "a letter is dropped on his path");
                    if (!Float.isNaN(lastDropX)) {
                        float g = d.x - lastDropX;
                        if (slowGap < 0) slowGap = g;
                        fastGap = g;
                    }
                    lastDropX = d.x;
                }
            }
            check(got.length() > shout.length(), shout + ": open-ended, goes on past the written letters (" + got.length() + ")");
            check(got.toString().startsWith(shout), shout + ": letters come in order, got " + got);
            check(got.length() <= JoybotShouts.MAX_DROPS, "capped");
            check(fastGap > slowGap * 1.5f, shout + ": spacing grows with speed " + slowGap + " -> " + fastGap);
        }
        check(JoybotShouts.Trail.gap(2000f, 1f) > JoybotShouts.Trail.gap(200f, 1f), "faster, wider gap");
        // each fades where it was dropped, then is gone
        JoybotShouts.Drop d = new JoybotShouts.Drop("e", 5f, 6f, 1000L, JoybotShouts.LETTER_LIFE_MS, false);
        check(d.alpha(1000L) == 1f, "fresh letter is solid");
        check(d.alpha(1000L + 600L) < 1f && d.alpha(1000L + 600L) > 0f, "half way it is fading");
        check(d.alpha(1000L + JoybotShouts.LETTER_LIFE_MS) == 0f && !d.alive(1000L + JoybotShouts.LETTER_LIFE_MS), "then gone");
        JoybotShouts.Drop w = JoybotShouts.whole("Yeet!", 20f, 30f, 0L);
        check(w.x == 20f && w.y == 30f && w.text.equals("Yeet!"), "a whole word stays at the launch point");
    }

    // 3. Wall words.
    static void wall() {
        Random r = new Random(9);
        java.util.Set<String> seen = new java.util.HashSet<>();
        String last = null;
        for (int i = 0; i < 200; i++) {
            String w = JoybotShouts.wallWord(r, last);
            check(!w.equals(last), "no wall word twice running");
            last = w;
            seen.add(w);
        }
        check(seen.size() == 5 && seen.contains("ah") && seen.contains("ow") && seen.contains("oof") && seen.contains("uh") && seen.contains("ngk"), "all five wall words " + seen);
        float[] p = JoybotShouts.wallPoint(true, -1, 40f, 300f, 1000f, 2000f);
        check(p[0] == 0f && p[1] == 300f, "left wall: on the wall, level with the hit");
        p = JoybotShouts.wallPoint(true, 1, 900f, 300f, 1000f, 2000f);
        check(p[0] == 1000f && p[1] == 300f, "right wall");
        p = JoybotShouts.wallPoint(false, -1, 400f, 30f, 1000f, 2000f);
        check(p[0] == 400f && p[1] == 0f, "top wall");
        p = JoybotShouts.wallPoint(false, 1, 400f, 1980f, 1000f, 2000f);
        check(p[0] == 400f && p[1] == 2000f, "floor");
        p = JoybotShouts.wallPoint(true, 1, 900f, -50f, 1000f, 2000f);
        check(p[1] == 0f, "never off the wall");
        check(JoybotShouts.popScale(0) == 0f, "starts at nothing");
        float peak = 0f;
        for (long t = 0; t < 400; t += 5) peak = Math.max(peak, JoybotShouts.popScale(t));
        check(peak > 1.25f, "pops past full size " + peak);
        check(Math.abs(JoybotShouts.popScale(300) - 1f) < .1f, "settles");
        JoybotShouts.Drop dw = JoybotShouts.wall("ow", 0, 0, 0);
        check(dw.alpha(JoybotShouts.WALL_LIFE_MS - 1) < .05f && !dw.alive(JoybotShouts.WALL_LIFE_MS), "fades away comically then gone");
    }

    // 1. Tumble (owner, 12-04: "The card may only rotate in z axis (as a clock hand) not x or y"; tumbling is drawn
    // from his own sheets). The pose carries no scale that could flip him; it picks drawings, a stretch and a depth.
    static void tumble() {
        JoybotTumble.Pose p = new JoybotTumble.Pose();
        for (int seed = 1; seed <= 40; seed++) {
            float vx = (seed % 2 == 0 ? 1 : -1) * (600f + seed * 45f);
            JoybotTumble t = new JoybotTumble(rnd(seed), vx);
            java.util.Set<Integer> cells = new java.util.HashSet<>();
            int lastSpin = -1;
            boolean whoaFirst = false, sawSpin = false;
            long age = 0;
            float speed = Math.abs(vx) * 2.2f;
            for (int i = 0; i < 150; i++) {                          // 2.4 s of flight, slowing
                float v = speed * (1f - i / 170f);
                t.advance(16, Math.signum(vx) * v, v * .3f, p);
                age += 16;
                check(p.stretch >= 0f && p.stretch <= JoybotTumble.MAX_STRETCH + 1e-4f, "a small stretch, never a squash through zero: " + p.stretch);
                check(p.depth >= 1f && p.depth <= 1f + JoybotTumble.LAUNCH_DEPTH + JoybotTumble.HIT_DEPTH + 1e-4f, "toward the camera a little, never away to nothing: " + p.depth);
                if (age <= JoybotTumble.WHOA_MS) {
                    whoaFirst |= p.sheet == JoybotTumble.Sheet.OOPS && p.cell == JoybotTumble.CELL_WHOA;
                    check(p.sheet == JoybotTumble.Sheet.OOPS, "the throw starts on his alarmed drawing");
                    continue;
                }
                if (p.sheet != JoybotTumble.Sheet.SPIN) continue;
                sawSpin = true;
                check(p.cell >= 1 && p.cell <= 9, "his turn's drawings only (spin 1-9): " + p.cell);
                cells.add(p.cell);
                if (lastSpin >= 0 && lastSpin != p.cell) {
                    int step = Math.floorMod(p.cell - lastSpin, 9);         // round the ring of nine drawings
                    if (step > 4) step -= 9;
                    if (vx > 0) check(step == 1 || p.cell == 1 && lastSpin == 9, "thrown right he turns 1, 2, 3 ... one drawing at a time: " + lastSpin + " -> " + p.cell);
                    else check(step == -1 || p.cell == 9 && lastSpin == 1, "thrown left he turns 9, 8, 7 ... one drawing at a time: " + lastSpin + " -> " + p.cell);
                }
                lastSpin = p.cell;
            }
            check(whoaFirst && sawSpin, "seed " + seed + ": alarmed first, then he turns");
            check(cells.size() >= 7, "seed " + seed + ": he goes all the way round in drawings " + cells);
            // he slows: finishes the turn he is on and faces you (spin 1 and 9 face front)
            for (int i = 0; i < 400 && !t.settled(); i++) t.advance(16, 0f, 0f, p);
            t.advance(16, 0f, 0f, p);                                   // at rest
            check(t.settled(), "seed " + seed + ": settles once slow");
            check(p.sheet == JoybotTumble.Sheet.SPIN && (p.cell == 1 || p.cell == 9), "seed " + seed + ": ends facing you: " + p.cell);
            check(Math.abs(t.turns() - Math.round(t.turns())) < 1e-3f, "seed " + seed + ": on a whole turn " + t.turns());
            check(Math.abs(p.depth - 1f) < 1e-3f && p.stretch < .01f, "seed " + seed + ": his own size, unstretched");
        }
        // Pixar, not a spinning top: even the hardest throw turns him under two times a second
        JoybotTumble hard = new JoybotTumble(rnd(3), 9000f);
        for (int i = 0; i < 125; i++) hard.advance(8, 9000f, 0f, p);
        check(hard.turns() <= 1.7f, "at most 1.6 turns in a second at full speed: " + hard.turns());
        check(hard.turns() >= 1f, "a hard throw turns him round at least once a second: " + hard.turns());
        // a gentle throw still turns him visibly, but less
        JoybotTumble soft = new JoybotTumble(rnd(4), 500f);
        for (int i = 0; i < 125; i++) soft.advance(8, 500f, 0f, p);
        check(soft.turns() > .1f && soft.turns() < hard.turns(), "a soft throw turns less: " + soft.turns());
        // a wall: eyes screwed shut a moment, leaning away from the wall, and a small pop toward the camera
        JoybotTumble w = new JoybotTumble(rnd(6), 1500f);
        for (int i = 0; i < 40; i++) w.advance(16, 1500f, 0f, p);
        w.hit();
        w.advance(16, -1200f, 0f, p);
        check(p.sheet == JoybotTumble.Sheet.OOPS && p.cell == JoybotTumble.CELL_HIT, "a wall: eyes screwed shut");
        check(p.mirror, "bounced back to the left: the hit drawing leans the other way");
        check(p.depth > 1f, "and a little pop toward you");
        for (int i = 0; i < 15; i++) w.advance(16, -1200f, 0f, p);
        check(p.sheet == JoybotTumble.Sheet.SPIN, "then he tumbles on");
    }

    // 4 and 7: telling touches apart.
    static void gesture() {
        check(JoybotGesture.zone(.5f, .4f) == JoybotGesture.Zone.BODY, "middle is body");
        check(JoybotGesture.zone(.1f, .4f) == JoybotGesture.Zone.EDGE, "left is edge");
        check(JoybotGesture.zone(.95f, .4f) == JoybotGesture.Zone.EDGE, "right is edge");
        check(JoybotGesture.zone(.5f, .9f) == JoybotGesture.Zone.BOTTOM, "low is bottom");
        check(JoybotGesture.zone(.05f, .95f) == JoybotGesture.Zone.BOTTOM, "bottom corner is bottom");
        check(JoybotGesture.startsLift(JoybotGesture.Zone.BODY, 100f), "slow drag from body lifts");
        check(!JoybotGesture.startsLift(JoybotGesture.Zone.BODY, 800f), "fast start from body is a flick");
        check(!JoybotGesture.startsLift(JoybotGesture.Zone.EDGE, 50f), "edge drag does not lift");
        check(!JoybotGesture.startsLift(JoybotGesture.Zone.BOTTOM, 50f), "bottom drag does not lift");
        float slop = 8f;
        check(JoybotGesture.onRelease(JoybotGesture.Zone.BODY, 2, slop, 0, 80) == JoybotGesture.Kind.TAP, "tap on body");
        check(JoybotGesture.onRelease(JoybotGesture.Zone.EDGE, 2, slop, 0, 120) == JoybotGesture.Kind.WALK, "light edge touch scoots");
        check(JoybotGesture.onRelease(JoybotGesture.Zone.EDGE, 2, slop, 0, 900) == JoybotGesture.Kind.TAP, "long rest on edge is a tap");
        check(JoybotGesture.onRelease(JoybotGesture.Zone.BOTTOM, 60, slop, 150, 400) == JoybotGesture.Kind.WALK, "slow bottom drag walks him away");
        check(JoybotGesture.onRelease(JoybotGesture.Zone.BOTTOM, 60, slop, 500, 150) == JoybotGesture.Kind.GLIDE, "quick bottom nudge glides");
        check(JoybotGesture.onRelease(JoybotGesture.Zone.EDGE, 60, slop, 500, 150) == JoybotGesture.Kind.GLIDE, "quick edge nudge glides");
        check(JoybotGesture.onRelease(JoybotGesture.Zone.EDGE, 60, slop, 1500, 80) == JoybotGesture.Kind.FLICK, "fast edge swipe is a flick");
        check(JoybotGesture.onRelease(JoybotGesture.Zone.BODY, 60, slop, 1500, 80) == JoybotGesture.Kind.FLICK, "fast body swipe is a flick");
        check(JoybotGesture.onRelease(JoybotGesture.Zone.BODY, 30, slop, 200, 200) == JoybotGesture.Kind.POKE, "short slow push on body (no lift began) pokes");
        check(JoybotGesture.releaseThrows(1200f) && !JoybotGesture.releaseThrows(300f), "a lifted bot let go fast is thrown");
        check(JoybotGesture.walkAway(10f, 100f) == 1f && JoybotGesture.walkAway(200f, 100f) == -1f, "walks away from the finger");
    }

    // 7. Walk away / glide / dust / rest / home.
    static void away() {
        float dp = 3f;
        for (int seed = 0; seed < 60; seed++) {
            JoybotAway g = new JoybotAway(rnd(seed), dp, 0, 0);
            g.minX = -200 * dp; g.maxX = 300 * dp; g.minY = -150 * dp; g.maxY = 20 * dp;
            boolean walkMode = seed % 3 == 0;
            if (walkMode) g.walkAway(seed % 2 == 0 ? 1f : -1f); else g.nudged(1100f * dp, -300f * dp);
            boolean dusted = false, rested = false, homed = false, walked = false;
            JoybotAway.Phase prev = g.phase;
            long t = 0, restStart = -1, restEnd = -1;
            float lastSpeed = Float.MAX_VALUE;
            float maxWalk = 0f;
            while (!g.done() && t < 60_000) {
                g.step(16);
                t += 16;
                check(g.x >= g.minX - .01f && g.x <= g.maxX + .01f && g.y >= g.minY - .01f && g.y <= g.maxY + .01f, "seed " + seed + ": stays in his room");
                if (g.phase == JoybotAway.Phase.GLIDE) {
                    float s = (float) Math.hypot(g.vx, g.vy);
                    check(s <= lastSpeed + 1f, "seed " + seed + ": friction only slows him");
                    lastSpeed = s;
                }
                if (g.phase == JoybotAway.Phase.WALK_OUT) { maxWalk = Math.max(maxWalk, Math.abs(g.vx) / dp); walked |= g.walking(); }
                if (g.dusting()) dusted = true;
                if (g.phase == JoybotAway.Phase.REST) { rested = true; if (restStart < 0) restStart = t; restEnd = t; }
                if (g.phase == JoybotAway.Phase.HOME) homed = true;
                if (g.phase != prev) {
                    if (g.phase == JoybotAway.Phase.DUST) check(prev == JoybotAway.Phase.GLIDE, "seed " + seed + ": dusts only after a glide");
                    if (g.phase == JoybotAway.Phase.REST && !walkMode) check(prev == JoybotAway.Phase.DUST, "seed " + seed + ": rests after dusting");
                    prev = g.phase;
                }
            }
            check(g.done() && g.x == 0f && g.y == 0f, "seed " + seed + ": back on his spot");
            check(rested && homed, "seed " + seed + ": rests then goes home");
            if (walkMode) {
                check(walked && maxWalk <= JoybotAway.WALK_DP_S + .5f, "seed " + seed + ": walks at walking pace " + maxWalk);
                check(!dusted, "seed " + seed + ": a walk needs no dusting");
            } else {
                check(dusted, "seed " + seed + ": dusts himself off");
                long rest = restEnd - restStart;
                check(rest >= JoybotAway.REST_MIN_MS - 100 && rest <= JoybotAway.REST_MAX_MS + 100, "seed " + seed + ": rests a random while " + rest);
            }
        }
        // the rests are not all the same
        java.util.Set<Long> rests = new java.util.HashSet<>();
        for (int seed = 0; seed < 20; seed++) {
            JoybotAway g = new JoybotAway(rnd(seed), 1f, 0, 0);
            g.nudged(800f, 0f);
            long t = 0, s = -1, e = -1;
            while (!g.done() && t < 60_000) { g.step(16); t += 16; if (g.phase == JoybotAway.Phase.REST) { if (s < 0) s = t; e = t; } }
            rests.add((e - s) / 200);
        }
        check(rests.size() > 4, "rest lengths vary " + rests.size());
        // a harder nudge goes further
        float far1 = glideDistance(300f), far2 = glideDistance(1200f);
        check(far2 > far1 * 2f, "harder nudge goes further " + far1 + " " + far2);
    }

    static float glideDistance(float v) {
        JoybotAway g = new JoybotAway(new Random(1), 1f, 0, 0);
        g.nudged(v, 0f);
        while (g.phase == JoybotAway.Phase.GLIDE) g.step(16);
        return g.x;
    }

    // 4. Lift, hover, fall or fly, return.
    static void lift() {
        float dp = 3f;
        int falls = 0, flies = 0;
        java.util.Set<Long> hovers = new java.util.HashSet<>();
        for (int seed = 0; seed < 80; seed++) {
            JoybotLift l = new JoybotLift(rnd(seed), dp, 0, 0);
            l.minX = -300 * dp; l.maxX = 400 * dp; l.minY = -200 * dp; l.maxY = 60 * dp;
            l.drag(50 * dp, -80 * dp);
            check(l.phase == JoybotLift.Phase.HELD && l.y < -80 * dp, "seed " + seed + ": held a little above the finger");
            l.drag(-900 * dp, -900 * dp);
            check(l.x >= l.minX && l.y >= l.minY, "seed " + seed + ": held inside his room");
            l.drag(100 * dp, -120 * dp);
            for (int i = 0; i < 30; i++) l.step(16);
            check(l.phase == JoybotLift.Phase.HELD, "seed " + seed + ": stays held while the finger is down");
            l.release();
            check(l.phase == JoybotLift.Phase.HOVER, "seed " + seed + ": hovers after release");
            long t = 0, hoverEnd = 0;
            float minYSeen = 1e9f, maxYSeen = -1e9f;
            boolean landed = false, ringsOn = false;
            float lastY = l.y;
            while (!l.done() && t < 30_000) {
                JoybotLift.Phase before = l.phase;
                l.step(16);
                t += 16;
                if (before == JoybotLift.Phase.HOVER && l.phase != JoybotLift.Phase.HOVER) hoverEnd = t;
                check(l.y <= l.maxY + .01f && l.y >= l.minY - .01f && l.x >= l.minX - .01f && l.x <= l.maxX + .01f, "seed " + seed + ": stays in his room");
                if (l.phase == JoybotLift.Phase.FLY) ringsOn |= l.rings;
                if (l.phase == JoybotLift.Phase.FALL) check(!l.rings, "seed " + seed + ": a fall has no rings");
                if (l.phase == JoybotLift.Phase.LAND) { landed = true; check(l.y == l.maxY, "seed " + seed + ": lands on the ground"); check(l.squashY <= 1f && l.squashY > .7f, "squash in range"); }
                lastY = l.y;
            }
            hovers.add(hoverEnd / 100);
            check(hoverEnd >= JoybotLift.HOVER_MIN_MS - 20 && hoverEnd <= JoybotLift.HOVER_MAX_MS + 40, "seed " + seed + ": hover lasts a little while " + hoverEnd);
            check(l.done() && l.x == 0f && l.y == 0f && !l.rings && l.squashY == 1f, "seed " + seed + ": back on his spot, rings off");
            check(landed, "seed " + seed + ": reached the ground first");
            if (l.falls) falls++; else { flies++; check(ringsOn, "seed " + seed + ": the flier's rings fire"); }
        }
        check(falls > 15 && flies > 15, "both a fall and a fly occur " + falls + "/" + flies);
        check(hovers.size() > 5, "hover time varies");
    }

    // 6. Options arriving (owner, 12-03 "hop on them as they come in"; 12-04 "too active, too much flipping ... think
    // Pixar"): one calm gesture at most, now and then; he lands on them when he can reach them, else perks up.
    static void hops() {
        JoybotHops h = new JoybotHops(rnd(11));
        int arrivals = 5000, went = 0, run = 0, maxRun = 0, dry = 0, maxDry = 0, land = 0;
        for (int i = 0; i < arrivals; i++) {
            JoybotHops.Hop g = h.arrive(3, true);
            if (g == null) { run = 0; dry++; maxDry = Math.max(maxDry, dry); continue; }
            went++; run++; dry = 0; maxRun = Math.max(maxRun, run);
            if (g.kind == JoybotHops.Kind.LAND) land++;
            check(g.delayMs >= 200 && g.delayMs <= 700, "he lets them arrive first, not long after: " + g.delayMs);
        }
        double share = went / (double) arrivals;
        check(share > .2 && share < .45, "now and then, not every time: " + share);
        check(maxRun <= 1, "never two arrivals running " + maxRun);
        check(maxDry <= JoybotHops.MAX_QUIET, "never long without one " + maxDry);
        check(land > went / 4 && land < went * 3 / 4, "lands on them about half the time he can reach them: " + land + "/" + went);
        // out of reach he never tries to land
        JoybotHops far = new JoybotHops(rnd(12));
        for (int i = 0; i < 2000; i++) {
            JoybotHops.Hop g = far.arrive(4, false);
            check(g == null || g.kind == JoybotHops.Kind.PERK, "out of reach: a perk, never a landing");
        }
        check(new JoybotHops(rnd(1)).arrive(1, true) == null, "a single option is no cause to move");
        // the kinds are only these two: no flip, no double hop
        check(JoybotHops.Kind.values().length == 2, "two calm gestures only: " + java.util.Arrays.toString(JoybotHops.Kind.values()));
    }
}
