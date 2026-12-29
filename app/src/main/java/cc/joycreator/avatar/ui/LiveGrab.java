package cc.joycreator.avatar.ui;

import java.util.HashMap;
import java.util.Map;

/**
 * Fingers on a live stage (Motion and Perform), the pilot's liveGrab / liveMove / liveEnd in full: each finger takes what it
 * lands on, and several can hold different things at once. A hand or a foot near the finger follows it; the head turns the way
 * it is dragged; anywhere else takes the body (it walks; one that cannot travel leans, when the finger is on it).
 *
 * Before (the owner's note of 12-27): only hands could be taken, so a finger on the head took the whole body, the head never
 * turned, and pulling it down tipped the character onto all fours. Plain Java: tools/jvm-harness/run-avatar-livegrab.sh.
 */
public final class LiveGrab implements StageFingers {

    /** What the fingers drive, and where things are on the last frame drawn. All places are stage coordinates. */
    public interface Host {
        /** Where each hand ("L", "R") and foot ("FL", "FR") is drawn; null or empty when nothing can be taken. */
        Map<String, double[]> tips();

        /** The head as drawn: left, top, right, bottom; null when it has none or cannot be taken now. */
        float[] headBox();

        /** The whole character as drawn: left, top, right, bottom; null when it cannot be taken now. */
        float[] bodyBox();

        /** How near to a hand or foot a finger must land. */
        float reach();

        /** Stage coordinates to the character's own (where it walked to taken off). */
        double[] toInner(double[] p);

        /** Where the head is turned now: x and y, -1..1. */
        double[] headTurn();

        void head(double x, double y);

        void releaseHead();

        void holdHand(String side, double x, double y);

        void letGoHand(String side);

        void holdFoot(String side, double x, double y);

        void letGoFoot(String side);

        /** Can the body be taken along (a character that travels)? */
        boolean walks();

        void walkGrab(float x, float y);

        void walkDrag(float x, float y);

        void walkRelease();

        /** Can it lean instead (it stands where it is)? */
        boolean leans();

        /** -1..1 each way; 0, 0 stands it up. */
        void lean(double x, double y);
    }

    private static final int HAND = 1, FOOT = 2, HEAD = 3, WALK = 4, LEAN = 5;

    private static final class Grab {
        int kind;
        String side;
        double offX, offY, x0, y0, t0x, t0y, r;
    }

    private final Host host;
    private final Map<Integer, Grab> grabs = new HashMap<>();

    public LiveGrab(Host host) {
        this.host = host;
    }

    private boolean taken(int kind, String side) {
        for (Grab g : grabs.values()) if (g.kind == kind && (side == null || side.equals(g.side))) return true;
        return false;
    }

    /** The nearest of {@code keys} to (x, y) within {@code radius} that no finger holds; its distance in {@code d[0]}. */
    private String nearest(Map<String, double[]> tips, String[] keys, int kind, double x, double y, double radius, double[] d) {
        String best = null;
        d[0] = radius;
        for (String k : keys) {
            double[] p = tips.get(k);
            if (p == null || p.length < 2 || taken(kind, k.substring(k.length() - 1))) continue;
            double dd = Math.hypot(p[0] - x, p[1] - y);
            if (dd < d[0]) {
                d[0] = dd;
                best = k;
            }
        }
        return best;
    }

