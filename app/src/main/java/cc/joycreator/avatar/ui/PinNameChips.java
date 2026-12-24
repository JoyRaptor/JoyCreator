package cc.joycreator.avatar.ui;

import android.content.Context;
import android.widget.LinearLayout;

import com.fadcam.R;

import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.LimbOps;
import cc.joycreator.avatar.file.PinName;
import cc.joycreator.avatar.file.Reshape;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Map;

/**
 * Naming a pin (NAME-2b): the pins of the part in hand as a row of chips, called what they are called on the picture; a tap asks for
 * a name. One named undo step. The name then stands on the picture and in what a hovering pen is told.
 */
final class PinNameChips {
    private PinNameChips() {
    }

    /** The pins a reshape can move now ({@code poseId}: a stance, a named shape, or null for standing). */
    static void reshape(Context c, LinearLayout col, CharacterDoc.Node n, String poseId, ShapeSections.Host host, float dp) {
        JSONObject mesh = n.json.optJSONObject("mesh");
        JSONArray pins = mesh == null ? null : mesh.optJSONArray("pins");
        if (pins == null || pins.length() == 0) return;
        final String nid = n.id;
        Map<String, Double> worn = Reshape.weights(n.json, poseId);
        LinearLayout row = new LinearLayout(c);
        for (int i = 0; i < pins.length(); i++) {
            JSONObject q = pins.optJSONObject(i);
            if (q == null) continue;
            String home = Reshape.pinHome(n.json, q);
            if (home.startsWith("pose:") && !worn.containsKey(home)) continue;           // (not on the picture either)
            final String id = q.optString("id"), own = PinName.own(q);
            add(c, row, PinName.of(q, i), own, own != null, host, dp,
                    s -> host.partEdit(c.getString(R.string.avatar_step_pin_name), nid, (d, p) -> PinName.set(p, id, s)));
        }
        if (row.getChildCount() == 0) return;
        col.addView(MotionSections.label(c, c.getString(R.string.avatar_pin_names), dp));
        col.addView(MotionSections.scroll(c, row));
    }

    /** A limb's three pins. */
    static void limb(Context c, LinearLayout col, CharacterDoc.Node set, ShapeSections.Host host, float dp) {
        final String sid = set.id;
        String[] names = LimbOps.pinNames(set.json);
        LinearLayout row = new LinearLayout(c);
        for (int i = 0; i < names.length; i++) {
            final int which = i;
            add(c, row, names[i], names[i], false, host, dp,
                    s -> host.partEdit(c.getString(R.string.avatar_step_pin_name), sid, (d, p) -> PinName.setLimb(p, which, s)));
        }
        col.addView(MotionSections.label(c, c.getString(R.string.avatar_pin_names), dp));
        col.addView(MotionSections.scroll(c, row));
    }

    private static void add(Context c, LinearLayout row, String shown, String own, boolean on, ShapeSections.Host host, float dp, java.util.function.Consumer<String> then) {
        row.addView(MotionSections.chip(c, shown, on, c.getString(R.string.avatar_hover_pin_name, shown), dp,
                v -> host.askNameOrNone(c.getString(R.string.avatar_pin_name_title), own == null ? "" : own, then)));
    }
}
