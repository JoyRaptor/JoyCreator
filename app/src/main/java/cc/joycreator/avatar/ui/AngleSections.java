package cc.joycreator.avatar.ui;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.widget.TooltipCompat;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;

import cc.joycreator.avatar.file.AngleOps;
import cc.joycreator.avatar.file.BodyAngles;
import cc.joycreator.avatar.file.CharacterDoc;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Set up's head angles (PARITY row 6; the pilot's {@code headCard} with {@code turnPad}, {@code mirrorChip} and {@code angleTools}):
 * the angles pad with Move the dots, Mirror the other side, and for the angle on show Copy / Rename / Remove, Tip and Size. Every
 * control is ONE named undo step (the edits are {@link AngleOps}); every control has a hover label.
 */
final class AngleSections {
    private AngleSections() {
    }

    interface Host {
        void partEdit(String stepName, String nodeId, LimbSections.Edit e);

        /** Show one drawing of the set on the stage (no step). */
        void tryDrawing(String setId, String kidId);

        /** Where a part is drawn: [x0, y0, x1, y1], or null. */
        double[] bounds(String id);

        /** Ask for a new name for a part (one step). */
        void rename(String nodeId);

        /** Draw the card again. */
        void again();

        /** Open the landmarks on two drawings of the set: what shapes the in-between of the two. */
        void between(String setId, String a, String b);

        /** A finger drags across the set's pad: turn it to x, y on the stage ({@code xy} null: the finger lifted). */
        default void turnPad(String setId, String dial, double[] xy) {
        }
    }

    /** Move the dots: on for the session, as the pilot's {@code app.moveDots} (a copied angle switches it on). */
    static boolean moveDots;

    static boolean applies(CharacterDoc.Node n) {
        return n != null && AngleOps.isTurnSet(n.json) && !AngleOps.angles(n.json).isEmpty();
    }

    /** The drawing on show: the one being tried, else the one it rests on, else the first with a dot. */
    static String shown(CharacterDoc.Node set, String trying) {
        if (trying != null && AngleOps.kid(set.json, trying) != null) return trying;
        JSONObject pk = set.json.optJSONObject("pick");
        String rest = pk == null ? null : pk.optString("rest", null);
        if (rest != null && AngleOps.at(AngleOps.kid(set.json, rest)) != null) return rest;
        List<JSONObject> a = AngleOps.angles(set.json);
        return a.isEmpty() ? null : a.get(0).optString("id");
    }

    static void add(Context c, LinearLayout col, CharacterDoc.Node set, String trying, Host host, float dp) {
        if (!applies(set)) return;
        final String sid = set.id;
        final String cur = shown(set, trying);
        col.addView(MotionSections.label(c, c.getString(R.string.avatar_angles_label), dp));
        LinearLayout padRow = new LinearLayout(c);
        padRow.setGravity(Gravity.CENTER_VERTICAL);
        AnglePad pad = pad(c, set, cur, host);
        padRow.addView(pad);
        LinearLayout side = new LinearLayout(c);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setPadding(Math.round(12 * dp), 0, 0, 0);
        side.addView(badge(c, set, cur, dp), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));                                // the angle on show, above Move the dots (the pilot's side column)
        side.addView(WalkSections.tick(c, c.getString(R.string.avatar_angles_move_dots), moveDots, c.getString(R.string.avatar_hover_angles_move_dots), dp, on -> {
            moveDots = on;
            host.again();
        }));
        side.addView(MotionSections.note(c, c.getString(R.string.avatar_move_dots_line), dp));
        View mirror = mirrorChip(c, set, host, dp);
        if (mirror != null) side.addView(mirror);
        padRow.addView(side, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(padRow);
        angleTools(c, col, set, cur, host, dp);
    }

