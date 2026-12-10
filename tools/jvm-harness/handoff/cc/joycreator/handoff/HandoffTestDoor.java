package cc.joycreator.handoff;

/**
 * The checks behind {@code HandoffMovesTest}. It lives in the show's package (test tree only) so it
 * can read the show's own classes without making them public in the app.
 */
public final class HandoffTestDoor {

    private static int fails, checks;
    /**
     * The Beat Ball and the Banner Tow, frame by frame: he stays at least twice his size through the move,
     * what he carries is pinned to his fists, nothing it carries jumps, and it all ends up on the item.
     */
    private static final class Loads {
        final String tag;
        final float far;
        float pbx = Float.NaN, pby, worstBall, minSc = 9f;
        final float[] plx = new float[HandoffLoads.MAX_LETTERS], ply = new float[HandoffLoads.MAX_LETTERS];
        final boolean[] seen = new boolean[HandoffLoads.MAX_LETTERS];
        float worstLetter, worstRope;
        String ropeAt = "", ballAt = "";
        boolean ballSeen, ballAtSlap, landedLine, sawStream, ballOff;
        int lettersAtSlap = -1;

        Loads(String tag, float w, float h) { this.tag = tag; far = Math.max(w, h) / 6f; }

        void see(HandoffScript sc, HandoffMoves.Stage s, HandoffScript.Frame f, boolean skip) {
            HandoffMoves.Pose o = f.him;
            HandoffLoads.Load l = f.load;
            HandoffScript.Phase ph = sc.phase();
            if (ph == HandoffScript.Phase.MAIN) minSc = Math.min(minSc, o.sc);
            // he gets there: the slap is right on the item, where the room said it is
            if (f.slap && ph == HandoffScript.Phase.LAND) {
                check(Math.abs(o.x - s.standX()) < .5f && Math.abs(o.y - s.standY()) < .5f, tag + ": slapped down away from the item");
            }
            if (STATS) System.out.println("    " + tag + " " + ph + " sc " + o.sc + " ball " + worstBall + " letter " + worstLetter + " rope " + worstRope);
            if (sc.mode == HandoffMoves.BALL) {
                if (l.ball) {
                    ballSeen = true;
                    check(finite(l.bx) && finite(l.by) && l.br >= 0f && finite(l.bhx) && finite(l.bhy), tag + ": a ball that is not a number");
                    // in his fists at his chest, whatever his pose, until it pours into the item
                    boolean held = ph == HandoffScript.Phase.MAIN || Math.abs(l.bhx - l.br) < 1e-4f;
                    if (held && (Math.abs(l.bx - HandoffLoads.chestX(o, s)) > .01f || Math.abs(l.by - HandoffLoads.chestY(o, s)) > .01f)) {
                        if (!ballOff) ballAt = ph + " at " + f.t;
                        ballOff = true;
                    }
                    if (ph == HandoffScript.Phase.MAIN) check(l.br <= .17f * s.cell * o.sc * 1.19f, tag + ": the ball is bigger than his fists hold");
                    if (!Float.isNaN(pbx) && !skip) worstBall = Math.max(worstBall, (float) Math.hypot(l.bx - pbx, l.by - pby));
                    pbx = l.bx; pby = l.by;
                } else pbx = Float.NaN;
                if (l.stream > 0f) sawStream = true;
                if (f.slap) ballAtSlap = l.ball;
            } else {
                String[] text = sc.letters();
                check(l.n == text.length && l.n >= 1 && l.n <= HandoffLoads.MAX_LETTERS, tag + ": " + l.n + " letters");
                for (int j = 0; j < l.n; j++) {
                    check(finite(l.lx[j]) && finite(l.ly[j]) && finite(l.ls[j]) && finite(l.lr[j]) && l.la[j] >= 0f && l.la[j] <= 1f,
                            tag + ": letter " + j + " is not a number");
                    if (l.la[j] > 0f) {
                        if (seen[j] && !skip && ph != HandoffScript.Phase.DONE) {
                            worstLetter = Math.max(worstLetter, (float) Math.hypot(l.lx[j] - plx[j], l.ly[j] - ply[j]));
                        }
                        seen[j] = true; plx[j] = l.lx[j]; ply[j] = l.ly[j];
                    } else seen[j] = false;
                }
                // the train hangs from his fists: the lead letter, once it has flown up to its place, no more than a rope away
                if (l.lead >= 0) {
                    check(Math.abs(l.ropeX - o.hx) < .01f && Math.abs(l.ropeY - o.hy) < .01f, tag + ": the rope is not in his fists");
                    if (ph == HandoffScript.Phase.MAIN && f.p > 0f && l.lay[l.lead] == 0f) {
                        float d = (float) Math.hypot(l.lx[l.lead] - o.hx, l.ly[l.lead] - o.hy) - HandoffLoads.Banner.gap(s);
                        if (d > worstRope) { worstRope = d; ropeAt = "at " + f.t; }
                    }
                }
                if (f.slap) {
                    lettersAtSlap = l.n;
                    boolean line = true;
                    float prev = -1e9f;
                    for (int j = 0; j < l.n; j++) {
                        line &= Math.abs(l.ly[j] - s.itemCy()) < .01f && l.lx[j] >= s.itemL - .01f && l.lx[j] <= s.itemR + .01f;
                        float real = s.mirror ? s.w - l.lx[j] : l.lx[j];      // read left to right on the real screen
                        line &= real > prev;
                        prev = real;
                    }
                    landedLine = line;
                }
            }
        }

