import cc.joycreator.avatar.file.Tone;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Colour sets (PARITY row 14): the edits and the colours found in a picture, as al-tone.js does them. Pure Java. */
public class ToneTest {
    static int pass, fail;

    static void ok(boolean c, String what) {
        if (c) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what);
        }
    }

    static int[] flat(int rgb, int n, int rgb2, int n2) {
        int[] a = new int[n + n2];
        for (int i = 0; i < n; i++) a[i] = 0xFF000000 | rgb;
        for (int i = 0; i < n2; i++) a[n + i] = 0xFF000000 | rgb2;
        return a;
    }

    public static void main(String[] args) throws Exception {
        JSONObject doc = new JSONObject().put("root", new JSONObject().put("id", "r").put("kids", new JSONArray()))
                .put("triggers", new JSONArray()).put("palettes", new JSONArray()).put("settings", new JSONObject());
        Random rnd = new Random(1);

        // add by hand: a colour set and its button, one of each
        JSONObject p = Tone.add(doc, "Blush", null, rnd);
        ok(doc.getJSONArray("palettes").length() == 1 && doc.getJSONArray("triggers").length() == 1, "add makes the set and its button");
        ok(p.getString("trig").equals(doc.getJSONArray("triggers").getJSONObject(0).getString("id")), "the button is the set's");
        ok(p.optDouble("time") == 0.9 && p.optDouble("soft") == 0.22 && p.optDouble("blotch") == 0.12, "pilot defaults for how it arrives");
        ok(Tone.find(doc, p.getString("id")) == p, "find");

        // pick on the picture: another colour, hue 120 (green); it becomes the opposite, as in the pilot
        ok(Tone.addStop(p, 120), "another colour");
        JSONObject st = p.getJSONArray("stops").getJSONObject(0);
        ok(st.getInt("from") == 120 && st.getInt("to") == 300 && st.getDouble("sat") == 1 && st.getDouble("val") == 1 && st.getInt("width") == 30, "a new colour: becomes the opposite, width 30");
        for (int i = 0; i < 12; i++) Tone.addStop(p, i * 20);
        ok(p.getJSONArray("stops").length() == 8, "no more than eight colours in a set");
        Tone.removeStop(p, 0);
        ok(p.getJSONArray("stops").length() == 7, "remove a colour");

        // becomes / reaches / more colour / lighter, clamped to the pilot's ranges
        st = p.getJSONArray("stops").getJSONObject(0);
        Tone.setStop(st, "to", 400);
        ok(st.getInt("to") == 40, "becomes wraps round the hue wheel");
        Tone.setStop(st, "width", 500);
        ok(st.getInt("width") == 90, "reaches tops out at 90");
        Tone.setStop(st, "width", 1);
        ok(st.getInt("width") == 8, "reaches bottoms out at 8");
        Tone.setStop(st, "sat", 1.5);
        Tone.setStop(st, "val", 0.1);
        ok(st.getDouble("sat") == 1.5 && st.getDouble("val") == 0.5, "more colour as given, lighter held to 50%");
        Tone.setStop(st, "from", -30);
        ok(st.getInt("from") == 330, "pick on the picture sets the hue");

        // how it arrives
        Tone.setTiming(p, "time", 9);
        ok(p.getDouble("time") == 4, "it takes at most 4 s");
        Tone.setTiming(p, "soft", 0.01);
        ok(p.getDouble("soft") == 0.02, "edge of the wave at least 2%");
        Tone.setSweep(doc, 100);
        ok(doc.getJSONObject("settings").getInt("toneDir") == 105, "it sweeps in 15 degree steps");

        // rename and remove take the button with them
        Tone.rename(doc, p.getString("id"), "Night");
        ok(p.getString("name").equals("Night") && doc.getJSONArray("triggers").getJSONObject(0).getString("name").equals("Night"), "rename renames the button too");
        Tone.remove(doc, p.getString("id"));
        ok(doc.getJSONArray("palettes").length() == 0 && doc.getJSONArray("triggers").length() == 0, "remove takes the set and its button");

        // from a picture: art is mostly green with a little yellow; the picture is mostly coral with a little purple
        int green = 0x30B030, yellow = 0xE0D020, coral = 0xE05040, purple = 0x8030C0;
        List<int[]> art = new ArrayList<>();
        art.add(flat(green, 600, yellow, 200));
        int[] pic = flat(coral, 600, purple, 200);
        List<double[]> peaks = Tone.peaks(art);
        ok(peaks.size() == 2 && peaks.get(0)[1] > peaks.get(1)[1], "two main colours, the bigger first");
        ok(Math.abs(peaks.get(0)[0] - 120) < 15, "the green one is near hue 120");
        JSONArray stops = Tone.fromPictures(art, pic);
        ok(stops.length() == 2, "a stop for each main colour that changes: " + stops);
        ok(Math.abs(stops.getJSONObject(0).getInt("from") - 120) < 15 && Math.abs(stops.getJSONObject(0).getInt("to") - 6) < 15, "green becomes coral");
        ok(Math.abs(stops.getJSONObject(1).getInt("to") - 273) < 15, "yellow becomes purple");
        ok(Tone.fromPictures(art, flat(0x808080, 100, 0xFFFFFF, 100)).length() == 0, "a grey picture gives nothing");
        // greys, blacks and whites are not colours to change
        ok(Tone.peaks(java.util.Collections.singletonList(flat(0x101010, 50, 0xF0F0F0, 50))).isEmpty(), "greys and white are left alone");
        // the colour under a tap
        double[] hsv = Tone.hsv(0x30B030);
        ok(Math.abs(hsv[0] - 120) < 1 && hsv[1] > 0.7, "the colour under a tap");
        ok(Tone.hueName(10).equals("red") && Tone.hueName(120).equals("green") && Tone.hueName(350).equals("red"), "hue names");

        // a part that keeps its own colours
        JSONObject n = new JSONObject();
        Tone.keepsColours(n, true);
        ok(n.optBoolean("noTone"), "keeps its own colours on");
        Tone.keepsColours(n, false);
        ok(!n.has("noTone"), "off leaves no trace");

        System.out.println("ToneTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
