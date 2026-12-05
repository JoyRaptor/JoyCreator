import cc.joycreator.avatar.file.Reshape;
import cc.joycreator.avatar.file.ShapeOps;
import org.json.JSONArray;
import org.json.JSONObject;

/** PARITY row 16: Set up's named shapes (pilot al-cards.js shapesSection, ringPins). Pure Java. */
public class ShapeOpsTest {
    static int pass, fail;
    static void ok(boolean c, String what) { if (c) pass++; else { fail++; System.out.println("FAIL: " + what); } }
    static int idn;
    static String fresh() { return "p" + (++idn); }

    public static void main(String[] a) throws Exception {
        JSONObject n = new JSONObject().put("id", "belly").put("type", "art").put("img", "b");
        ok(!ShapeOps.hasPins(n), "no pins yet");
        ok(!ShapeOps.ringPins(n, null, ShapeOpsTest::fresh), "no box: no pins");
        ok(ShapeOps.ringPins(n, new double[]{0, 0, 200, 100}, ShapeOpsTest::fresh), "Add pins around it");
        JSONArray p = ShapeOps.pins(n);
        ok(p.length() == 9, "eight round the edge and one in the middle: " + p.length());
        ok("Right".equals(p.getJSONObject(0).optString("name")) && p.getJSONObject(0).optInt("x") == 186 && p.getJSONObject(0).optInt("y") == 50, "the first is on the right, 86% out: " + p.getJSONObject(0));
        ok("Bottom".equals(p.getJSONObject(2).optString("name")) && p.getJSONObject(2).optInt("y") == 93, "Bottom is below the middle (y down)");
        ok("Middle".equals(p.getJSONObject(8).optString("name")) && p.getJSONObject(8).optInt("x") == 100, "and the middle");
        ok(n.getJSONObject("mesh").optBoolean("quiet") && !ShapeOps.handles(n), "the pins only shape the part at first");
        ok(!ShapeOps.ringPins(n, new double[]{0, 0, 10, 10}, ShapeOpsTest::fresh), "twice changes nothing");
        ok(ShapeOps.addPin(n, new double[]{0, 0, 200, 100}, "px") && "Pin 10".equals(ShapeOps.pins(n).getJSONObject(9).optString("name")), "Add a pin: Pin 10 in the middle");

        // the standing reshape and a stance's shape are not named shapes
        Reshape.on(n, null);
        ok(ShapeOps.named(n).isEmpty(), "Reshaped (standing) is not a named shape");
        ok("Shape 1".equals(ShapeOps.nextName(n)), "the first name offered is Shape 1");
        JSONObject sh = ShapeOps.add(n, "Puffed", "s1");
        ok(ShapeOps.named(n).size() == 1 && "".equals(sh.optString("sig")) && sh.optDouble("amt") == 1, "Add a shape: driven by nothing yet, 100%");
        ok("Shape 2".equals(ShapeOps.nextName(n)), "then Shape 2");
        n.getJSONArray("shapes").put(new JSONObject().put("id", "fp1").put("face", "cheekPuff").put("d", new JSONObject()));
        ok(ShapeOps.named(n).size() == 1, "a face pin's shape is not listed");

        ShapeOps.setSig(n, "s1", "mouth");
        ok("mouth".equals(ShapeOps.find(n, "s1").optString("sig")), "with the mouth opening");
        ShapeOps.setHowFar(n, "s1", -80);
        ok(ShapeOps.howFar(ShapeOps.find(n, "s1")) == -80, "How far -80% (the other way)");
        ShapeOps.setHowFar(n, "s1", 400);
        ok(ShapeOps.howFar(ShapeOps.find(n, "s1")) == 150, "held to 150%");
        ShapeOps.setBouncy(n, "s1", true);
        ok(ShapeOps.find(n, "s1").optBoolean("bounce"), "Bouncy on");
        ShapeOps.setBouncy(n, "s1", false);
        ok(!ShapeOps.find(n, "s1").has("bounce"), "Bouncy off leaves no key");
        ShapeOps.rename(n, "s1", "  Big belly ");
        ok("Big belly".equals(ShapeOps.find(n, "s1").optString("name")), "Rename");
        ShapeOps.rename(n, "s1", "  ");
        ok("Big belly".equals(ShapeOps.find(n, "s1").optString("name")), "a blank name keeps the old one");

        // posing a named shape: the reshape writes into it
        String pose = Reshape.SHAPE + "s1";
        ok("s1".equals(Reshape.shapeId(pose)), "posing a named shape works in that shape");
        ok(Reshape.fixShape(n, pose) == ShapeOps.find(n, "s1") || Reshape.fixShape(n, pose).optString("id").equals("s1"), "its shape is found");
        Reshape.dragTo(n, pose, "p1", 196, 60);
        JSONArray d = ShapeOps.find(n, "s1").getJSONObject("d").getJSONArray("p1");
        ok(d.optDouble(0) == 10 && d.optDouble(1) == 10, "dragging the Right pin 10, 10 is this shape's offset: " + d);
        ok(Reshape.fixShape(n, null).getJSONObject("d").length() == 0, "the standing reshape is untouched");
        ok(Reshape.weights(n, pose).containsKey("s1") && Reshape.weights(n, pose).containsKey(Reshape.FIX), "posing shows this shape and what is always on");
        ok("pose:st1".equals(Reshape.shapeId("st1")) && Reshape.FIX.equals(Reshape.shapeId(null)), "stances and standing as before");
        ShapeOps.startAgain(n, "s1");
        ok(ShapeOps.find(n, "s1").getJSONObject("d").length() == 0, "Start again clears this shape");

        ShapeOps.setHandles(n, true);
        ok(ShapeOps.handles(n) && !n.getJSONObject("mesh").has("quiet"), "Handles in Perform on");
        ShapeOps.setHandles(n, false);
        ok(!ShapeOps.handles(n), "and off");

        JSONObject doc = new JSONObject();
        String t = ShapeOps.newButton(doc, "Puff", "t1");
        ShapeOps.setSig(n, "s1", "trig:" + t);
        ok(doc.getJSONArray("triggers").getJSONObject(0).optString("name").equals("Puff") && "trig:t1".equals(ShapeOps.find(n, "s1").optString("sig")), "a new button for a shape");

        ok(!ShapeOps.remove(n, Reshape.FIX), "the standing reshape is not removed here");
        ok(ShapeOps.remove(n, "s1") && ShapeOps.find(n, "s1") == null, "Remove a shape");
        ok(ShapeOps.find(n, Reshape.FIX) != null, "the others stay");

        System.out.println("ShapeOpsTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
