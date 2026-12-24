import cc.joycreator.avatar.file.CharacterFile;
import cc.joycreator.avatar.file.LimbOps;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** The limb card's edits (PARITY rows 7, 8, 10, 11, 12, 26) on Topps's real arms and legs. Pure Java. */
public class LimbOpsTest {
    static int pass, fail;

    static void ok(boolean c, String what) {
        if (c) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what);
        }
    }

    static JSONObject load() throws Exception {
        return CharacterFile.upgrade(new JSONObject(new String(Files.readAllBytes(new File("app/src/main/assets/avatar/topps.character.json").toPath()), StandardCharsets.UTF_8))).doc;
    }

    static void ids(JSONObject n, List<String> out) {
        out.add(n.optString("id"));
        JSONArray k = n.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) ids(k.optJSONObject(i), out);
    }

    static JSONObject role(JSONObject n, String r) {
        if (r.equals(n.optString("role"))) return n;
        JSONArray k = n.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) {
            JSONObject f = role(k.optJSONObject(i), r);
            if (f != null) return f;
        }
        return null;
    }

    public static void main(String[] a) throws Exception {
        JSONObject doc = load(), root = doc.getJSONObject("root");
        JSONObject armL = role(root, "armL"), armR = role(root, "armR"), legL = role(root, "legL");
        ok(LimbOps.isLimb(armL) && LimbOps.isLimb(legL) && !LimbOps.isLimb(root), "isLimb");
        ok(!LimbOps.isLeg(armL) && LimbOps.isLeg(legL), "isLeg");
        ok(LimbOps.pinNames(legL)[1].equals("Knee") && LimbOps.pinNames(armL)[2].equals("Hand"), "pin names");
        ok(LimbOps.pinName(legL, "limb.c").equals("Foot") && LimbOps.pinName(armL, "limb.b").equals("Elbow") && LimbOps.pinName(armL, "pivot").equals("Turns about")
                && LimbOps.pinName(armL, "pick.restAt").equals("Rests here") && LimbOps.pinName(legL, "limb.foot.toe").equals("Toe"), "named pins");
        // row 26: the head turns about the Neck, the torso about the Hips, the tail about its base
        JSONObject head = role(root, "head"), torso = role(root, "torso"), tail = role(root, "tail");
        ok(head != null && torso != null && tail != null, "head, torso, tail found");
        ok("Neck".equals(LimbOps.pinName(head, "pivot")), "head pivot is the Neck");
        ok("Hips".equals(LimbOps.pinName(torso, "pivot")), "torso pivot is the Hips");
        ok("Tail base".equals(LimbOps.pinName(tail, "pivot")), "tail pivot is the Tail base");
        ok("Turns about".equals(LimbOps.pinName(new JSONObject(), "pivot")), "other parts keep Turns about");
        ok(LimbOps.drawings(armL).size() == 8, "eight drawings of the arm");

        // row 7: resting pose and flip
        JSONObject k3 = LimbOps.drawings(armL).get(3);
        LimbOps.setResting(armL, k3.getString("id"));
        ok(LimbOps.resting(armL) == k3, "resting pose");
        boolean before = k3.getJSONObject("limb").optBoolean("flip", false);
        LimbOps.flip(k3);
        ok(k3.getJSONObject("limb").optBoolean("flip") == !before, "flip elbow");
        LimbOps.flip(k3);
        ok(k3.getJSONObject("limb").optBoolean("flip", false) == before, "flip back");

        // row 10: hose, stretch, wobble, bend, fade, rest-at
        ok(!LimbOps.isHose(armL), "joint to begin with");
        LimbOps.setHose(armL, true);
        ok(LimbOps.isHose(armL), "hose");
        for (JSONObject k : LimbOps.drawings(armL)) ok(k.getJSONObject("limb").optDouble("stretch") >= 0.5, "hose gets room to stretch");
        LimbOps.setAll(armL, "wave", 7);
        ok(LimbOps.drawings(armL).get(5).getJSONObject("limb").optDouble("wave") == 7, "wobble on every drawing");
        LimbOps.setAll(armL, "thick", 1.5);
        ok(LimbOps.drawings(armL).get(0).getJSONObject("limb").optDouble("thick") == 1.5, "thickness");
        LimbOps.setHose(armL, false);
        ok(!LimbOps.isHose(armL) && !LimbOps.drawings(armL).get(0).getJSONObject("limb").has("style"), "back to a joint");
        LimbOps.setBend(armL, false);
        ok(!LimbOps.drawings(armL).get(2).getJSONObject("limb").optBoolean("bend", true), "bend to reach off");
        LimbOps.setFade(armL, 200);
        ok(armL.getJSONObject("pick").optInt("fade") == 200, "cross-fade");
        LimbOps.setRestAt(armL, true);
        JSONObject ra = armL.getJSONObject("pick").getJSONObject("restAt");
        ok(Math.abs(ra.optDouble("x") - LimbOps.resting(armL).getJSONObject("limb").getJSONObject("c").optDouble("x")) < 1e-9, "hand rests at the resting hand");
        LimbOps.setRestAt(armL, false);
        ok(!armL.getJSONObject("pick").has("restAt"), "rest-at forgotten");
        LimbOps.setLoop(armL, 12);
        ok(armL.getJSONObject("pick").optInt("loop") == 12, "loop on");
        LimbOps.setLoop(armL, 0);
        ok(!armL.getJSONObject("pick").has("loop"), "loop off");

        // row 11: arms can become feet, this leg walks, step timing
        ok(LimbOps.walksOn(legL) && LimbOps.walksOn(armL), "Topps arms already may walk");
        List<JSONObject> pair = new ArrayList<>();
        pair.add(armL);
        pair.add(armR);
        LimbOps.setArmsWalk(pair, false);
        ok(!LimbOps.walksOn(armL) && !LimbOps.walksOn(armR), "arms cannot become feet");
        LimbOps.setArmsWalk(pair, true);
        ok(LimbOps.walksOn(armL) && armL.getJSONObject("pick").getJSONObject("walk").optBoolean("lift"), "arms can become feet");
        ok(LimbOps.phase(legL) == 0 && LimbOps.phase(role(root, "legR")) == 0.5 && LimbOps.phase(armL) == 0.25, "default step timings");
        LimbOps.setPhase(legL, 0.35);
        ok(LimbOps.phase(legL) == 0.35, "step timing");
        LimbOps.setLegWalks(legL, false);
        ok(!LimbOps.walksOn(legL), "this leg does not walk");
        LimbOps.setLegWalks(legL, true);

        // row 8: copy, move, remove, rider
        List<String> idsBefore = new ArrayList<>();
        ids(root, idsBefore);
        String copyId = LimbOps.copy(doc, legL.getString("id"), new Random(1));
        JSONObject copy = LimbOps.find(root, copyId);
        List<String> idsAfter = new ArrayList<>();
        ids(root, idsAfter);
        ok(copy != null && idsAfter.size() == idsBefore.size() + 1 + LimbOps.drawings(legL).size(), "copy adds the set and its drawings");
        ok(new HashSet<>(idsAfter).size() == idsAfter.size(), "copy gets new ids, none twice");
        ok(!copy.has("role") && copy.getJSONObject("pick").getString("hand").equals("F2"), "copy is on its own hand key");
        ok(copy.getJSONObject("pick").getString("rest").equals(LimbOps.drawings(copy).get(0).getString("id")), "copy's resting pose points at its own drawing");
        ok(Math.abs(copy.getJSONObject("pick").getJSONObject("walk").optDouble("phase") - 0.6) < 1e-9, "copy steps a quarter on (0.35 + 0.25)");
        double ox = LimbOps.drawings(legL).get(0).getJSONObject("limb").getJSONObject("a").optDouble("x"), nx = LimbOps.drawings(copy).get(0).getJSONObject("limb").getJSONObject("a").optDouble("x");
        ok(Math.abs(nx - ox - 30) < 1e-9, "copy slid 30 px with its pins");
        ok(LimbOps.walksOn(copy), "copy walks");
        String again = LimbOps.copy(doc, legL.getString("id"), new Random(2));
        ok(LimbOps.find(root, again).getJSONObject("pick").getString("hand").equals("F3"), "copy again is F3");
        ok(LimbOps.find(root, again).getString("name").endsWith(" copy 2"), "copy name");
        LimbOps.shift(copy, 5, -5);
        ok(Math.abs(LimbOps.drawings(copy).get(0).getJSONObject("limb").getJSONObject("a").optDouble("x") - nx - 5) < 1e-9, "move the whole leg");
        ok(!LimbOps.remove(doc, legL.getString("id")), "the body's own leg cannot be removed");
        ok(LimbOps.remove(doc, copyId) && LimbOps.find(root, copyId) == null, "a copy can be removed");

        String rid = LimbOps.addRider(doc, armR.getString("id"), "Sword", 20, 40, "data:image/png;base64,AA==", new Random(3));
        JSONObject rider = LimbOps.find(root, rid);
        ok(rider != null && rider.getJSONObject("ride").getString("of").equals(armR.getString("id")) && rider.getString("role").equals("prop"), "rider carried by the arm");
        ok(LimbOps.riders(root, armR).size() == 1 && LimbOps.riders(root, armL).isEmpty(), "riders listed per limb");
        ok(doc.getJSONObject("pictures").has(rider.getString("img")), "rider's picture is in the file");
        LimbOps.remove(doc, again);
        ok(LimbOps.find(root, again) == null, "second copy removed");
        // an arm copy with a rider removed: the rider goes too
        String arm2 = LimbOps.copy(doc, armR.getString("id"), new Random(4));
        String r2 = LimbOps.addRider(doc, arm2, "Cup", 10, 10, "data:image/png;base64,AA==", new Random(5));
        ok(LimbOps.remove(doc, arm2) && LimbOps.find(root, r2) == null, "rider leaves with its limb");

        // one shoulder for all
        JSONObject k0 = LimbOps.drawings(armR).get(0), k4 = LimbOps.drawings(armR).get(4);
        double sx0 = k0.getJSONObject("limb").getJSONObject("a").optDouble("x"), sx4 = k4.getJSONObject("limb").getJSONObject("a").optDouble("x");
        ok(LimbOps.moveShoulderAll(armR, k0.getString("id"), sx0 + 9, k0.getJSONObject("limb").getJSONObject("a").optDouble("y")) == 8, "shoulder moves on every drawing");
        ok(Math.abs(k4.getJSONObject("limb").getJSONObject("a").optDouble("x") - sx4 - 9) < 1e-9 && Math.abs(k0.getJSONObject("limb").getJSONObject("a").optDouble("x") - sx0 - 9) < 1e-9, "by the same amount");

        // a leg gets a foot bar
        JSONObject lg = LimbOps.drawings(role(root, "legR")).get(0);
        LimbOps.setFootBar(role(root, "legR"), false);
        ok(!lg.getJSONObject("limb").has("foot"), "foot bar off");
        LimbOps.setFootBar(role(root, "legR"), true);
        ok(lg.getJSONObject("limb").getJSONObject("foot").has("heel") && lg.getJSONObject("limb").getJSONObject("foot").has("toe"), "foot bar on");

        // NAME-2b: a pin's own name stands in for the body's word everywhere; taken away, the word is back
        JSONObject leg = role(root, "legR");
        String asWas = leg.toString();
        cc.joycreator.avatar.file.PinName.setLimb(leg, 1, " Bendy bit ");
        ok(LimbOps.pinName(leg, "limb.b").equals("Bendy bit") && LimbOps.pinName(leg, "limb.a").equals("Hip") && LimbOps.pinName(leg, "limb.c").equals("Foot"), "one pin named, the others keep the body's words");
        cc.joycreator.avatar.file.PinName.setLimb(leg, 2, "Hoof");
        ok(LimbOps.pinNames(leg)[1].equals("Bendy bit") && LimbOps.pinNames(leg)[2].equals("Hoof"), "a second name keeps the first");
        cc.joycreator.avatar.file.PinName.setLimb(leg, 1, "Knee");
        cc.joycreator.avatar.file.PinName.setLimb(leg, 2, "");
        ok(LimbOps.pinNames(leg)[1].equals("Knee") && LimbOps.pinNames(leg)[2].equals("Foot") && leg.toString().equals(asWas), "names taken away leave the file as it was");
        JSONObject art = new JSONObject("{mesh:{pins:[{id:p1,name:'Pin 1'},{id:p2,name:Top},{id:p3,name:'Left ear'}]}}");
        org.json.JSONArray pp = art.getJSONObject("mesh").getJSONArray("pins");
        ok(cc.joycreator.avatar.file.PinName.of(pp.getJSONObject(0), 0).equals("1") && cc.joycreator.avatar.file.PinName.of(pp.getJSONObject(1), 1).equals("2")
                && cc.joycreator.avatar.file.PinName.of(pp.getJSONObject(2), 2).equals("Left ear"), "made-up names show the number, a given one shows itself");
        cc.joycreator.avatar.file.PinName.set(art, "p2", "Top");
        ok(cc.joycreator.avatar.file.PinName.of(pp.getJSONObject(1), 1).equals("Top"), "a name somebody typed shows, even Top");
        cc.joycreator.avatar.file.PinName.set(art, "p2", " ");
        ok(cc.joycreator.avatar.file.PinName.of(pp.getJSONObject(1), 1).equals("2"), "taken away, the number is back");

        System.out.println("LimbOpsTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
