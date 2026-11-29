import cc.joycreator.avatar.file.BlinkCentre;
import cc.joycreator.avatar.solve.Pics;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.List;

/** Centre the blink: a blink drawing to one side of its eye is slid onto the pupil; one already there is left. Run: bash tools/jvm-harness/run-avatar-blink.sh */
public class BlinkCentreTest {
    static int pass, fail;

    static void ok(boolean c, String what) {
        if (c) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what);
        }
    }

    static Pics pics() {
        return new Pics() {
            public boolean has(String img) { return !img.startsWith("none"); }
            public int w(String img) { return img.equals("pupil") ? 20 : img.equals("blink") ? 40 : 24; }
            public int h(String img) { return 10; }
            public int ver(String img) { return 0; }
            public byte[] alpha(String img) { return new byte[w(img) * h(img)]; }
        };
    }

    static JSONObject art(String role, String img, double x) throws Exception {
        return new JSONObject().put("type", "art").put("role", role).put("img", img).put("x", x).put("y", 0);
    }

    public static void main(String[] a) throws Exception {
        // the pupil's middle is 110; a blink 40 wide starting at 140 has its middle at 160: 50 px to the right
        JSONObject far = art("blink", "blink", 140);
        JSONObject eye = new JSONObject().put("kids", new JSONArray().put(art("pupil", "pupil", 100)).put(far));
        List<BlinkCentre.Off> offs = BlinkCentre.worth(Arrays.asList(eye), pics());
        ok(offs.size() == 1 && Math.abs(offs.get(0).dx + 50) < 1e-9, "a blink drawn 50 px to the right is found, 50 px to be slid left");
        ok(BlinkCentre.centre(offs) == 1 && far.optDouble("x") == 90, "centring slides it onto the pupil (its middle is the pupil's)");
        ok(BlinkCentre.worth(Arrays.asList(eye), pics()).isEmpty(), "and a second look finds nothing left to do");

        // already about right: 3 px off is not worth a button
        JSONObject near = art("blink", "small", 99);
        JSONObject eye2 = new JSONObject().put("kids", new JSONArray().put(art("pupil", "pupil", 100)).put(near));
        ok(BlinkCentre.worth(Arrays.asList(eye2), pics()).isEmpty(), "a blink within a few pixels of its eye is left alone");

        // no pupil: the white of the eye is the reference; a missing picture is no reference at all
        JSONObject far2 = art("blink", "blink", 20);
        JSONObject eye3 = new JSONObject().put("kids", new JSONArray().put(art("eyeball", "small", 100)).put(far2));
        List<BlinkCentre.Off> o3 = BlinkCentre.worth(Arrays.asList(eye3), pics());
        ok(o3.size() == 1 && o3.get(0).dx > 0, "with no pupil the white of the eye is what it centres on, and from the left it slides right");
        JSONObject eye4 = new JSONObject().put("kids", new JSONArray().put(art("pupil", "nonepic", 100)).put(art("blink", "blink", 20)));
        ok(BlinkCentre.worth(Arrays.asList(eye4), pics()).isEmpty(), "a pupil whose picture is missing gives nothing to centre on");

        System.out.println((fail > 0 ? "FAILED " : "PASSED ") + pass + " checks, " + fail + " failures");
        System.exit(fail > 0 ? 1 : 0);
    }
}
