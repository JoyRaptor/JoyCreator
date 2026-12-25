package cc.joycreator.avatar.ui;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.appcompat.widget.TooltipCompat;

import cc.joycreator.avatar.file.CharacterDoc;

import com.fadcam.ui.faditor.Studio;

import org.json.JSONObject;

import java.util.List;
import java.util.Locale;

/**
 * Motion: how it moves and behaves (spec A7): what the part in hand does by itself when the body moves (swinging: bendy
 * or stiff, springiness, settle, follow-through, joints or rattle room, hangs, breeze, flutter, idle wag), how a turn
 * around looks, and how it breathes and blinks. The words and ranges are the pilot's. Every slider is one named undo step
 * at the end of its drag. The numbers are ordinary data in the file; the solver reads them.
 */
public final class MotionSections {

    public interface Host {
        /** Sets one value as a named undo step: {@code nodeId} null for the character itself; {@code path} like "swing.damp". */
        void setValue(String nodeId, String path, Object value, String stepName);

        /** The round head: "on" (fit it if it has no ball yet), "off", or "guess" (fit it again), as one named undo step. */
        void roundHead(String nodeId, String action, String stepName);

        /** Several values as ONE named undo step: each item is {nodeId or null, path, value}. */
        default void setMany(String stepName, java.util.List<Object[]> items) {
        }

        /** Adds one "follows" link ({sig, prop, amt}) to a part: one named undo step. */
        default void addLink(String nodeId, JSONObject link) {
        }

        /** Takes link {@code index} off a part: one named undo step. */
        default void removeLink(String nodeId, int index) {
        }

        /** Makes the part swing: kind "bendy" (hair, tails) or "stiff" (chain links, charms); the root and tip are guessed from the pixels. One named undo step. */
        default void makeSwing(String nodeId, String kind) {
        }

        /** A blink right now, to see it. */
        default void blinkNow() {
        }

        /** Keeps the eyes shut (or lets them go), to see where the blink drawing sits. Not an edit: nothing to undo. */
        default void holdBlink(boolean on) {
        }

        /** How many pixels (rounded) the blink drawing at this angle sits to one side of its eye, when that is worth a button; 0 when it does not. */
        default int blinkOffPx() {
            return 0;
        }

        /** Slides the blink drawing(s) at this angle onto the eye: one named undo step. */
        default void centreBlink() {
        }

        /** Gives every eye an upper and a lower lid ({@code mode} "cut" invisible, "drawn" skin-coloured, null = by whether there is a white): one named undo step. */
        default void addLids(String mode) {
        }

        /** Takes the made eyelids off: one named undo step. */
        default void removeLids() {
        }

        /** Turns one eye's lids the other way at this angle: one named undo step. */
        default void flipLids(String eyeId) {
        }

        /** Tilt reach (degrees) of the upper lids, or cheek reach (percent) of the lower ones: one named undo step. */
        default void setLidReach(boolean cheek, double value) {
        }

        /** Try: relaxed / angry-sad / cheery on the eyelids (Set up, no undo step): upper lid down 0..1, tilt -1..1, lower lid up 0..1. All zero lets go. */
        default void tryLids(double up, double tilt, double low) {
        }

        /** Show the lids (the pilot's app.showLids): the invisible lids drawn as their shapes on the stage, to check where they sit. No undo step. */
        default void showLids(boolean on) {
        }

        /** Is Show the lids on? */
        default boolean lidsShown() {
            return false;
        }

        /** Where the three Try lid sliders stand now: {up, tilt, low}. */
        default double[] lidTry() {
            return new double[3];
        }

        /** Are the eyes being held shut right now? */
        default boolean blinkHeld() {
            return false;
        }

        /** Removes one key (e.g. "swing") as a named undo step. */
        void remove(String nodeId, String path, String stepName);
    }

    private MotionSections() {}

