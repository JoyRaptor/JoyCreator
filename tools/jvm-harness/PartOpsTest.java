import cc.joycreator.avatar.file.CharacterFile;
import cc.joycreator.avatar.file.PartOps;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Random;

/** The Arrange and Set up edits of a part (PARITY rows 9, 18, 19, 23) on Topps's real file. Pure Java. */
public class PartOpsTest {
    static int pass, fail;

    static void ok(boolean c, String what) {
        if (c) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what);
        }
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
        JSONObject doc = CharacterFile.upgrade(new JSONObject(new String(Files.readAllBytes(new File("app/src/main/assets/avatar/topps.character.json").toPath()), StandardCharsets.UTF_8))).doc;
        JSONObject root = doc.getJSONObject("root");
        JSONObject torso = role(root, "torso"), armL = role(root, "armL"), head = role(root, "head");
        JSONObject d0 = armL.getJSONArray("kids").getJSONObject(0);
        String tid = torso.getString("id");

        // row 9: in front / behind / half and half
        ok(PartOps.FRONT.equals(PartOps.side(d0)), "starts in front");
        PartOps.setSide(d0, tid, PartOps.BEHIND);
        ok(PartOps.BEHIND.equals(PartOps.side(d0)) && tid.equals(d0.optString("zUnder")), "behind writes zUnder = the body");
        PartOps.setSide(d0, tid, PartOps.HALF);
        JSONObject sp = d0.optJSONObject("zSplit");
        ok(PartOps.HALF.equals(PartOps.side(d0)) && sp != null && !d0.has("zUnder") && sp.optDouble("at") == 0.5 && "root".equals(sp.optString("behind")) && tid.equals(sp.optString("under")), "half writes zSplit and drops zUnder");
        PartOps.setSplitAt(d0, 70);
        PartOps.setSplitEnd(d0, "tip");
        ok(Math.abs(d0.getJSONObject("zSplit").getDouble("at") - 0.7) < 1e-9 && "tip".equals(d0.getJSONObject("zSplit").getString("behind")), "change-over point and end");
        PartOps.setSplitAt(d0, 500);
        ok(d0.getJSONObject("zSplit").getDouble("at") == 0.9, "change-over is clamped to 90");
        PartOps.setSide(d0, tid, PartOps.FRONT);
        ok(PartOps.FRONT.equals(PartOps.side(d0)) && !d0.has("zSplit") && !d0.has("zUnder"), "front clears both");
        PartOps.setSide(d0, tid, PartOps.BEHIND);
        ok(tid.equals(d0.optString("zUnder")), "behind again remembers the target");
        d0.put("zUnder", "other");
        PartOps.setSide(d0, tid, PartOps.FRONT);
        PartOps.setSide(d0, tid, PartOps.BEHIND);
        ok("other".equals(d0.optString("zUnder")), "in front then behind again remembers what it passed behind");
        PartOps.setSide(d0, tid, PartOps.FRONT);
        JSONObject z = new JSONObject().put("how", "under").put("of", tid);
        ok(PartOps.setTipFront(z, true) && z.getDouble("tip") == 0.5, "the hand comes in front");
        PartOps.setTipAt(z, 25);
        ok(z.getDouble("tip") == 0.25, "comes in front from 25 percent");
        ok(PartOps.setTipFront(z, false) && !z.has("tip"), "hand back behind");
        JSONObject zf = new JSONObject().put("how", "front");
        ok(!PartOps.setTipFront(zf, true) && !zf.has("tip"), "only a part that is behind can bring its end round");

        // row 18: masks
        JSONObject pupil = role(root, "pupil");
        List<JSONObject> cand = PartOps.maskCandidates(root, head);
        ok(!cand.contains(head) && !cand.isEmpty(), "mask candidates exclude the part itself");
        JSONObject by = cand.get(0);
        PartOps.addMask(head, by.getString("id"), false);
        PartOps.addMask(head, by.getString("id"), true);
        JSONArray cl = head.getJSONArray("clips");
        ok(cl.length() == 2 && !cl.getJSONObject(0).has("cut") && cl.getJSONObject(1).getBoolean("cut"), "show-inside and hide-where");
        PartOps.setMaskDrawn(by, false);
        ok(by.optBoolean("maskOnly"), "mask invisible");
        PartOps.setMaskDrawn(by, true);
        ok(!by.has("maskOnly"), "mask drawn again");
        PartOps.removeMask(head, 0);
        PartOps.removeMask(head, 0);
        ok(!head.has("clips"), "last mask removed drops the list");
        PartOps.removeMask(head, 3);
        if (pupil != null) {
            JSONObject par = null;
            for (JSONObject c : PartOps.maskCandidates(root, pupil)) ok(c != pupil && !"mirror".equals(c.optString("type")), "no mirror or self");
        }

        // row 19: carried by
        JSONObject prop = new JSONObject().put("id", "p1").put("name", "Glove").put("type", "art");
        List<JSONObject> hosts = PartOps.carriers(root, prop);
        ok(hosts.contains(armL) && !hosts.contains(torso), "an arm can carry; the torso cannot");
        ok(!PartOps.carriers(root, armL).contains(armL), "an arm does not carry itself");
        PartOps.setCarrier(prop, armL.getString("id"));
        ok(armL.getString("id").equals(prop.getJSONObject("ride").getString("of")) && prop.getJSONObject("ride").getDouble("turn") == 1, "carried, turns fully");
        PartOps.setRide(prop, "turn", 40);
        PartOps.setRide(prop, "loose", 150);
        PartOps.setRideFront(prop, true);
        PartOps.setCarrier(prop, role(root, "armR").getString("id"));
        JSONObject rd = prop.getJSONObject("ride");
        ok(rd.getDouble("turn") == 0.4 && !rd.has("loose") && !rd.has("front"), "a new carrier keeps how much it turns, nothing else");
        PartOps.setRide(prop, "loose", 150);
        ok(prop.getJSONObject("ride").getDouble("loose") == 1.0, "loose wrist clamps");
        PartOps.setCarrier(prop, null);
        ok(!prop.has("ride"), "carried by nothing");
        ok(PartOps.carrierName(armL, "Left arm").equals("Left arm: its hand"), "carrier name");

        // row 19: looks
        JSONObject set = armL;
        JSONObject k1 = set.getJSONArray("kids").getJSONObject(1);
        k1.put("trig", "t1");
        ok(PartOps.setUsualLook(set, k1.getString("id")) && k1.getString("id").equals(set.getJSONObject("pick").getString("rest")) && !k1.has("trig"), "usual look set, its button forgotten");
        ok(!PartOps.setUsualLook(set, k1.getString("id")), "already the usual look: nothing changes");
        JSONObject art = PartOps.pictureOf(k1);
        ok(art != null && "art".equals(art.getString("type")), "a look has a picture");
        String oldImg = art.getString("img");
        double ox = art.optDouble("x"), oy = art.optDouble("y"), ow = art.optDouble("w", 0), oh = art.optDouble("h", 0);
        ok(PartOps.changePicture(doc, k1.getString("id"), 10, 20, "data:image/png;base64,AAA", new Random(1)), "change picture");
        ok(!art.getString("img").equals(oldImg) && doc.getJSONObject("pictures").getString(art.getString("img")).equals("data:image/png;base64,AAA"), "the new picture is in the file");
        ok(art.getString("id") != null && art.has("x"), "its place is kept");
        if (ow > 0) ok(Math.abs((art.optDouble("x") + 5) - (ox + ow / 2)) <= 1 && Math.abs((art.optDouble("y") + 10) - (oy + oh / 2)) <= 1, "centred on the old picture");
        ok(!PartOps.changePicture(doc, "nope", 1, 1, "x", new Random(1)), "no such look");

        // row 23: Mirror
        JSONObject folder = new JSONObject().put("id", "f").put("type", "group");
        ok(PartOps.toggleMirror(folder, new double[]{5, 6}) && folder.getBoolean("flip") && folder.getJSONObject("pivot").getDouble("x") == 5, "mirror a folder: flips about its middle");
        ok(!PartOps.toggleMirror(folder, new double[]{9, 9}) && !folder.has("flip") && folder.getJSONObject("pivot").getDouble("x") == 5, "mirror off");
        JSONObject pic = new JSONObject().put("id", "g").put("type", "art");
        PartOps.toggleMirror(pic, new double[]{1, 1});
        ok(pic.getBoolean("flip") && !pic.has("pivot"), "a picture flips about itself");


        // row 22: What is this? (say which part of the body a layer is)
        JSONObject lroot = new JSONObject().put("id", "r").put("type", "group").put("kids", new JSONArray()
                .put(new JSONObject().put("id", "tor").put("type", "art").put("role", "torso"))
                .put(new JSONObject().put("id", "x1").put("name", "Layer 7").put("type", "art").put("hidden", true))
                .put(new JSONObject().put("id", "x2").put("name", "Layer 8").put("type", "art").put("role", "nose"))
                .put(new JSONObject().put("id", "x3").put("name", "Layer 9").put("type", "art"))
                .put(new JSONObject().put("id", "x4").put("name", "Layer 10").put("type", "art"))
                .put(new JSONObject().put("id", "x5").put("name", "Layer 11").put("type", "art")));
        ok("fan".equals(PartOps.setRole(lroot, "x1", "armR")), "an arm wants its drawings pinned (fan)");
        JSONObject arm = role(lroot, "armR");
        ok(arm != null && "set".equals(arm.optString("type")) && "armR".equals(arm.optString("role")) && "Right arm".equals(arm.optString("name")), "the layer is wrapped in a set called Right arm");
        ok("reach".equals(arm.getJSONObject("pick").optString("by")) && "R".equals(arm.getJSONObject("pick").optString("hand")), "it reaches with the right hand");
        ok("tor".equals(arm.optString("attach")) && arm.getJSONArray("kids").length() == 1, "attached to the torso, one drawing");
        JSONObject inner = arm.getJSONArray("kids").getJSONObject(0);
        ok("x1".equals(inner.optString("id")), "the drawing keeps its own id");
        ok(!inner.has("role") && !inner.has("hidden"), "the drawing itself carries no role and is shown");
        ok(arm.getJSONArray("links").length() == 1, "it breathes a little");
        ok("fan".equals(PartOps.setRole(lroot, "x3", "legL")) && "FL".equals(role(lroot, "legL").getJSONObject("pick").optString("hand")), "a left leg reaches with FL");
        ok("swing:bendy".equals(PartOps.setRole(lroot, "x4", "tail")) && "tor".equals(PartOps.find(lroot, "x4").optString("attach")), "a tail swings, hung on the torso");
        ok("mouth".equals(PartOps.setRole(lroot, "x5", "mouth")) && PartOps.find(lroot, "x5").optDouble("depth") == 0.8, "a mouth is guessed and sits in front");
        ok(PartOps.setRole(lroot, "x2", "prop") == null && !PartOps.find(lroot, "x2").has("role"), "Something else clears the role");
        ok(PartOps.setRole(lroot, "nope", "head") == null, "no such layer: nothing happens");
        ok(PartOps.setRole(lroot, "tor", "head") == null && "head".equals(PartOps.find(lroot, "tor").optString("role")) && PartOps.find(lroot, "tor").optJSONArray("links").length() == 4, "a head gets its sway links");

        // row 21: round shape per layer
        JSONObject rroot = new JSONObject().put("id", "r").put("type", "group").put("kids", new JSONArray()
                .put(new JSONObject().put("id", "hd").put("type", "group").put("ball", new JSONObject().put("on", true).put("yaw", 55)).put("kids", new JSONArray()
                        .put(new JSONObject().put("id", "nz").put("type", "art"))
                        .put(new JSONObject().put("id", "in").put("type", "group").put("kids", new JSONArray().put(new JSONObject().put("id", "deep").put("type", "art"))))))
                .put(new JSONObject().put("id", "off").put("type", "group").put("ball", new JSONObject().put("on", false)).put("kids", new JSONArray()
                        .put(new JSONObject().put("id", "lone").put("type", "art"))))
                .put(new JSONObject().put("id", "plain").put("type", "art")));
        ok(PartOps.roundHeadOf(rroot, "nz") != null && "hd".equals(PartOps.roundHeadOf(rroot, "nz").optString("id")), "a part inside a round head finds it");
        ok(PartOps.roundHeadOf(rroot, "deep") != null && "hd".equals(PartOps.roundHeadOf(rroot, "deep").optString("id")), "a nested part finds the round head above");
        ok(PartOps.roundHeadOf(rroot, "lone") == null, "a switched-off ball does not count");
        ok(PartOps.roundHeadOf(rroot, "plain") == null && PartOps.roundHeadOf(rroot, "hd") == null, "nothing round above: none");
        JSONObject nz = PartOps.find(rroot, "nz");
        ok("".equals(PartOps.wrap(nz)), "starts stays put");
        PartOps.setWrap(nz, "out");
        ok("out".equals(PartOps.wrap(nz)) && "out".equals(nz.optString("wrap")), "sticks out writes wrap out");
        PartOps.setFlat(nz, true);
        ok(nz.optBoolean("flat"), "lies flat is stored for a part that sticks out");
        PartOps.setWrap(nz, "on");
        ok(!nz.has("flat") && "on".equals(nz.optString("wrap")), "painted on drops lies flat (it only means something when sticking out)");
        PartOps.setLift(nz, 30);
        ok(Math.abs(nz.optDouble("lift") - 0.3) < 1e-9, "stands off 30% is stored as 0.3");
        PartOps.setLift(nz, 999);
        ok(nz.optDouble("lift") == 0.5, "stands off is clamped to 50%");
        PartOps.setLift(nz, 0);
        ok(!nz.has("lift"), "flat on it clears lift");
        PartOps.setKeep(nz, 85);
        ok(Math.abs(nz.optDouble("keep") - 0.85) < 1e-9, "keeps its shape 85%");
        PartOps.setBack(nz, true);
        ok(nz.optBoolean("back"), "on the back");
        PartOps.setBack(nz, false);
        ok(!nz.has("back"), "not on the back clears the key");
        PartOps.setWrap(nz, "out");
        ok(!nz.has("keep"), "sticking out drops keeps-its-shape (painted-on only)");
        PartOps.setLift(nz, 20);
        PartOps.setBack(nz, true);
        PartOps.setWrap(nz, "");
        ok(!nz.has("wrap") && !nz.has("lift") && !nz.has("back") && !nz.has("flat") && !nz.has("keep"), "stays put clears every round-shape key");
        PartOps.setFlat(nz, true);
        ok(!nz.has("flat"), "lies flat does nothing on a part that is not sticking out");
        PartOps.setLift(nz, 20);
        ok(!nz.has("lift"), "lift does nothing on a part that stays put");

        System.out.println("PartOpsTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
