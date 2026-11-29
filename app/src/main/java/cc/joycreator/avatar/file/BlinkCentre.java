package cc.joycreator.avatar.file;

import cc.joycreator.avatar.solve.Pics;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Centre the blink (the pilot's {@code AL.blinkOffsets} and the Eyes card's chip): a blink drawing that sits clearly to one side
 * of its eye (a layer pasted from another angle) is slid sideways onto the pupil (or the white of the eye). Distances are between the
 * middles of the two drawings' boxes (their place and picture size), as the pilot measures them.
 */
public final class BlinkCentre {
    private BlinkCentre() {
    }

    /** One blink drawing and how far its middle is from the eye's, to the left (negative) or right (positive). */
    public static final class Off {
        public final JSONObject blink;
        public final double dx, w;

        Off(JSONObject blink, double dx, double w) {
            this.blink = blink;
            this.dx = dx;
            this.w = w;
        }

        /** Far enough off to be worth sliding (the pilot's rule: more than 4 px and more than 30% of the pupil's width). */
        public boolean worth() {
            return Math.abs(dx) > Math.max(4, w * 0.3);
        }
    }

    private static double[] box(JSONObject n, Pics pics) {
        String img = n.optString("img", "");
        if (img.isEmpty() || !pics.has(img)) return null;
        double x = n.optDouble("x", 0), y = n.optDouble("y", 0);
        return new double[]{x + pics.w(img) / 2.0, y + pics.h(img) / 2.0, pics.w(img)};
    }

    private static JSONObject firstArt(JSONArray kids, String role) {
        for (int i = 0; kids != null && i < kids.length(); i++) {
            JSONObject k = kids.optJSONObject(i);
            if (k != null && role.equals(k.optString("role", "")) && "art".equals(k.optString("type", ""))) return k;
        }
        return null;
    }

    /** Every blink drawing of this eye with its distance from the pupil (else the eyeball); empty when the eye has no such reference. */
    public static List<Off> offsets(JSONObject eye, Pics pics) {
        List<Off> out = new ArrayList<>();
        if (eye == null) return out;
        JSONArray kids = eye.optJSONArray("kids");
        JSONObject ref = firstArt(kids, "pupil");
        if (ref == null) ref = firstArt(kids, "eyeball");
        double[] rb = ref == null ? null : box(ref, pics);
        if (rb == null) return out;
        for (int i = 0; i < kids.length(); i++) {
            JSONObject k = kids.optJSONObject(i);
            if (k == null || !"blink".equals(k.optString("role", "")) || !"art".equals(k.optString("type", ""))) continue;
            double[] bb = box(k, pics);
            if (bb != null) out.add(new Off(k, rb[0] - bb[0], rb[2]));
        }
        return out;
    }

    /** The offsets worth sliding, over several eyes. */
    public static List<Off> worth(List<JSONObject> eyes, Pics pics) {
        List<Off> out = new ArrayList<>();
        for (JSONObject e : eyes) for (Off o : offsets(e, pics)) if (o.worth()) out.add(o);
        return out;
    }

    /** Slides each of them onto its eye. Returns how many moved. */
    public static int centre(List<Off> offs) throws JSONException {
        int n = 0;
        for (Off o : offs) {
            long d = Math.round(o.dx);
            if (d == 0) continue;
            o.blink.put("x", o.blink.optDouble("x", 0) + d);
            n++;
        }
        return n;
    }
}
