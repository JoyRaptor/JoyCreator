package cc.joycreator.avatar.ui;

import android.content.Context;
import android.view.Gravity;
import android.widget.LinearLayout;

import com.fadcam.R;

import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.ShapeOps;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import com.fadcam.ui.dialogkit.DialogKind;

/**
 * Set up's Shapes (PARITY row 16; the pilot's {@code shapesSection}): Add pins around it; each named shape to pose (its pins on the
 * picture), what blends it in, How far, Bouncy, Rename, Start again, Remove; Add a shape, Add a pin, Handles in Perform. Every control
 * is ONE named undo step (the edits are {@link ShapeOps}); posing a shape is a view (no step). Every control has a hover label.
 */
final class ShapeSections {
    private ShapeSections() {
    }

    interface Host {
        void partEdit(String stepName, String nodeId, LimbSections.Edit e);

        double[] bounds(String id);

        /** The named shape whose pins are on the picture now, or null. */
        String posingShape();

        /** Put this shape's pins on the picture to pose it (null = Done posing). */
        void poseShape(String shapeId);

        /** Ask for a name. */
        void askName(String title, String initial, java.util.function.Consumer<String> then);

        /** The same, where an empty answer is one too: no name. */
        void askNameOrNone(String title, String initial, java.util.function.Consumer<String> then);

        void again();
    }

    /** The signals a shape can follow, in the order of {@code R.array.avatar_shape_sig_names} (the pilot's list). */
    static final String[] SIG_KEYS = {"", "mouth", "turnX", "turnY", "roll", "lookX", "lookY", "blinkL", "browL", "breath", "sway", "bounce", "shrug", "shrugL", "shrugR",
            "face.cheekPuff", "face.smile", "face.jaw", "face.mouthWide", "face.pucker", "face.wide", "face.squint", "face.browInner", "face.frown", "face.sneer",
            "blink", "lidUp", "lidLow", "spin", "always", "rock"};

    static boolean applies(CharacterDoc.Node n) {
        return n != null && ("art".equals(n.type) || "group".equals(n.type)) && !n.json.has("limb");
    }

    private static final java.util.Random RND = new java.util.Random();

    private static String fresh(String p) {
        return p + Long.toString(System.currentTimeMillis() % 1000000L, 36) + Integer.toString(RND.nextInt(1 << 20), 36);
    }

