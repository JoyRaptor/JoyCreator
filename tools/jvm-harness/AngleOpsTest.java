import cc.joycreator.avatar.file.AngleOps;
import cc.joycreator.avatar.file.BodyAngles;
import org.json.JSONArray;
import org.json.JSONObject;

/** PARITY row 6: Set up's head angles (pilot al-cards.js turnPad, copyAngle, angleTools, mirrorChip). Pure Java. */
public class AngleOpsTest {
    static int pass, fail;
    static void ok(boolean c, String what) { if (c) pass++; else { fail++; System.out.println("FAIL: " + what); } }
    static int idn;
    static String fresh() { return "f" + (++idn); }

    static JSONObject head() throws Exception {
        JSONObject front = new JSONObject().put("id", "hf").put("name", "Front").put("type", "group").put("at", new JSONArray().put(0).put(0))
                .put("kids", new JSONArray().put(new JSONObject().put("id", "hf_face").put("type", "art").put("img", "p1"))
                        .put(new JSONObject().put("id", "hf_ear").put("type", "art").put("img", "p2").put("mask", new JSONObject().put("by", "hf_face"))));
        JSONObject left = new JSONObject().put("id", "hl").put("name", "Left").put("type", "art").put("img", "p3").put("at", new JSONArray().put(-0.6).put(0));
        JSONObject marks = new JSONObject().put("", new JSONObject().put("at", new JSONObject().put("hf", new JSONArray().put(new JSONArray().put(1).put(2))).put("hl", new JSONArray().put(new JSONArray().put(3).put(4)))));
        return new JSONObject().put("id", "head").put("type", "set").put("role", "head").put("pivot", new JSONObject().put("x", 50).put("y", 90))
                .put("pick", new JSONObject().put("by", "turn").put("rest", "hf")).put("kids", new JSONArray().put(front).put(left))
                .put("marks", marks).put("bridges", new JSONArray().put(new JSONObject().put("a", "hf").put("b", "hl")));
    }

