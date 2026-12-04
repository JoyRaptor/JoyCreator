import cc.joycreator.avatar.file.Stream;

import org.json.JSONObject;

/** A part sent out as a stream of copies (PARITY row 20), the edits the pilot's Stream section makes. Pure Java. */
public class StreamTest {
    static int pass, fail;

    static void ok(boolean c, String what) {
        if (c) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what);
        }
    }

    static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-9;
    }

    public static void main(String[] args) throws Exception {
        JSONObject n = new JSONObject().put("id", "ring").put("type", "art");
        ok(!Stream.isOn(n), "a plain part sends no stream");

        Stream.turnOn(n);
        JSONObject e = n.getJSONObject("emit");
        ok(Stream.isOn(n), "turn on makes a stream");
        ok(near(e.getDouble("n"), 4) && near(e.getDouble("life"), 1.4) && near(e.getDouble("dx"), 0) && near(e.getDouble("dy"), -60)
                && near(e.getDouble("s0"), 0.6) && near(e.getDouble("s1"), 1.3) && near(e.getDouble("fade"), 0.4), "the pilot's starting stream");

        // sliders: how many, each lasts, drifts, sizes, fades out, turns, sways; held to the pilot's ranges and steps
        Stream.set(n, "n", 99);
        ok(near(e.getDouble("n"), 16), "how many tops out at 16");
        Stream.set(n, "n", 0);
        ok(near(e.getDouble("n"), 1), "how many is at least 1");
        Stream.set(n, "n", 6.4);
        ok(near(e.getDouble("n"), 6), "how many is whole");
        Stream.set(n, "life", 0.04);
        ok(near(e.getDouble("life"), 0.3), "each lasts at least 0.3 s");
        Stream.set(n, "life", 2.26);
        ok(near(e.getDouble("life"), 2.3), "each lasts in tenths of a second");
        Stream.set(n, "life", 50);
        ok(near(e.getDouble("life"), 6), "each lasts at most 6 s");
        Stream.set(n, "dy", 123);
        ok(near(e.getDouble("dy"), 125), "drifts in steps of 5");
        Stream.set(n, "dx", -999);
        ok(near(e.getDouble("dx"), -300), "drifts sideways at most 300 left");
        Stream.set(n, "s0", 0.01);
        ok(near(e.getDouble("s0"), 0.1), "starts at size at least 10%");
        Stream.set(n, "s1", 9);
        ok(near(e.getDouble("s1"), 3), "ends at size at most 300%");
        Stream.set(n, "fade", 0);
        ok(near(e.getDouble("fade"), 0.02), "fades out over at least 2%");
        Stream.set(n, "fade", 5);
        ok(near(e.getDouble("fade"), 1), "fades out over at most 100%");
        Stream.set(n, "spin", 100);
        ok(near(e.getDouble("spin"), 105), "turns in steps of 15 degrees");
        Stream.set(n, "sway", 55);
        ok(near(e.getDouble("sway"), 40), "sways at most 40 px");
        boolean threw = false;
        try {
            Stream.set(n, "bogus", 1);
        } catch (IllegalArgumentException x) {
            threw = true;
        }
        ok(threw, "an unknown knob is refused");

        // off keeps the knobs, on again finds them as they were
        Stream.set(n, "n", 9);
        Stream.turnOff(n);
        ok(!Stream.isOn(n) && n.has("emit") && near(n.getJSONObject("emit").getDouble("n"), 9), "off keeps the settings");
        Stream.turnOn(n);
        ok(Stream.isOn(n) && near(n.getJSONObject("emit").getDouble("n"), 9), "on again brings the settings back");
        JSONObject plain = new JSONObject();
        Stream.turnOff(plain);
        ok(!plain.has("emit"), "off on a plain part makes nothing");

        // readouts as the pilot words them
        ok(Stream.driftWords(-60).equals("up 60") && Stream.driftWords(40).equals("down 40") && Stream.driftWords(0).equals("stays"), "drift words, vertical");
        ok(Stream.sideWords(-20).equals("left 20") && Stream.sideWords(5).equals("right 5") && Stream.sideWords(0).equals("stays"), "drift words, sideways");
        ok(Stream.swayWords(0).equals("no") && Stream.swayWords(12).equals("12 px"), "sway words");
        ok(near(Stream.get(n, "life"), 6), "get reads a knob");
        ok(near(Stream.get(new JSONObject(), "life"), 1.4), "get falls back to the start value");

        // a loop: each copy plays it once
        JSONObject set = new JSONObject().put("type", "set").put("pick", new JSONObject().put("by", "cycle"));
        ok(Stream.canLoopOnce(set), "a looped set can play once a copy");
        ok(!Stream.canLoopOnce(n), "a plain part cannot");
        Stream.setLoopOnce(set, true);
        ok(set.getJSONObject("pick").optBoolean("life") && Stream.loopOnce(set), "each copy plays the loop once");
        Stream.setLoopOnce(set, false);
        ok(!set.getJSONObject("pick").has("life") && !Stream.loopOnce(set), "off removes it");

        System.out.println(pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
