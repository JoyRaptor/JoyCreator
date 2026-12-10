package cc.joycreator.avatar.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.widget.TooltipCompat;

import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.Stances;
import cc.joycreator.avatar.perform.Inputs;
import cc.joycreator.avatar.perform.PoseKeys;
import cc.joycreator.avatar.perform.Take;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pose keys in Perform (AVA-j, the owner's decision of 12-10, "keys B" plus the diamond line).
 * <ul>
 * <li>The pose chips, a row in the take bar under the red dot: the character's buttons (its stances, colour sets, alternative
 *     looks), Standing where it has a stance, and its moods. A tap while recording drops that pose into the take at that moment; while
 *     not recording it drops it at the playhead (one undo step) and shows that frame.</li>
 * <li>The diamond line, drawn by the take card on its top line, between "Take 1" and the timer: a thin line with a diamond per
 *     key and its hold as a faint tail. A tap on a diamond picks it: the row then starts with its name and time and a Remove (one undo
 *     step). Picked is cyan; the rest are grey.</li>
 * </ul>
 * The take card ({@code PerformPanel}'s strip) calls {@link #drawTopLine} and {@link #touch}; everything else is here.
 */
public final class PoseKeyBar {

    /** What the bar asks of the room. */
    public interface Host {
        Inputs inputs();

        /** Drop a key (its time is set here): during a pass it joins the pass; otherwise one named undo step. */
        void dropKey(PoseKeys.Key k);

        /** Take the key at {@code index} off the take: one named undo step. */
        void removeKey(int index);
    }

    private static final String REMOVE_ICON = "close";

    private final Context c;
    private final Host host;
    private final Runnable redraw;
    private final float dp;
    private final HorizontalScrollView scroll;
    private final LinearLayout row;
    private final LinearLayout picked;
    private final TextView pickedName, pickedRemove;
    private final List<TextView> chips = new ArrayList<>();
    private int selected = -1;
    private String selectedSig;                 // the picked key as it was, so an undo that took it away unpicks it
    // the line's geometry as last drawn (the take card's own pixels): where each diamond is
    private float lineL, lineR, lineY;
    private final List<Float> diamondX = new ArrayList<>();
    private boolean ownGesture;

    /** The bar for {@code doc}'s poses; {@code redraw} redraws the take card (a key dropped, picked or removed). */
    public PoseKeyBar(Context c, Host host, CharacterDoc doc, Runnable redraw) {
        this.c = c;
        this.host = host;
        this.redraw = redraw;
        dp = c.getResources().getDisplayMetrics().density;
        scroll = RoomChip.fadeEdges(new HorizontalScrollView(c));
        scroll.setHorizontalScrollBarEnabled(false);
        row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, px(6), 0, 0);
        scroll.addView(row, new HorizontalScrollView.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // the picked diamond: its name and time, then Remove (hidden until a diamond is tapped)
        picked = new LinearLayout(c);
        picked.setGravity(Gravity.CENTER_VERTICAL);
        pickedName = RoomChip.make(c, "", true, "", null);
        picked.addView(pickedName);
        pickedRemove = new TextView(c);
        pickedRemove.setTypeface(com.fadcam.ui.faditor.SheetKit.icons(c));
        pickedRemove.setText(REMOVE_ICON);
        pickedRemove.setTextSize(20);
        pickedRemove.setTextColor(Studio.INK);
        pickedRemove.setGravity(Gravity.CENTER);
        pickedRemove.setIncludeFontPadding(false);
        com.fadcam.ui.faditor.SheetKit.press(pickedRemove);
        pickedRemove.setOnClickListener(v -> removePicked());
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(px(RoomLook.CHIP_H_DP), px(RoomLook.CHIP_H_DP));
        rl.rightMargin = px(10);
        picked.addView(pickedRemove, rl);
        picked.setVisibility(View.GONE);
        row.addView(picked);

        for (Pose p : poses(c, doc)) {
            TextView chip = RoomChip.make(c, p.name, false, c.getString(R.string.avatar_kl_hover_drop, p.name), v -> drop(p, (TextView) v));
            if (p.icon != 0) RoomChip.icon(chip, p.icon);
            chips.add(chip);
            row.addView(chip);
        }
    }

    private int px(float v) {
        return Math.round(v * dp);
    }

    /** The row of pose chips (with the picked diamond at its start). */
    public View view() {
        return scroll;
    }

    /** How many pose chips there are (none: the row is not shown). */
    public int poseCount() {
        return chips.size();
    }

    // ── the poses on offer ────────────────────────────────────────────────────────────────────────

    /** One chip's pose: the key it drops and how it looks. */
    static final class Pose {
        final String name;
        final int icon;
        final PoseKeys.Key key;

        Pose(String name, int icon, PoseKeys.Key key) {
            this.name = name;
            this.icon = icon;
            this.key = key;
        }
    }

    /** The character's poses in the Buttons row's order, Standing after the stances' buttons when it has any, then its moods. */
    static List<Pose> poses(Context c, CharacterDoc doc) {
        List<Pose> out = new ArrayList<>();
        JSONArray triggers = doc.json.optJSONArray("triggers");
        boolean anyStance = false;
        for (int i = 0; triggers != null && i < triggers.length(); i++) {
            JSONObject t = triggers.optJSONObject(i);
            if (t == null || t.optString("id").isEmpty()) continue;
            String id = t.optString("id"), name = t.optString("name", id);
            JSONObject stance = stanceOf(doc.json, id);
            anyStance |= stance != null;
            int icon = stance == null ? R.drawable.av_ic_bolt : "fours".equals(Stances.kindOf(doc.json, stance)) ? R.drawable.av_ic_legs_four : R.drawable.av_ic_person;
            out.add(new Pose(name, icon, PoseKeys.Key.button(id, stance == null ? null : stance.optString("id"),
                    stance == null ? 0 : stance.optDouble("time", 0.6), name)));
        }
        if (anyStance) {
            String stand = c.getString(R.string.avatar_kl_standing);
            out.add(new Pose(stand, R.drawable.av_ic_stand, PoseKeys.Key.button(PoseKeys.STANDING, null, 0, stand)));
        }
        if (hasLids(doc)) for (String m : Inputs.MOODS.keySet()) out.add(new Pose(m, PerformPanel.moodIcon(m), PoseKeys.Key.mood(m)));
        return out;
    }

    private static JSONObject stanceOf(JSONObject doc, String trigId) {
        JSONArray ps = doc.optJSONArray("poses");
        for (int i = 0; ps != null && i < ps.length(); i++) {
            JSONObject p = ps.optJSONObject(i);
            if (p != null && trigId.equals(p.optString("trig"))) return p;
        }
        return null;
    }

    private static boolean hasLids(CharacterDoc d) {
        final boolean[] hit = {false};
        d.walk((n, depth, p) -> hit[0] |= "lidU".equals(n.role) || "lidL".equals(n.role));
        return hit[0];
    }

    // ── dropping and removing ─────────────────────────────────────────────────────────────────────

    private void drop(Pose p, TextView chip) {
        RoomChip.paint(chip, true);                                          // a blink of cyan: the pose went in
        chip.postDelayed(() -> RoomChip.paint(chip, false), 260);
        host.dropKey(p.key.copy());
        redraw.run();
    }

    private void removePicked() {
        Take t = host.inputs().recorder.take();
        if (t == null || selected < 0 || selected >= t.keys.size()) return;
        int i = selected;
        select(-1);
        host.removeKey(i);
        redraw.run();
    }

    private void select(int i) {
        Take t = host.inputs().recorder.take();
        selected = t == null || i < 0 || i >= t.keys.size() ? -1 : i;
        selectedSig = selected < 0 ? null : sig(t.keys.get(selected));
        if (selected < 0) {
            picked.setVisibility(View.GONE);
        } else {
            PoseKeys.Key k = t.keys.get(selected);
            String at = String.format(Locale.US, "%.1f", k.t);
            pickedName.setText(c.getString(R.string.avatar_kl_key_at, k.name, at));
            String hover = c.getString(R.string.avatar_kl_hover_key, k.name, at);
            TooltipCompat.setTooltipText(pickedName, hover);
            pickedName.setContentDescription(hover);
            String rm = c.getString(R.string.avatar_kl_hover_remove_key, k.name);
            TooltipCompat.setTooltipText(pickedRemove, rm);
            pickedRemove.setContentDescription(rm);
            picked.setVisibility(View.VISIBLE);
            scroll.post(() -> scroll.smoothScrollTo(0, 0));
        }
        redraw.run();
    }

    private static String sig(PoseKeys.Key k) {
        return k.kind + "|" + k.id + "|" + k.t;
    }

    /** Index of the picked diamond, or -1 (for the emulator's check). */
    public int selected() {
        return selected;
    }

    /** Each frame: a picked key that an undo (or a new take) took away is unpicked. */
    public void tick() {
        if (selected < 0) return;
        Take t = host.inputs().recorder.take();
        if (t == null || selected >= t.keys.size() || !sig(t.keys.get(selected)).equals(selectedSig)) select(-1);
    }

    /** What the line shows, as one number: a change redraws the take card. */
    public int look() {
        Take t = host.inputs().recorder.take();
        int h = selected * 31;
        if (t != null) for (PoseKeys.Key k : t.keys) h = h * 17 + sig(k).hashCode();
        return h;
    }

    // ── the diamond line (drawn by the take card) ─────────────────────────────────────────────────

    /**
     * The take card's top line: "Take 1" (or what is being written, while recording) at the left, the timer at the right, and the
     * diamond line between them, vertically thin. {@code y} is the words' baseline.
     */
    public void drawTopLine(Canvas cv, Paint p, float w, float y, String left, String time, Take take, double total) {
        float pad = 10 * dp;
        p.setColor(Studio.INK_DIM);
        p.setTextAlign(Paint.Align.RIGHT);
        cv.drawText(time, w - pad, y, p);
        p.setTextAlign(Paint.Align.LEFT);
        float timeW = p.measureText(time);
        float room = Math.max(0, (w - 2 * pad - timeW) * 0.5f);
        String l = android.text.TextUtils.ellipsize(left, new android.text.TextPaint(p), room, android.text.TextUtils.TruncateAt.END).toString();
        cv.drawText(l, pad, y, p);
        lineL = pad + p.measureText(l) + 8 * dp;
        lineR = w - pad - timeW - 8 * dp;
        lineY = y - 4 * dp;
        diamondX.clear();
        if (lineR - lineL < 16 * dp || total <= 0) return;
        p.setColor(Studio.LINE);                                              // the line itself: a hairline in the panel's grey
        cv.drawRect(lineL, lineY - 0.5f * dp, lineR, lineY + 0.5f * dp, p);
        if (take == null) return;
        int lit = PoseKeys.showing(take.keys, host.inputs().recorder.clock());
        Path d = new Path();
        float r = 4 * dp;
        for (int i = 0; i < take.keys.size(); i++) {
            PoseKeys.Key k = take.keys.get(i);
            float x = (float) (lineL + (lineR - lineL) * Math.min(1, k.t / total));
            float x1 = (float) (lineL + (lineR - lineL) * Math.min(1, (k.t + k.hold) / total));
            diamondX.add(x);
            boolean on = i == selected;
            p.setColor(on ? Studio.ARMED : Studio.RAISED);                   // its hold: a faint tail (cyan when picked)
            cv.drawRect(x, lineY - 1.5f * dp, Math.max(x + dp, x1), lineY + 1.5f * dp, p);
            d.reset();
            d.moveTo(x, lineY - r);
            d.lineTo(x + r, lineY);
            d.lineTo(x, lineY + r);
            d.lineTo(x - r, lineY);
            d.close();
            p.setColor(on ? Studio.ARMED : i == lit ? Studio.INK : Studio.INK_DIM);   // greys fade, colour guides: only the picked one is cyan
            cv.drawPath(d, p);
        }
    }

    /** The diamond nearest {@code x} within a finger's reach on the line's band, or -1. */
    int diamondAt(float x, float y) {
        if (diamondX.isEmpty() || Math.abs(y - lineY) > 14 * dp) return -1;
        int best = -1;
        float bd = 14 * dp;
        for (int i = 0; i < diamondX.size(); i++) {
            float dx = Math.abs(diamondX.get(i) - x);
            if (dx <= bd) {
                bd = dx;
                best = i;
            }
        }
        return best;
    }

    /** Where diamond {@code i} is on the take card (its own pixels: x, y), or null (for the emulator's check). */
    public float[] diamondPoint(int i) {
        return i < 0 || i >= diamondX.size() ? null : new float[]{diamondX.get(i), lineY};
    }

    /**
     * A finger on the take card: a gesture that starts on a diamond picks it and is the bar's to its end (the card does not scrub);
     * any other gesture unpicks and is left to the card. Returns true when the bar took it.
     */
    public boolean touch(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            int hit = diamondAt(e.getX(), e.getY());
            ownGesture = hit >= 0;
            if (ownGesture) select(hit);
            else if (selected >= 0) select(-1);
            return ownGesture;
        }
        boolean mine = ownGesture;
        if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) ownGesture = false;
        return mine;
    }
}
