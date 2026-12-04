import cc.joycreator.avatar.file.BodyAngles;
import org.json.JSONArray;
import org.json.JSONObject;

/** PARITY row 33: the body's own turn drawings and "Follows the head" (pilot al-cards.js bodyAngles). Pure Java. */
public class BodyAnglesTest {
    static int pass, fail;
    static void ok(boolean c, String what) { if (c) pass++; else { fail++; System.out.println("FAIL: " + what); } }

    public static void main(String[] a) throws Exception {
        JSONObject art = new JSONObject().put("id", "tor").put("name", "Body").put("type", "art").put("role", "torso").put("img", "i1").put("x", 10).put("y", 20)
                .put("breathe", 0.5).put("opacity", 0.9);
        ok(!BodyAngles.hasAngles(art), "one drawing has no angles");
        ok(BodyAngles.giveOwnAngles(art, "left", "k1"), "an art layer can be given angles");
        ok("set".equals(art.optString("type")) && art.getJSONArray("kids").length() == 1, "it becomes a set of one drawing");
        JSONObject kid = art.getJSONArray("kids").getJSONObject(0);
        ok("k1".equals(kid.optString("id")) && "i1".equals(kid.optString("img")) && kid.optInt("x") == 10 && kid.optInt("y") == 20, "the drawing moves into the set, keeping picture and place");
        ok(!art.has("img") && !art.has("x") && !art.has("y"), "the set itself holds no picture");
        ok(kid.optDouble("breathe") == 0.5 && kid.optDouble("opacity") == 0.9 && !art.has("breathe"), "breathe and opacity go with the drawing");
        ok(kid.getJSONArray("at").getDouble(0) == -0.6 && kid.getJSONArray("at").getDouble(1) == 0, "drawn facing left sits on the left of the pad");
        JSONObject pk = art.getJSONObject("pick");
        ok("turn".equals(pk.optString("by")) && "k1".equals(pk.optString("rest")) && pk.optInt("fade") == 90 && pk.optDouble("gain") == 1, "it turns through its drawings, starting at the one it has");
        ok("torso".equals(art.optString("role")) && "tor".equals(art.optString("id")), "the set keeps the part's role and id");
        ok(BodyAngles.hasAngles(art), "now it has angles");
        ok(!BodyAngles.giveOwnAngles(art, "front", "k2"), "doing it twice changes nothing");
        ok(!BodyAngles.giveOwnAngles(new JSONObject().put("type", "group"), "front", "k3"), "a folder is not given angles");
        JSONObject f = new JSONObject().put("id", "t2").put("type", "art");
        BodyAngles.giveOwnAngles(f, "front", "k4");
        ok(f.getJSONArray("kids").getJSONObject(0).getJSONArray("at").getDouble(0) == 0, "drawn facing front sits in the middle");

        ok(BodyAngles.follows(art) == 100, "follows the head fully by default");
        BodyAngles.setFollows(art, 60);
        ok(BodyAngles.follows(art) == 60 && Math.abs(pk.optDouble("gain") - 0.6) < 1e-9, "60% is stored as 0.6");
        BodyAngles.setFollows(art, 400);
        ok(BodyAngles.follows(art) == 150, "held to 150%");
        BodyAngles.setFollows(art, -5);
        ok(BodyAngles.follows(art) == 0, "held to 0%");
        ok(BodyAngles.follows(new JSONObject().put("type", "art")) == 100, "a plain drawing reads 100%");

        ok(BodyAngles.canMirrorOtherSide(art), "a left-only set can mirror to the right");
        ok(BodyAngles.mirrorOtherSide(art, new String[]{"m1"}) == 1, "one mirrored drawing made");
        JSONObject m = art.getJSONArray("kids").getJSONObject(1);
        ok("mirror".equals(m.optString("type")) && "k1".equals(m.optString("of")) && m.getJSONArray("at").getDouble(0) == 0.6 && m.optBoolean("auto"), "the mirror sits opposite and is marked auto");
        ok(!BodyAngles.canMirrorOtherSide(art), "both sides now: nothing to mirror");
        ok(BodyAngles.mirroredCount(art) == 1, "one mirrored counted");
        ok(BodyAngles.removeMirrored(art) == 1 && art.getJSONArray("kids").length() == 1, "Remove the mirrored takes it away");
        ok(!BodyAngles.canMirrorOtherSide(f), "a front-only set has no other side to mirror");
        System.out.println("BodyAnglesTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