        void end(int m, boolean skip) {
            if (!skip) check(minSc >= 2f, tag + ": he shrinks to " + minSc + " times his size during the move (at least 2)");
            if (m == HandoffMoves.BALL) {
                if (!skip) {
                    check(ballSeen, tag + ": never carried a ball");
                    check(sawStream, tag + ": the light never streamed in");
                    check(worstBall < far, tag + ": the ball jumps " + worstBall + " dp in one frame");
                }
                check(!ballOff, tag + ": the ball left his fists, " + ballAt);
                check(!ballAtSlap, tag + ": the ball is still there at the slap (it pours into the item)");
            } else {
                if (!skip) {
                    check(worstLetter < far, tag + ": a letter jumps " + worstLetter + " dp in one frame");
                    // a rope's length, plus its sway
                    check(worstRope < 12f, tag + ": the lead letter strays " + worstRope + " dp past a rope's length from his fists " + ropeAt);
                }
                check(lettersAtSlap > 0 && landedLine, tag + ": the letters do not lie in a line on the item at the slap");
            }
        }
    }

    /** The title is cut to twelve, kept as written, and an empty one flies as the fallback. */
    private static void letters() {
        check(String.join("", HandoffLoads.letters("SUMMER")).equals("SUMMER"), "letters: SUMMER");
        check(String.join("", HandoffLoads.letters("  ")).equals(HandoffLoads.FALLBACK), "letters: blank is the fallback");
        check(String.join("", HandoffLoads.letters(null)).equals(HandoffLoads.FALLBACK), "letters: null is the fallback");
        check(HandoffLoads.letters("ABCDEFGHIJKLMNOP").length == 12, "letters: cut to twelve");
        check(String.join("", HandoffLoads.letters(" a   b ")).equals("a b"), "letters: spaces kept as single gaps");
        float prev = HandoffLoads.beat(0f), worst = 0f;
        for (int i = 1; i < 6000; i++) { float b = HandoffLoads.beat(i / 1000f); worst = Math.max(worst, Math.abs(b - prev)); prev = b; }
        check(worst < .03f, "beat: the ball's pulse jumps " + worst + " in a millisecond");
    }

    /** The turns JoyBrush's sends take stay the original four; the ball and the banner are never one of them. */
    private static void rotation() {
        check(HandoffMoves.ROTATION == 4 && HandoffMoves.BALL == 4 && HandoffMoves.BANNER == 5 && HandoffMoves.MODES == 6,
                "the move numbers changed: callers depend on BALL 4, BANNER 5, four in the rotation");
    }

    private static final String[] NAMES = {"pull", "peel", "kick", "vacuum", "ball", "banner"};
    /** Titles the Banner Tow is run with: a plain one, none (the fallback), a long one (cut to twelve), spaces and accents, null. */
    private static final String[] WORDS = {"SUMMER", "", "A VERY LONG TITLE INDEED", "\u00c9t\u00e9 2026", null};
    private static int word;
    /** -Dhandoff.stats=true: print the margins frame by frame. */
    private static final boolean STATS = Boolean.getBoolean("handoff.stats");

