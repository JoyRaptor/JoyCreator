import cc.joycreator.avatar.file.Lids;
import cc.joycreator.avatar.solve.Pics;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;

/** Eyelids by code: add (invisible / drawn), reach settings, flip, remove. Run: bash tools/jvm-harness/run-avatar-lids.sh */
public class LidsTest {
    static int pass, fail;

    static void ok(boolean c, String what) {
        if (c) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what);
        }
    }

    static final Map<String, int[]> made = new HashMap<>();
    static final Map<String, int[]> sizes = new HashMap<>();

    static Pics pics() {
        return new Pics() {
            public boolean has(String img) { return sizes.containsKey(img); }
            public int w(String img) { return sizes.get(img)[0]; }
            public int h(String img) { return sizes.get(img)[1]; }
            public int ver(String img) { return 0; }
            public byte[] alpha(String img) { return new byte[w(img) * h(img)]; }
        };
    }

    static Lids.Store store() {
        return new Lids.Store() {
            int n;
            public String put(int w, int h, int[] argb, String name) {
                String id = "lid" + (n++);
                made.put(id, argb);
                sizes.put(id, new int[]{w, h});
                return id;
            }
            public int[] rgba(String img, int x, int y) {
                if (!img.equals("skin") || x < 0 || y < 0 || x >= 400 || y >= 400) return null;
                return new int[]{200, 150, 100, 255};
            }
        };
    }

    static JSONObject art(String id, String role, String img, double x, double y) throws Exception {
        return new JSONObject().put("id", id).put("type", "art").put("role", role).put("img", img).put("x", x).put("y", y);
    }

    static JSONObject eye(String id, String role, double x, boolean white) throws Exception {
        JSONArray k = new JSONArray();
        if (white) k.put(art(id + "w", "eyeball", "white", x, 100));
        k.put(art(id + "p", "pupil", "pupil", x + 8, 104)).put(art(id + "b", "blink", "blinkpic", x, 110).put("blink", "closed"));
        return new JSONObject().put("id", id).put("type", "group").put("role", role).put("kids", k);
    }

    static JSONObject character(boolean white) throws Exception {
        sizes.put("skin", new int[]{400, 400});
        sizes.put("white", new int[]{30, 20});
        sizes.put("pupil", new int[]{12, 12});
        sizes.put("blinkpic", new int[]{30, 6});
        JSONArray hk = new JSONArray().put(art("face", "face", "skin", 0, 0)).put(eye("eL", "eyeL", 120, white)).put(eye("eR", "eyeR", 200, white));
        JSONObject head = new JSONObject().put("id", "head").put("type", "group").put("role", "head").put("kids", hk);
        return new JSONObject().put("w", 400).put("h", 400).put("root", new JSONObject().put("id", "root").put("type", "group").put("kids", new JSONArray().put(head)));
    }

    static JSONObject find(JSONObject n, String id) throws Exception {
        if (id.equals(n.optString("id"))) return n;
        JSONArray k = n.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) {
            JSONObject r = find(k.getJSONObject(i), id);
            if (r != null) return r;
        }
        return null;
    }

    public static void main(String[] a) throws Exception {
        // with a white of the eye: drawn lids, skin-coloured, kept inside the white
        JSONObject ch = character(true), root = ch.getJSONObject("root");
        ok(Lids.mode(root) == null && !Lids.has(root), "a character with no lids reports none");
        ok(Lids.add(root, pics(), store(), null) == 2, "two eyes get lids");
        ok("drawn".equals(Lids.mode(root)), "with a white of the eye the lids are drawn");
        ok(Lids.all(root).size() == 4, "an upper and a lower lid on each eye");
        JSONObject up = Lids.all(root).get(0);
        ok("upper".equals(up.getJSONObject("lid").optString("kind")) && up.getJSONArray("clips").getJSONObject(0).optString("by").equals("eLw"), "the upper lid is clipped to the white");
        int[] px = made.get(up.optString("img"));
        boolean skin = false;
        for (int p : px) if ((p & 0xFF000000) != 0 && (p & 0xFFFFFF) == (200 << 16 | 150 << 8 | 100)) skin = true;
        ok(skin, "the drawn lid is painted in the skin colour read above the eye");
        ok(up.getDouble("y") + sizes.get(up.optString("img"))[1] <= 100, "the upper lid sits above the eye");
        ok(up.getJSONObject("lid").getInt("sign") == 1 && Lids.all(root).get(1).getJSONObject("lid").getInt("sign") == -1, "the two eyes tilt as a mirrored pair");

        // invisible: the open drawings are cut by the lids
        ok(Lids.add(root, pics(), store(), "cut") == 2 && "cut".equals(Lids.mode(root)), "switching to invisible re-makes them");
        ok(Lids.all(root).size() == 4, "and does not stack a second set");
        JSONObject pupil = find(root, "eLp");
        ok(pupil.getJSONArray("clips").length() == 2 && pupil.getJSONArray("clips").getJSONObject(0).optBoolean("cut"), "the pupil is cut by both lids");
        ok(Lids.all(root).get(0).optBoolean("maskOnly"), "an invisible lid is mask only");
        ok(find(root, "eLb").optJSONArray("clips") == null, "the blink drawing (shut) is not cut");

        // no white: drawn is not offered, the default is invisible
        JSONObject ch2 = character(false);
        Lids.add(ch2.getJSONObject("root"), pics(), store(), null);
        ok("cut".equals(Lids.mode(ch2.getJSONObject("root"))) && !Lids.hasWhite(ch2.getJSONObject("root")), "with no white the lids are invisible by default");

        // reach, flip
        Lids.setTilt(root, 30);
        ok(Lids.tilt(root) == 30, "tilt reach is set on the lids");
        Lids.setCheek(root, 50);
        double t0 = Lids.all(root).get(2).getJSONObject("lid").getDouble("base");
        ok(Lids.cheekPct(root) == 50 && Math.abs(Lids.all(root).get(2).getJSONObject("lid").getDouble("travel") - t0 / 2) < 1e-9, "cheek reach is a percent of the first reach");
        Lids.setCheek(root, 100);
        ok(Lids.cheekPct(root) == 100, "and 100% puts it back");
        Lids.flip(find(root, "eL"));
        ok(find(root, "eL").optBoolean("lidFlip") && Lids.all(root).get(0).getJSONObject("lid").getInt("sign") == -1, "tilt the other way turns one eye over");

        // remove: lids and the clips that named them are gone, the eye's own drawings stay
        Lids.remove(root);
        ok(!Lids.has(root) && Lids.mode(root) == null, "remove takes every lid off");
        ok(find(root, "eLp") != null && find(root, "eLp").optJSONArray("clips") == null, "and the clips that pointed at them");
        ok(find(root, "eLw") != null, "the eye's own drawings stay");

        System.out.println((fail > 0 ? "FAILED " : "PASSED ") + pass + " checks, " + fail + " failures");
        System.exit(fail > 0 ? 1 : 0);
    }
}
