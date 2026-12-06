import cc.joycreator.avatar.file.CharacterDoc;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.*;
import java.util.*;

/**
 * Avatar parity items 17 and 18 (lane D2, 12-05): the panel's head as the pilot's. The small body map takes a tap anywhere on it
 * (no dead space; the old map took only taps within a few units of its thin lines, so its words did nothing) and lights the zone in
 * hand cyan; the path is the lobby's slanted tab (here = the room's gradient, parents dim) and names no head angle for a face part;
 * the head holds the path, the Layers button, the four-way row and the card's shortcuts, replacing the old name / Parts | Layers row.
 * Behaviour through reflection (a missing class is a FAIL, not a compile error), layout from the source.
 */
public class PanelHeadTest {
    static int fails = 0;
    static final String UI = "app/src/main/java/cc/joycreator/avatar/ui/";
    static final String ROOM = "app/src/main/java/cc/joycreator/avatar/AvatarRoomActivity.java";

    static void check(boolean ok, String what) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) fails++;
    }

    static String read(String p) {
        try {
            return new String(Files.readAllBytes(Paths.get(p)), "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    static String body(String src, String sig) {
        int i = src.indexOf(sig);
        if (i < 0) return "";
        int j = src.indexOf("\n    }\n", i);
        return j < 0 ? src.substring(i) : src.substring(i, j);
    }

    public static void main(String[] x) throws Exception {
        try {
            map();
        } catch (Throwable t) {
            check(false, "body map taps: " + t);
        }
        try {
            path();
        } catch (Throwable t) {
            check(false, "path: " + t);
        }
        try {
            featureStep();
        } catch (Throwable t) {
            check(false, "item 24, the feature step: " + t);
        }
        source();
        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAIL");
        System.exit(fails == 0 ? 0 : 1);
    }

    /** Item 18: every point of the map picks a zone; each zone's middle picks itself; an empty zone's plus picks it. */
    static void map() throws Exception {
        Class<?> k = Class.forName("cc.joycreator.avatar.ui.MapZones");
        Method at = k.getDeclaredMethod("at", float.class, float.class, boolean.class, Set.class);
        at.setAccessible(true);
        for (boolean four : new boolean[]{false, true}) {
            Field f = k.getDeclaredField(four ? "FOUR" : "TWO");
            f.setAccessible(true);
            Object[][] zs = (Object[][]) f.get(null);
            Set<String> all = new HashSet<>();
            for (Object[] z : zs) all.add((String) z[0]);
            int dead = 0, pts = 0;
            for (float y = 0; y <= 124; y += 2)
                for (float xx = 0; xx <= 104; xx += 2) {
                    pts++;
                    if (at.invoke(null, xx, y, four, all) == null) dead++;
                }
            check(dead == 0, (four ? "four legs" : "two legs") + ": a tap anywhere on the map picks a zone (" + dead + " dead of " + pts + ")");
            int own = 0;
            Map<String, Integer> area = new TreeMap<>();
            for (Object[] z : zs) {
                float[] v = (float[]) z[2];
                float mx, my;
                switch ((String) z[1]) {
                    case "R": mx = v[0] + v[2] / 2; my = v[1] + v[3] / 2; break;
                    case "C": mx = v[0]; my = v[1]; break;
                    case "Q": mx = v[2] * 0.5f + (v[0] + v[4]) * 0.25f; my = v[3] * 0.5f + (v[1] + v[5]) * 0.25f; break;
                    default: mx = (v[0] + v[2]) / 2; my = (v[1] + v[3]) / 2;
                }
                if (z[0].equals(at.invoke(null, mx, my, four, all))) own++;
                else System.out.println("     " + z[0] + "'s middle picks " + at.invoke(null, mx, my, four, all));
            }
            check(own == zs.length, (four ? "four legs" : "two legs") + ": each zone's middle picks that zone (" + own + "/" + zs.length + ")");
            // how much of the 74 x 92 dp map each zone owns, in dp (reported: a 32 dp square for each of 9 zones does not fit in 74 x 92)
            for (float y = 0; y <= 124; y += 1)
                for (float xx = 0; xx <= 104; xx += 1) area.merge((String) at.invoke(null, xx, y, four, all), 1, Integer::sum);
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, Integer> e : area.entrySet()) sb.append(e.getKey()).append(' ').append(Math.round(e.getValue() * (74f / 104) * (92f / 124))).append(" dp2  ");
            System.out.println("     area owned: " + sb);
            Set<String> none = new HashSet<>(Arrays.asList("ground"));               // nothing drawn but the ground: each plus takes its own tap
            int plus = 0, empties = 0;
            for (Object[] z : zs) {
                if ("ground".equals(z[0]) || "extra".equals(z[0])) continue;
                empties++;
                if (z[0].equals(at.invoke(null, (Float) z[3], (Float) z[4], four, none))) plus++;
            }
            check(plus == empties, (four ? "four legs" : "two legs") + ": an empty zone's plus picks that zone (" + plus + "/" + empties + ")");
        }
    }

    /** Item 17: no face part's path names a head angle's folder (the eye showed "Left Profile" on a frontal head). */
    @SuppressWarnings("unchecked")
    static void path() throws Exception {
        CharacterDoc topps = CharacterDoc.parse(read("tools/avatarlab/characters/topps.character.json"));
        Class<?> k = Class.forName("cc.joycreator.avatar.ui.PartPath");
        Method of = k.getDeclaredMethod("of", CharacterDoc.class, String.class);
        of.setAccessible(true);
        Map<String, CharacterDoc.Node> parent = new HashMap<>();
        topps.walk((n, d, p) -> {
            if (p != null) parent.put(n.id, p);
        });
        List<CharacterDoc.Node> faces = new ArrayList<>(), plain = new ArrayList<>();
        topps.walk((n, d, p) -> {
            boolean inAngle = false;
            for (CharacterDoc.Node q = p; q != null; q = parent.get(q.id)) if ("set".equals(q.type) && "turn".equals(q.pickBy)) inAngle = true;
            if (!inAngle) return;
            if (Arrays.asList("eyeL", "eyeR", "lidU", "lidL", "pupil", "mouth").contains(n.role)) faces.add(n);
            else if ("art".equals(n.type) && plain.size() < 3) plain.add(n);
        });
        check(!faces.isEmpty(), "Topps has face parts inside its head angles (" + faces.size() + ")");
        int clean = 0;
        String eg = "";
        for (CharacterDoc.Node f : faces) {
            List<CharacterDoc.Node> P = (List<CharacterDoc.Node>) of.invoke(null, topps, f.id);
            boolean angle = false;
            StringBuilder names = new StringBuilder();
            for (CharacterDoc.Node q : P) {
                names.append(q.name).append(" / ");
                CharacterDoc.Node pq = parent.get(q.id);
                if (q != f && pq != null && "set".equals(pq.type) && "turn".equals(pq.pickBy)) angle = true;
            }
            if (!angle) clean++;
            if (eg.isEmpty()) eg = names.toString();
        }
        System.out.println("     e.g. " + eg);
        check(clean == faces.size(), "a face part's path names no head angle (" + clean + "/" + faces.size() + ")");
        boolean headFirst = true;
        for (CharacterDoc.Node f : faces) {
            List<CharacterDoc.Node> P = (List<CharacterDoc.Node>) of.invoke(null, topps, f.id);
            if (P.isEmpty() || !"head".equals(P.get(0).role) || P.get(P.size() - 1) != f) headFirst = false;
        }
        check(headFirst, "a face part's path starts at the head and ends at the part");
        // a plain layer of an angle still names its angle (the pilot names the folders between for a layer)
        if (!plain.isEmpty()) {
            List<CharacterDoc.Node> P = (List<CharacterDoc.Node>) of.invoke(null, topps, plain.get(0).id);
            check(P.size() >= 2, "a plain layer inside an angle keeps the folders between (" + P.size() + " tabs)");
        }
    }

    /** Item 24 (lane K): an eye's path reads Head > Eyes > Left eye, as the pilot's feature crumb; a pupil's Head > Eyes > Left eye > Pupil. */
    @SuppressWarnings("unchecked")
    static void featureStep() throws Exception {
        CharacterDoc topps = CharacterDoc.parse(read("tools/avatarlab/characters/topps.character.json"));
        Class<?> k = Class.forName("cc.joycreator.avatar.ui.PartPath");
        Method of = k.getDeclaredMethod("of", CharacterDoc.class, String.class);
        Method feature = k.getDeclaredMethod("feature", CharacterDoc.class, String.class);
        of.setAccessible(true);
        feature.setAccessible(true);
        Class<?> fk = Class.forName("cc.joycreator.avatar.ui.PartPath$Feature");
        Field label = fk.getDeclaredField("label"), first = fk.getDeclaredField("first"), before = fk.getDeclaredField("before");
        label.setAccessible(true);
        first.setAccessible(true);
        before.setAccessible(true);
        List<CharacterDoc.Node> eyes = new ArrayList<>(), pupils = new ArrayList<>(), brows = new ArrayList<>();
        String[] head = {null}, arm = {null};
        topps.walk((n, d, p) -> {
            if ("eyeL".equals(n.role) && !"art".equals(n.type)) eyes.add(n);
            if ("pupil".equals(n.role)) pupils.add(n);
            if ("browL".equals(n.role)) brows.add(n);
            if (head[0] == null && "head".equals(n.role)) head[0] = n.id;
            if (arm[0] == null && "armL".equals(n.role)) arm[0] = n.id;
        });
        int good = 0;
        String eg = "";
        for (CharacterDoc.Node e : eyes) {
            List<CharacterDoc.Node> P = (List<CharacterDoc.Node>) of.invoke(null, topps, e.id);
            Object f = feature.invoke(null, topps, e.id);
            StringBuilder names = new StringBuilder();
            for (CharacterDoc.Node q : P) {
                if (f != null && q == before.get(f)) names.append(label.get(f)).append(" > ");
                names.append(q.role != null && q.role.equals("head") ? "Head" : q.name).append(" > ");
            }
            if (eg.isEmpty()) eg = names.toString();
            if (f != null && "Eyes".equals(label.get(f)) && before.get(f) == e && P.size() >= 2 && P.indexOf(e) == 1 && first.get(f) != null) good++;
        }
        System.out.println("     e.g. " + eg);
        check(!eyes.isEmpty() && good == eyes.size(), "item 24: an eye's path has the Eyes step between the head and the eye (" + good + "/" + eyes.size() + ")");
        int pg = 0;
        for (CharacterDoc.Node pu : pupils) {
            Object f = feature.invoke(null, topps, pu.id);
            if (f != null && "Eyes".equals(label.get(f)) && "eyeL".equals(((CharacterDoc.Node) before.get(f)).role) || f != null && "Eyes".equals(label.get(f)) && "eyeR".equals(((CharacterDoc.Node) before.get(f)).role)) pg++;
        }
        check(!pupils.isEmpty() && pg == pupils.size(), "item 24: a pupil's Eyes step stands before its eye (" + pg + "/" + pupils.size() + ")");
        Object b = brows.isEmpty() ? null : feature.invoke(null, topps, brows.get(0).id);
        check(b != null && "Brows".equals(label.get(b)), "item 24: a brow's step reads Brows");
        check(feature.invoke(null, topps, head[0]) == null && feature.invoke(null, topps, arm[0]) == null, "item 24: the head and an arm have no feature step");
    }

    static void source() {
        String map = read(UI + "BodyMap.java"), head = read(UI + "MapHeader.java"), parts = read(UI + "PartsView.java"), room = read(ROOM);
        check(map.contains("W_DP = 74, H_DP = 92"), "the body map is the pilot's small one (74 x 92 dp)");
        check(!map.contains("drawText("), "the small map has no words (as the pilot's)");
        check(map.contains("on ? Studio.ARMED : Studio.RAISED") && map.contains("line.setColor(on ? Studio.ARMED"), "the zone in hand is lit cyan (line and fill)");
        check(map.contains("MapZones.at("), "a tap goes to the nearest zone");
        String tab = body(head, "private View tab(");
        check(tab.contains("new SlantDrawable(here ? Studio.ROOM_AVATAR : Studio.RAISED, here ? Studio.ROOM_AVATAR_DEEP : Studio.RAISED"), "path tab: the slanted pill, the room's gradient where you are, dim raised for a parent");
        check(tab.contains("index == 0, false"), "the first tab stands straight on its left side");
        check(tab.contains("here ? 16 : 12") && tab.contains("here ? Type.EXTRA : Type.BOLD"), "where you are reads bigger and bolder (16 / 12 sp)");
        check(head.contains("public void setTrailing(") && head.contains("public void setRail(") && head.contains("public void jumps("), "the head holds the Layers button, the four-way row and the shortcuts");
        check(head.contains("sections.size() >= 3"), "shortcuts only for a card with three sections or more (the pilot's rule)");
        check(!body(parts, "private void showCard(").contains("new MapHeader("), "the card no longer carries its own map and path");
        check(parts.contains("head.jumps(sections(), this::scrollToSection)"), "the card hands its sections to the head as shortcuts");
        check(!room.contains("switchHalf(") && !room.contains("pathName"), "the old name / Parts | Layers row is gone");
        String ph = body(room, "private View buildPanelHead(");
        check(ph.contains("headMap.setTrailing(layersButton)") && ph.contains("headMap.setRail(buildStageRow())") && ph.contains("R.drawable.av_ic_layers"), "the room's head: Layers (its picture) at the path's end, the four-way row under it");
        check(body(room, "private LinearLayout buildStageRow(").contains("track.setColor(Studio.RAISED)") && body(room, "private LinearLayout buildStageRow(").contains("px(36)"), "the four-way row is the pilot's raised track, 36 dp ways");
        check(room.contains("panel.addView(buildPanelHead()"), "the head sits on top of the panel for every stage");
        // item 26: Flip elbow is the small round arrow on the stage, not a pin name
        String pins = read(UI + "PinsLayer.java"), stage = read(UI + "StageView.java");
        check(pins.contains("f.glyph = StageView.Dot.TURN_OVER") && !pins.contains("f.label = \"Flip "), "item 26: the elbow's flip dot is the round arrow, with no name pill");
        check(stage.contains("if (d.glyph == Dot.TURN_OVER) drawTurnOver(") && body(stage, "private void drawTurnOver(").contains("drawArc("), "item 26: the stage draws the turning arrow");
    }
}
