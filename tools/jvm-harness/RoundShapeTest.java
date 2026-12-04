import cc.joycreator.avatar.file.PartOps;
import cc.joycreator.avatar.file.RoundShape;

import org.json.JSONArray;
import org.json.JSONObject;

/** PARITY row 21: the round shape per layer (Turns, Nods, lies flat, stands off, keeps its shape, on the back). Pure Java. */
public class RoundShapeTest {
    static int pass, fail;

    static void ok(boolean c, String what) {
        if (c) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what);
        }
    }

    public static void main(String[] a) throws Exception {
        JSONObject ear = new JSONObject().put("id", "ear").put("type", "art");
        JSONObject eye = new JSONObject().put("id", "eye").put("type", "art");
        JSONObject face = new JSONObject().put("id", "face").put("type", "art");
        JSONObject head = new JSONObject().put("id", "head").put("type", "group").put("ball", new JSONObject().put("cx", 0).put("cy", 0).put("rx", 50).put("ry", 40))
                .put("kids", new JSONArray().put(face).put(eye).put(ear));
        JSONObject tail = new JSONObject().put("id", "tail").put("type", "art");
        JSONObject root = new JSONObject().put("id", "root").put("type", "group").put("kids", new JSONArray().put(head).put(tail));

        ok(RoundShape.hostBall(root, "eye") == head.getJSONObject("ball"), "a part under a round head finds the head's ball");
        ok(RoundShape.hostBall(root, "tail") == null, "a part outside any round shape has none (no card block)");
        head.getJSONObject("ball").put("on", false);
        ok(RoundShape.hostBall(root, "eye") == null, "a switched-off ball does not count");
        head.getJSONObject("ball").remove("on");

        ok("".equals(RoundShape.wrap(eye)), "no wrap reads as Stays put");
        RoundShape.setWrap(eye, "on");
        ok("on".equals(RoundShape.wrap(eye)), "Painted on");
        RoundShape.setKeep(eye, 40);
        ok(Math.abs(eye.optDouble("keep") - 0.4) < 1e-9 && RoundShape.keep(eye) == 40, "Keeps its shape 40% stored as 0.4");
        RoundShape.setLift(eye, 20);
        ok(Math.abs(eye.optDouble("lift") - 0.2) < 1e-9 && RoundShape.lift(eye) == 20, "Stands off 20% stored as 0.2");
        RoundShape.setBack(eye, true);
        ok(eye.optBoolean("back"), "It is on the back");
        RoundShape.setBack(eye, false);
        ok(!eye.has("back"), "back off removes the key");
        RoundShape.setWrap(eye, "out");
        ok("out".equals(eye.optString("wrap")) && !eye.has("keep"), "Sticks out drops Keeps its shape (it only applies to painted on)");
        RoundShape.setFlat(eye, true);
        ok(eye.optBoolean("flat"), "lies flat on a sticks-out part");
        RoundShape.setWrap(eye, "on");
        ok(!eye.has("flat"), "Painted on drops lies flat");
        RoundShape.setFlat(eye, true);
        ok(!eye.has("flat"), "lies flat is refused unless it sticks out");
        RoundShape.setWrap(eye, "out");
        RoundShape.setBack(eye, true);
        RoundShape.setLift(eye, 10);
        RoundShape.setWrap(eye, "");
        ok(!eye.has("wrap") && !eye.has("lift") && !eye.has("back") && !eye.has("flat") && !eye.has("keep"), "Stays put clears every round-shape setting");
        RoundShape.setLift(ear, 0);
        ok(!ear.has("lift"), "0% stands-off removes the key");

        // the body's own round shape
        ok(RoundShape.own(tail) == null, "no ball yet");
        ok(RoundShape.makeOwn(tail, new double[]{10, 20, 110, 220}), "a body with a drawing can be made round");
        JSONObject b = tail.getJSONObject("ball");
        ok(b.optDouble("cx") == 60 && b.optDouble("cy") == 120 && b.optDouble("rx") == 50 && b.optDouble("ry") == 100, "the ball fits the bounds");
        ok(b.optDouble("yaw") == 50 && b.optDouble("pitch") == 30, "a body turns less than a head by default (50, 30)");
        ok(RoundShape.own(tail) == b, "own() finds it");
        RoundShape.setOwnOn(tail, false);
        ok(RoundShape.own(tail) == null && b.optBoolean("on", true) == false, "Off keeps the ball but switches it off");
        ok(RoundShape.makeOwn(tail, null) && RoundShape.own(tail) == b && b.optDouble("cx") == 60, "On again reuses the old ball without bounds");
        ok(!RoundShape.makeOwn(new JSONObject().put("id", "z"), null), "nothing to fit: refused");
        RoundShape.setSpin(tail, true);
        ok(b.optBoolean("spin"), "can be turned right round");
        RoundShape.setSpin(tail, false);
        ok(!b.has("spin"), "spin off removes the key");
        ok(PartOps.find(root, "tail") == tail, "sanity");

        System.out.println("RoundShapeTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
