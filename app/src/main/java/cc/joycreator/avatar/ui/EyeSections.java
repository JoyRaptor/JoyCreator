package cc.joycreator.avatar.ui;


import com.fadcam.ui.dialogkit.JoyToast;
import android.content.Context;
import android.widget.LinearLayout;

import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.Lids;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Set up, the eyes (the pilot's Eyes card): how far the pupils travel when the eyes look aside, and the blinking: by itself or not,
 * how often, whether the eyes get there before the head, and a Blink now to see it. Every control is one named undo step.
 */
final class EyeSections {
    private EyeSections() {
    }

    /** Is this part one of the eyes (so this card applies)? */
    static boolean isEye(CharacterDoc.Node n) {
        String r = n.role;
        return "eyeL".equals(r) || "eyeR".equals(r) || "pupil".equals(r) || "eyeball".equals(r) || "blink".equals(r);
    }

    private static void pupils(CharacterDoc.Node n, List<CharacterDoc.Node> out) {
        if ("pupil".equals(n.role) && n.json.optJSONObject("look") != null) out.add(n);
        for (CharacterDoc.Node k : n.kids) pupils(k, out);
    }

    static void add(Context c, LinearLayout col, CharacterDoc doc, MotionSections.Host host, List<CharacterDoc.Node> eyesHere, float dp) {
        JSONObject st = doc.json.optJSONObject("settings");
        if (st == null) return;
        lids(c, col, doc, host, eyesHere, dp);                                       // the eye card is Eyelids, as the pilot's (audit item 24)
    }

    /** Looking and Blinking: the pilot's eyes card keeps them for Motion ('motion' sections), so they are on an eye's Motion card. */
    static void motion(Context c, LinearLayout col, CharacterDoc doc, MotionSections.Host host, float dp) {
        JSONObject st = doc.json.optJSONObject("settings");
        if (st == null) return;
        List<CharacterDoc.Node> pup = new ArrayList<>();
        pupils(doc.root, pup);
        col.addView(MotionSections.label(c, "Looking", dp));
        if (!pup.isEmpty()) {
            final List<Object[]> all = new ArrayList<>();
            col.addView(MotionSections.slider(c, "Pupils move", 0, 14, 0.5, pup.get(0).json.optJSONObject("look").optDouble("rx", 0), v -> String.format(Locale.US, "%.1f px", v),
                    "How far a pupil slides when the eyes look to the side", v -> {
                        List<Object[]> items = new ArrayList<>();
                        for (CharacterDoc.Node p : pup) {
                            items.add(new Object[]{p.id, "look.rx", v});
                            items.add(new Object[]{p.id, "look.ry", Math.round(v * 0.65 * 10) / 10.0});
                        }
                        host.setMany("Pupils move", items);
                    }, dp));
        }
        col.addView(MotionSections.label(c, "Blinking", dp));
        col.addView(WalkSections.tick(c, "Blink by itself", st.optBoolean("blinkAuto", true), "Uneven, like a living thing: sometimes twice", dp, v -> host.setValue(null, "settings.blinkAuto", v, "Blink by itself")));
        col.addView(MotionSections.slider(c, "About every", 1.5, 9, 0.1, st.optDouble("blinkEvery", 3.6), v -> String.format(Locale.US, "%.1f s", v), "How often it blinks by itself",
                v -> host.setValue(null, "settings.blinkEvery", Math.round(v * 10) / 10.0, "Blink rate"), dp));
        col.addView(WalkSections.tick(c, "Eyes lead the head", st.optBoolean("eyesLead", true), "The eyes get there first, then the head follows", dp, v -> host.setValue(null, "settings.eyesLead", v, "Eyes lead the head")));
        col.addView(WalkSections.tick(c, "Hold the blink", host.blinkHeld(), "Keep the eyes shut, to see where the blink drawing sits", dp, host::holdBlink));
        LinearLayout row = new LinearLayout(c);
        final int off = host.blinkOffPx();
        if (off > 0) row.addView(MotionSections.chip(c, "Centre the blink on the eye", false, "At this angle the blink drawing sits " + off + " px to one side of the pupil. Slide it onto the eye.", dp, v -> host.centreBlink()));
        row.addView(MotionSections.chip(c, "Blink now", false, "See it blink", dp, v -> host.blinkNow()));
        col.addView(MotionSections.scroll(c, row));
    }

    static void collectEyes(CharacterDoc.Node n, List<CharacterDoc.Node> out) {
        if (("eyeL".equals(n.role) || "eyeR".equals(n.role)) && !"art".equals(n.type) && !n.hidden) out.add(n);
        for (CharacterDoc.Node k : n.kids) collectEyes(k, out);
    }

    /** The pilot's Eyelids block: add them, invisible or drawn, how far they reach, blink by closing them, tilt one eye the other way, remove. */
    private static void lids(Context c, LinearLayout col, CharacterDoc doc, MotionSections.Host host, List<CharacterDoc.Node> eyesHere, float dp) {
        col.addView(MotionSections.label(c, "Eyelids", dp));
        final String mode = Lids.mode(doc.json.optJSONObject("root"));
        if (mode == null) {
            col.addView(MotionSections.note(c, "An upper lid that comes down (relaxed), tilts (angry, or sad), and a lower lid that pushes up like a cheek (cheery). No art needed.", dp));
            LinearLayout r = new LinearLayout(c);
            r.addView(MotionSections.chip(c, "Add eyelids", false, "Give every eye an upper and a lower lid, made for you", dp, v -> host.addLids(null)));
            col.addView(MotionSections.scroll(c, r));
            return;
        }
        final JSONObject root = doc.json.optJSONObject("root");
        final boolean white = Lids.hasWhite(root);
        col.addView(RoomSeg.make(c, "The lids are", new RoomSeg.Option[]{      // the pilot's labelled choice, in the card's label column
                new RoomSeg.Option("cut", "Invisible", "The lid hides the eye where it is, so the face painted underneath shows", com.fadcam.R.drawable.av_ic_lids_cut),
                new RoomSeg.Option("drawn", "Drawn", white ? "A skin-coloured lid, kept inside the white of the eye" : "Needs a layer for the white of the eye to stay inside", com.fadcam.R.drawable.av_ic_lids_drawn)},
                mode, v -> {
                    if ("drawn".equals(v) && !white) JoyToast.warn(c, c.getString(com.fadcam.R.string.avatar_drawn_lids_need_white), android.widget.Toast.LENGTH_SHORT).show();
                    else if (!v.equals(mode)) host.addLids(v);
                }));
        final double[] tr = host.lidTry();                                          // the pilot's Try sliders: the lids move on the stage, no undo step
        col.addView(MotionSections.slider(c, c.getString(com.fadcam.R.string.avatar_try_relaxed), 0, 1, 0.02, tr[0], v -> Math.round(v * 100) + "%",
                c.getString(com.fadcam.R.string.avatar_hover_try_relaxed), v -> {
                }, v -> host.tryLids(v, host.lidTry()[1], host.lidTry()[2]), dp));
        col.addView(MotionSections.slider(c, c.getString(com.fadcam.R.string.avatar_try_angry_sad), -1, 1, 0.05, tr[1],
                v -> v > 0.05 ? c.getString(com.fadcam.R.string.avatar_try_angry) : v < -0.05 ? c.getString(com.fadcam.R.string.avatar_try_sad) : c.getString(com.fadcam.R.string.avatar_try_level),
                c.getString(com.fadcam.R.string.avatar_hover_try_tilt), v -> {
                }, v -> host.tryLids(host.lidTry()[0], v, host.lidTry()[2]), dp));
        col.addView(MotionSections.slider(c, c.getString(com.fadcam.R.string.avatar_try_cheery), 0, 1, 0.02, tr[2], v -> Math.round(v * 100) + "%",
                c.getString(com.fadcam.R.string.avatar_hover_try_cheery), v -> {
                }, v -> host.tryLids(host.lidTry()[0], host.lidTry()[1], v), dp));
        col.addView(MotionSections.slider(c, "Tilt reach", 0, 45, 1, Lids.tilt(root), v -> String.format(Locale.US, "%d\u00b0", Math.round(v)), "How far the lid can tilt",
                v -> host.setLidReach(false, Math.round(v)), dp));
        col.addView(MotionSections.slider(c, "Cheek reach", 0, 150, 1, Lids.cheekPct(root), v -> Math.round(v) + "%", "How far the lower lid can rise",
                v -> host.setLidReach(true, Math.round(v)), dp));
        JSONObject st = doc.json.optJSONObject("settings");
        col.addView(WalkSections.tick(c, "Blink by closing the lids", st != null && st.optBoolean("blinkLids", false), "Off: a blink swaps to the blink drawing",
                dp, v -> host.setValue(null, "settings.blinkLids", v, "Blink by closing the lids")));
        LinearLayout row = new LinearLayout(c);
        List<CharacterDoc.Node> eyes = eyesHere;                                   // the eyes of the angle on show, as the pilot's: one chip each
        if (eyes == null) {                                                         // a head with no angles to tell apart: every eye, one chip per side
            eyes = new ArrayList<>();
            collectEyes(doc.root, eyes);
        }
        LinearLayout tilt = new LinearLayout(c);
        for (CharacterDoc.Node e : AngleFeatures.onePerRole(eyes)) {
            boolean has = false;
            for (CharacterDoc.Node k : e.kids) if (k.json.optJSONObject("lid") != null) has = true;
            if (has) tilt.addView(RoomChip.make(c, ("eyeR".equals(e.role) ? "Right eye" : "eyeL".equals(e.role) ? "Left eye" : RoleNames.of(e.role, e.name)) + ": tilt the other way",
                    e.json.optBoolean("lidFlip", false), "If this eye tilts the wrong way at this angle, turn it over", v -> host.flipLids(e.id), com.fadcam.R.drawable.av_ic_flip));
        }
        if (tilt.getChildCount() > 0) {                                               // the pilot's line, once, before the tilt chips
            col.addView(MotionSections.note(c, c.getString(com.fadcam.R.string.avatar_lids_pair_note), dp));
            col.addView(MotionSections.scroll(c, tilt));
        }
        final boolean shown = host.lidsShown();                                     // the pilot's Show the lids, beside Remove eyelids
        row.addView(RoomChip.make(c, c.getString(com.fadcam.R.string.avatar_show_lids), shown, c.getString(com.fadcam.R.string.avatar_hover_show_lids),
                v -> host.showLids(!shown), com.fadcam.R.drawable.av_ic_eye));
        row.addView(RoomChip.make(c, "Remove eyelids", false, "Take the made eyelids off again", v -> host.removeLids(), com.fadcam.R.drawable.av_ic_trash));
        col.addView(MotionSections.scroll(c, row));
    }
}
