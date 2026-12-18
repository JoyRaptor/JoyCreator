import cc.joycreator.avatar.file.CharacterDoc;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.*;
import java.util.*;

/**
 * Avatar parity item 21 (lane D3, 12-06): the whole character's Set up card, as the pilot's bodyCard. The body zone is the torso
 * (on Topps the map's Body zone picked the "Body" group of legs, torso and tail, so the stage showed limb pins); with nothing in
 * hand the picture shows Chest (with its ring), Size, Hips and Ground, each writing what the pilot's pin writes (the chest ring
 * its middle and radius, not just x and y); the card has Your face, Which way it faces, Limbs and Its own turn drawings.
 * Behaviour through reflection (a missing class is a FAIL), wiring from the source.
 */
public class CharacterCardTest {
    static int fails = 0;
    static final String UI = "app/src/main/java/cc/joycreator/avatar/ui/";
    static final String ROOM = "app/src/main/java/cc/joycreator/avatar/AvatarRoomActivity.java";
    static final String STRINGS = "app/src/main/res/values/strings_avatar_room.xml";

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
            pins();
        } catch (Throwable t) {
            check(false, "body pins: " + t);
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

    static void pins() throws Exception {
        CharacterDoc topps = CharacterDoc.parse(read("tools/avatarlab/characters/topps.character.json"));
        Class<?> k = Class.forName("cc.joycreator.avatar.ui.BodyPins");
        Method torso = k.getDeclaredMethod("torso", CharacterDoc.class);
        CharacterDoc.Node t = (CharacterDoc.Node) torso.invoke(null, topps);
        check(t != null && "torso".equals(t.role), "the body zone is the torso (Layer 13), not the Body group of legs and tail: " + (t == null ? null : t.role + " " + t.name));
        Method of = k.getDeclaredMethod("of", CharacterDoc.class, String.class);
        List<?> list = (List<?>) of.invoke(null, topps, null);
        Map<String, Object> by = new LinkedHashMap<>();
        for (Object p : list) by.put((String) get(p, "key"), p);
        check(by.keySet().equals(new LinkedHashSet<>(Arrays.asList("ground", "chest", "size", "hips"))), "the whole character's pins are Ground, Chest, Size, Hips: " + by.keySet());
        Object chest = by.get("chest"), size = by.get("size"), hips = by.get("hips"), ground = by.get("ground");
        if (chest == null || size == null || hips == null || ground == null) return;
        // TOPPS-1: the owner's repaired Topps (12-18) breathes about (244.75, 321.25)
        check(Math.abs((double) get(chest, "x") - 244.745) < 0.01 && Math.abs((double) get(chest, "y") - 321.253) < 0.01 && (double) get(chest, "ring") == 90, "Chest sits on the breathe centre with its ring (r 90)");
        check(Math.abs((double) get(size, "x") - (244.745 + 90)) < 0.01, "Size sits on the ring's edge");
        check((double) get(hips, "y") > 416 && (double) get(hips, "y") < 416.1, "Hips is the torso's pivot");
        check((double) get(ground, "x") == 257 && (double) get(ground, "y") == 483, "Ground is the walk's ground line on the middle line (257, 483)");
        check(!"Chest".equals(get(chest, "label")) ? false : "Size".equals(get(size, "label")) && "Hips".equals(get(hips, "label")) && "Ground".equals(get(ground, "label")), "the pins say the pilot's words");
        Method move = k.getDeclaredMethod("move", CharacterDoc.class, String.class, String.class, double.class, double.class);
        String tid = (String) get(chest, "nodeId");
        move.invoke(null, topps, tid, get(chest, "path"), 250.0, 300.0);
        org.json.JSONObject b = topps.find(tid).json.getJSONObject("breathe");
        check(b.getDouble("cx") == 250 && b.getDouble("cy") == 300 && b.getDouble("r") == 90, "dragging Chest moves the ring's middle (cx, cy), keeps its size");
        move.invoke(null, topps, tid, get(size, "path"), 250.0 + 30, 300.0 + 40);
        check(Math.abs(b.getDouble("r") - 50) < 1e-9 && !b.has("x"), "dragging Size sets the ring's radius (50), writes no x, y");
        move.invoke(null, topps, tid, get(size, "path"), 251.0, 300.0);
        check(b.getDouble("r") == 8, "the ring never shrinks under 8");
        move.invoke(null, topps, get(ground, "nodeId"), get(ground, "path"), 10.0, 470.6);
        check(topps.json.getJSONObject("settings").getJSONObject("walk").getLong("groundY") == 471, "dragging Ground sets the walk's groundY in whole pixels");
        boolean other = (boolean) move.invoke(null, topps, tid, "pivot", 1.0, 2.0);
        check(!other, "Hips (pivot) is written as any pin's x, y by the room");
    }

    static void source() {
        String head = read(UI + "MapHeader.java"), pins = read(UI + "PinsLayer.java"), room = read(ROOM), parts = read(UI + "PartsView.java"),
                stage = read(UI + "StageView.java"), str = read(STRINGS);
        String show = body(head, "public void show(CharacterDoc doc");
        check(show.contains("BodyPins.torso(doc)"), "the map's Body zone resolves to the torso (BodyPins.torso)");
        check(show.contains("\"body\".equals(z)") && show.contains("host.choose(null)"), "a tap on the Body zone opens the whole character's card (nothing in hand), as the pilot's");
        check(show.contains("zoneInHand = \"body\""), "with nothing in hand the map lights the Body zone");
        check(body(pins, "public List<StageView.Dot> dots()").contains("return whole(") && body(pins, "private List<StageView.Dot> whole(").contains("BodyPins.of("), "nothing in hand: the stage draws the body pins");
        String rp = body(room, "private void refreshPins()");
        check(rp.contains("inHand == null") && rp.contains("stageIndex == 0"), "the room puts the pins on the stage with nothing in hand on Set up");
        check(body(room, "public void movePin(String nodeId").contains("BodyPins.move("), "a body pin writes its own fields (ring middle, radius, ground line)");
        check(stage.contains("public float ring;") && body(stage, "private void drawDots(").contains("DashPathEffect"), "the Chest pin's ring is drawn dashed, as the pilot's");
        String sc = body(parts, "private void showCard(");
        check(sc.contains("wholeCard(doc)"), "with nothing in hand Set up shows the whole character's card, not one line");
        String wc = body(parts, "private void wholeCard(");
        check(wc.contains("facePinsSection("), "card: Your face");
        check(wc.contains("avatar_which_way") && wc.contains("avatar_drawn_facing") && wc.contains("avatar_see_flipped"), "card: Which way it faces (Drawn facing Left / Front / Right, See it flipped)");
        check(wc.contains("avatar_limbs") && wc.contains("picture("), "card: Limbs, each with its picture");
        check(wc.contains("bodyAngles("), "card: Its own turn drawings");
        check(wc.contains("avatar_map_ground"), "card: Ground and walking");
        for (String s : new String[]{"avatar_which_way", "avatar_drawn_facing", "avatar_see_flipped", "avatar_limbs", "avatar_facing_left", "avatar_facing_front", "avatar_facing_right"})
            check(str.contains("name=\"" + s + "\""), "string " + s);
        check(body(head, "static String shortName(").contains("toLowerCase()"), "a section title stored in capitals (YOUR FACE) is a shortcut in sentence case");
        String ro = body(head, "public void railOnly(boolean on)");
        check(ro.contains("jumpsWanted") && !head.contains("jumpsBefore"), "leaving Perform shows the card's latest shortcuts (opening on Perform then Set up hid Your face / Which way it faces / Limbs)");
        check(room.contains("seeFlipped") && body(room, "private void frame(double dt)").contains("seeFlipped"), "See it flipped turns the still picture round while building (no undo step)");
    }
}
