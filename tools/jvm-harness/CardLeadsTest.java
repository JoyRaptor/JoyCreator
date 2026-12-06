import cc.joycreator.avatar.file.CharacterDoc;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.*;
import java.util.*;

/**
 * Avatar parity items 22-25, the rest after lane D2 (lane D3, 12-06): the arm row has Resting pose, Flip elbow and Guess pins again
 * together and Try this drawing under it, and This drawing and the body moves to Arrange (the pilot tags it 'fit'), so the jump row
 * reads Its drawings / This arm / In its hand; the head card has On this angle (the face features of the angle on show) and no
 * drawings strip; the eye card is Eyelids only, The lids are a labelled choice in the label column, Looking and Blinking on Motion.
 * Behaviour through reflection (a missing class is a FAIL), wiring from the source.
 */
public class CardLeadsTest {
    static int fails = 0;
    static final String UI = "app/src/main/java/cc/joycreator/avatar/ui/";
    static final String ROOM = "app/src/main/java/cc/joycreator/avatar/AvatarRoomActivity.java";

    static void check(boolean ok, String what) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) fails++;
    }

    static String read(String p) {
        try {
            return new String(Files.readAllBytes(Paths.get(p)), "UTF-8").replace("\r\n", "\n");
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
            features();
        } catch (Throwable t) {
            check(false, "On this angle: " + t);
        }
        try {
            laneJ();
        } catch (Throwable t) {
            check(false, "lane J: " + t);
        }
        source();
        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAIL");
        System.exit(fails == 0 ? 0 : 1);
    }

    static Object get(Object o, String f) throws Exception {
        Field k = o.getClass().getDeclaredField(f);
        k.setAccessible(true);
        return k.get(o);
    }

    /** Item 22: the features of the angle on show, in the pilot's order, each with its parts in THAT angle. */
    static void features() throws Exception {
        CharacterDoc topps = CharacterDoc.parse(read("tools/avatarlab/characters/topps.character.json"));
        CharacterDoc.Node[] head = {null};
        topps.walk((n, d, p) -> {
            if (head[0] == null && "head".equals(n.role)) head[0] = n;
        });
        Class<?> k = Class.forName("cc.joycreator.avatar.ui.AngleFeatures");
        Method view = k.getDeclaredMethod("view", CharacterDoc.class, CharacterDoc.Node.class, String.class);
        Method in = k.getDeclaredMethod("in", CharacterDoc.Node.class);
        CharacterDoc.Node front = null, profile = null;
        for (CharacterDoc.Node a : head[0].kids) {
            if ("Frontal".equals(a.name)) front = a;
            if ("Left Profile".equals(a.name)) profile = a;
        }
        CharacterDoc.Node v = (CharacterDoc.Node) view.invoke(null, topps, head[0], front.id);
        check(v == front, "the angle being looked at is the one listed");
        List<?> fs = (List<?>) in.invoke(null, v);
        List<String> labels = new ArrayList<>();
        for (Object f : fs) labels.add((String) get(f, "label"));
        check(!labels.isEmpty() && "Eyes".equals(labels.get(0)), "On this angle starts with Eyes, as the pilot's FEAT order: " + labels);
        Object eyes = fs.get(0);
        List<?> nodes = (List<?>) get(eyes, "nodes");
        boolean inFront = true;
        for (Object n : nodes) {
            inFront &= contains(front, (CharacterDoc.Node) n);
        }
        check(nodes.size() == 2 && inFront, "the eyes listed are the two eyes of THIS angle (not one per role across all angles): " + nodes.size());
        CharacterDoc.Node pv = (CharacterDoc.Node) view.invoke(null, topps, head[0], profile.id);
        List<?> pfs = (List<?>) in.invoke(null, pv);
        Object pe = pfs.isEmpty() ? null : pfs.get(0);
        check(pe != null && contains(profile, (CharacterDoc.Node) ((List<?>) get(pe, "nodes")).get(0)), "another angle lists its own eyes");
        CharacterDoc.Node rest = (CharacterDoc.Node) view.invoke(null, topps, head[0], "no-such");
        check(rest != null && head[0].kids.contains(rest), "nothing looked at: the resting angle");
    }

    static boolean contains(CharacterDoc.Node a, CharacterDoc.Node q) {
        if (a == q) return true;
        for (CharacterDoc.Node k : a.kids) if (contains(k, q)) return true;
        return false;
    }

    static void source() {
        String limb = read(UI + "LimbSections.java"), parts = read(UI + "PartsView.java"), eye = read(UI + "EyeSections.java"), motion = read(UI + "MotionSections.java"),
                cols = read(UI + "CardColumns.java"), room = read(ROOM);
        String setUp = body(limb, "static void setUp(");
        int rest = setUp.indexOf("\"Resting pose\""), flip = setUp.indexOf("\"Flip \""), guess = setUp.indexOf("avatar_guess_pins"), scroll = setUp.indexOf("MotionSections.scroll(c, nav)"),
                tryD = setUp.indexOf("avatar_try_this_drawing");
        check(rest >= 0 && flip > rest && guess > flip && scroll > guess, "item 23: Guess pins again sits beside Resting pose and Flip elbow, in their row");
        check(tryD > scroll && setUp.contains("host.tryOnly(sid, cid)"), "item 23: Try this drawing under that row, alive with only this drawing");
        check(!setUp.contains("drawingAndBody("), "item 23/25: This drawing and the body is not on Set up (the pilot's is Arrange's)");
        check(body(parts, "private void arrange(").contains("drawingAndBody("), "This drawing and the body is on Arrange");
        check(body(parts, "private void partTools(").contains("!LimbSections.applies(node)"), "a limb has no second Guess pins chip lower down");
        check(body(room, "public void tryOnly(").contains("forced.put(setId, kidId)") && body(room, "public void tryOnly(").contains("selectStage(3)"), "the room: Try this drawing = Perform with only that drawing");
        check(body(room, "public void guessFan(").contains("guessPins(setId, \"fan\")"), "the room: Guess pins again on the arm row guesses the limb's pins");
        String su = body(parts, "private void setUp(");
        check(su.contains("onThisAngle(doc, node)"), "item 22: the head card has On this angle");
        check(body(parts, "private void drawings(").contains("if (!turns) drawingStrip("), "item 22: the head has no drawings strip (the pad's dots are its drawings)");
        String add = body(eye, "static void add(");
        check(add.contains("lids(") && !add.contains("Looking") && !add.contains("Blinking"), "item 24: the eye's Set up card is Eyelids only");
        check(body(motion, "static void add(").contains("EyeSections.motion("), "item 24: Looking and Blinking are on the eye's Motion card");
        check(body(eye, "private static void lids(").contains("RoomSeg.make(c, \"The lids are\""), "item 25: The lids are is a labelled choice in the label column, not a section");
        check(cols.contains("RoomSeg.TRACK"), "item 25: one label column takes the choice rows too");
        String ar = body(parts, "private void arrange(");
        int ob = ar.lastIndexOf("avatar_in_front_or_behind"), vb = ar.indexOf("avatar_very_back"), cb = ar.indexOf("column.addView(bs)"), mk = ar.lastIndexOf("ArrangeSections.masks(");
        check(ob >= 0 && vb > ob && cb > vb && mk > cb, "item 25: Back one / Forward one / Very back / Very front sit under In front or behind, before Masks (the auditor, Note 9)");
        int what = su.indexOf("avatar_what_it_is"), tone = su.indexOf("ToneSections.add");
        check(what > tone && tone > 0, "item 25: What is this / Rename / Remove at the bottom");
    }

    /** Lane J (audit item 24's gaps): the eye card's chips once each, its badge and small pad, its Try sliders, the trash icons, the go chip. */
    static void laneJ() throws Exception {
        CharacterDoc topps = CharacterDoc.parse(read("tools/avatarlab/characters/topps.character.json"));
        List<CharacterDoc.Node> all = new ArrayList<>();
        topps.walk((n, d, p) -> {
            if (("eyeL".equals(n.role) || "eyeR".equals(n.role)) && !"art".equals(n.type) && !n.hidden) all.add(n);
        });
        Class<?> k = Class.forName("cc.joycreator.avatar.ui.AngleFeatures");
        Method one = k.getDeclaredMethod("onePerRole", List.class);
        List<?> got = (List<?>) one.invoke(null, all);
        check(all.size() > 2 && got.size() == 2, "tilt the other way: Topps draws " + all.size() + " eyes over its angles, the card lists " + got.size() + " (one per side)");
        String eye = read(UI + "EyeSections.java"), parts = read(UI + "PartsView.java"), angles = read(UI + "AngleSections.java"), pad = read(UI + "AnglePad.java"),
                limb = read(UI + "LimbSections.java"), chip = read(UI + "RoomChip.java"), room = read(ROOM), face = read("app/src/main/java/cc/joycreator/avatar/face/FacePinsSection.java"),
                faceXml = read("app/src/main/res/values/strings_avatar_face.xml"), roomXml = read("app/src/main/res/values/strings_avatar_room.xml");
        String su = body(parts, "private void setUp(");
        int bd = su.indexOf("AngleSections.badgeAndPad("), ad = su.indexOf("EyeSections.add(");
        check(bd >= 0 && ad > bd && body(angles, "static void badgeAndPad(").contains("pad.setSmall(true)"), "eye card: the angle's badge and the small turn pad lead it, before Eyelids");
        check(pad.contains("small ? 80 : 132"), "the small pad is the pilot's 80 dp");
        String lids = body(eye, "private static void lids(");
        int r = lids.indexOf("avatar_try_relaxed"), t = lids.indexOf("avatar_try_angry_sad"), c = lids.indexOf("avatar_try_cheery"), reach = lids.indexOf("\"Tilt reach\"");
        check(r > 0 && t > r && c > t && reach > c && lids.contains("host.tryLids("), "eye card: Try relaxed, angry / sad and cheery sliders sit after The lids are, before Tilt reach");
        check(body(room, "public void tryLids(").contains("testLid[1] = tilt") && room.contains("m.put(\"lidUp\", testLid[0])"), "the room: the Try sliders drive the lids on the Set up stage");
        check(lids.contains("av_ic_trash"), "Remove eyelids has the trash icon");
        check(body(limb, "static void setUp(").contains("LimbOps.remove(d, sid);\n            }), com.fadcam.R.drawable.av_ic_trash)"), "Remove on a limb has the trash icon");
        check(limb.contains("RoomChip.go(") && limb.contains("av_ic_play") && chip.contains("GO_END"), "Try this drawing is the pilot's go-gradient chip with its play icon");
        check(faceXml.contains(">Your face<") && !faceXml.contains("YOUR FACE"), "the face section is titled Your face (the pilot's case), not YOUR FACE");
        String tone = read(UI + "ToneSections.java"), round = read(UI + "RoundSections.java"), icons = read(UI + "ChipIcons.java");
        check(!limb.contains("\"Three pins\"") && !read(UI + "PartsView.java").contains("avatar_try_note"), "item 23: no notes between the drawings strip and the chips (Trying a drawing only looks..., Three pins per drawing...)");
        check(body(angles, "static void add(").contains("badge(c, set, cur, dp)") && body(angles, "static void add(").contains("avatar_move_dots_line"), "item 22: the badge above Move the dots, and its line Drag a dot to change when its drawing shows");
        check(lids.contains("avatar_lids_pair_note") && lids.indexOf("avatar_lids_pair_note") < lids.indexOf("MotionSections.scroll(c, tilt)") && lids.contains("\"eyeL\".equals(e.role) ? \"Left eye\""), "item 24: the mirrored-pair line once before the tilt chips; Left eye only for the left eye");
        check(lids.contains("av_ic_flip") && icons.contains("put(\"wand\", \"From a picture") && icons.contains("put(\"plus\", \"Add by hand\")") && read(UI + "PartsView.java").contains("R.drawable.av_ic_wand"), "item 16: flip on the tilt chips, wand on What is this? and From a picture..., plus on Add by hand");
        check(tone.contains("RoomChip.go(fromPic)") && read(UI + "PartsView.java").contains("RoomChip.go((TextView) chip(getContext().getString(R.string.avatar_what_is_this)"), "item 16: What is this? (and From a picture... before a first colour set) are go chips");
        check(body(round, "private static void own(").contains("WalkSections.tick(c, \"It turns like a round thing\""), "item 16: It turns like a round thing is a tick box, not a chip");
        check(body(face, "private void build(").contains("avatar_facepins_note_none") && roomXml.contains("avatar_facepins_note_none") && room.contains("FacePinsSection(this, this, node.id)"),
                "Face pins has the pilot's description line under it (what they do, or how many pull this part)");
    }
}
