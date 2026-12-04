package cc.joycreator.avatar.ui;

import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.LimbOps;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Set up: the pins of the part in hand, on the picture. Yellow = where it turns, blue = holds a spot as it bends (the
 * pilot's colours). Only the pins of the drawings that are showing are drawn. A finger on a pin drags it, with the loupe
 * above the finger; letting go is ONE undo step. The pins are ordinary data in the file ({@code pivot}, {@code limb} a / b
 * / c, {@code swing.tip}); guessing them from the pixels is the solver lane's.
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
    }

    /** The pilot's pin colours: where it turns, and what it holds. */
    private static final int YELLOW = 0xFFFACC15, BLUE = 0xFF60A5FA, GREEN = 0xFF34D399, AMBER = 0xFFFBBF24, CYAN = 0xFF22D3EE;

    private final Host host;

    public PinsLayer(Host host) {
        this.host = host;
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
        CharacterDoc.Node n = id == null || doc == null ? null : doc.find(id);
        if (n == null || r == null) return out;
        final boolean isLimb = LimbOps.isLimb(n.json);
        final String[] pn = isLimb ? LimbOps.pinNames(n.json) : null;
        if (isLimb && host.movingWhole()) {                                        // one dot: drag it and the whole limb slides
            for (CharacterDoc.Node k : r.shown(n)) {
                JSONObject l = k.json.optJSONObject("limb");
                if (l == null) continue;
                add(out, n, k, "whole", l.optJSONObject("a"), CYAN, "Move the whole " + (LimbOps.isLeg(n.json) ? "leg" : "arm"));
                break;
            }
            return out;
        }
        for (CharacterDoc.Node k : r.shown(n)) {
            // a head, torso or tail in hand names its own turning point; a limb names its pins; else the drawing does
            JSONObject owner = isLimb || !"Turns about".equals(LimbOps.pivotName(n.json)) ? n.json : k.json;
            add(out, n, k, "pivot", k.json.optJSONObject("pivot"), YELLOW, LimbOps.pinName(owner, "pivot"));
            JSONObject limb = k.json.optJSONObject("limb");
            if (limb != null) {
                add(out, n, k, "limb.a", limb.optJSONObject("a"), YELLOW, LimbOps.pinName(owner, "limb.a"));
                add(out, n, k, "limb.b", limb.optJSONObject("b"), BLUE, LimbOps.pinName(owner, "limb.b"));
                add(out, n, k, "limb.c", limb.optJSONObject("c"), BLUE, LimbOps.pinName(owner, "limb.c"));
                JSONObject foot = limb.optJSONObject("foot");
                if (foot != null) {
                    add(out, n, k, "limb.foot.heel", foot.optJSONObject("heel"), GREEN, "Heel");
                    add(out, n, k, "limb.foot.toe", foot.optJSONObject("toe"), GREEN, "Toe");
                }
                JSONObject b = limb.optJSONObject("b");
                if (b != null && b.has("x")) {                                    // the small round arrow beside the elbow: tap to turn it over
                    StageView.Dot f = new StageView.Dot();
                    f.x = (float) b.optDouble("x") - 6;
                    f.y = (float) b.optDouble("y") - 28;
                    f.color = limb.optBoolean("flip", false) ? CYAN : 0xFF9CA3AF;
                    f.small = true;
                    f.label = "Flip " + pn[1].toLowerCase(java.util.Locale.US);
                    f.tag = new String[]{n.id, k.id, "flip"};
                    out.add(f);
                }
            }
            if (isLimb && k.json.optJSONObject("limb") != null && n.json.optJSONObject("pick") != null)
                add(out, n, n, "pick.restAt", n.json.optJSONObject("pick").optJSONObject("restAt"), AMBER, "Rests here");
            JSONObject swing = k.json.optJSONObject("swing");
            if (swing != null) add(out, n, k, "swing.tip", swing.optJSONObject("tip"), BLUE, LimbOps.pinName(owner, "swing.tip"));
        }
        return out;
    }

    private static void add(List<StageView.Dot> out, CharacterDoc.Node hand, CharacterDoc.Node k, String path, JSONObject p, int color, String name) {
        if (p == null || !p.has("x") || !p.has("y")) return;
        StageView.Dot d = new StageView.Dot();
        d.x = (float) p.optDouble("x");
        d.y = (float) p.optDouble("y");
        d.color = color;
        d.label = name;
        d.tag = new String[]{k.id, path, hand.id};
        out.add(d);
    }

    @Override
    public void tap(float x, float y) {
    }

    @Override
    public void picked(StageView.Dot d) {
        String[] t = (String[]) d.tag;
        if (t != null && t.length == 3 && "flip".equals(t[2])) host.flipLimb(t[0], t[1]);
    }

    @Override
    public void moved(StageView.Dot d, float x, float y, boolean last) {
        if (!last) return;
        String[] t = (String[]) d.tag;
        if (t.length == 3 && "flip".equals(t[2])) return;
        if ("whole".equals(t[1])) host.moveWhole(t[2], x - d.x, y - d.y);
        else host.movePin(t[0], t[1], x, y);
    }
}
