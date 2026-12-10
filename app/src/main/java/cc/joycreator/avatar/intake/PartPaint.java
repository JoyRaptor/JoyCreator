package cc.joycreator.avatar.intake;

import cc.joycreator.avatar.file.LooseCharacter;
import cc.joycreator.avatar.file.NewAvatar;
import cc.joycreator.avatar.file.PartOps;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * AVA-k: a part of a character painted in JoyBrush, and back. Pure rules (no Android), proved on the PC
 * (tools/jvm-harness/PartPaintTest).
 *
 * <p>Going: {@link #target} says which picture a part in hand paints (none: no Paint in JoyBrush chip). Coming back:
 * {@link #place} puts the painting in that picture's place, as a NEW picture (the old one stays in the file, so one Undo
 * puts it back); when the part is gone, the painting comes in as a new part in Extras: never lost (as Studio's
 * BoardReturn.replaceTarget).</p>
 */
public final class PartPaint {
    private PartPaint() {}

    /** Where a painting landed: the part's id, and whether it took a picture's place (false: a new part). */
    public static final class Placed {
        public final String id;
        public final boolean replaced;

        Placed(String id, boolean replaced) {
            this.id = id;
            this.replaced = replaced;
        }
    }

    /**
     * The picture node ({@code type art} with a picture) a part in hand paints: the part itself when it is a picture; the
     * look on show of a part with looks ({@code tryingId}, else its usual look, else its first); the one picture inside a
     * folder. Null when there is none, or a folder holds more than one (which would be a guess).
     */
    public static JSONObject target(JSONObject root, String nodeId, String tryingId) {
        if (root == null || nodeId == null) return null;
        JSONObject n = PartOps.find(root, nodeId);
        if (n == null) return null;
        String type = n.optString("type", "group");
        if ("art".equals(type)) return hasPicture(n) ? n : null;
        if ("mirror".equals(type)) return null;
        JSONArray kids = n.optJSONArray("kids");
        if ("set".equals(type)) {
            if (kids == null || kids.length() == 0) return null;
            JSONObject pick = n.optJSONObject("pick");
            String rest = pick == null ? null : pick.optString("rest", null);
            JSONObject shown = null, usual = null;
            for (int i = 0; i < kids.length(); i++) {
                JSONObject k = kids.optJSONObject(i);
                if (k == null) continue;
                if (tryingId != null && tryingId.equals(k.optString("id"))) shown = k;
                if (rest != null && rest.equals(k.optString("id"))) usual = k;
            }
            if (shown == null) shown = usual != null ? usual : kids.optJSONObject(0);
            JSONObject art = shown == null ? null : PartOps.pictureOf(shown);
            return art != null && hasPicture(art) ? art : null;
        }
        List<JSONObject> found = new ArrayList<>();
        pictures(n, found);
        return found.size() == 1 ? found.get(0) : null;
    }

    private static boolean hasPicture(JSONObject art) {
        return !art.optString("img", "").isEmpty();
    }

    private static void pictures(JSONObject n, List<JSONObject> out) {
        if ("art".equals(n.optString("type")) && hasPicture(n)) out.add(n);
        JSONArray k = n.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) if (k.optJSONObject(i) != null) pictures(k.optJSONObject(i), out);
    }

    /**
     * Puts the painting ({@code dataUrl}, {@code newW} x {@code newH} pixels) where picture node {@code artId} is, in one change
     * of {@code doc} (the caller runs it as ONE undo step). {@code oldW} x {@code oldH}: the pixels of the picture it was painted
     * from (0 when unknown). Same size: it sits exactly where the old one did, its fine size kept. Another size: centred on the
     * old one at the same scale. The pictures object is a new one, so the stage reads the new picture (NewAvatar's rule).
     * When {@code artId} is no picture node any more, the painting comes in as a new part in Extras, called {@code name}.
     */
    public static Placed place(JSONObject doc, String artId, String dataUrl, int newW, int newH, int oldW, int oldH, String name, Random rnd)
            throws JSONException {
        if (dataUrl == null || !dataUrl.startsWith("data:") || newW < 1 || newH < 1) throw new JSONException("no painting");
        JSONObject root = doc.getJSONObject("root");
        JSONObject art = artId == null ? null : PartOps.find(root, artId);
        if (art == null || !"art".equals(art.optString("type"))) {
            List<LooseCharacter.Pic> one = Collections.singletonList(new LooseCharacter.Pic(name == null || name.trim().isEmpty() ? "Painting" : name.trim(), newW, newH, dataUrl));
            NewAvatar.addPictures(doc, one);
            JSONArray kids = root.getJSONArray("kids");
            for (int i = kids.length() - 1; i >= 0; i--) {
                JSONObject g = kids.getJSONObject(i);
                if ("Extras".equals(g.optString("name")) && "group".equals(g.optString("type"))) {
                    JSONArray ek = g.getJSONArray("kids");
                    return new Placed(ek.getJSONObject(ek.length() - 1).getString("id"), false);
                }
            }
            throw new JSONException("the new part was not made");
        }
        JSONObject pictures = new JSONObject(), had = doc.optJSONObject("pictures");
        if (had != null) for (Iterator<String> it = had.keys(); it.hasNext(); ) {
            String k = it.next();
            pictures.put(k, had.get(k));
        }
        String img;
        do img = "i" + Integer.toString(rnd.nextInt(Integer.MAX_VALUE), 36); while (pictures.has(img));
        pictures.put(img, dataUrl);
        doc.put("pictures", pictures);
        String old = art.optString("img", "");
        JSONObject fine = doc.optJSONObject("fine");
        JSONArray oldFine = fine == null ? null : fine.optJSONArray(old);
        boolean same = oldW == newW && oldH == newH;
        if (same) {
            if (oldFine != null) fine.put(img, new JSONArray(oldFine.toString()));
        } else {
            // the scale the old picture was drawn at: its box over its pixels (its fine size, else 1)
            double drawnW = art.has("w") ? art.optDouble("w", oldW) : oldFine != null ? oldFine.optDouble(0, oldW) : oldW;
            double drawnH = art.has("h") ? art.optDouble("h", oldH) : oldFine != null ? oldFine.optDouble(1, oldH) : oldH;
            double s = oldW > 0 && drawnW > 0 ? drawnW / oldW : 1;
            double w = newW * s, h = newH * s;
            if (drawnW <= 0 || oldW <= 0) { drawnW = w; drawnH = h; }
            double cx = art.optDouble("x", 0) + drawnW / 2, cy = art.optDouble("y", 0) + drawnH / 2;
            art.put("x", Math.round(cx - w / 2)).put("y", Math.round(cy - h / 2));
            if (art.has("w")) art.put("w", w);
            if (art.has("h")) art.put("h", h);
            if (oldFine != null && s != 1) fine.put(img, new JSONArray().put(Math.round(w)).put(Math.round(h)));
        }
        art.put("img", img);
        return new Placed(art.optString("id"), true);
    }
}
