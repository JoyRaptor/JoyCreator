import cc.joycreator.avatar.draw.PuppetBlur;

/** W1-P055: when the puppet is blurred, and by how much. Pure Java. Run: bash tools/jvm-harness/run-avatar-puppetblur.sh */
public class PuppetBlurTest {
    static int fails = 0, passes = 0;

    static void check(boolean c, String n) {
        System.out.println((c ? "PASS  " : "FAIL  ") + n);
        if (c) passes++; else fails++;
    }

    public static void main(String[] a) {
        float fast = 40f, dt = 1f / 60f;
        // the room's setting is off: never anything, however fast
        check(PuppetBlur.plan(false, fast, dt).ghosts == 0, "off draws no extra pose, even at full speed");
        // at rest and creeping: nothing
        check(PuppetBlur.plan(true, 0f, dt).ghosts == 0, "at rest draws no extra pose");
        check(PuppetBlur.plan(true, PuppetBlur.START_PX, dt).ghosts == 0, "a creep right at the threshold draws no extra pose");
        // fast: some, oldest first, newest strongest, all between the two poses
        PuppetBlur.Plan p = PuppetBlur.plan(true, fast, dt);
        check(p.ghosts == PuppetBlur.MAX_GHOSTS, "fast on a good frame lays the most ghosts");
        boolean order = p.ghosts > 1;
        for (int i = 1; i < p.ghosts; i++) order &= p.back[i] < p.back[i - 1] && p.alpha[i] > p.alpha[i - 1];
        check(order, "oldest first: each next ghost is nearer the true pose and stronger");
        boolean range = p.ghosts > 0;
        for (int i = 0; i < p.ghosts; i++) range &= p.back[i] > 0f && p.back[i] < 1f && p.alpha[i] > 0f && p.alpha[i] <= PuppetBlur.GHOST_ALPHA;
        check(range, "every ghost lies between the two poses and is fainter than the true one");
        // it grows with speed, and fades in rather than popping
        int slowN = PuppetBlur.plan(true, 12f, dt).ghosts, fastN = PuppetBlur.plan(true, 30f, dt).ghosts;
        check(slowN >= 1 && slowN < fastN, "faster movement lays more ghosts");
        float weak = PuppetBlur.plan(true, 4.5f, dt).alpha[0], strong = PuppetBlur.plan(true, 4f + PuppetBlur.RAMP_PX, dt).alpha[0];
        check(weak > 0f && weak < strong, "a barely-moving frame is only barely blurred");
        // the phone slows down: shed first
        check(PuppetBlur.plan(true, fast, 0.025f).ghosts == 1, "a frame under 50 per second is blurred with one ghost at most");
        check(PuppetBlur.plan(true, fast, 0.040f).ghosts == 0, "a frame under 30 per second is not blurred at all");
        check(PuppetBlur.plan(true, fast, 0.3f).ghosts == 0, "a stall or a jump is not blurred");
        check(PuppetBlur.plan(true, fast, 0f).ghosts == 0 && PuppetBlur.plan(true, fast, Float.NaN).ghosts == 0, "no time gap, no blur");
        check(PuppetBlur.plan(true, Float.NaN, dt).ghosts == 0, "a broken speed draws nothing");

        // speed, from two frames of one piece's vertices
        float[] prev = {0, 0, 10, 0, 0, 10, 10, 10}, cur = {3, 4, 13, 4, 3, 14, 13, 14};
        check(Math.abs(PuppetBlur.movedPx(prev, cur, 1f) - 5f) < 1e-4, "a piece that slid 3,4 moved 5 px");
        check(Math.abs(PuppetBlur.movedPx(prev, cur, 2f) - 10f) < 1e-4, "the view scale turns it into screen pixels");
        check(PuppetBlur.movedPx(prev, prev, 1f) == 0f, "a piece that did not move: 0");
        check(PuppetBlur.movedPx(prev, new float[] {1, 2}, 1f) == 0f && PuppetBlur.movedPx(null, cur, 1f) == 0f, "pieces that do not line up (new mesh, first frame): 0");
        float[] big = new float[400], big2 = new float[400];
        big2[398] = 30f;                                  // only the last vertex moves; sampling must still find a near-by mover
        float[] sliding = new float[400];
        for (int i = 0; i < 400; i += 2) sliding[i] = 20f;
        check(PuppetBlur.movedPx(big, sliding, 1f) == 20f, "a big mesh is sampled and still found moving");

        // the blend toward the previous pose
        float[] mid = PuppetBlur.toward(cur, prev, 0.5f, null);
        check(Math.abs(mid[0] - 1.5f) < 1e-5 && Math.abs(mid[1] - 2f) < 1e-5, "half way back: half way between the poses");
        check(PuppetBlur.toward(cur, prev, 0f, null)[0] == cur[0] && PuppetBlur.toward(cur, prev, 1f, null)[0] == prev[0], "0 is the true pose, 1 the previous one");
        float[] reuse = new float[cur.length];
        check(PuppetBlur.toward(cur, prev, 0.5f, reuse) == reuse, "the same list is reused when it fits");

        System.out.println(passes + " passed, " + fails + " failed");
        System.exit(fails == 0 ? 0 : 1);
    }
}