    public static void main(String[] a) throws Exception {
        JSONObject h = head();
        ok(AngleOps.isTurnSet(h), "a set picked by turn is a turn set");
        ok(!AngleOps.isTurnSet(new JSONObject().put("type", "set").put("pick", new JSONObject().put("by", "reach"))), "a reaching set is not");
        ok(AngleOps.angles(h).size() == 2, "two angles with dots");
        ok("hl".equals(AngleOps.nearest(h, -0.4, 0.1)), "a tap near the left dot picks the left drawing");
        ok("hf".equals(AngleOps.nearest(h, 0.3, 0)), "a tap right of the middle picks the front");

        // Move the dots
        ok(AngleOps.moveDot(h, "hl", -0.712, 0.33), "a dot moves");
        double[] at = AngleOps.at(AngleOps.kid(h, "hl"));
        ok(Math.abs(at[0] + 0.7) < 1e-9 && Math.abs(at[1] - 0.35) < 1e-9, "snapped to 0.05: " + at[0] + "," + at[1]);
        ok(!AngleOps.moveDot(h, "hl", -0.7, 0.35), "moving to where it is changes nothing (no step)");
        AngleOps.moveDot(h, "hl", -5, 9);
        at = AngleOps.at(AngleOps.kid(h, "hl"));
        ok(at[0] == -1 && at[1] == 1, "held inside the pad");
        AngleOps.moveDot(h, "hl", -0.6, 0);

        // Copy this angle
        idn = 0;
        String c = AngleOps.copy(h, "hf", AngleOpsTest::fresh);
        JSONObject cp = AngleOps.kid(h, c);
        ok(cp != null && h.getJSONArray("kids").length() == 3, "the copy is a new drawing of the set");
        ok("Front copy".equals(cp.optString("name")), "named Front copy: " + cp.optString("name"));
        double[] ca = AngleOps.at(cp);
        ok(ca[0] == 0 && ca[1] == -0.5, "its dot sits on the first free spot (above): " + ca[0] + "," + ca[1]);
        String cs = cp.toString();
        ok(!cs.contains("\"hf\"") && !cs.contains("\"hf_face\"") && !cs.contains("\"hf_ear\""), "every id inside is new");
        String faceId = cp.getJSONArray("kids").getJSONObject(0).optString("id");
        ok(faceId.equals(cp.getJSONArray("kids").getJSONObject(1).getJSONObject("mask").optString("by")), "the ear's mask follows the copied face");
        ok("p1".equals(cp.getJSONArray("kids").getJSONObject(0).optString("img")), "the pictures are shared, not renamed");
        ok(cp.getJSONObject("pivot").optDouble("y") == 90 && AngleOps.kid(h, "hf").has("pivot"), "both start turning from the neck");
        ok(h.getJSONObject("marks").getJSONObject("").getJSONObject("at").has(c), "its landmarks start where the source has them");
        String c2 = AngleOps.copy(h, "hf", AngleOpsTest::fresh);
        ok("Front copy 2".equals(AngleOps.kid(h, c2).optString("name")), "a second copy is Front copy 2");
        double[] c2a = AngleOps.at(AngleOps.kid(h, c2));
        ok(c2a[0] == 0 && c2a[1] == 0.5, "and sits on the next free spot (below)");

        // Tip and Size
        AngleOps.tip(h, c, 25, null);
        ok(AngleOps.kid(h, c).optDouble("rot") == 25, "Tip the whole angle 25 degrees");
        AngleOps.tip(h, c, 200, null);
        ok(AngleOps.kid(h, c).optDouble("rot") == 60, "Tip held to 60");
        AngleOps.size(h, "hl", 130, new double[]{0, 0, 100, 200});
        ok(Math.abs(AngleOps.kid(h, "hl").optDouble("sc") - 1.3) < 1e-9, "Size 130% is 1.3");
        ok(AngleOps.kid(h, "hl").getJSONObject("pivot").optDouble("x") == 50, "a drawing with no pivot takes the neck's");
        JSONObject noNeck = new JSONObject().put("type", "set").put("pick", new JSONObject().put("by", "turn"))
                .put("kids", new JSONArray().put(new JSONObject().put("id", "q").put("at", new JSONArray().put(0).put(0))));
        AngleOps.size(noNeck, "q", 80, new double[]{0, 0, 100, 200});
        ok(noNeck.getJSONArray("kids").getJSONObject(0).getJSONObject("pivot").optDouble("y") == 100, "no neck: the middle of its box");
        String before = h.toString();
        AngleOps.size(h, "hl", 130, null);
        ok(before.equals(h.toString()), "the same size again changes nothing");

        // Mirror the other side (BodyAngles works on any turn set)
        JSONObject m = head();
        ok(BodyAngles.canMirrorOtherSide(m), "a head drawn only to the left can mirror to the right");
        ok(BodyAngles.mirrorOtherSide(m, new String[]{"m1", "m2"}) == 1, "one mirrored angle is made");
        JSONObject mk = AngleOps.kid(m, "m1");
        ok("mirror".equals(mk.optString("type")) && "hl".equals(mk.optString("of")) && AngleOps.at(mk)[0] == 0.6, "on the right, of the left drawing");
        String mc = AngleOps.copy(m, "m1", AngleOpsTest::fresh);
        ok("mirror".equals(AngleOps.kid(m, mc).optString("type")) && "hl".equals(AngleOps.kid(m, mc).optString("of")), "a copied mirror is another mirror of the same drawing");

        // Remove
        ok(AngleOps.remove(m, "hl"), "Remove the left angle");
        ok(AngleOps.kid(m, "hl") == null && AngleOps.kid(m, "m1") == null && AngleOps.kid(m, mc) == null, "its mirrors go with it");
        ok(m.getJSONArray("bridges").length() == 0, "the pairing that named it goes");
        ok(!m.getJSONObject("marks").getJSONObject("").getJSONObject("at").has("hl"), "its landmark rows go");
        ok(!AngleOps.canRemove(m), "the last angle cannot be removed");
        ok(!AngleOps.remove(m, "hf"), "and Remove does nothing");
        JSONObject r = head();
        AngleOps.remove(r, "hf");
        ok("hl".equals(r.getJSONObject("pick").optString("rest")), "removing the resting angle rests on the next");

        System.out.println("AngleOpsTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
