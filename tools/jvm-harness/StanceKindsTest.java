import cc.joycreator.avatar.file.StanceIcon;
import cc.joycreator.avatar.file.Stances;

import org.json.JSONObject;

/** Stance pictures and the "A new stance" sheet: kinds, unique names, one picture per stance. */
public class StanceKindsTest {
    static int pass, fail;

    static void ok(boolean c, String what) {
        if (c) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what);
        }
    }

    public static void main(String[] a) throws Exception {
        JSONObject doc = new JSONObject("{\"triggers\":[],\"poses\":[]}");
        JSONObject sit = Stances.addKind(doc, "sit");
        ok("Sitting".equals(sit.getString("name")) && "sit".equals(sit.getString("kind")), "a Sitting stance from the sheet");
        ok(sit.getString("trig").length() > 0 && doc.getJSONArray("triggers").length() == 1, "it has a button of its own");
        JSONObject sit2 = Stances.addKind(doc, "sit");
        ok("Sitting 2".equals(sit2.getString("name")), "a second one gets a different name: " + sit2.getString("name"));
        JSONObject sit3 = Stances.addKind(doc, "sit");
        ok("Sitting 3".equals(sit3.getString("name")), "and a third");
        Stances.remove(doc, sit2);
        ok("Sitting 2".equals(Stances.addKind(doc, "sit").getString("name")), "a freed name is used again");
        ok("Stance".equals(Stances.addKind(doc, "other").getString("name")) && "Stance 2".equals(Stances.addKind(doc, "other").getString("name")), "a blank one is just Stance, Stance 2");
        ok("Crouch".equals(Stances.addKind(doc, "crouch").getString("name")) && "Lying down".equals(Stances.addKind(doc, "lie").getString("name")), "Crouch and Lying down");
        ok("other".equals(Stances.addKind(doc, "nonsense").getString("kind")), "an unknown kind is a blank stance");

        // the kind of a stance that has none written (older files): guessed from the name, or from being the all-fours one
        JSONObject old = Stances.add(doc, "sleeping");
        ok("lie".equals(Stances.kindOf(doc, old)), "an old stance called sleeping is drawn lying");
        JSONObject f = Stances.add(doc, "Prowl");
        doc.put("settings", new JSONObject().put("walk", new JSONObject().put("fours", f.getString("id"))));
        ok("fours".equals(Stances.kindOf(doc, f)), "the all-fours stance is drawn on all fours whatever it is called");
        ok("crouch".equals(Stances.kindOf(doc, Stances.add(doc, "Squat down"))), "squat is a crouch");
        ok("other".equals(Stances.kindOf(doc, Stances.add(doc, "Dance"))), "no clue: other");
        ok("sit".equals(Stances.kindOf(doc, new JSONObject().put("name", "x").put("kind", "sit"))), "a written kind wins");

        // a copy keeps the picture of what it copies
        JSONObject cp = Stances.copy(doc, sit);
        ok("sit".equals(cp.optString("kind")), "a copy keeps the kind");

        // every kind, and Standing, has a picture inside the box
        String[] all = {"stand", "sit", "crouch", "lie", "fours", "other"};
        for (String k : all) {
            float[][] s = StanceIcon.segments(k);
            ok(s.length >= 4, k + " has a few strokes");
            boolean inside = true;
            for (float[] l : s) for (float v : l) if (v < 0 || v > 1) inside = false;
            ok(inside, k + " stays inside the box");
            float[] h = StanceIcon.head(k);
            ok(h.length == 3 && h[0] >= 0 && h[0] <= 1 && h[1] >= 0 && h[1] <= 1 && h[2] > 0, k + " has a head");
            ok(Stances.kindLabel(k).length() > 0, k + " has a name");
        }
        ok(!java.util.Arrays.deepEquals(StanceIcon.segments("sit"), StanceIcon.segments("stand")), "sitting does not look like standing");
        ok(!java.util.Arrays.deepEquals(StanceIcon.segments("lie"), StanceIcon.segments("fours")), "lying does not look like all fours");
        System.out.println(fail == 0 ? "ALL OK (" + pass + " checks)" : fail + " FAILED of " + (pass + fail));
        if (fail > 0) System.exit(1);
    }
}