    static void add(Context c, LinearLayout col, CharacterDoc doc, CharacterDoc.Node inHand, PoseRenderer r, Host host) {
        float dp = c.getResources().getDisplayMetrics().density;
        // the part in hand: anything that swings among the drawings showing now
        CharacterDoc.Node swinger = null;
        if (inHand != null && r != null) for (CharacterDoc.Node k : r.shown(inHand)) if (k.json.optJSONObject("swing") != null) {
            swinger = k;
            break;
        }
        if (inHand != null && "head".equals(inHand.role)) head(c, col, inHand, host, dp);
        if (inHand != null && LimbSections.applies(inHand) && host instanceof LimbSections.Host) {
            String shownId = null;                                                   // the drawing of the limb on show this instant
            if (r != null) for (CharacterDoc.Node k : r.shown(inHand)) if (k != inHand && inHand.kids.contains(k)) shownId = k.id;
            LimbSections.motion(c, col, doc, inHand, shownId, (LimbSections.Host) host, dp);
        }
        if (inHand != null && EyeSections.isEye(inHand)) EyeSections.motion(c, col, doc, host, dp);   // an eye's Looking and Blinking (lane D3, item 24: off its Set up card)
        if (inHand != null) FollowSections.add(c, col, doc, inHand, host, dp);
        if (inHand != null && "set".equals(inHand.type) && ("cycle".equals(inHand.pickBy) || "default".equals(inHand.pickBy))) {          // frames of a loop
            final String sid = inHand.id;
            final JSONObject pk = inHand.json.optJSONObject("pick");
            final boolean looped = "cycle".equals(inHand.pickBy);
            col.addView(label(c, "Loop", dp));
            col.addView(WalkSections.tick(c, "Its drawings are frames of a loop", looped, "It plays through its drawings, top to bottom, over and over", dp, v -> {
                host.setValue(sid, "pick.by", v ? "cycle" : "default", "Frames of a loop");
                if (v && (pk == null || !pk.has("fps"))) host.setValue(sid, "pick.fps", 12, "Frames of a loop");
            }));
            if (looped)
                col.addView(slider(c, "Loop speed", 1, 30, 1, pk == null ? 12 : pk.optDouble("fps", 12), v -> Math.round(v) + " a second", "How many frames a second it plays",
                        v -> host.setValue(sid, "pick.fps", Math.round(v), "Loop speed"), dp));
        }
        if (inHand != null) StreamSections.add(c, col, inHand, host, dp);
        if (swinger != null) swing(c, col, swinger, host, dp);
        else if (inHand == null) col.addView(note(c, "Take a part in hand to see how it moves by itself.", dp));
        else {
            final String hid = inHand.id;
            col.addView(label(c, "Make it move by itself", dp));
            col.addView(note(c, "It moves when whatever it is fixed to moves. Hair, feathers, a tail or a chain can.", dp));
            LinearLayout kinds = new LinearLayout(c);
            kinds.addView(chip(c, "Bendy", false, "Hair, a braid, a feather, a tail, a ribbon: it bends along its length", dp, v -> host.makeSwing(hid, "bendy")));
            kinds.addView(chip(c, "Stiff", false, "A chain link, an earring, a charm: it never bends, it swings and rattles", dp, v -> host.makeSwing(hid, "stiff")));
            col.addView(scroll(c, kinds));
        }

        JSONObject st = doc.json.optJSONObject("settings");
        if (st == null) st = new JSONObject();
        String facing = st.optString("facing", "front");
        WalkSections.add(c, col, doc, host, dp);
        col.addView(label(c, "Breathing and blinking", dp));
        col.addView(WalkSections.tick(c, "Breathing", st.optBoolean("breathe", true), "A slow swell of the chest; head and arms ride it", dp, v -> host.setValue(null, "settings.breathe", v, "Breathing")));
        CharacterDoc.Node torso = findRole(doc.root, "torso");
        if (torso == null) torso = findRole(doc.root, "body");
        if (torso != null && torso.json.optJSONObject("breathe") != null) {
            final String tid = torso.id;
            col.addView(slider(c, "How deep", 0, 3, 0.1, torso.json.optJSONObject("breathe").optDouble("amt", 1), v -> String.format(Locale.US, "%.1f×", v), "How far the chest swells",
                    v -> host.setValue(tid, "breathe.amt", Math.round(v * 10) / 10.0, "Breathing depth"), dp));
        }
        col.addView(slider(c, "Breaths a minute", 6, 40, 1, Math.round(st.optDouble("breathRate", 0.28) * 60), v -> String.valueOf((int) v), "How fast the chest rises and falls",
                v -> host.setValue(null, "settings.breathRate", v / 60.0, "Breathing speed"), dp));
        col.addView(slider(c, "Blinks about every", 1.5, 9, 0.1, st.optDouble("blinkEvery", 3.6), v -> String.format(Locale.US, "%.1f s", v), "How often it blinks by itself",
                v -> host.setValue(null, "settings.blinkEvery", Math.round(v * 10) / 10.0, "Blink rate"), dp));
        if (host instanceof ShrugSections.Host) ShrugSections.add(c, col, doc, (ShrugSections.Host) host, dp);   // SHRUG-1, after breathing as the pilot's
        col.addView(WalkSections.tick(c, "Never quite still", st.optBoolean("idle", true), "A slight drift of head and body when nothing else is happening", dp, v -> host.setValue(null, "settings.idle", v, "Never quite still")));
        col.addView(label(c, "Which way it faces", dp));
        LinearLayout face = new LinearLayout(c);
        face.addView(chip(c, "Drawn facing left", "left".equals(facing), "Which way the body was drawn", dp, v -> host.setValue(null, "settings.facing", "left", "Drawn facing left")));
        face.addView(chip(c, "Front", "front".equals(facing), "Which way the body was drawn", dp, v -> host.setValue(null, "settings.facing", "front", "Drawn facing front")));
        face.addView(chip(c, "Drawn facing right", "right".equals(facing), "Which way the body was drawn", dp, v -> host.setValue(null, "settings.facing", "right", "Drawn facing right")));
        col.addView(scroll(c, face));
        final boolean auto = st.optBoolean("autoFlip", false);
        col.addView(WalkSections.tick(c, "Turn around by itself", auto, "When the head turns the other way the whole character flips, so one three-quarter drawing faces both ways", dp, v -> {
            java.util.List<Object[]> items = new java.util.ArrayList<>();                    // one undo step
            if (v && "front".equals(facing)) items.add(new Object[]{null, "settings.facing", "left"});
            items.add(new Object[]{null, "settings.autoFlip", v});
            host.setMany("Turn around by itself", items);
        }));
        if (auto)
            col.addView(slider(c, "Flips past", 0.1, 0.9, 0.05, st.optDouble("flipAt", 0.4), v -> Math.round(v * 100) + "% turned", "How far the head has turned when the whole character flips",
                    v -> host.setValue(null, "settings.flipAt", v, "Flip point"), dp));
        if (!"front".equals(facing)) {
            col.addView(label(c, "Turning around", dp));
            final String style = st.optString("flipStyle", "smooth");
            LinearLayout seg = new LinearLayout(c);
            seg.addView(chip(c, "Smooth", "smooth".equals(style), "The body tucks in, swaps side while tucked and opens out again", dp, v -> host.setValue(null, "settings.flipStyle", "smooth", "Turn style: smooth")));
            seg.addView(chip(c, "Instant", "snap".equals(style), "Straight to the mirror image, no in-between", dp, v -> host.setValue(null, "settings.flipStyle", "snap", "Turn style: instant")));
            seg.addView(chip(c, "A card", "turn".equals(style), "It swings round like a cardboard cut-out", dp, v -> host.setValue(null, "settings.flipStyle", "turn", "Turn style: a card")));
            col.addView(scroll(c, seg));
            if ("smooth".equals(style)) {
                col.addView(slider(c, "It takes", 0.04, 0.6, 0.02, st.optDouble("flipTime", 0.14), v -> Math.round(v * 24) + " frames", "How long the turn lasts, in frames of film (24 a second)",
                        v -> host.setValue(null, "settings.flipTime", v, "Turn time"), dp));
                col.addView(slider(c, "It tucks in", 0, 0.9, 0.02, st.optDouble("flipTuck", 0.45), v -> Math.round(v * 100) + "%", "How far the body, tail and arms pull in toward the middle before they swap sides",
                        v -> host.setValue(null, "settings.flipTuck", v, "Turn tuck"), dp));
            }
        }
    }

