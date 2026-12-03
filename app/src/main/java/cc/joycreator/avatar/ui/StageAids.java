package cc.joycreator.avatar.ui;

import cc.joycreator.avatar.solve.Signals;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The two stage buttons that need no change to the solver (PARITY rows 28 and 29), kept free of Android so they are tested on the PC.
 * <b>Hold this pose</b> keeps a frozen copy of the living signals; <b>Onion skin</b> picks which set of drawings to ghost.
 */
public final class StageAids {
    private StageAids() {}

    /** A frozen copy of one frame's signals: later movement of the living ones does not touch it. The solver's own outputs (anchors, tips) are left out. */
    public static Signals hold(Signals s) {
        Signals o = new Signals();
        o.turnX = s.turnX; o.turnY = s.turnY; o.roll = s.roll; o.lookX = s.lookX; o.lookY = s.lookY;
        o.blinkL = s.blinkL; o.blinkR = s.blinkR; o.browL = s.browL; o.browR = s.browR;
        o.mouth = s.mouth; o.viseme = s.viseme;
        o.lidUp = s.lidUp; o.lidLow = s.lidLow; o.lidTilt = s.lidTilt;
        o.wind = s.wind; o.breath = s.breath; o.sway = s.sway; o.bounce = s.bounce; o.spin = s.spin; o.walk = s.walk;
        o.rootScale = s.rootScale; o.t = s.t; o.flip = s.flip; o.rootX = s.rootX; o.rootY = s.rootY;
        o.hand.clear();
        for (Map.Entry<String, Signals.Hand> e : s.hand.entrySet()) {
            Signals.Hand h = e.getValue();
            Signals.Hand c = null;
            if (h != null) { c = new Signals.Hand(h.x, h.y); c.w = h.w; c.k = h.k; }
            o.hand.put(e.getKey(), c);
        }
        o.foot.clear(); o.foot.putAll(s.foot);
        for (Map.Entry<String, double[]> e : s.dial.entrySet()) o.dial.put(e.getKey(), e.getValue().clone());
        for (Map.Entry<String, double[]> e : s.pin.entrySet()) o.pin.put(e.getKey(), e.getValue().clone());
        o.trig.putAll(s.trig); o.pose.putAll(s.pose); o.tone.putAll(s.tone); o.extra.putAll(s.extra);
        if (s.armSide != null) o.armSide = new LinkedHashMap<>(s.armSide);
        return o;
    }

    /**
     * The set whose other drawings Onion skin ghosts for the part in hand: the set itself, or the set a drawing belongs to.
     * Null when nothing is in hand or the set has no second drawing to show.
     */
    public static String onionSet(JSONObject root, String handId) {
        if (root == null || handId == null) return null;
        return find(root, null, handId);
    }

    private static String find(JSONObject n, JSONObject parent, String id) {
        if (id.equals(n.optString("id", ""))) {
            if (isSet(n)) return n.optString("id");
            if (parent != null && isSet(parent)) return parent.optString("id");
            return null;
        }
        JSONArray kids = n.optJSONArray("kids");
        if (kids != null) for (int i = 0; i < kids.length(); i++) {
            JSONObject k = kids.optJSONObject(i);
            if (k == null) continue;
            String r = find(k, n, id);
            if (r != null) return r;
        }
        return null;
    }

    private static boolean isSet(JSONObject n) {
        JSONArray kids = n.optJSONArray("kids");
        return "set".equals(n.optString("type", "")) && kids != null && kids.length() >= 2;
    }
}
