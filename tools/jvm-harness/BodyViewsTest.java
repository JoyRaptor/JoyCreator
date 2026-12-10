import cc.joycreator.avatar.file.BodyAngles;
import cc.joycreator.avatar.file.BodyViews;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Random;

/** AVA-d: a further body angle by picture (BodyViews). Pure Java. */
public class BodyViewsTest {
    static int pass, fail;
    static void ok(boolean c, String what) { if (c) pass++; else { fail++; System.out.println("FAIL: " + what); } }

    static JSONObject doc() throws Exception {
        JSONObject tor = new JSONObject().put("id", "tor").put("name", "Body").put("type", "art").put("role", "torso").put("img", "i1").put("x", 100).put("y", 200);
        JSONObject head = new JSONObject().put("id", "hd").put("type", "art").put("img", "i2");
        JSONObject root = new JSONObject().put("id", "root").put("type", "group").put("kids", new JSONArray().put(head).put(tor));
        JSONObject d = new JSONObject().put("root", root).put("pictures", new JSONObject().put("i1", "data:a").put("i2", "data:b"))
                .put("fine", new JSONObject().put("i1", new JSONArray().put(200).put(400)));
        BodyAngles.giveOwnAngles(tor, "left", "k1");
        return d;
    }

    /** A Random that hands out these numbers in turn. */
    static Random seq(int... v) {
        return new Random() {
            int i;
            @Override public int nextInt(int bound) { return v[i++ % v.length] % bound; }
        };
    }

    static JSONObject set(JSONObject d) throws Exception { return d.getJSONObject("root").getJSONArray("kids").getJSONObject(1); }

