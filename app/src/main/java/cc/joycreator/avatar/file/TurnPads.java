package cc.joycreator.avatar.file;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * What Perform offers to turn beyond the head pad (parity row 36), read from the character's tree: one pad for each further set
 * of drawings that has its own dial ("More to turn"), and whether the whole character can be turned right round (a head or body
 * set made round with "It can be turned right round"). Pure data; the panel draws it.
 */
public final class TurnPads {
    /** One extra pad: the dial it writes, the set's name, and where the set's drawings sit on the pad (-1..1 each way). */
    public static final class Pad {
        public final String dial, name;
        public final List<float[]> angles;

        Pad(String dial, String name, List<float[]> angles) {
            this.dial = dial;
            this.name = name;
            this.angles = angles;
        }
    }

    private TurnPads() {
    }

    /** The extra pads: every turn-set with a dial except the first turn-set (that one is the head pad). */
    public static List<Pad> extra(JSONObject root) {
        List<Pad> out = new ArrayList<>();
        boolean[] first = {true};
        visit(root, 0, n -> {
            JSONObject pick = n.optJSONObject("pick");
            if (!"set".equals(n.optString("type")) || pick == null || !"turn".equals(pick.optString("by"))) return;
            if (first[0]) {
                first[0] = false;
                return;
            }
            String dial = pick.optString("dial", "");
            if (dial.isEmpty()) return;
            for (Pad p : out) if (p.dial.equals(dial)) return;
            List<float[]> at = new ArrayList<>();
            JSONArray kids = n.optJSONArray("kids");
            if (kids != null) for (int i = 0; i < kids.length(); i++) {
                JSONArray a = kids.optJSONObject(i) == null ? null : kids.optJSONObject(i).optJSONArray("at");
                if (a != null && a.length() >= 2) at.add(new float[] {(float) a.optDouble(0), (float) a.optDouble(1)});
            }
            String name = n.optString("name", "");
            out.add(new Pad(dial, name.isEmpty() ? dial : name, at));
        });
        return out;
    }

    /** True when some round (ball) part is allowed to turn right round. */
    public static boolean canSpin(JSONObject root) {
        boolean[] yes = {false};
        visit(root, 0, n -> {
            JSONObject ball = n.optJSONObject("ball");
            if (ball != null && ball.optBoolean("on", true) && ball.optBoolean("spin", false)) yes[0] = true;
        });
        return yes[0];
    }

    private interface Each {
        void at(JSONObject n);
    }

    private static void visit(JSONObject n, int depth, Each e) {
        if (n == null || depth > 40) return;
        e.at(n);
        JSONArray kids = n.optJSONArray("kids");
        if (kids != null) for (int i = 0; i < kids.length(); i++) visit(kids.optJSONObject(i), depth + 1, e);
    }
}
