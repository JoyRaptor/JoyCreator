import cc.joycreator.avatar.ui.LiveGrab;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Fingers on a live stage (the owner's note of 12-27: "I grab his head ... instead his whole body comes and his head doesn't
 * rotate"; "I can't move his head or his paws"). A made-up character: head box 150..350 x 40..240, hands at (120, 260) and
 * (380, 260), feet at (200, 480) and (300, 480).
 */
public final class LiveGrabTest {
    static int pass, fail;

    static void check(boolean ok, String what) {
        if (ok) pass++;
        else fail++;
        System.out.println((ok ? "PASS  " : "FAIL  ") + what);
    }

    static final class Fake implements LiveGrab.Host {
        final List<String> log = new ArrayList<>();
        final Map<String, double[]> tips = new HashMap<>();
        float[] head = {150, 40, 350, 240};
        boolean walks = true, live = true;
        double tx, ty, leanX, leanY;
        boolean headHeld, walkHeld;
        final Map<String, double[]> hands = new HashMap<>(), feet = new HashMap<>();

        Fake() {
            tips.put("L", new double[]{120, 260});
            tips.put("R", new double[]{380, 260});
            tips.put("FL", new double[]{200, 480});
            tips.put("FR", new double[]{300, 480});
        }

        public Map<String, double[]> tips() { return live ? tips : null; }
        public float[] headBox() { return live ? head : null; }
        public float[] bodyBox() { return live ? new float[]{100, 40, 400, 500} : null; }
        public float reach() { return 36; }
        public double[] toInner(double[] p) { return p; }
        public double[] headTurn() { return new double[]{tx, ty}; }
        public void head(double x, double y) { tx = x; ty = y; headHeld = true; }
        public void releaseHead() { headHeld = false; }
        public void holdHand(String side, double x, double y) { hands.put(side, new double[]{x, y}); }
        public void letGoHand(String side) { log.add("letGoHand " + side); }
        public void holdFoot(String side, double x, double y) { feet.put(side, new double[]{x, y}); }
        public void letGoFoot(String side) { feet.remove(side); }
        public boolean walks() { return live && walks; }
        public void walkGrab(float x, float y) { walkHeld = true; log.add("walk"); }
        public void walkDrag(float x, float y) { log.add("walkDrag"); }
        public void walkRelease() { walkHeld = false; }
        public boolean leans() { return live && !walks; }
        public void lean(double x, double y) { leanX = x; leanY = y; }
    }

    public static void main(String[] a) {
        // the owner's report: a finger on the head
        Fake h = new Fake();
        LiveGrab g = new LiveGrab(h);
        check(g.down(0, 250, 120), "a finger on the head takes something");
        check(h.headHeld && !h.walkHeld, "it takes the head, not the body");
        g.move(0, 292, 120);
        check(h.tx > 0.45 && h.tx < 0.55 && Math.abs(h.ty) < 1e-9, "dragged a quarter of its width to the right, the head turns half way right (" + h.tx + ")");
        g.move(0, 250, 400);
        check(h.ty == 1 && !h.walkHeld && !h.log.contains("walkDrag"), "pulled far down it looks down and stops there: the body never moves");
        g.up(0);
        check(!h.headHeld && h.ty == 1, "let go, the head stays where it was turned");
        g.down(0, 250, 120);
        g.move(0, 208, 120);
        check(h.ty == 1 && Math.abs(h.tx + 0.5) < 0.01, "a second drag starts from where the head is (" + h.tx + ", " + h.ty + ")");
        g.up(0);

        // a paw
        h = new Fake();
        g = new LiveGrab(h);
        check(g.down(0, 205, 470) && h.feet.containsKey("L") && !h.walkHeld, "a finger on a foot takes that foot, not the body");
        g.move(0, 255, 440);
        check(Math.abs(h.feet.get("L")[0] - 250) < 1e-6 && Math.abs(h.feet.get("L")[1] - 450) < 1e-6, "the foot follows the finger, keeping where on it the finger landed");
        g.up(0);
        check(!h.feet.containsKey("L"), "and is let go");
        check(g.down(0, 125, 250) && h.hands.containsKey("L"), "a finger on a hand takes the hand (as before)");
        g.up(0);
        check(h.log.contains("letGoHand L"), "and lets it go");

        // several at once
        h = new Fake();
        g = new LiveGrab(h);
        g.down(0, 250, 120);
        check(g.down(1, 380, 262) && h.hands.containsKey("R") && h.headHeld, "one finger on the head, another on a hand: both are held");
        check(g.down(2, 250, 350) && h.walkHeld, "a third on the body walks it while they hold");
        g.move(0, 270, 120);
        g.move(1, 400, 200);
        check(h.tx > 0 && h.hands.get("R")[1] < 205, "each follows its own finger");
        g.up(1);
        check(h.headHeld && h.walkHeld && g.any(), "one lifts: the others still hold");
        g.upAll();
        check(!h.headHeld && !h.walkHeld && !g.any(), "all lifted: nothing is held");

        // two fingers on empty space zoom, as before
        h = new Fake();
        g = new LiveGrab(h);
        check(g.down(0, 30, 500) && h.walkHeld, "a finger beside the character takes the body (as before)");
        check(!g.down(1, 480, 500) && !h.walkHeld && !g.any(), "a second finger on empty space lets the body go: two fingers zoom");

        // a character that stands where it is
        h = new Fake();
        h.walks = false;
        g = new LiveGrab(h);
        check(g.down(0, 250, 350), "a character that does not travel: a finger on the body is taken");
        g.move(0, 285, 350);
        check(Math.abs(h.leanX - 0.5) < 1e-9, "and it leans the way it is pulled");
        g.up(0);
        check(h.leanX == 0 && h.leanY == 0, "let go, it stands up");
        check(!g.down(0, 30, 500) && !g.any(), "beside it, the finger is not taken: it moves the view as before");

        // not live (Set up, Arrange, Hold): nothing
        h = new Fake();
        h.live = false;
        g = new LiveGrab(h);
        check(!g.down(0, 250, 120) && !g.any(), "a stage that is not live takes no finger");

        // a hand in front of the face wins over the head
        h = new Fake();
        h.tips.put("L", new double[]{240, 130});
        g = new LiveGrab(h);
        g.down(0, 250, 120);
        check(h.hands.containsKey("L") && !h.headHeld, "a hand held up before the face is taken before the head");

        // no head at all
        h = new Fake();
        h.head = null;
        g = new LiveGrab(h);
        check(g.down(0, 250, 120) && h.walkHeld, "a character with no head: the finger takes the body");

        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
