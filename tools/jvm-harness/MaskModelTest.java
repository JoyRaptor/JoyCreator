import cc.joycreator.avatar.face.MaskModel;
import cc.joycreator.avatar.face.MaskPoses;
import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;

/**
 * FACE-2 on the phone: making the face mask (MaskModel, MaskPoses). Checks first, then a dump of the same edits for
 * mask_parity.mjs, which replays them through the pilot's al-mask.js / al-mask-poses.js and compares the whole head.
 * Usage: bash tools/jvm-harness/run-avatar-mask.sh
 */
public class MaskModelTest {
    static int fails, passes;

    static void check(boolean ok, String what) {
        if (ok) passes++; else fails++;
        System.out.println((ok ? "PASS  " : "FAIL  ") + what);
    }

    static final Map<String, double[]> SIZES = new HashMap<>();
    static final MaskModel.Sizes SZ = img -> SIZES.get(img);

    static JSONObject art(String id, String name, String img, double x, double y, double w, double h) throws Exception {
        SIZES.put(img, new double[]{w, h});
        return new JSONObject().put("type", "art").put("id", id).put("name", name).put("img", img).put("x", x).put("y", y);
    }

    /** One drawing of the head: a face 200 wide, its parts named so Snap to parts finds them; {@code dx} slides the features
     *  as a turn would, {@code oneEye} hides the far eye (a profile). */
    static JSONObject angle(String id, String name, double atX, double dx, boolean oneEye, String tag) throws Exception {
        return angle(id, name, atX, 0, dx, oneEye, tag, 0);
    }

    /** {@code up}: how far the head looks up (0..1): what sticks out further (the nose) rises more, as a tilt back draws it. */
    static JSONObject angle(String id, String name, double atX, double atY, double dx, boolean oneEye, String tag, double up) throws Exception {
        JSONArray k = new JSONArray();
        k.put(art(id + "h", "Head", "img-" + tag + "-head", 0, 0, 200, 240));
        if (!oneEye || dx > 0) k.put(art(id + "el", "Left Eye", "img-" + tag + "-el", 120 + dx, 80 - 15 * up, 24, 16));
        if (!oneEye || dx < 0) k.put(art(id + "er", "Right Eye", "img-" + tag + "-er", 56 + dx, 80 - 15 * up, 24, 16));
        k.put(art(id + "bl", "Left Brow", "img-" + tag + "-bl", 112 + dx, 58 - 10 * up, 40, 10));
        k.put(art(id + "br", "Right Brow", "img-" + tag + "-br", 48 + dx, 58 - 10 * up, 40, 10));
        k.put(art(id + "n", "Nose", "img-" + tag + "-n", 88 + dx * 1.4, 110 - 27 * up, 24, 30));
        JSONObject mouth = new JSONObject().put("type", "set").put("id", id + "m").put("name", "Mouth").put("pick", new JSONObject().put("by", "viseme"));
        mouth.put("kids", new JSONArray().put(art(id + "mc", "closed", "img-" + tag + "-mc", 70 + dx * 1.2, 160 - 14 * up, 60, 14))
                .put(art(id + "mo", "open", "img-" + tag + "-mo", 70 + dx * 1.2, 154 - 14 * up, 60, 30)));
        k.put(mouth);
        return new JSONObject().put("type", "group").put("id", id).put("name", name).put("at", new JSONArray().put(atX).put(atY)).put("kids", k);
    }

    static JSONObject head() throws Exception {
        JSONArray kids = new JSONArray()
                .put(angle("aF", "Frontal", 0, 0, false, "f"))
                .put(angle("aQ", "Left Quarter", -0.5, -22, false, "q"))
                .put(angle("aP", "Left Profile", -1, -60, true, "p"))
                .put(angle("aU", "Looking up", 0, -0.8, 0, false, "u", 1));
        return new JSONObject().put("type", "set").put("id", "head").put("role", "head").put("name", "Head")
                .put("pick", new JSONObject().put("by", "turn")).put("kids", kids);
    }

    static int idx(JSONObject set, String key) {
        JSONArray p = set.optJSONObject("marks").optJSONObject("").optJSONArray("pts");
        for (int i = 0; i < p.length(); i++) if (key.equals(p.optJSONObject(i).optString("key"))) return i;
        return -1;
    }

    static JSONArray place(JSONObject set, String a, int i) {
        return set.optJSONObject("marks").optJSONObject("").optJSONObject("at").optJSONArray(a).optJSONArray(i);
    }