    private static CharacterDoc.Node findRole(CharacterDoc.Node n, String role) {
        if (role.equals(n.role)) return n;
        for (CharacterDoc.Node k : n.kids) {
            CharacterDoc.Node r = findRole(k, role);
            if (r != null) return r;
        }
        return null;
    }

    // ── the head: how it moves, and a round head ──────────────────────────────────────────────────

    private static void head(Context c, LinearLayout col, CharacterDoc.Node n, Host host, float dp) {
        final String id = n.id;
        JSONObject pick = n.json.optJSONObject("pick");
        col.addView(label(c, "How the head moves", dp));
        if ("set".equals(n.type) && pick != null) {
            col.addView(slider(c, "Depth", 0, 30, 1, pick.optDouble("depth", 12), v -> (int) v + " px", "How far the nose, eyes and frill slide between two angles. More depth feels rounder",
                    v -> host.setValue(id, "pick.depth", (int) v, "Head depth"), dp));
            col.addView(slider(c, "Cross-fade", 0, 300, 10, pick.optDouble("fade", 110), v -> v == 0 ? "cut" : (int) v + " ms", "How softly one angle gives way to the next",
                    v -> host.setValue(id, "pick.fade", (int) v, "Head cross-fade"), dp));
        }
        org.json.JSONArray links = n.json.optJSONArray("links");
        for (int i = 0; links != null && i < links.length(); i++) {
            JSONObject l = links.optJSONObject(i);
            if (l == null || !"roll".equals(l.optString("sig"))) continue;
            final int at = i;
            col.addView(slider(c, "Tilt", 0, 40, 1, l.optDouble("amt", 16), v -> (int) v + "\u00b0", "How far the head can tip from the neck pin",
                    v -> host.setValue(id, "links." + at + ".amt", (int) v, "Head tilt"), dp));
            break;
        }
        if (n.kids.isEmpty()) return;
        JSONObject ball = n.json.optJSONObject("ball");
        boolean on = ball != null && ball.optBoolean("on", true);
        col.addView(label(c, "Round head", dp));
        LinearLayout tick = new LinearLayout(c);
        tick.addView(chip(c, "Turn it like a ball", on, "The eyes, nose and mouth slide over a round head as it turns and squash toward its edge; ears and hair swing round behind. One drawing turns like many", dp,
                v -> host.roundHead(id, on ? "off" : "on", on ? "Round head off" : "Round head on")));
        col.addView(scroll(c, tick));
        if (!on) return;
        col.addView(slider(c, "Turns", 0, 85, 1, ball.optDouble("yaw", 55), v -> (int) v + "\u00b0", "How far round the head goes when it looks fully left or right",
                v -> host.setValue(id, "ball.yaw", (int) v, "Head turns"), dp));
        col.addView(slider(c, "Nods", 0, 60, 1, ball.optDouble("pitch", 32), v -> (int) v + "\u00b0", "How far it tips when it looks fully up or down",
                v -> host.setValue(id, "ball.pitch", (int) v, "Head nods"), dp));
        LinearLayout again = new LinearLayout(c);
        again.addView(chip(c, "Guess the parts again", false, "Fit the ball to the face drawing again and decide again which parts are painted on and which stick out", dp,
                v -> host.roundHead(id, "guess", "Fit the round head")));
        col.addView(scroll(c, again));
        col.addView(note(c, "Each face part is painted on the head, sticks out of it, or stays put; the guess is made from where it sits.", dp));
    }