    @Override
    public boolean down(int id, float x, float y) {
        if (grabs.containsKey(id)) up(id);
        Map<String, double[]> tips = host.tips();
        float[] head = host.headBox();
        if (tips == null && head == null && !host.walks() && !host.leans()) return false;
        Grab g = new Grab();
        g.x0 = x;
        g.y0 = y;
        if (tips != null && !tips.isEmpty()) {
            double[] dh = new double[1], df = new double[1];
            String hand = nearest(tips, new String[]{"L", "R"}, HAND, x, y, host.reach(), dh);
            String foot = nearest(tips, new String[]{"FL", "FR"}, FOOT, x, y, host.reach(), df);
            if (hand != null && foot != null) {
                if (dh[0] <= df[0]) foot = null;
                else hand = null;
            }
            if (hand != null) {
                double[] at = host.toInner(new double[]{tips.get(hand)[0], tips.get(hand)[1]}), finger = host.toInner(new double[]{x, y});
                g.kind = HAND;
                g.side = hand;
                g.offX = at[0] - finger[0];
                g.offY = at[1] - finger[1];
                host.holdHand(hand, at[0], at[1]);
                grabs.put(id, g);
                return true;
            }
            if (foot != null) {
                double[] at = tips.get(foot);
                g.kind = FOOT;
                g.side = foot.substring(1);
                g.offX = at[0] - x;
                g.offY = at[1] - y;
                host.holdFoot(g.side, at[0], at[1]);
                grabs.put(id, g);
                return true;
            }
        }
        if (head != null && !taken(HEAD, null) && x >= head[0] && x <= head[2] && y >= head[1] && y <= head[3]) {
            double[] t = host.headTurn();
            g.kind = HEAD;
            g.t0x = t[0];
            g.t0y = t[1];
            g.r = Math.max(40, (head[2] - head[0]) * 0.42);
            host.head(t[0], t[1]);
            grabs.put(id, g);
            return true;
        }
        if (host.walks()) {
            if (taken(WALK, null)) {                       // a second finger on empty space: the body is let go (two fingers zoom)
                dropKind(WALK);
                return false;
            }
            g.kind = WALK;
            host.walkGrab(x, y);
            grabs.put(id, g);
            return true;
        }
        float[] all = host.bodyBox();                      // a lean starts on the character; beside it the finger moves the view, as before
        if (host.leans() && all != null && x >= all[0] && x <= all[2] && y >= all[1] && y <= all[3]) {
            if (taken(LEAN, null)) {                       // as the body: a second finger on empty space lets it go
                dropKind(LEAN);
                return false;
            }
            g.kind = LEAN;
            grabs.put(id, g);
            return true;
        }
        return false;
    }

    @Override
    public void move(int id, float x, float y) {
        Grab g = grabs.get(id);
        if (g == null) return;
        switch (g.kind) {
            case HAND: {
                double[] f = host.toInner(new double[]{x, y});
                host.holdHand(g.side, f[0] + g.offX, f[1] + g.offY);
                break;
            }
            case FOOT:
                host.holdFoot(g.side, x + g.offX, y + g.offY);
                break;
            case HEAD:
                host.head(clamp(g.t0x + (x - g.x0) / g.r), clamp(g.t0y + (y - g.y0) / g.r));
                break;
            case WALK:
                host.walkDrag(x, y);
                break;
            default:
                host.lean(clamp((x - g.x0) / 70), clamp((y - g.y0) / 40));
        }
    }

    @Override
    public void up(int id) {
        Grab g = grabs.remove(id);
        if (g != null) end(g);
    }

    private void end(Grab g) {
        switch (g.kind) {
            case HAND: host.letGoHand(g.side); break;
            case FOOT: host.letGoFoot(g.side); break;
            case HEAD: host.releaseHead(); break;
            case WALK: host.walkRelease(); break;
            default: host.lean(0, 0);
        }
    }

    private void dropKind(int kind) {
        for (java.util.Iterator<Map.Entry<Integer, Grab>> it = grabs.entrySet().iterator(); it.hasNext(); ) {
            Grab g = it.next().getValue();
            if (g.kind != kind) continue;
            it.remove();
            end(g);
        }
    }

    @Override
    public void upAll() {
        for (Grab g : new java.util.ArrayList<>(grabs.values())) end(g);
        grabs.clear();
    }

    @Override
    public boolean holds(int id) {
        return grabs.containsKey(id);
    }

    @Override
    public boolean any() {
        return !grabs.isEmpty();
    }

    private static double clamp(double v) {
        return Math.max(-1, Math.min(1, v));
    }
}
