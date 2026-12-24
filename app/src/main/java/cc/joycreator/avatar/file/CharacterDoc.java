package cc.joycreator.avatar.file;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A character file read into a tree (format {@code joycreator.character/1} or {@code /2}, tasks/avatar/AVA_FORMAT.md).
 *
 * <p>Only what the room needs to find and draw things is lifted into fields; every node keeps its whole JSON object
 * ({@link Node#json}) so behaviour records this class does not know are never lost (format rule 2: a reader keeps
 * what it does not know). The checks of the format (74 of them) are {@code FormatCheck}'s, not this class's.</p>
 */
public final class CharacterDoc {

    /** One node of the tree: group, set, art or mirror. */
    public static final class Node {
        public final JSONObject json;
        public final String type, id, name, role, img, pickBy;
        public final float x, y;
        public final boolean hidden;
        public final List<Node> kids = new ArrayList<>();

        Node(JSONObject j) {
            json = j;
            type = j.optString("type", "group");
            id = j.optString("id", "");
            name = j.optString("name", "");
            role = j.optString("role", "");
            img = j.optString("img", "");
            x = (float) j.optDouble("x", 0);
            y = (float) j.optDouble("y", 0);
            hidden = j.optBoolean("hidden", false);
            JSONObject pick = j.optJSONObject("pick");
            pickBy = pick == null ? "" : pick.optString("by", "");
        }
    }

    public final JSONObject json;
    public final String format, name;
    public final int w, h;
    public final Node root;
    /** Picture id to its text ("data:image/png;base64,..." or a path beside the file). */
    public final Map<String, String> pictures = new LinkedHashMap<>();

    CharacterDoc(JSONObject j) throws JSONException {
        json = j;
        format = j.optString("format", "");
        name = j.optString("name", "");
        w = j.optInt("w", 0);
        h = j.optInt("h", 0);
        JSONObject r = j.optJSONObject("root");
        if (r == null) throw new JSONException("no root");
        root = readNode(r, 0);
        JSONObject pics = j.optJSONObject("pictures");
        if (pics != null) {
            for (Iterator<String> it = pics.keys(); it.hasNext(); ) {
                String k = it.next();
                pictures.put(k, pics.optString(k, ""));
            }
        }
    }

    private static Node readNode(JSONObject j, int depth) throws JSONException {
        if (depth > 40) throw new JSONException("tangled tree");
        Node n = new Node(j);
        JSONArray kids = j.optJSONArray("kids");
        if (kids != null) {
            for (int i = 0; i < kids.length(); i++) {
                JSONObject k = kids.optJSONObject(i);
                if (k != null) n.kids.add(readNode(k, depth + 1));
            }
        }
        return n;
    }

    /**
     * Lets go of what a part that is gone held (edge hunt 12-24): a mask by it, something it carried, a stance's move of it, its landmark
     * rows, a mirror of it, a set's resting drawing. A file that still names it is refused by {@link FormatCheck}, so the character could
     * not be opened again. Run after every step of the room, and on a file before it is checked. Returns how many it let go.
     */
    public static int letGo(JSONObject doc) throws JSONException {
        JSONObject root = Js.obj(Js.get(doc, "root"));
        if (root == null) return 0;
        int gone = 0;
        for (int more = 1; more > 0; gone += more) more = mirrorsOfNothing(root, idsOf(root, new HashSet<>(), 0), 0);   // (a mirror gone may itself have been named)
        Set<String> ids = idsOf(root, new HashSet<>(), 0), buttons = new HashSet<>();
        JSONArray triggers = Js.arr(Js.get(doc, "triggers")), poses = Js.arr(Js.get(doc, "poses")), pals = Js.arr(Js.get(doc, "palettes"));
        for (int i = 0; triggers != null && i < triggers.length(); i++) if (Js.obj(Js.at(triggers, i)) != null) buttons.add(Js.obj(Js.at(triggers, i)).optString("id"));
        gone += letGo(root, ids, buttons, 0);
        for (JSONArray list : new JSONArray[]{poses, pals}) for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject p = Js.obj(Js.at(list, i));
            if (p == null) continue;
            gone += letGoButton(p, buttons);
            JSONObject d = list == poses ? Js.obj(Js.get(p, "d")) : null;
            for (String k : Js.keys(d)) if (!ids.contains(k)) {
                d.remove(k);
                gone++;
            }
        }
        return gone;
    }

    private static Set<String> idsOf(JSONObject n, Set<String> into, int depth) {
        into.add(n.optString("id"));
        JSONArray kids = Js.arr(Js.get(n, "kids"));
        for (int i = 0; depth <= 40 && kids != null && i < kids.length(); i++) {
            JSONObject k = Js.obj(Js.at(kids, i));
            if (k != null) idsOf(k, into, depth + 1);
        }
        return into;
    }

    private static int mirrorsOfNothing(JSONObject n, Set<String> ids, int depth) {
        int gone = 0;
        JSONArray kids = Js.arr(Js.get(n, "kids"));
        for (int i = kids == null || depth > 40 ? -1 : kids.length() - 1; i >= 0; i--) {
            JSONObject k = Js.obj(Js.at(kids, i));
            if (k == null) continue;
            Object of = "mirror".equals(k.optString("type")) ? Js.get(k, "of") : null;
            if (of != null && !ids.contains(String.valueOf(of))) {
                kids.remove(i);
                gone++;
            } else gone += mirrorsOfNothing(k, ids, depth + 1);
        }
        return gone;
    }

    private static int letGoButton(JSONObject o, Set<String> buttons) {
        Object t = Js.get(o, "trig");
        if (!Js.truthy(t) || buttons.contains(String.valueOf(t))) return 0;
        o.remove("trig");
        return 1;
    }

    private static int letGo(JSONObject n, Set<String> ids, Set<String> buttons, int depth) throws JSONException {
        int gone = letGoButton(n, buttons);
        JSONArray clips = Js.arr(Js.get(n, "clips")), kids = Js.arr(Js.get(n, "kids"));
        for (int i = clips == null ? -1 : clips.length() - 1; i >= 0; i--) {
            JSONObject c = Js.obj(Js.at(clips, i));
            Object by = c == null ? null : Js.get(c, "by");
            if (by == null || ids.contains(String.valueOf(by))) continue;
            clips.remove(i);
            gone++;
            if (clips.length() == 0) n.remove("clips");
        }
        JSONObject ride = Js.obj(Js.get(n, "ride"));
        Object of = ride == null ? null : Js.get(ride, "of");
        if (of != null && !ids.contains(String.valueOf(of))) {
            n.remove("ride");
            gone++;
        }
        List<String> mine = new ArrayList<>();
        for (int i = 0; kids != null && i < kids.length(); i++) if (Js.obj(Js.at(kids, i)) != null) mine.add(Js.obj(Js.at(kids, i)).optString("id"));
        if ("set".equals(n.optString("type"))) {
            JSONObject pick = Js.obj(Js.get(n, "pick")), marks = Js.obj(Js.get(n, "marks"));
            Object rest = pick == null ? null : Js.get(pick, "rest");
            if (rest != null && !ids.contains(String.valueOf(rest))) {
                if (mine.isEmpty()) pick.remove("rest");
                else pick.put("rest", mine.get(0));
                gone++;
            }
            for (String key : Js.keys(marks)) {
                JSONObject mk = Js.obj(marks.opt(key)), at = mk == null ? null : Js.obj(Js.get(mk, "at"));
                JSONArray meets = mk == null ? null : Js.arr(Js.get(mk, "meets"));
                for (String a : Js.keys(at)) if (!mine.contains(a)) {
                    at.remove(a);
                    gone++;
                }
                for (int i = meets == null ? -1 : meets.length() - 1; i >= 0; i--) {
                    JSONObject m = Js.obj(Js.at(meets, i));
                    if (m == null || (mine.contains(m.optString("a")) && mine.contains(m.optString("b")))) continue;
                    meets.remove(i);
                    gone++;
                }
            }
        }
        for (int i = 0; depth <= 40 && kids != null && i < kids.length(); i++) {
            JSONObject k = Js.obj(Js.at(kids, i));
            if (k != null) gone += letGo(k, ids, buttons, depth + 1);
        }
        return gone;
    }

    /** Reads the tree again after the JSON was edited in place (the pictures stay as they are). */
    public CharacterDoc reread() throws JSONException {
        return new CharacterDoc(json);
    }

    /** Every node, depth first, with how deep it is. */
    public interface Visitor {
        void at(Node n, int depth, Node parent);
    }

    public void walk(Visitor v) {
        walk(root, 0, null, v);
    }

    private static void walk(Node n, int depth, Node parent, Visitor v) {
        v.at(n, depth, parent);
        for (Node k : n.kids) walk(k, depth + 1, n, v);
    }

    public Node find(String id) {
        final Node[] hit = {null};
        walk((n, d, p) -> {
            if (hit[0] == null && n.id.equals(id)) hit[0] = n;
        });
        return hit[0];
    }

    /** Reads a character; throws {@link JSONException} for anything that is not one (the caller says one plain sentence). */
    public static CharacterDoc parse(String text) throws JSONException {
        JSONObject j = new JSONObject(text);
        String f = j.optString("format", "");
        if (!f.startsWith("joycreator.character/")) throw new JSONException("not a character");
        return new CharacterDoc(CharacterFile.upgrade(j).doc);   // an older file is read as the newest, in memory
    }
}