    // ── swinging ──────────────────────────────────────────────────────────────────────────────────

    private static void swing(Context c, LinearLayout col, CharacterDoc.Node n, Host host, float dp) {
        JSONObject d = n.json.optJSONObject("swing");
        final String id = n.id, name = n.name.isEmpty() ? n.id : n.name;
        boolean stiff = "stiff".equals(d.optString("kind", "bendy"));
        col.addView(label(c, "How " + name + " swings", dp));
        LinearLayout kind = new LinearLayout(c);
        kind.addView(chip(c, "Bendy", !stiff, "Bends along its length: hair, braids, feathers, tails", dp, v -> host.setValue(id, "swing.kind", "bendy", name + ": bendy")));
        kind.addView(chip(c, "Stiff", stiff, "Never bends; swings and rattles: chain links, earrings, charms", dp, v -> host.setValue(id, "swing.kind", "stiff", name + ": stiff")));
        boolean on = d.optBoolean("on", true);
        kind.addView(chip(c, on ? "On" : "Off", on, "Switch the swinging on or off", dp, v -> host.setValue(id, "swing.on", !on, name + (on ? ": swinging off" : ": swinging on"))));
        col.addView(scroll(c, kind));
        col.addView(slider(c, "Springiness", 0, 1, 0.02, d.optDouble("stiff", 0.35), v -> v < 0.2 ? "floppy" : v > 0.7 ? "snappy" : String.valueOf(Math.round(v * 100)), "Low is floppy, high snaps back",
                v -> host.setValue(id, "swing.stiff", v, name + ": springiness"), dp));
        col.addView(slider(c, "Settle", 0, 1, 0.02, d.optDouble("damp", 0.3), v -> v < 0.15 ? "keeps going" : v > 0.7 ? "at once" : String.valueOf(Math.round(v * 100)), "How quickly it comes to rest. Low keeps swinging",
                v -> host.setValue(id, "swing.damp", v, name + ": settle"), dp));
        col.addView(slider(c, "Follow-through", 0, 2, 0.05, d.optDouble("follow", 1), v -> String.format(Locale.US, "%.2f", v) + "×", "0 rides rigidly, 1 is left behind and catches up, more is flung",
                v -> host.setValue(id, "swing.follow", v, name + ": follow-through"), dp));
        if (!stiff) col.addView(slider(c, "Joints", 1, 8, 1, d.optDouble("segs", 4), v -> String.valueOf((int) v), "More joints make a longer, lazier wave down its length",
                v -> host.setValue(id, "swing.segs", (int) v, name + ": joints"), dp));
        else col.addView(slider(c, "Rattle room", 5, 180, 1, d.optDouble("limit", 80), v -> "±" + (int) v + "°", "How far it may swing before it knocks and bounces back",
                v -> host.setValue(id, "swing.limit", (int) v, name + ": rattle room"), dp));
        col.addView(slider(c, "Breeze", 0, 2.5, 0.05, d.optDouble("wind", 1), v -> v < 0.03 ? "ignores it" : String.format(Locale.US, "%.2f", v) + "×", "How much the wind moves it",
                v -> host.setValue(id, "swing.wind", v, name + ": breeze"), dp));
        if (!stiff) col.addView(slider(c, "Flutter", 0, 1, 0.02, d.optDouble("flutter", 0), v -> String.valueOf(Math.round(v * 100)), "A fast shiver in the wind: feathers, leaves, ribbons",
                v -> host.setValue(id, "swing.flutter", v, name + ": flutter"), dp));
        col.addView(slider(c, "Idle wag", 0, 0.3, 0.01, d.optDouble("wag", 0), v -> String.valueOf(Math.round(v * 100)), "A small movement of its own when nothing else is happening",
                v -> host.setValue(id, "swing.wag", v, name + ": idle wag"), dp));
        LinearLayout stop = new LinearLayout(c);
        stop.addView(chip(c, "Stop it swinging", false, "Take the swinging off this part", dp, v -> host.remove(id, "swing", name + ": stop swinging")));
        col.addView(scroll(c, stop));
    }

