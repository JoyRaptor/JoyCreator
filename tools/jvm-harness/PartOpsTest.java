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

        System.out.println("PartOpsTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