    /** The angles pad of a turning set: a dot per drawing, the one on show solid; a tap shows that drawing. */
    private static AnglePad pad(Context c, CharacterDoc.Node set, String cur, Host host) {
        final String sid = set.id;
        AnglePad pad = new AnglePad(c);
        List<AnglePad.Spot> spots = new ArrayList<>();
        for (JSONObject k : AngleOps.angles(set.json)) {
            double[] at = AngleOps.at(k);
            spots.add(new AnglePad.Spot(k.optString("id"), at[0], at[1], "mirror".equals(k.optString("type"))));
        }
        java.util.Set<String> shared = new java.util.HashSet<>();               // pink diamonds: drawings sharing landmarks with this one
        for (AnglePad.Spot s : spots) if (cur != null && PadDiamonds.shared(set.json, cur, s.id)) shared.add(s.id);
        pad.setShared(shared);
        pad.set(spots, cur, moveDots, new AnglePad.Listener() {
            @Override
            public void tapped(double x, double y) {
                String id = AngleOps.nearest(set.json, x, y);
                if (id == null) return;
                host.tryDrawing(sid, id);
                host.again();
            }

            @Override
            public void dotMoved(String id, double x, double y) {
                host.partEdit(c.getString(R.string.avatar_step_angle_dot), sid, (d, s) -> AngleOps.moveDot(s, id, x, y));
            }

            @Override
            public void between(String shownId, String otherId) {
                host.between(sid, shownId, otherId);
            }

            @Override
            public void turning(double x, double y) {
                JSONObject pk = set.json.optJSONObject("pick");
                host.turnPad(sid, pk == null ? "" : pk.optString("dial", ""), new double[]{x, y});
            }

            @Override
            public void turned(double x, double y) {
                host.turnPad(sid, "", null);
                tapped(x, y);
            }
        });
        String padHover = c.getString(R.string.avatar_hover_angles_pad);
        TooltipCompat.setTooltipText(pad, padHover);
        pad.setContentDescription(padHover);
        return pad;
    }

    /**
     * The eye's card head (the pilot's backToHead): the angle on show named in a small badge, with the small turn pad beside it,
     * so the eye can be set up at each angle without going back to the head. Nothing for a head with one drawing.
     */
    static void badgeAndPad(Context c, LinearLayout col, CharacterDoc.Node set, String trying, Host host, float dp) {
        if (!applies(set)) return;
        final String cur = shown(set, trying);
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.TOP);
        row.setPadding(0, Math.round(4 * dp), 0, Math.round(4 * dp));
        TextView badge = badge(c, set, cur, dp);
        row.addView(badge, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(new View(c), new LinearLayout.LayoutParams(0, 1, 1f));
        AnglePad pad = pad(c, set, cur, host);
        pad.setSmall(true);
        row.addView(pad);
        col.addView(row);
    }

    /** The pilot's .badge: the head drawing on show, in capitals, a small raised pill. */
    private static TextView badge(Context c, CharacterDoc.Node set, String cur, float dp) {
        JSONObject kid = AngleOps.kid(set.json, cur);
        String name = kid == null ? "" : kid.optString("name").isEmpty() ? cur : kid.optString("name");
        TextView badge = new TextView(c);
        badge.setText(name.toUpperCase(java.util.Locale.ROOT));
        badge.setTextSize(10);
        badge.setTextColor(Studio.INK_DIM);
        com.fadcam.ui.type.Type.mono(badge, com.fadcam.ui.type.Type.MEDIUM);
        badge.setLetterSpacing(0.06f);
        badge.setPadding(Math.round(7 * dp), Math.round(4 * dp), Math.round(7 * dp), Math.round(4 * dp));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(Studio.RAISED);
        bg.setCornerRadius(999 * dp);
        badge.setBackground(bg);
        badge.setContentDescription(c.getString(R.string.avatar_hover_angle_badge, name));
        TooltipCompat.setTooltipText(badge, c.getString(R.string.avatar_hover_angle_badge, name));
        return badge;
    }

    /** Mirror the other side, or Remove the mirrored (the body's card has its own, so not on a torso). */
    private static View mirrorChip(Context c, CharacterDoc.Node set, Host host, float dp) {
        if ("torso".equals(set.role)) return null;
        final String sid = set.id;
        final int auto = BodyAngles.mirroredCount(set.json);
        if (auto > 0)
            return MotionSections.chip(c, c.getString(R.string.avatar_angles_unmirror, auto), false, c.getString(R.string.avatar_hover_angles_unmirror), dp,
                    v -> host.partEdit(c.getString(R.string.avatar_step_angle_unmirror), sid, (d, s) -> BodyAngles.removeMirrored(s)));
        if (!BodyAngles.canMirrorOtherSide(set.json)) return null;
        return MotionSections.chip(c, c.getString(R.string.avatar_angles_mirror), false, c.getString(R.string.avatar_hover_angles_mirror), dp,
                v -> host.partEdit(c.getString(R.string.avatar_step_angle_mirror), sid, (d, s) -> {
                    String[] ids = new String[s.optJSONArray("kids").length()];
                    for (int i = 0; i < ids.length; i++) ids[i] = fresh();
                    BodyAngles.mirrorOtherSide(s, ids);
                }));
    }

