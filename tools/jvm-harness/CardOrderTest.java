import cc.joycreator.avatar.file.CharacterDoc;

import java.lang.reflect.Method;
import java.nio.file.*;
import java.util.*;
import java.util.function.Predicate;

/**
 * Avatar parity items 22-25 (lane D, 12-05): Set up cards in the pilot's order. The sub-part row follows the part in hand
 * (on Topps), the angles pad's diamonds go to the pilot's neighbours, and the card's sections come in the pilot's order
 * with one label column (read from the source, as RoomLookTest does).
 */
public class CardOrderTest {
    static int fails = 0;
    static final String UI = "app/src/main/java/cc/joycreator/avatar/ui/";

    static void check(boolean ok, String what) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) fails++;
    }

    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), "UTF-8").replace("\r\n", "\n");
    }

    /** The body of method {@code sig} in {@code src} (from its signature to the next method at the same indent). */
    static String body(String src, String sig) {
        int i = src.indexOf(sig);
        if (i < 0) return "";
        int j = src.indexOf("\n    }\n", i);
        return j < 0 ? src.substring(i) : src.substring(i, j);
    }

    static boolean before(String s, String a, String b) {
        int i = s.indexOf(a), j = s.indexOf(b);
        return i >= 0 && j >= 0 && i < j;
    }

    static final Set<String> ZONES = new HashSet<>(Arrays.asList("body", "head", "torso", "armL", "armR", "legL", "legR", "tail"));

    @SuppressWarnings("unchecked")
    static List<String> sub(CharacterDoc doc, String role) throws Exception {
        String[] id = {null};
        if (role != null) doc.walk((n, d, p) -> {
            if (id[0] == null && role.equals(n.role)) id[0] = n.id;
        });
        Class<?> k = Class.forName("cc.joycreator.avatar.ui.SubParts");
        Method m = k.getDeclaredMethod("of", CharacterDoc.class, String.class, Predicate.class);
        m.setAccessible(true);
        List<CharacterDoc.Node> got = (List<CharacterDoc.Node>) m.invoke(null, doc, id[0], (Predicate<String>) ZONES::contains);
        List<String> roles = new ArrayList<>();
        for (CharacterDoc.Node n : got) roles.add(n.role);
        return roles;
    }

    public static void main(String[] x) throws Exception {
        try {
            behaviour();
        } catch (Throwable t) {
            check(false, "sub-part row and pad diamonds: " + t);
        }
        order();
        System.out.println(fails == 0 ? "CardOrderTest: all passed" : "CardOrderTest: " + fails + " FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }

    @SuppressWarnings("unchecked")
    static void behaviour() throws Exception {
        // item 23: the sub-part row follows the part in hand (Topps)
        CharacterDoc topps = CharacterDoc.parse(read("tools/avatarlab/characters/topps.character.json"));
        List<String> head = sub(topps, "head"), arm = sub(topps, "armL"), lid = sub(topps, "lidU"), none = sub(topps, null);
        System.out.println("     head row " + head + ", arm row " + arm + ", lid row " + lid);
        check(head.contains("eyeL") && head.contains("lidU") && head.contains("pupil"), "head in hand: its eyes, lids and pupil");
        check(!arm.contains("eyeL") && !arm.contains("lidU") && !arm.contains("pupil") && !arm.contains("mouth"), "left arm in hand: none of the head's parts");
        check(lid.contains("lidU") && lid.contains("lidL") && !lid.contains("mouth") && !lid.isEmpty(), "upper lid in hand: the row of the eye it sits in");
        check(none.isEmpty(), "nothing in hand: no row");

        // item 22: the pad's diamonds go to the pilot's neighbours (AL.bridge.neighbours)
        Class<?> pd = Class.forName("cc.joycreator.avatar.ui.PadDiamonds");
        Method nb = pd.getDeclaredMethod("neighbours", float[][].class, int.class);
        nb.setAccessible(true);
        float[][] cross = {{0, 0}, {-0.5f, 0}, {-1, 0}, {0.5f, 0}, {1, 0}, {0, -0.5f}, {0, -1}, {0, 0.5f}, {0, 1}};
        check(new HashSet<>((List<Integer>) nb.invoke(null, cross, 0)).equals(new HashSet<>(Arrays.asList(1, 3, 5, 7))), "centre of a cross: diamonds to its four inner dots only");
        check(((List<Integer>) nb.invoke(null, cross, 2)).equals(Collections.singletonList(1)), "far left dot: one diamond, to its inner neighbour");
        check(((List<Integer>) nb.invoke(null, cross, -1)).isEmpty(), "no drawing in hand: no diamonds");
        Method sh = pd.getDeclaredMethod("shared", org.json.JSONObject.class, String.class, String.class);
        sh.setAccessible(true);
        org.json.JSONObject set = new org.json.JSONObject("{\"marks\":{\"\":{\"pts\":[[1,2]],\"at\":{\"a\":[[1,2,\"on\"]],\"b\":[[3,4,\"on\"]]}}}}");
        check((Boolean) sh.invoke(null, set, "a", "b") && !(Boolean) sh.invoke(null, set, "a", "c"), "shared landmarks: pink only where both drawings have places");

        // owner 12-27: a tap on a diamond is the in-between of the two drawings; a tap on a dot stays that dot
        Method hit = pd.getDeclaredMethod("hit", List.class, List.class, float.class, float.class, float.class);
        hit.setAccessible(true);
        List<float[]> dia = Arrays.asList(new float[]{50, 66}, new float[]{82, 66}), dots = Arrays.asList(new float[]{66, 66}, new float[]{34, 66}, new float[]{98, 66});
        check((Integer) hit.invoke(null, dia, dots, 51f, 68f, 14f) == 0 && (Integer) hit.invoke(null, dia, dots, 85f, 60f, 14f) == 1, "a tap on a diamond means that diamond");
        check((Integer) hit.invoke(null, dia, dots, 60f, 66f, 14f) == -1, "a tap nearer a dot stays a tap on the dot");
        check((Integer) hit.invoke(null, dia, dots, 50f, 100f, 14f) == -1, "a tap away from every diamond is no diamond");
    }

    static void order() throws Exception {
        String pad = read(UI + "AnglePad.java");
        check(pad.contains("PadDiamonds.neighbours(at, cur)") && pad.contains("diamond.close()"), "AnglePad draws the diamonds");
        check(read(UI + "AngleSections.java").contains("pad.setShared(shared)"), "AngleSections tells the pad which diamonds are pink");

        // items 22-25: section order
        String parts = read(UI + "PartsView.java");
        String setUp = body(parts, "private void setUp(CharacterDoc doc, CharacterDoc.Node node)");
        check(before(setUp, "EyeSections.add", "drawings(doc, node)"), "an eye starts with its eye sections (Eyelids)");
        check(before(setUp, "drawings(doc, node)", "partTools(doc, node)"), "a part's own drawings and pose tools come before pins and shapes");
        check(before(setUp, "partTools(doc, node)", "ToneSections.add") && before(setUp, "ToneSections.add", "avatar_what_is_this"), "colour sets, then What is this, at the bottom");
        check(before(setUp, "avatar_what_is_this", "avatar_rename") && before(setUp, "avatar_rename", "avatar_remove"), "What is this / Rename / Remove in that order");
        check(!body(parts, "private void partTools(").contains("avatar_what_is_this"), "What is this is not also near the top");
        String drawings = body(parts, "private void drawings(CharacterDoc doc, CharacterDoc.Node node)");
        check(before(drawings, "if (turns) AngleSections.add", "drawingStrip(doc, node)"), "the head starts with Its angles");
        check(before(drawings, "drawingStrip(doc, node)", "drawingsRest(doc, node)") && body(parts, "private void drawingStrip(").contains("avatar_its_drawings")
                && body(parts, "private void drawingsRest(").contains("LimbSections.setUp"), "a limb starts with Its drawings, then Resting pose / Flip elbow");
        String eye = body(read(UI + "EyeSections.java"), "static void add(Context c, LinearLayout col, CharacterDoc doc");
        check(eye.contains("lids(c, col, doc, host, eyesHere, dp)") && !eye.contains("\"Looking\""), "the eye card starts with Eyelids (Looking and Blinking are Motion's, lane D3)");
        check(body(parts, "public void show(CharacterDoc doc, String inHandId, int stage)").contains("CardColumns.evenLabels(column)"), "one label column width per card");
        check(read(UI + "MapHeader.java").contains("SubParts.of(doc, inHand"), "MapHeader's row comes from SubParts");
    }
}