    public static void main(String[] a) throws Exception {
        ok(BodyViews.VIEWS.length == 5, "five views to choose from");
        ok(BodyViews.spot("front")[0] == 0 && BodyViews.spot("left")[0] == -0.6 && BodyViews.spot("right")[0] == 0.6, "front, left, right sit where Give the body its own angles puts them");
        ok(BodyViews.spot("left34")[0] == -0.3 && BodyViews.spot("right34")[0] == 0.3, "three-quarters sit between the middle and the side");
        ok(BodyViews.spot("up") == null && BodyViews.spot(null) == null, "an unknown view has no spot");
        java.util.Set<String> names = new java.util.HashSet<>();
        for (String v : BodyViews.VIEWS) { ok(!BodyViews.defaultName(v).equals("Angle"), "every view has a name: " + v); names.add(BodyViews.defaultName(v)); }
        ok(names.size() == BodyViews.VIEWS.length, "no two views share a name");

        JSONObject d = doc();
        double[] size = BodyViews.restingSize(d, "tor");
        ok(size != null && size[0] == 200 && size[1] == 400, "the resting drawing's size comes from the file's fine entry");
        ok("i1".equals(BodyViews.restingPicture(d, "tor")), "the resting picture is named");
        ok(BodyViews.restingSize(d, "nope") == null && BodyViews.restingPicture(d, "nope") == null, "no such part, no size");

        String id = BodyViews.addAngle(d, "tor", "front", null, 100, 100, "data:new", size, new Random(7));
        ok(id != null, "a front picture is added");
        JSONArray ks = set(d).getJSONArray("kids");
        ok(ks.length() == 2, "the set now holds two drawings");
        JSONObject k = ks.getJSONObject(1);
        ok(id.equals(k.optString("id")) && "art".equals(k.optString("type")) && "Front".equals(k.optString("name")), "the new drawing is an art named Front");
        ok(k.getJSONArray("at").getDouble(0) == 0 && k.getJSONArray("at").getDouble(1) == 0, "it sits in the middle of the pad");
        double[] fs = BodyViews.restingSize(d, "tor");
        JSONArray nf = d.getJSONObject("fine").optJSONArray(k.optString("img"));
        ok(nf != null && nf.optInt(0) == 400 && nf.optInt(1) == 400, "it takes up 400 high like the first drawing, keeping its shape (the file's fine entry says so)");
        ok(fs != null && fs[1] == 400, "the first drawing's own size is untouched");
        // first drawing: x 100, y 200, 200 x 400, centre (200, 400); new 400 x 400 centred there
        ok(k.optInt("x") == 0 && k.optInt("y") == 200, "it is centred on the first drawing (x 0, y 200)");
        ok("data:new".equals(d.getJSONObject("pictures").optString(k.optString("img"))), "its picture is stored in the file");
        ok(d.getJSONObject("pictures").length() == 3, "the other pictures are kept");
        ok(!k.optString("img").equals("i1") && !k.optString("img").equals("i2"), "its picture id is fresh");
        ok(!id.equals("k1") && !id.equals("tor") && !id.equals("hd"), "its id is fresh");

        ok(BodyViews.hasDrawingAt(set(d), "front") && BodyViews.hasDrawingAt(set(d), "left"), "front and left now hold drawings");
        ok(!BodyViews.hasDrawingAt(set(d), "right"), "right is still free");
        ok(BodyViews.addAngle(d, "tor", "front", "again", 50, 50, "data:x", size, new Random(8)) == null && set(d).getJSONArray("kids").length() == 2, "a second front picture is refused and nothing changes");
        ok(d.getJSONObject("pictures").length() == 3, "a refused picture is not stored");

        // a mirrored side gives way to a real drawing
        ok(BodyAngles.canMirrorOtherSide(set(d)), "the left drawing can be mirrored to the right");
        BodyAngles.mirrorOtherSide(set(d), new String[]{"m1"});
        ok(BodyAngles.mirroredCount(set(d)) == 1 && !BodyViews.hasDrawingAt(set(d), "right"), "a mirror on the right is not a drawing of its own");
        String r = BodyViews.addAngle(d, "tor", "right", "Right", 100, 200, "data:r", size, new Random(9));
        ok(r != null && BodyAngles.mirroredCount(set(d)) == 0 && set(d).getJSONArray("kids").length() == 3, "a real right picture replaces the mirror");
        ok(BodyViews.hasDrawingAt(set(d), "right") && "Right".equals(set(d).getJSONArray("kids").getJSONObject(2).optString("name")), "the new right drawing keeps the name given");

        ok(BodyViews.addAngle(d, "tor", "left34", "", 10, 10, "data:q", size, new Random(10)) != null, "a left three-quarter picture is added");
        ok(set(d).getJSONArray("kids").getJSONObject(3).getJSONArray("at").getDouble(0) == -0.3, "it sits at -0.3");
        ok(BodyAngles.hasAngles(set(d)), "the body still turns through its angles");

        // refusals
        JSONObject d2 = doc();
        String plain;
        try { plain = BodyViews.addAngle(d2, "hd", "front", "x", 10, 10, "u", null, new Random(1)); } catch (Exception e) { plain = "threw"; }
        ok(plain == null, "a plain drawing (no angles yet) takes no angle");
        ok(BodyViews.addAngle(d2, "tor", "up", "x", 10, 10, "u", null, new Random(1)) == null, "an unknown view is refused");
        ok(BodyViews.addAngle(d2, "tor", "front", "x", 0, 10, "u", null, new Random(1)) == null, "an empty picture is refused");
        ok(BodyViews.addAngle(d2, "tor", "front", "x", 10, 10, null, null, new Random(1)) == null, "no picture data is refused");
        ok(BodyViews.addAngle(d2, "zz", "front", "x", 10, 10, "u", null, new Random(1)) == null, "no such part is refused");
        ok(set(d2).getJSONArray("kids").length() == 1 && d2.getJSONObject("pictures").length() == 2, "refusals change nothing");

        // size unknown: the picture keeps its own size, placed where the first drawing is
        String u = BodyViews.addAngle(d2, "tor", "right", "x", 30, 60, "u", null, new Random(2));
        JSONObject ku = set(d2).getJSONArray("kids").getJSONObject(1);
        ok(u != null && ku.optInt("x") == 100 && ku.optInt("y") == 200 && d2.getJSONObject("fine").length() == 1, "with no size known it is placed on the first drawing's corner, unscaled");

        // a collision with an existing id is never reused
        JSONObject d3 = doc();
        String first = BodyViews.addAngle(d3, "tor", "front", "f", 10, 10, "u", null, seq(100, 101));
        String second = BodyViews.addAngle(d3, "tor", "right", "r", 10, 10, "u", null, seq(102, 101, 103));
        ok(first != null && second != null && !first.equals(second), "an id already in use is never given again");
        // the resting drawing is the one the set says it rests on
        JSONObject d4 = doc();
        String rest = BodyViews.addAngle(d4, "tor", "front", "f", 10, 10, "data:f", null, new Random(3));
        ok("i1".equals(BodyViews.restingPicture(d4, "tor")), "resting on the first drawing by default");
        set(d4).getJSONObject("pick").put("rest", rest);
        ok(!"i1".equals(BodyViews.restingPicture(d4, "tor")) && BodyViews.restingPicture(d4, "tor") != null, "resting on the drawing the set names");
        System.out.println("BodyViewsTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
