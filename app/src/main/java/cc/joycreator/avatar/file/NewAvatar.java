package cc.joycreator.avatar.file;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;
import java.util.Random;

/**
 * The menu's "Create new avatar" card and "Add pictures" (parity rows 39 and 40; the pilot's {@code blank()} and
 * {@code intake.addPictures}): a blank character to bring drawings into, and drawings brought into the one that is open.
 * Pure JSON, so the same file opens in the pilot.
 */
public final class NewAvatar {
    private static final int BLANK = 512, CELL = 256, COLUMNS = 4, STEP = 24;

    private NewAvatar() {}

    /** An empty character: a 512 x 512 page with an empty Extras group (the pilot's {@code AL.newCharacter('New character', 512, 512)}). */
    public static JSONObject blank(String name) throws JSONException {
        JSONObject extras = new JSONObject().put("type", "group").put("id", "extras").put("name", "Extras").put("kids", new JSONArray());
        JSONObject root = new JSONObject().put("type", "group").put("id", "root").put("name", name).put("kids", new JSONArray().put(extras));
        return new JSONObject().put("format", CharacterFile.CHARACTER).put("name", name).put("w", BLANK).put("h", BLANK)
                .put("root", root).put("triggers", new JSONArray()).put("settings", new JSONObject().put("facing", "front"))
                .put("poses", new JSONArray()).put("palettes", new JSONArray()).put("pictures", new JSONObject());
    }

    /** Does the character have any drawing yet? */
    public static boolean hasArt(JSONObject node) {
        if ("art".equals(node.optString("type")) && node.has("img")) return true;
        JSONArray k = node.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) {
            JSONObject q = k.optJSONObject(i);
            if (q != null && hasArt(q)) return true;
        }
        return false;
    }

    /**
     * Puts the pictures into the character's Extras group, to be told what they are. The first drawings of an empty character
     * lie on a tidy grid and the page grows to hold them (shrunk alike when they are bigger than that); drawings added to a character that has art come in over its middle, each a
     * little further along, so they are on the stage at once and easy to drag. Returns how many came in; the doc is not touched
     * when there are none.
     */
    public static int addPictures(JSONObject doc, List<LooseCharacter.Pic> pics) throws JSONException {
        if (pics.isEmpty()) return 0;
        JSONObject root = doc.getJSONObject("root");
        JSONArray extras = extrasKids(root);
        // a NEW pictures object, not the old one grown: the stage keeps its textures while the object is the same one (a blank page showed nothing)
        JSONObject pictures = new JSONObject(), old = doc.optJSONObject("pictures");
        if (old != null) for (java.util.Iterator<String> it = old.keys(); it.hasNext(); ) {
            String k = it.next();
            pictures.put(k, old.get(k));
        }
        doc.put("pictures", pictures);
        boolean first = !hasArt(root);
        int w = doc.optInt("w", BLANK), h = doc.optInt("h", BLANK);
        JSONObject fine = doc.optJSONObject("fine");
        if (fine == null) doc.put("fine", fine = new JSONObject());
        int cell = first ? LooseCharacter.cell(pics) : CELL;
        double s = first ? LooseCharacter.fit(pics, cell, cell) : LooseCharacter.fit(pics, w, h);
        Random r = new Random();
        int rows = Math.max(1, (pics.size() + COLUMNS - 1) / COLUMNS);
        for (int i = 0; i < pics.size(); i++) {
            LooseCharacter.Pic p = pics.get(i);
            String imgId = "i" + Integer.toString(r.nextInt(Integer.MAX_VALUE), 36) + i;
            pictures.put(imgId, p.dataUrl);
            double x, y, pw = Math.max(1, Math.round(p.w * s)), ph = Math.max(1, Math.round(p.h * s));
            fine.put(imgId, new JSONArray().put(pw).put(ph));                  // (all its detail is kept)
            if (first) {
                x = (i % COLUMNS) * cell + (cell - pw) / 2.0;
                y = (i / COLUMNS) * cell + (cell - ph) / 2.0;
            } else {
                x = Math.max(0, (w - pw) / 2.0 + i * STEP);
                y = Math.max(0, (h - ph) / 2.0 + i * STEP);
            }
            extras.put(new JSONObject().put("type", "art").put("id", "a" + i + Integer.toString(r.nextInt(Integer.MAX_VALUE), 36))
                    .put("name", p.name).put("x", x).put("y", y).put("img", imgId));
        }
        if (first) {
            doc.put("w", Math.max(w, Math.min(COLUMNS, pics.size()) * cell));
            doc.put("h", Math.max(h, rows * cell));
        }
        return pics.size();
    }

    private static JSONArray extrasKids(JSONObject root) throws JSONException {
        JSONArray kids = root.getJSONArray("kids");
        for (int i = 0; i < kids.length(); i++) {
            JSONObject k = kids.getJSONObject(i);
            if ("Extras".equals(k.optString("name")) && "group".equals(k.optString("type"))) return k.getJSONArray("kids");
        }
        JSONObject g = new JSONObject().put("type", "group").put("id", "extras" + Integer.toString(new Random().nextInt(Integer.MAX_VALUE), 36))
                .put("name", "Extras").put("kids", new JSONArray());
        kids.put(g);
        return g.getJSONArray("kids");
    }
}