    private static void check(boolean ok, String what) {
        checks++;
        if (!ok) { fails++; System.out.println("  FAIL " + what); }
    }

    private static boolean finite(float v) { return !Float.isNaN(v) && !Float.isInfinite(v); }

    public static int runAll() {
        float[][] screens = {{360, 740}, {548, 1127}, {1127, 548}, {1232, 800}, {344, 882}};
        float[] readyAt = {0f, .4f, 1.3f, 3.5f};
        for (float[] scr : screens) {
            for (int m = 0; m < HandoffMoves.MODES; m++) {
                for (int ask = 0; ask < 2; ask++) {
                    for (float ra : readyAt) run(scr[0], scr[1], m, ask == 1, ra, false);
                    run(scr[0], scr[1], m, ask == 1, 1.0f, true);
                }
            }
        }
        neverReady();
        retreat();
        letters();
        rotation();
        System.out.println(checks + " checks, " + fails + " failed");
        return fails;
    }

    private static HandoffMoves.Stage stage(float w, float h) {
        HandoffMoves.Stage s = new HandoffMoves.Stage();
        s.w = w; s.h = h; s.cell = 85f;
        s.btnX = w - 24f; s.btnY = 40f;
        s.homeX = w - 60f; s.homeY = 36f;
        return s;
    }

    private static void run(float w, float h, int m, boolean ask, float readyAfter, boolean skip) {
        String tag = NAMES[m] + " " + (int) w + "x" + (int) h + (ask ? " ask" : "") + " ready+" + readyAfter + (skip ? " skip" : "");
        HandoffMoves.Stage s = stage(w, h);
        if (ask) { s.hasSeat = true; s.seatX = 60f; s.seatY = h * .7f; }
        // the ball and the banner run mirrored half the time, the banner with each of the titles in turn
        if (m >= HandoffMoves.BALL) s.mirror = (word & 1) == 0;
        HandoffScript sc = new HandoffScript(m, s, ask);
        String wd = WORDS[word++ % WORDS.length];
        sc.word(wd);
        if (m == HandoffMoves.BANNER) tag += " '" + wd + "'";
        if (m >= HandoffMoves.BALL && s.mirror) tag += " mirrored";
        HandoffScript.Frame f = new HandoffScript.Frame();
        Loads lc = new Loads(tag, w, h);
        float dt = 1f / 60f, t = 0f, sincePick = -1f;
        int slaps = 0, dones = 0, kicks = 0;
        boolean wasReady = false, roomsAfterSlap = false, slapped = false;
        float px = Float.NaN, py = 0f, worstJump = 0f;
        String worstAt = "";
        float waited = 0f;
        for (int i = 0; i < 60 * 30; i++) {
            if (ask && sincePick < 0f && t >= 1.5f) { sc.frame(f); sc.pick(f.him); sincePick = 0f; }
            if (!ask && sincePick < 0f) sincePick = 0f;
            if (sincePick >= 0f) sincePick += dt;
            if (!wasReady && sincePick >= readyAfter) {
                wasReady = true;
                s.itemL = .1f * w; s.itemR = .9f * w; s.itemT = .8f * h; s.itemB = .8f * h + 30f;
                sc.roomReady();
            }
            if (skip && sincePick > 1.2f) sc.skip();
            sc.advance(dt);
            sc.frame(f);
            t += dt;
            HandoffMoves.Pose o = f.him;
            check(finite(o.x) && finite(o.y) && finite(o.sc) && finite(o.rot), tag + ": a pose that is not a number at " + t);
            check(finite(f.p) && finite(f.amp) && finite(f.sig) && finite(f.sheet) && finite(f.sweep) && finite(f.gx) && finite(f.gy),
                    tag + ": a room value that is not a number at " + t);
            check(o.sc > .05f && o.sc < 3.2f, tag + ": his size " + o.sc + " at " + t);
            if (o.hand) {
                // his fists are where the room says they are: the seam, the wipe and the sheet centre on them
                check(Math.abs(f.gx * w - o.hx) < .01f && Math.abs(f.gy * h - o.hy) < .01f, tag + ": fists off the grab point at " + t);
            }
            if (m >= HandoffMoves.BALL) lc.see(sc, s, f, skip);
            if (sc.waiting()) waited += dt;
            if (f.slap) slaps++;
            if (f.kick) kicks++;
            if (f.done) dones++;
            if (f.slap) slapped = true;
            if (slapped && f.rooms) roomsAfterSlap = true;
            if (f.slap) check(wasReady, tag + ": the item was slapped down before the room said where it is");
            if (o.visible && !Float.isNaN(px) && sc.phase() != HandoffScript.Phase.DONE) {
                float jump = (float) Math.hypot(o.x - px, o.y - py);
                if (jump > worstJump) { worstJump = jump; worstAt = sc.phase() + " at " + t; }
            }
            px = o.visible ? o.x : Float.NaN; py = o.y;
            if (sc.phase() == HandoffScript.Phase.DONE && dones > 0) break;
        }
        check(sc.phase() == HandoffScript.Phase.DONE, tag + ": never finished");
        check(slaps == 1, tag + ": slapped " + slaps + " times");
        check(dones == 1, tag + ": finished " + dones + " times");
        check(!roomsAfterSlap, tag + ": still drawing the room's picture after the slap");
        if (m == HandoffMoves.KICK) check(skip ? kicks <= 1 : kicks == 1, tag + ": kicked " + kicks + " times");
        // he flies in arcs: no jump cut in his path (a skip cuts on purpose). At most 1/6 of the long side a frame.
        if (!skip) check(worstJump < Math.max(w, h) / 6f, tag + ": he jumps " + worstJump + " dp in one frame, " + worstAt);
        // a room that is ready before he gets to the waiting point costs no wait at all
        if (readyAfter == 0f) check(waited == 0f, tag + ": waited " + waited + " s for a room that was ready");
        if (m >= HandoffMoves.BALL) lc.end(m, skip);
    }

