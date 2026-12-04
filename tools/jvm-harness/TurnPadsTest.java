import cc.joycreator.avatar.file.TurnPads;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

/** Which extra turn pads and which Turn right round slider Perform offers, read from a character's tree. */
public class TurnPadsTest {
    static int pass, fail;

    static void ok(boolean c, String what) {
        if (c) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what);
        }
    }

    static JSONObject set(String name, String dial, double... at) throws Exception {
        JSONObject s = new JSONObject().put("type", "set").put("name", name).put("pick", new JSONObject().put("by", "turn"));
        if (dial != null) s.getJSONObject("pick").put("dial", dial);
        JSONArray kids = new JSONArray();
        for (int i = 0; i + 1 < at.length; i += 2) kids.put(new JSONObject().put("type", "art").put("at", new JSONArray().put(at[i]).put(at[i + 1])));
        return s.put("kids", kids);
    }

    public static void main(String[] a) throws Exception {
        JSONObject plain = new JSONObject().put("type", "group").put("kids", new JSONArray().put(set("Head", null, 0, 0, 1, 0)));
        ok(TurnPads.extra(plain).isEmpty(), "one head set: no extra pads");
        ok(!TurnPads.canSpin(plain), "no round part: no Turn right round");

        JSONObject root = new JSONObject().put("type", "group").put("kids", new JSONArray()
                .put(set("Head", null, 0, 0, 1, 0))
                .put(new JSONObject().put("type", "group").put("kids", new JSONArray()
                        .put(set("Tail", "tail", -1, 0, 1, 0.5))
                        .put(set("Ears", "ears", 0, 0))
                        .put(set("Plain extra", null, 0, 0))
                        .put(set("Tail again", "tail", 0, 0)))));
        List<TurnPads.Pad> pads = TurnPads.extra(root);
        ok(pads.size() == 2, "a pad for each further set with its own dial (not the plain one, not a repeat): " + pads.size());
        ok(pads.get(0).dial.equals("tail") && pads.get(0).name.equals("Tail") && pads.get(0).angles.size() == 2, "the first extra pad is the tail, with its two drawings");
        ok(pads.get(1).dial.equals("ears"), "the second is the ears");
        ok(pads.get(0).angles.get(1)[1] == 0.5f, "a drawing sits where it was put");

        JSONObject nosey = new JSONObject().put("type", "group").put("ball", new JSONObject().put("on", true));
        ok(!TurnPads.canSpin(nosey), "a ball that cannot spin: no slider");
        JSONObject spinny = new JSONObject().put("type", "group").put("kids", new JSONArray().put(new JSONObject().put("type", "set").put("ball", new JSONObject().put("on", true).put("spin", true))));
        ok(TurnPads.canSpin(spinny), "a round part that can turn right round shows the slider");
        JSONObject off = new JSONObject().put("type", "group").put("ball", new JSONObject().put("on", false).put("spin", true));
        ok(!TurnPads.canSpin(off), "a ball switched off does not");
        System.out.println((fail > 0 ? "FAILED " : "PASSED ") + pass + " checks, " + fail + " failures");
        System.exit(fail > 0 ? 1 : 0);
    }
}