    public static void main(String[] args) throws Exception {
        // ── checks ──
        JSONObject set = head();
        int first = MaskModel.create(set, SZ);
        JSONArray pts = set.optJSONObject("marks").optJSONObject("").optJSONArray("pts");
        check(first == 0 && pts.length() == 20 && MaskModel.has(set), "mask: putting it on gives the head the 20 template points");
        check(set.optJSONObject("face").optJSONObject("fit").length() == 4, "mask: every drawing gets its fitted turn and size (face.fit, what the phone reads live)");
        MaskModel.Solution s0 = MaskModel.solve(set, SZ);
        double yF = s0.angles.get("aF").turn[0], yQ = s0.angles.get("aQ").turn[0];
        check(Math.abs(yF) <= 12, "mask: the frontal drawing reads about face on from its named parts (" + yF + ")");
        check(yQ < yF - 5, "mask: the quarter reads turned toward Left Profile, past the frontal (" + yQ + ")");
        double pU = s0.angles.get("aU").turn[1];
        check(pU > 10, "mask: the drawing looking up reads looking up (" + pU + ")");
        JSONArray eyeF = place(set, "aF", idx(set, "eyeL"));
        check(Math.abs(eyeF.optDouble(0) - 132) < 0.11 && Math.abs(eyeF.optDouble(1) - 88) < 0.11, "mask: the left eye sits on the slice named Left Eye");

        int eL = idx(set, "eyeL");
        MaskModel.place(set, "aF", eL, 140, 90, SZ);
        JSONArray mine = place(set, "aF", eL);
        check(mine.optDouble(0) == 140 && mine.optDouble(1) == 90 && MaskModel.isMine(set, "aF", eL), "mask: a point placed by hand stays exactly there");
        MaskModel.place(set, "aF", idx(set, "snout"), 104, 130, SZ);
        mine = place(set, "aF", eL);
        check(mine.optDouble(0) == 140 && mine.optDouble(1) == 90, "mask: placing another point never moves one you placed");
        MaskModel.follow(set, "aF", eL, SZ);
        check(!MaskModel.isMine(set, "aF", eL) && Math.abs(place(set, "aF", eL).optDouble(0) - 132) < 0.11, "mask: Follow the mask puts it back on the guess");

        int mR = idx(set, "mouthR");
        MaskModel.hide(set, "aP", mR, "behind", SZ);
        check("behind".equals(place(set, "aP", mR).optString(2)), "mask: Hidden on one drawing is kept there");
        MaskModel.hide(set, "aP", mR, null, SZ);

        int before = pts.length();
        int horn = MaskModel.addPoint(set, "aF", 100, 10, "Horn tip", SZ);
        check(horn == before && pts.length() == before + 1 && place(set, "aF", horn).optDouble(1) == 10
                && place(set, "aQ", horn) != null && !"off".equals(place(set, "aQ", horn).optString(2, "")), "mask: a point of your own is placed and carried to the other drawings");
        MaskModel.place(set, "aQ", idx(set, "chin"), 80, 225, SZ);
        int horn2 = MaskModel.addPoint(set, "aF", 130, 12, "Second horn", SZ);
        MaskModel.removePoint(set, horn, SZ);
        check(pts.length() == before + 1 && MaskModel.isMine(set, "aQ", idx(set, "chin")) && MaskModel.isMine(set, "aF", horn2 - 1)
                && "Second horn".equals(pts.optJSONObject(horn2 - 1).optString("name")), "mask: removing your point keeps the others' places (those after it numbered again)");
        MaskModel.removePoint(set, horn2 - 1, SZ);

        MaskModel.setTurn(set, "aQ", new double[]{-40.4, 3.6}, SZ);
        check(set.optJSONObject("face").optJSONObject("fit").optJSONArray("aQ").optDouble(0) == -40, "mask: Adjust sets a drawing's real turn");

        MaskPoses.ensure(set);
        String n = String.valueOf(idx(set, "mouthL") + 1);
        MaskPoses.move(set, "smile", "aF", n, 6, -8);
        JSONObject posed = set.optJSONObject("face").optJSONObject("posed").optJSONObject("smile");
        check(posed.optJSONObject("aF").optJSONArray(n).optDouble(0) == 6, "poses: your pose on one drawing is kept there");
        check(posed.optJSONObject("aQ") != null && posed.optJSONObject("aQ").optJSONArray(n) != null
                && Math.abs(posed.optJSONObject("aQ").optJSONArray(n).optDouble(0)) < 6.01, "poses: carried to the turned drawings by their real turns");
        MaskPoses.swapSet(set, "smile", "aF", "aFm", "aFmo");
        JSONObject sw = set.optJSONObject("face").optJSONObject("swapped").optJSONObject("smile");
        check("aFmo".equals(sw.optString("aFm")) && "aQmo".equals(sw.optString("aQm")), "poses: a swap carries to the other drawings' part of the same name");

        MaskModel.remove(set);
        check(!MaskModel.has(set) && !set.has("face"), "mask: taking it off removes its points and its data");
        check("about 25° toward Left Profile".equals(MaskModel.turnWords(new double[]{-25, 2}, true)) && "face on".equals(MaskModel.turnWords(new double[]{3, 0}, false)),
                "mask: a turn in plain words");

        // ── the parity dump: the same edits, the head after each ──
        JSONObject fx = head(), h = new JSONObject(fx.toString());
        JSONArray steps = new JSONArray(), after = new JSONArray();
        java.util.function.Consumer<JSONArray> step = st -> {
            steps.put(st);
            run(h, st);
            try { after.put(new JSONObject(h.toString())); } catch (org.json.JSONException e) { throw new IllegalStateException(e); }
        };
        step.accept(new JSONArray().put("create"));
        step.accept(new JSONArray().put("snapAngle").put("aQ"));
        step.accept(new JSONArray().put("place").put("aF").put(idx(h, "eyeL")).put(141.5).put(87.25));
        step.accept(new JSONArray().put("place").put("aP").put(idx(h, "snout")).put(14).put(120));
        step.accept(new JSONArray().put("place").put("aP").put(idx(h, "eyeR")).put(-2).put(86));
        step.accept(new JSONArray().put("place").put("aP").put(idx(h, "mouthR")).put(20).put(166));
        step.accept(new JSONArray().put("hide").put("aP").put(idx(h, "eyeL")).put("off"));
        step.accept(new JSONArray().put("setTurn").put("aQ").put(-33.2).put(4.7));
        step.accept(new JSONArray().put("addPoint").put("aF").put(96).put(4).put("Horn tip"));
        step.accept(new JSONArray().put("addPoint").put("aQ").put(150).put(6).put("Ear tip"));
        step.accept(new JSONArray().put("hide").put("aU").put(21).put("behind"));
        step.accept(new JSONArray().put("ensurePoses"));
        step.accept(new JSONArray().put("posMove").put("smile").put("aF").put(String.valueOf(idx(h, "mouthL") + 1)).put(5.5).put(-7.25));
        step.accept(new JSONArray().put("posMove").put("smile").put("aP").put(String.valueOf(idx(h, "mouthL") + 1)).put(2).put(-4));
        step.accept(new JSONArray().put("posMove").put("jaw").put("aP").put(String.valueOf(idx(h, "chin") + 1)).put(-3).put(12));
        step.accept(new JSONArray().put("swapSet").put("jaw").put("aF").put("aFm").put("aFmo"));
        step.accept(new JSONArray().put("removePoint").put(20));
        step.accept(new JSONArray().put("follow").put("aF").put(idx(h, "eyeL")));
        step.accept(new JSONArray().put("resetAngle").put("aQ"));
        step.accept(new JSONArray().put("setTurn").put("aQ").put(null));
        JSONObject sizes = new JSONObject();
        for (Map.Entry<String, double[]> e : SIZES.entrySet()) sizes.put(e.getKey(), new JSONArray().put(e.getValue()[0]).put(e.getValue()[1]));
        JSONObject dump = new JSONObject().put("fixture", fx).put("sizes", sizes).put("steps", steps).put("after", after);
        if (args.length > 0) Files.write(Paths.get(args[0]), dump.toString().getBytes(StandardCharsets.UTF_8));

        System.out.println(fails == 0 ? "ALL PASS (" + passes + ")" : fails + " FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }

    static void run(JSONObject set, JSONArray st) {
        String op = st.optString(0);
        switch (op) {
            case "create": MaskModel.create(set, SZ); break;
            case "snapAngle": MaskModel.snapAngle(set, st.optString(1), SZ); break;
            case "place": MaskModel.place(set, st.optString(1), st.optInt(2), st.optDouble(3), st.optDouble(4), SZ); break;
            case "hide": MaskModel.hide(set, st.optString(1), st.optInt(2), st.isNull(3) ? null : st.optString(3), SZ); break;
            case "setTurn": MaskModel.setTurn(set, st.optString(1), st.isNull(2) ? null : new double[]{st.optDouble(2), st.optDouble(3)}, SZ); break;
            case "addPoint": MaskModel.addPoint(set, st.optString(1), st.optDouble(2), st.optDouble(3), st.optString(4), SZ); break;
            case "ensurePoses": MaskPoses.ensure(set); break;
            case "posMove": MaskPoses.move(set, st.optString(1), st.optString(2), st.optString(3), st.optDouble(4), st.optDouble(5)); break;
            case "swapSet": MaskPoses.swapSet(set, st.optString(1), st.optString(2), st.optString(3), st.optString(4)); break;
            case "removePoint": MaskModel.removePoint(set, st.optInt(1), SZ); break;
            case "follow": MaskModel.follow(set, st.optString(1), st.optInt(2), SZ); break;
            case "resetAngle": MaskModel.resetAngle(set, st.optString(1), SZ); break;
            default: throw new IllegalArgumentException(op);
        }
    }
}