    /** The question dismissed: he flies back to his button in a smooth path, nothing is slapped anywhere, and it ends. */
    private static void retreat() {
        HandoffMoves.Stage s = stage(548, 1127);
        s.hasSeat = true; s.seatX = 60f; s.seatY = 900f;
        HandoffScript sc = new HandoffScript(HandoffMoves.PULL, s, true);
        HandoffScript.Frame f = new HandoffScript.Frame();
        boolean slap = false, done = false;
        float px = Float.NaN, py = 0f, worst = 0f;
        for (int i = 0; i < 60 * 6; i++) {
            if (i == 120) { sc.frame(f); sc.retreat(f.him); }
            sc.advance(1f / 60f);
            sc.frame(f);
            slap |= f.slap;
            done |= f.done;
            if (f.him.visible && !Float.isNaN(px)) worst = Math.max(worst, (float) Math.hypot(f.him.x - px, f.him.y - py));
            px = f.him.visible ? f.him.x : Float.NaN; py = f.him.y;
            check(!f.rooms, "retreat: the rooms are drawn although nothing was sent");
        }
        check(done && sc.phase() == HandoffScript.Phase.DONE, "retreat: never finished");
        check(!slap, "retreat: an item was slapped down although the question was dismissed");
        check(worst < 1127f / 6f, "retreat: he jumps " + worst + " dp in one frame");
        check(Math.abs(f.him.x - s.btnX) < 1f && Math.abs(f.him.y - s.btnY) < 1f, "retreat: he does not end at his button");
    }

    /** A room that never reports: he waits (and waits moving) rather than landing anywhere; the engine's own watchdog ends it. */
    private static void neverReady() {
        for (int m = 0; m < HandoffMoves.MODES; m++) {
            HandoffScript sc = new HandoffScript(m, stage(548, 1127), false);
            HandoffScript.Frame f = new HandoffScript.Frame();
            float lastX = 0f, moved = 0f;
            boolean slap = false;
            for (int i = 0; i < 60 * 8; i++) {
                sc.advance(1f / 60f);
                sc.frame(f);
                slap |= f.slap;
                if (i > 60 * 5) moved += Math.abs(f.him.x - lastX) + Math.abs(f.p) * 0f;
                lastX = f.him.x;
            }
            check(!slap, NAMES[m] + ": slapped an item into a room that never opened");
            check(sc.waiting(), NAMES[m] + ": not waiting for a room that never opened");
            check(moved > 1f || m == HandoffMoves.VACUUM, NAMES[m] + ": frozen while waiting");
        }
    }
}
