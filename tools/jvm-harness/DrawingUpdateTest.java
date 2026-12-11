import cc.joycreator.avatar.intake.DrawingUpdate;
import cc.joycreator.avatar.intake.WholeDrawing;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * AVA-v: the same JoyBrush drawing sent again updates the character made from it. Only the pictures change (the body, each mouth
 * shape by its sound, each button by its name); the pins, bones, settings, name and motion stay; a board new in the drawing comes in
 * as a new look. Planted faults ({@code -Dfault=...}) must each be caught. Run: bash tools/jvm-harness/run-avatar-drawingupdate.sh
 */
public class DrawingUpdateTest {
    static int pass, fail;
    static final String FAULT = System.getProperty("fault", "");

    static void ok(boolean c, String what) {
        if (c) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what);
        }
    }

    // a real 1x1 / 2x3 PNG header is all DrawingUpdate reads for the size; the rest of the data is a marker
    static String png(int w, int h, String mark) {
        byte[] b = new byte[33];
        byte[] sig = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n', 0, 0, 0, 13, 'I', 'H', 'D', 'R'};
        System.arraycopy(sig, 0, b, 0, sig.length);
        b[16] = (byte) (w >> 24); b[17] = (byte) (w >> 16); b[18] = (byte) (w >> 8); b[19] = (byte) w;
        b[20] = (byte) (h >> 24); b[21] = (byte) (h >> 16); b[22] = (byte) (h >> 8); b[23] = (byte) h;
        return "data:image/png;base64," + java.util.Base64.getEncoder().encodeToString(b) + "#" + mark;
    }

    /** A character as JoyBrushDoor makes one: the drawing, pins, and optionally looks (mouth A, a button "Wink"). */
    static JSONObject made(String mark, int w, int h, boolean looks, boolean extraButton) throws Exception {
        JSONObject doc = WholeDrawing.build("Pip", w, h, png(w, h, mark + "-body"));
        List<WholeDrawing.Pin> pins = new ArrayList<>();
        pins.add(new WholeDrawing.Pin("head", "Head", w / 2.0, h * 0.2));
        pins.add(new WholeDrawing.Pin("hips", "Hips", w / 2.0, h * 0.6));
        WholeDrawing.pin(doc, pins);
        if (!looks) return doc;
        JSONArray top = doc.getJSONObject("root").getJSONArray("kids");
        JSONObject art = top.getJSONObject(0);
        JSONObject pics = doc.getJSONObject("pictures");
        JSONArray looksArr = new JSONArray().put(art);
        pics.put("iA" + mark, png(w, h, mark + "-A"));
        looksArr.put(new JSONObject(art.toString()).put("id", "nA" + mark).put("img", "iA" + mark).put("name", "Mouth A").put("shape", "A"));
        JSONArray trig = new JSONArray().put(new JSONObject().put("id", "tW" + mark).put("name", "Wink"));
        pics.put("iW" + mark, png(w, h, mark + "-W"));
        looksArr.put(new JSONObject(art.toString()).put("id", "nW" + mark).put("img", "iW" + mark).put("name", "Wink").put("trig", "tW" + mark));
        if (extraButton) {
            trig.put(new JSONObject().put("id", "tS" + mark).put("name", "Smile"));
            pics.put("iS" + mark, png(w, h, mark + "-S"));
            looksArr.put(new JSONObject(art.toString()).put("id", "nS" + mark).put("img", "iS" + mark).put("name", "Smile").put("trig", "tS" + mark));
        }
        doc.put("triggers", trig);
        top.put(0, new JSONObject().put("id", "set" + mark).put("type", "set").put("name", "Pip").put("role", "torso")
                .put("pick", new JSONObject().put("by", "viseme").put("rest", art.getString("id"))).put("kids", looksArr));
        return doc;
    }

    static String picOf(JSONObject doc, JSONObject look) throws Exception {
        return doc.getJSONObject("pictures").optString(look.optString("img"));
    }

    static JSONObject top(JSONObject doc) throws Exception {
        return doc.getJSONObject("root").getJSONArray("kids").getJSONObject(0);
    }

    static JSONObject byName(JSONObject set, String name) throws Exception {
        JSONArray ks = set.getJSONArray("kids");
        for (int i = 0; i < ks.length(); i++) if (name.equals(ks.getJSONObject(i).optString("name"))) return ks.getJSONObject(i);
        return null;
    }

    static JSONObject restOf(JSONObject set) throws Exception {
        if (!"set".equals(set.optString("type"))) return set;
        String rest = set.getJSONObject("pick").getString("rest");
        JSONArray ks = set.getJSONArray("kids");
        for (int i = 0; i < ks.length(); i++) if (rest.equals(ks.getJSONObject(i).optString("id"))) return ks.getJSONObject(i);
        return null;
    }

    static void fault(JSONObject doc, JSONObject in) throws Exception {
        // planted faults: each changes the result the way a wrong update would
        if (FAULT.equals("rebuild")) {                                        // the old behaviour in spirit: take the new character whole
            for (String k : new String[]{"root", "pictures", "triggers", "settings", "name"}) if (in.has(k)) doc.put(k, in.get(k));
        } else if (FAULT.equals("sameslot")) {                                // the picture swapped in its old slot: Undo cannot see it
            JSONObject art = WholeDrawing.art(doc);
            JSONObject pics = doc.getJSONObject("pictures");
            String now = art.optString("img");
            if (pics.has(now)) for (java.util.Iterator<String> it = pics.keys(); it.hasNext(); ) {
                String k = it.next();
                if (!k.equals(now)) {
                    pics.put(k, pics.getString(now));
                    art.put("img", k);
                    pics.remove(now);
                    break;
                }
            }
        } else if (FAULT.equals("pins")) {                                    // the pins come from the drawing again
            WholeDrawing.art(doc).put("mesh", WholeDrawing.art(in).optJSONObject("mesh"));
        }
    }

    public static void main(String[] a) throws Exception {
        // 1: the plain drawing (no looks): the body's picture changes, the room's work stays
        JSONObject doc = made("old", 300, 400, false, false);
        JSONObject art = WholeDrawing.art(doc);
        art.getJSONObject("mesh").getJSONArray("pins").getJSONObject(0).put("x", 999.5);   // a pin the artist moved in the room
        art.put("bones", new JSONArray().put("b1"));                                        // (stands for the room's own rig)
        doc.getJSONObject("settings").put("breathe", true);
        doc.put("name", "Pip the Brave");
        doc.put("poses", new JSONArray().put(new JSONObject().put("name", "Wave")));
        String oldImg = art.getString("img");
        JSONObject in = made("new", 300, 400, false, false);
        DrawingUpdate.Result r = DrawingUpdate.apply(doc, in);
        fault(doc, in);
        JSONObject art2 = WholeDrawing.art(doc);
        ok(picOf(doc, art2).endsWith("new-body"), "the body takes the new drawing");
        ok(!art2.optString("img").equals(oldImg) && doc.getJSONObject("pictures").optString(oldImg).endsWith("old-body"),
                "...under a new id, the old picture kept (Undo restores the tree, not the pictures)");
        ok(art2.getJSONObject("mesh").getJSONArray("pins").getJSONObject(0).optDouble("x") == 999.5, "the moved pin stays where the artist put it");
        ok(art2.has("bones"), "the room's own rig stays");
        ok(doc.getJSONObject("settings").optBoolean("breathe"), "the settings stay (breathing on)");
        ok("Pip the Brave".equals(doc.optString("name")), "the name the artist gave stays");
        ok(doc.getJSONArray("poses").length() == 1, "the motion stays (its poses)");
        ok(r.replaced == 1 && r.added == 0 && !r.resized, "one picture replaced, none added, same size (" + r.replaced + "," + r.added + ")");
        ok(doc.getJSONObject("pictures").length() == 2, "the new picture added beside the old, nothing else (" + doc.getJSONObject("pictures").length() + ")");

        // 2: with looks: each mouth shape by its sound, each button by its name; a button new in the drawing comes in as a new look
        doc = made("old", 300, 400, true, false);
        JSONObject set = top(doc);
        JSONObject wink = byName(set, "Wink");
        wink.getJSONObject("mesh").getJSONArray("pins").getJSONObject(0).put("x", 5.25);
        in = made("new", 300, 400, true, true);
        r = DrawingUpdate.apply(doc, in);
        fault(doc, in);
        set = top(doc);
        ok(picOf(doc, restOf(set)).endsWith("new-body"), "looks: the resting body takes the new drawing");
        ok(picOf(doc, byName(set, "Mouth A")).endsWith("new-A"), "looks: mouth A takes the new mouth A");
        ok(picOf(doc, byName(set, "Wink")).endsWith("new-W"), "looks: the Wink button takes the new Wink");
        ok(byName(set, "Wink").getJSONObject("mesh").getJSONArray("pins").getJSONObject(0).optDouble("x") == 5.25, "looks: the Wink look's own pin stays");
        JSONObject smile = byName(set, "Smile");
        ok(smile != null && picOf(doc, smile).endsWith("new-S"), "looks: Smile, new in the drawing, comes in as a new look");
        boolean trig = false;
        JSONArray ts = doc.getJSONArray("triggers");
        for (int i = 0; i < ts.length(); i++) if ("Smile".equals(ts.getJSONObject(i).optString("name")) && smile != null && ts.getJSONObject(i).optString("id").equals(smile.optString("trig"))) trig = true;
        ok(trig, "looks: ...with its own button");
        ok(ts.length() == 2, "looks: no button doubled (" + ts.length() + ")");
        ok(r.replaced == 3 && r.added == 1, "looks: three replaced, one added (" + r.replaced + "," + r.added + ")");

        // 3: a plain character, the drawing now with a mouth shape: the body becomes a set, the old drawing its rest
        doc = made("old", 300, 400, false, false);
        String restId = WholeDrawing.art(doc).getString("id");
        in = made("new", 300, 400, true, false);
        r = DrawingUpdate.apply(doc, in);
        fault(doc, in);
        set = top(doc);
        ok("set".equals(set.optString("type")) && restId.equals(restOf(set).optString("id")), "a first mouth shape: the body becomes a set, its drawing the rest");
        ok(byName(set, "Mouth A") != null && "viseme".equals(set.getJSONObject("pick").optString("by")), "...the new mouth shape is picked by the voice");

        // 4: a different size is said
        doc = made("old", 300, 400, false, false);
        r = DrawingUpdate.apply(doc, made("new", 600, 800, false, false));
        ok(r.resized, "a drawing of another size is said (so the pins get a look)");

        // 5: not a drawing's character: refused, nothing changed
        JSONObject odd = new JSONObject().put("root", new JSONObject().put("type", "group").put("kids", new JSONArray())).put("pictures", new JSONObject());
        String before = odd.toString();
        boolean refused = false;
        try {
            DrawingUpdate.apply(odd, made("new", 300, 400, false, false));
        } catch (Exception e) {
            refused = true;
        }
        ok(refused && before.equals(odd.toString()), "a character with no drawing of its own is refused, unchanged");

        System.out.println((fail > 0 ? "FAILED " : "PASSED ") + pass + " checks, " + fail + " failures" + (FAULT.isEmpty() ? "" : " (fault " + FAULT + ")"));
        System.exit(fail > 0 ? 1 : 0);
    }
}