    private static final java.util.Random RND = new java.util.Random();

    static String fresh() {
        return "n" + Long.toString(System.currentTimeMillis() % 1000000L, 36) + Integer.toString(RND.nextInt(1 << 20), 36);
    }

    private static void angleTools(Context c, LinearLayout col, CharacterDoc.Node set, String cur, Host host, float dp) {
        final JSONObject kid = AngleOps.kid(set.json, cur);
        if (kid == null) return;
        final String sid = set.id, kidName = kid.optString("name").isEmpty() ? cur : kid.optString("name");
        col.addView(MotionSections.label(c, c.getString(R.string.avatar_angles_this, kidName), dp));
        if ("mirror".equals(kid.optString("type"))) {                         // a mirror follows its drawing: say so, and offer the way there
            JSONObject of = AngleOps.kid(set.json, kid.optString("of"));
            if (of != null) {
                String ofName = of.optString("name").isEmpty() ? of.optString("id") : of.optString("name");
                col.addView(MotionSections.note(c, c.getString(R.string.avatar_angles_mirror_note, ofName), dp));
                LinearLayout g = new LinearLayout(c);
                g.addView(MotionSections.chip(c, c.getString(R.string.avatar_angles_go_to, ofName), false, c.getString(R.string.avatar_hover_angles_go_to), dp, v -> {
                    host.tryDrawing(sid, of.optString("id"));
                    host.again();
                }));
                col.addView(MotionSections.scroll(c, g));
            }
        }
        LinearLayout row = new LinearLayout(c);
        row.addView(MotionSections.chip(c, c.getString(R.string.avatar_angles_copy), false, c.getString(R.string.avatar_hover_angles_copy), dp, v -> {
            final String[] made = {null};
            host.partEdit(c.getString(R.string.avatar_step_angle_copy), sid, (d, s) -> made[0] = AngleOps.copy(s, cur, AngleSections::fresh));
            if (made[0] == null) return;
            moveDots = true;                                                // as the pilot: the copy's dot is there to be dragged
            host.tryDrawing(sid, made[0]);
            host.again();
        }));
        row.addView(MotionSections.chip(c, c.getString(R.string.avatar_rename), false, c.getString(R.string.avatar_hover_angles_rename), dp, v -> host.rename(cur)));
        if (AngleOps.canRemove(set.json))
            row.addView(MotionSections.chip(c, c.getString(R.string.avatar_remove), false, c.getString(R.string.avatar_hover_angles_remove), dp, v -> {
                host.partEdit(c.getString(R.string.avatar_step_angle_remove), sid, (d, s) -> AngleOps.remove(s, cur));
                host.tryDrawing(sid, null);
                host.again();
            }));
        col.addView(MotionSections.scroll(c, row));
        col.addView(MotionSections.slider(c, c.getString(R.string.avatar_angles_tip), -60, 60, 1, kid.optDouble("rot", 0), v -> Math.round(v) + "°",
                c.getString(R.string.avatar_hover_angles_tip), v -> host.partEdit(c.getString(R.string.avatar_step_angle_tip), sid, (d, s) -> AngleOps.tip(s, cur, v, host.bounds(cur))), dp));
        col.addView(MotionSections.slider(c, c.getString(R.string.avatar_angles_size), 60, 160, 1, kid.optDouble("sc", 1) * 100, v -> Math.round(v) + "%",
                c.getString(R.string.avatar_hover_angles_size), v -> host.partEdit(c.getString(R.string.avatar_step_angle_size), sid, (d, s) -> AngleOps.size(s, cur, v, host.bounds(cur))), dp));
    }
}