    // ── small pieces ──────────────────────────────────────────────────────────────────────────────

    interface Fmt {
        String of(double v);
    }

    interface Commit {
        void to(double v);
    }

    static View slider(Context c, String label, double min, double max, double step, double value, Fmt fmt, String hover, Commit commit, float dp) {
        return slider(c, label, min, max, step, value, fmt, hover, commit, null, dp);
    }

    /** As above, and {@code live} is told on every move of the finger (a preview that makes no undo step). */
    static View slider(Context c, String label, double min, double max, double step, double value, Fmt fmt, String hover, Commit commit, Commit live, float dp) {
        // the pilot's .sl row: label column, the track, value column, on one line
        LinearLayout box = new LinearLayout(c);
        box.setGravity(android.view.Gravity.CENTER_VERTICAL);
        box.setMinimumHeight(Math.round(RoomLook.SLIDER_MIN_H_DP * dp));
        TextView l = text(c, label, RoomLook.SLIDER_LABEL_SP, Studio.INK_DIM);
        l.setSingleLine(true);
        l.setEllipsize(android.text.TextUtils.TruncateAt.END);
        TextView val = text(c, fmt.of(value), RoomLook.SLIDER_VALUE_SP, Studio.INK);
        com.fadcam.ui.type.Type.mono(val, com.fadcam.ui.type.Type.MEDIUM);
        val.setGravity(android.view.Gravity.END);
        val.setSingleLine(true);
        // the label column is the pilot's 104 dp, and grows (to 150 dp) for a name that needs it: "Shoulder sensitivity" ended in dots (look part 3)
        int labelW = Math.max(Math.round(RoomLook.SLIDER_LABEL_DP * dp), Math.min(Math.round(150 * dp), (int) Math.ceil(l.getPaint().measureText(label)) + Math.round(4 * dp)));
        box.addView(l, new LinearLayout.LayoutParams(labelW, ViewGroup.LayoutParams.WRAP_CONTENT));
        final int steps = (int) Math.round((max - min) / step);
        SeekBar sb = new SeekBar(c);
        sb.setMax(steps);
        sb.setProgress((int) Math.round((Math.max(min, Math.min(max, value)) - min) / step));
        sb.getProgressDrawable().setTint(Studio.ARMED);
        sb.getThumb().setTint(Studio.ARMED);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean user) {
                val.setText(fmt.of(min + p * step));
                if (live != null && user) live.to(min + p * step);
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                commit.to(min + s.getProgress() * step);          // one undo step, when the finger lifts
            }
        });
        LinearLayout.LayoutParams sbp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sbp.leftMargin = Math.round(4 * dp);
        sbp.rightMargin = Math.round(4 * dp);
        box.addView(sb, sbp);
        // the value column is as wide as the widest value this slider can say (words like "crouched 82%" were cut at 44 dp), fixed so
        // the track never jumps while the finger moves
        float widest = 0;
        for (int i = 0; i <= 8; i++) widest = Math.max(widest, val.getPaint().measureText(fmt.of(min + (max - min) * i / 8.0)));
        int valW = Math.max(Math.round(RoomLook.SLIDER_VALUE_DP * dp), (int) Math.ceil(widest) + Math.round(2 * dp));
        box.addView(val, new LinearLayout.LayoutParams(valW, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (c.getResources().getConfiguration().smallestScreenWidthDp >= 600)        // a tablet: sliders stop at 320 dp (more columns, never wider controls)
            box.setLayoutParams(new LinearLayout.LayoutParams(Math.round(320 * dp), ViewGroup.LayoutParams.WRAP_CONTENT));      // (the 320 dp cap holds)
        TooltipCompat.setTooltipText(box, hover);
        box.setContentDescription(label + ": " + hover);
        return CardHands.slider(box, label, min, max, step, value, fmt.of(value), commit::to);
    }

    static View chip(Context c, String text, boolean on, String hover, float dp, View.OnClickListener tap) {
        return RoomChip.make(c, text, on, hover, tap);
    }

    static View scroll(Context c, LinearLayout row) {
        HorizontalScrollView hs = RoomChip.fadeEdges(new HorizontalScrollView(c));
        hs.addView(row);
        return hs;
    }

    static TextView label(Context c, String s, float dp) {
        TextView t = text(c, s, 12, Studio.INK_FAINT);
        t.setPadding(0, Math.round(10 * dp), 0, Math.round(6 * dp));
        return RoomType.label(t);
    }

    static TextView note(Context c, String s, float dp) {
        TextView t = text(c, s, RoomLook.NOTE_SP, Studio.INK_DIM);
        t.setPadding(0, Math.round(6 * dp), 0, Math.round(6 * dp));
        return t;
    }

    static TextView text(Context c, String s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return RoomType.body(t);
    }
}