    static void add(Context c, LinearLayout col, CharacterDoc doc, CharacterDoc.Node n, Host host, float dp) {
        if (!applies(n)) return;
        final String nid = n.id;
        col.addView(MotionSections.label(c, c.getString(R.string.avatar_shapes_label), dp));
        if (!ShapeOps.hasPins(n.json)) {
            col.addView(MotionSections.note(c, c.getString(R.string.avatar_shapes_none_note), dp));
            LinearLayout r = new LinearLayout(c);
            r.addView(MotionSections.chip(c, c.getString(R.string.avatar_shapes_ring), false, c.getString(R.string.avatar_hover_shapes_ring), dp,
                    v -> host.partEdit(c.getString(R.string.avatar_step_shape_ring), nid, (d, s) -> ShapeOps.ringPins(s, host.bounds(nid), () -> fresh("p")))));
            col.addView(MotionSections.scroll(c, r));
            return;
        }
        final String posing = host.posingShape();
        for (JSONObject sh : ShapeOps.named(n.json)) {
            final String sid = sh.optString("id");
            final boolean on = sid.equals(posing);
            LinearLayout row = new LinearLayout(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(MotionSections.chip(c, sh.optString("name"), on, c.getString(on ? R.string.avatar_hover_shape_stop : R.string.avatar_hover_shape_pose), dp, v -> {
                host.poseShape(on ? null : sid);
                host.again();
            }));
            row.addView(MotionSections.chip(c, c.getString(R.string.avatar_shape_with, sigName(c, doc, sh.optString("sig"))), false, c.getString(R.string.avatar_hover_shape_with), dp,
                    v -> chooseSig(c, doc, n, sid, host)));
            row.addView(MotionSections.chip(c, c.getString(R.string.avatar_remove), false, c.getString(R.string.avatar_hover_shape_remove), dp, v -> {
                if (on) host.poseShape(null);
                host.partEdit(c.getString(R.string.avatar_step_shape_remove), nid, (d, s) -> ShapeOps.remove(s, sid));
            }));
            col.addView(MotionSections.scroll(c, row));
            if (!on) continue;
            col.addView(MotionSections.slider(c, c.getString(R.string.avatar_shape_how_far), -150, 150, 5, ShapeOps.howFar(sh), v -> Math.round(v) + "%",
                    c.getString(R.string.avatar_hover_shape_how_far), v -> host.partEdit(c.getString(R.string.avatar_step_shape_how_far), nid, (d, s) -> ShapeOps.setHowFar(s, sid, v)), dp));
            col.addView(WalkSections.tick(c, c.getString(R.string.avatar_shape_bouncy), sh.optBoolean("bounce"), c.getString(R.string.avatar_hover_shape_bouncy), dp,
                    b -> host.partEdit(c.getString(R.string.avatar_step_shape_bouncy), nid, (d, s) -> ShapeOps.setBouncy(s, sid, b))));
            LinearLayout tools = new LinearLayout(c);
            tools.addView(MotionSections.chip(c, c.getString(R.string.avatar_rename), false, c.getString(R.string.avatar_hover_shape_rename), dp,
                    v -> host.askName(c.getString(R.string.avatar_shape_name_title), sh.optString("name"),
                            nm -> host.partEdit(c.getString(R.string.avatar_step_shape_rename), nid, (d, s) -> ShapeOps.rename(s, sid, nm)))));
            tools.addView(MotionSections.chip(c, c.getString(R.string.avatar_shape_start_again), false, c.getString(R.string.avatar_hover_shape_start_again), dp,
                    v -> host.partEdit(c.getString(R.string.avatar_step_shape_clear), nid, (d, s) -> ShapeOps.startAgain(s, sid))));
            tools.addView(MotionSections.chip(c, c.getString(R.string.avatar_shape_done), true, c.getString(R.string.avatar_hover_shape_done), dp, v -> {
                host.poseShape(null);
                host.again();
            }));
            col.addView(MotionSections.scroll(c, tools));
            col.addView(MotionSections.note(c, c.getString(R.string.avatar_shape_posing_note), dp));
            PinNameChips.reshape(c, col, n, cc.joycreator.avatar.file.Reshape.SHAPE + sid, host, dp);
        }
        LinearLayout more = new LinearLayout(c);
        more.addView(MotionSections.chip(c, c.getString(R.string.avatar_shape_add), false, c.getString(R.string.avatar_hover_shape_add), dp,
                v -> host.askName(c.getString(R.string.avatar_shape_name_title), ShapeOps.nextName(n.json), nm -> {
                    final String id = fresh("s");
                    host.partEdit(c.getString(R.string.avatar_step_shape_add), nid, (d, s) -> ShapeOps.add(s, nm.trim().isEmpty() ? ShapeOps.nextName(s) : nm.trim(), id));
                    host.poseShape(id);                                     // as the pilot: the new shape is posed at once
                    host.again();
                })));
        more.addView(MotionSections.chip(c, c.getString(R.string.avatar_shape_add_pin), false, c.getString(R.string.avatar_hover_shape_add_pin), dp,
                v -> host.partEdit(c.getString(R.string.avatar_step_shape_pin), nid, (d, s) -> ShapeOps.addPin(s, host.bounds(nid), fresh("p")))));
        col.addView(MotionSections.scroll(c, more));
        col.addView(WalkSections.tick(c, c.getString(R.string.avatar_shape_handles), ShapeOps.handles(n.json), c.getString(R.string.avatar_hover_shape_handles), dp,
                b -> host.partEdit(c.getString(R.string.avatar_step_shape_handles), nid, (d, s) -> ShapeOps.setHandles(s, b))));
    }

    /** A shape's signal as words: the pilot's list, a button's name, or the key itself when it is none of those. */
    static String sigName(Context c, CharacterDoc doc, String sig) {
        String[] names = c.getResources().getStringArray(R.array.avatar_shape_sig_names);
        for (int i = 0; i < SIG_KEYS.length && i < names.length; i++) if (SIG_KEYS[i].equals(sig)) return names[i];
        if (sig.startsWith("trig:")) {
            JSONArray t = doc.json.optJSONArray("triggers");
            for (int i = 0; t != null && i < t.length(); i++) {
                JSONObject q = t.optJSONObject(i);
                if (q != null && sig.substring(5).equals(q.optString("id"))) return c.getString(R.string.avatar_shape_sig_button, q.optString("name"));
            }
        }
        return sig;
    }

    private static void chooseSig(Context c, CharacterDoc doc, CharacterDoc.Node n, String sid, Host host) {
        final List<String> keys = new ArrayList<>();
        final List<String> names = new ArrayList<>();
        String[] base = c.getResources().getStringArray(R.array.avatar_shape_sig_names);
        for (int i = 0; i < SIG_KEYS.length && i < base.length; i++) {
            keys.add(SIG_KEYS[i]);
            names.add(base[i]);
        }
        JSONArray t = doc.json.optJSONArray("triggers");
        for (int i = 0; t != null && i < t.length(); i++) {
            JSONObject q = t.optJSONObject(i);
            if (q == null) continue;
            keys.add("trig:" + q.optString("id"));
            names.add(c.getString(R.string.avatar_shape_sig_button, q.optString("name")));
        }
        keys.add("+new");
        names.add(c.getString(R.string.avatar_shape_sig_new));
        final String nid = n.id;
        com.fadcam.ui.faditor.StudioDialog.builder(c).kind(DialogKind.PICK)
                .setTitle(c.getString(R.string.avatar_shape_with_title))
                .setItems(names.toArray(new String[0]), (dl, which) -> {
                    String k = keys.get(which);
                    if (!"+new".equals(k)) {
                        host.partEdit(c.getString(R.string.avatar_step_shape_sig), nid, (d, s) -> ShapeOps.setSig(s, sid, k));
                        return;
                    }
                    JSONObject sh = ShapeOps.find(n.json, sid);
                    host.askName(c.getString(R.string.avatar_shape_button_title), sh == null ? "" : sh.optString("name"), nm -> {
                        final String tid = fresh("t");
                        host.partEdit(c.getString(R.string.avatar_step_shape_button), nid, (d, s) -> {
                            ShapeOps.newButton(d, nm.trim().isEmpty() ? sid : nm.trim(), tid);
                            ShapeOps.setSig(s, sid, "trig:" + tid);
                        });
                    });
                })
                .show();
    }
}
