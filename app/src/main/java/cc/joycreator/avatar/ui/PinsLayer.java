package cc.joycreator.avatar.ui;

import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.LimbOps;

import com.fadcam.ui.faditor.Studio;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Set up: the pins of the part in hand, on the picture. Yellow = where it turns, blue = holds a spot as it bends (the
 * pilot's colours). Each pin sits where its drawing is drawn now (through the drawing's matrix, as the pilot's {@code pinsNow}),
 * so with a pose held the pins are on the held picture, and a drag goes back through the same matrix. Only the pins of the
 * drawings that are showing are drawn. A finger on a pin drags it, with the loupe above the finger; letting go is ONE undo step.
 * The pins are ordinary data in the file ({@code pivot}, {@code limb} a / b / c, {@code swing.tip}); guessing them from the pixels
 * is the solver lane's.
 */
public final class PinsLayer implements StageView.LandmarkLayer {

    public interface Host {
        CharacterDoc doc();

        /** The part in hand (an id), or null. */
        String inHand();

        PoseRenderer renderer();

        /** Moves one pin: {@code nodeId}'s {@code path} ("pivot", "limb.a", "limb.b", "limb.c", "swing.tip") to x, y, as one step. */
        void movePin(String nodeId, String path, float x, float y);

        /** Is "Move the whole arm" on: the one dot on the picture slides the whole limb. */
        default boolean movingWhole() {
            return false;
        }

        /** Slides the whole limb {@code setId} by dx, dy (character pixels) as one step. */
        default void moveWhole(String setId, float dx, float dy) {
        }

        /** Turns the elbow or knee of a drawing over, as one step. */
        default void flipLimb(String setId, String kidId) {
        }

        /** A part's matrix as drawn on the last frame (part space to stage space, {a, b, c, d, e, f}), or null (drawn where painted). */
        default double[] matrix(String id) {
            return null;
        }
    }

    /** What a dot stands for (node, path, part in hand) and the matrix it was drawn through, so a drag goes back through it. */
    private static final class Pin {
        final String[] t;
        final double[] m;

        Pin(String[] t, double[] m) {
            this.t = t;
            this.m = m;
        }
    }

    /** The pilot's pin colours: where it turns, and what it holds. */
    private static final int YELLOW = 0xFFFACC15, BLUE = 0xFF60A5FA, GREEN = 0xFF34D399, AMBER = 0xFFFBBF24, CYAN = Studio.ARMED;

    private final Host host;

    public PinsLayer(Host host) {
        this.host = host;
    }

    /**
     * Item 13: the pilot's eye card sets no pin of its own (its pins come from the card of a part that has its own pivot), so an eye or
     * a brow in hand shows none: the lids' turning points inside it are not offered as the eye's. Its own pivot, if it has one, shows.
     */
    private static boolean ownPivotOnly(CharacterDoc.Node n) {
        String g = StageHint.group(n.role);
        return "eyes".equals(g) || "brows".equals(g);
    }

    @Override
    public CharacterDoc.Node solid() {
        return null;
    }

    @Override
    public CharacterDoc.Node ghost() {
        return null;
    }

    @Override
    public int ghostTint() {
        return 0;
    }

    @Override
    public boolean loupe() {
        return true;
    }

    @Override
    public List<StageView.Dot> dots() {
        List<StageView.Dot> out = new ArrayList<>();
        CharacterDoc doc = host.doc();
        PoseRenderer r = host.renderer();
        String id = host.inHand();
        if (id == null && doc != null && r != null) return whole(out, doc, r);     // nothing in hand: the body's pins (item 21)
        CharacterDoc.Node n = id == null || doc == null ? null : doc.find(id);
        if (n == null || r == null) return out;
        final boolean isLimb = LimbOps.isLimb(n.json);
        final String[] pn = isLimb ? LimbOps.pinNames(n.json) : null;
        if (isLimb && host.movingWhole()) {                                        // one dot: drag it and the whole limb slides
            for (CharacterDoc.Node k : r.shown(n)) {
                JSONObject l = k.json.optJSONObject("limb");
                if (l == null) continue;
                add(out, host.matrix(k.id), n, k, "whole", l.optJSONObject("a"), CYAN, "Move the whole " + (LimbOps.isLeg(n.json) ? "leg" : "arm"));
                break;
            }
            return out;
        }
        boolean pivotDone = false;
        for (CharacterDoc.Node k : r.shown(n)) {
            final double[] m = host.matrix(k.id);                                 // where this drawing is drawn now: its pins sit on it
            // a head, torso or tail in hand names its own turning point; a limb names its pins; else the drawing does
            JSONObject owner = isLimb || !"Turns about".equals(LimbOps.pivotName(n.json)) ? n.json : k.json;
            // one turning point for what is in hand, as the pilot (its Neck pin is the head's own pivot, node null): the part's own
            // pivot, else the first shown drawing that has one; the other drawings of a head show none (look part 3). A limb
            // keeps one per drawing.
            JSONObject pv = k.json.optJSONObject("pivot");
            if (isLimb || (!pivotDone && pv != null && (k == n || (n.json.optJSONObject("pivot") == null && !ownPivotOnly(n))))) {
                add(out, m, n, k, "pivot", pv, YELLOW, LimbOps.pinName(owner, "pivot"));
                if (pv != null) pivotDone = true;
            }
            JSONObject limb = k.json.optJSONObject("limb");
            if (limb != null) {
                add(out, m, n, k, "limb.a", limb.optJSONObject("a"), YELLOW, LimbOps.pinName(owner, "limb.a"));
                add(out, m, n, k, "limb.b", limb.optJSONObject("b"), BLUE, LimbOps.pinName(owner, "limb.b"));
                add(out, m, n, k, "limb.c", limb.optJSONObject("c"), BLUE, LimbOps.pinName(owner, "limb.c"));
                JSONObject foot = limb.optJSONObject("foot");
                if (foot != null) {
                    add(out, m, n, k, "limb.foot.heel", foot.optJSONObject("heel"), GREEN, "Heel");
                    add(out, m, n, k, "limb.foot.toe", foot.optJSONObject("toe"), GREEN, "Toe");
                }
                JSONObject b = limb.optJSONObject("b");
                // the small round arrow beside the elbow: tap to turn it over. Limbs only, as the pilot's limb card (al-cards.js
                // flip pin): a body or tail can carry a limb record too, and it has no pin names (pn is null there).
                if (isLimb && pn != null && b != null && b.has("x")) {
                    StageView.Dot f = new StageView.Dot();
                    double[] at = ap(m, b.optDouble("x"), b.optDouble("y"));
                    f.x = (float) at[0] - 6;
                    f.y = (float) at[1] - 28;
                    f.color = limb.optBoolean("flip", false) ? Studio.ARMED : 0xFF9CA3AF;
                    f.small = true;
                    f.glyph = StageView.Dot.TURN_OVER;                         // the pilot's small round arrow, no name pill (item 26)
                    f.tag = new Pin(new String[]{n.id, k.id, "flip"}, m);
                    out.add(f);
                }
            }
            if (isLimb && k.json.optJSONObject("limb") != null && n.json.optJSONObject("pick") != null)
                add(out, host.matrix(n.id), n, n, "pick.restAt", n.json.optJSONObject("pick").optJSONObject("restAt"), AMBER, "Rests here");
            JSONObject swing = k.json.optJSONObject("swing");
            if (swing != null) add(out, m, n, k, "swing.tip", swing.optJSONObject("tip"), BLUE, LimbOps.pinName(owner, "swing.tip"));
        }
        return out;
    }

    /**
     * The whole character's pins (the pilot's bodyCard pinProvider, {@link BodyPins}): Ground, Chest with its dashed ring, Size on
     * the ring, Hips. They sit in the character's own space, as the pilot's (node null: the root's matrix).
     */
    private List<StageView.Dot> whole(List<StageView.Dot> out, CharacterDoc doc, PoseRenderer r) {
        CharacterDoc.Node t = BodyPins.torso(doc);
        String shown = null;
        if (t != null) for (CharacterDoc.Node k : r.shown(t)) if (t.kids.contains(k)) shown = k.id;
        double[] m = host.matrix(doc.root.id);
        for (BodyPins.Pin p : BodyPins.of(doc, shown)) {
            StageView.Dot d = new StageView.Dot();
            double[] at = ap(m, p.x, p.y);
            d.x = (float) at[0];
            d.y = (float) at[1];
            d.color = p.color;
            d.label = p.label;
            d.ring = (float) (p.ring * (m == null ? 1 : Math.hypot(m[0], m[1])));
            d.tag = new Pin(new String[]{p.nodeId, p.path, ""}, m);
            out.add(d);
        }
        return out;
    }

    private static void add(List<StageView.Dot> out, double[] m, CharacterDoc.Node hand, CharacterDoc.Node k, String path, JSONObject p, int color, String name) {
        if (p == null || !p.has("x") || !p.has("y")) return;
        StageView.Dot d = new StageView.Dot();
        double[] at = ap(m, p.optDouble("x"), p.optDouble("y"));
        d.x = (float) at[0];
        d.y = (float) at[1];
        d.color = color;
        d.label = name;
        d.tag = new Pin(new String[]{k.id, path, hand.id}, m);
        out.add(d);
    }

    /** A point through a part's matrix (null = where it was painted). */
    public static double[] ap(double[] m, double x, double y) {
        if (m == null) return new double[]{x, y};
        return new double[]{m[0] * x + m[2] * y + m[4], m[1] * x + m[3] * y + m[5]};
    }

    /** A stage point back into the part's own space; {@code distance}: a move (the shift left out). */
    static double[] inv(double[] m, double x, double y, boolean distance) {
        if (m == null) return new double[]{x, y};
        double det = m[0] * m[3] - m[1] * m[2];
        if (Math.abs(det) < 1e-9) return new double[]{x, y};
        double ix = distance ? x : x - m[4], iy = distance ? y : y - m[5];
        return new double[]{(m[3] * ix - m[2] * iy) / det, (-m[1] * ix + m[0] * iy) / det};
    }

    @Override
    public void tap(float x, float y) {
    }

    @Override
    public void picked(StageView.Dot d) {
        String[] t = ((Pin) d.tag).t;
        if (t != null && t.length == 3 && "flip".equals(t[2])) host.flipLimb(t[0], t[1]);
    }

    @Override
    public void moved(StageView.Dot d, float x, float y, boolean last) {
        if (!last) return;
        Pin pin = (Pin) d.tag;
        String[] t = pin.t;
        if (t.length == 3 && "flip".equals(t[2])) return;
        if ("whole".equals(t[1])) {
            double[] dv = inv(pin.m, x - d.x, y - d.y, true);
            host.moveWhole(t[2], (float) dv[0], (float) dv[1]);
        } else {
            double[] p = inv(pin.m, x, y, false);
            host.movePin(t[0], t[1], (float) p[0], (float) p[1]);
        }
    }
}
