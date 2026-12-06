package cc.joycreator.avatar.ui;

import android.content.Context;
import android.widget.LinearLayout;

import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.LimbOps;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The limb card, from the pilot's armCard and limbWalk (al-cards.js), in two places like the pilot's: on Set up, what the
 * drawings are (resting pose, flip elbow/knee, copy, move the whole limb, remove, what it holds or wears); on Motion, how it bends
 * (elbow or hose, stretch, wobble, thickness, bend to reach, cross-fade, where the hand rests), whether an arm may become a foot,
 * whether a leg walks, its step timing, and the Showing now strip that says which drawing is on show this instant. Every control is
 * one named undo step (the edits are {@link LimbOps}).
 */
public final class LimbSections {
    private LimbSections() {
    }

    /** One edit of a limb, run inside one undo step: the whole file and the limb's own record. */
    public interface Edit {
        void run(JSONObject doc, JSONObject set) throws JSONException;
    }

    public interface Host {
        /** Runs {@code e} on the limb {@code setId} as ONE named undo step. */
        void limbEdit(String stepName, String setId, Edit e);

        /** Is "Move the whole arm" on (dragging a dot on the picture slides the whole limb)? */
        boolean movingWhole();

        void moveWhole(boolean on);

        /** Pick a picture to be carried by the end of this limb. */
        void addRider(String setId);

        /** Take this part in hand. */
        void openPart(String id);

        /** Go to Set up with this very drawing of the limb open. */
        void mend(String setId, String kidId);

        /** Look at this drawing of the limb (null: put it back). */
        void tryKid(String setId, String kidId);

        /** Guess pins again: every pin of this limb worked out from the art again, as one step (the pilot's arm row, item 23). */
        default void guessFan(String setId) {
        }

        /** Try this drawing: the character comes alive with ONLY this drawing of the limb, to see how it bends (the pilot's lockForce). */
        default void tryOnly(String setId, String kidId) {
        }
    }

    static boolean applies(CharacterDoc.Node n) {
        return n != null && LimbOps.isLimb(n.json);
    }

    private static String low(String s) {
        return s.toLowerCase(Locale.US);
    }

    // ── Set up ───────────────────────────────────────────────────────────────────────────────────

    /** {@code curId}: the drawing being looked at (the tried one), or null for the resting one. */
    static void setUp(Context c, LinearLayout col, CharacterDoc doc, CharacterDoc.Node set, String curId, Host host, ArrangeSections.Host more, float dp) {
        final String sid = set.id;
        final boolean leg = LimbOps.isLeg(set.json);
        final String[] pn = LimbOps.pinNames(set.json);
        final String limb = leg ? "leg" : "arm";
        List<JSONObject> kids = LimbOps.drawings(set.json);
        JSONObject cur = null;
        for (JSONObject k : kids) if (k.optString("id").equals(curId)) cur = k;
        if (cur == null) cur = LimbOps.resting(set.json);
        if (cur == null) return;
        final String cid = cur.optString("id");
        final boolean many = kids.size() > 1;
        int at = kids.indexOf(cur);
        col.addView(MotionSections.note(c, "Three pins" + (many ? " per drawing" : "") + ": " + low(pn[0]) + ", " + low(pn[1]) + ", " + low(pn[2])
                + ". Drag any that are off. The small round arrow turns the " + low(pn[1]) + " over.", dp));
        LinearLayout nav = new LinearLayout(c);
        if (many) {
            final String prev = kids.get((at + kids.size() - 1) % kids.size()).optString("id"), next = kids.get((at + 1) % kids.size()).optString("id");
            nav.addView(MotionSections.chip(c, "‹", false, "Previous drawing", dp, v -> host.tryKid(sid, prev)));
            nav.addView(MotionSections.chip(c, "›", false, "Next drawing", dp, v -> host.tryKid(sid, next)));
        }
        final boolean isRest = LimbOps.restId(set.json).equals(cid);
        nav.addView(MotionSections.chip(c, "Resting pose", isRest, "Use this drawing when the " + limb + " is left alone",
                dp, v -> host.limbEdit("Resting pose", sid, (d, s) -> LimbOps.setResting(s, cid))));
        final boolean flipped = cur.optJSONObject("limb") != null && cur.optJSONObject("limb").optBoolean("flip", false);
        nav.addView(MotionSections.chip(c, "Flip " + low(pn[1]), flipped, "Bend this drawing the other way",
                dp, v -> host.limbEdit("Flip " + low(pn[1]), sid, (d, s) -> LimbOps.flip(LimbOps.find(s, cid)))));
        nav.addView(MotionSections.chip(c, c.getString(com.fadcam.R.string.avatar_guess_pins), false,
                c.getString(com.fadcam.R.string.avatar_hover_guess_pins_again, limb), dp, v -> host.guessFan(sid)));     // beside Resting pose, as the pilot's (item 23)
        col.addView(MotionSections.scroll(c, nav));
        LinearLayout tryRow = new LinearLayout(c);
        tryRow.addView(RoomChip.go(RoomChip.make(c, c.getString(com.fadcam.R.string.avatar_try_this_drawing), false,
                c.getString(com.fadcam.R.string.avatar_hover_try_this_drawing, low(pn[2])), v -> host.tryOnly(sid, cid), com.fadcam.R.drawable.av_ic_play)));     // the pilot: go-coloured, with its play icon
        col.addView(MotionSections.scroll(c, tryRow));
        // (This drawing and the body is Arrange's, as the pilot's: PartsView.arrange)

        col.addView(MotionSections.label(c, "This " + limb, dp));
        LinearLayout act = new LinearLayout(c);
        act.addView(MotionSections.chip(c, "Copy this " + limb, false, leg
                ? "Another leg just like this one, a little along the body, with the next step timing. Copy it again for as many as you like."
                : "Another arm just like this one, a little along the body", dp, v -> {
            final String[] made = {null};
            host.limbEdit("Copy a limb", sid, (d, s) -> made[0] = LimbOps.copy(d, sid, new java.util.Random()));
            if (made[0] != null) host.openPart(made[0]);                  // (after the step: the copy is the part in hand, ready to slide)
        }));
        act.addView(MotionSections.chip(c, "Move the whole " + limb, host.movingWhole(), "On: drag the round dot on the picture to slide this limb, pins and all, to where it joins the body",
                dp, v -> host.moveWhole(!host.movingWhole())));
        if (LimbOps.removable(set.json))
            act.addView(RoomChip.make(c, "Remove", false, "Take this limb away. Undo brings it back.", v -> host.limbEdit("Remove a limb", sid, (d, s) -> {
                LimbOps.remove(d, sid);
            }), com.fadcam.R.drawable.av_ic_trash));
        col.addView(MotionSections.scroll(c, act));

        col.addView(MotionSections.label(c, leg ? "On its foot" : "In its hand", dp));
        LinearLayout hold = new LinearLayout(c);
        for (JSONObject r : LimbOps.riders(doc.json.optJSONObject("root"), set.json)) {
            final String rid = r.optString("id");
            hold.addView(MotionSections.chip(c, r.optString("name", rid), false, "Open " + r.optString("name", rid), dp, v -> host.openPart(rid)));
        }
        hold.addView(MotionSections.chip(c, leg ? "Add a foot or shoe" : "Add a hand, or a thing to hold", false,
                "A separate drawing carried by the end of this " + limb + ", turning with it", dp, v -> host.addRider(sid)));
        col.addView(MotionSections.scroll(c, hold));
    }

    // ── Motion ───────────────────────────────────────────────────────────────────────────────────

    /** {@code shownId}: the drawing on show this instant (null when not known). */
    static void motion(Context c, LinearLayout col, CharacterDoc doc, CharacterDoc.Node set, String shownId, Host host, float dp) {
        final String sid = set.id;
        final JSONObject js = set.json;
        final boolean leg = LimbOps.isLeg(js);
        final String[] pn = LimbOps.pinNames(js);
        final String limb = leg ? "leg" : "arm";
        final List<JSONObject> kids = LimbOps.drawings(js);
        final JSONObject rest = LimbOps.resting(js);
        if (rest == null) return;
        final JSONObject pick = js.optJSONObject("pick");
        final JSONObject cur = rest.optJSONObject("limb") == null ? new JSONObject() : rest.optJSONObject("limb");
        final boolean hose = LimbOps.isHose(js), many = kids.size() > 1;
        final boolean looped = pick != null && pick.has("loop");

        col.addView(MotionSections.label(c, "Showing now", dp));
        LinearLayout strip = new LinearLayout(c);
        for (int i = 0; i < kids.size(); i++) {
            final String kid = kids.get(i).optString("id");
            strip.addView(MotionSections.chip(c, (i + 1) + ". " + kids.get(i).optString("name", kid), kid.equals(shownId), "Drawing " + (i + 1)
                    + (kid.equals(LimbOps.restId(js)) ? " (the resting pose)" : "") + (kid.equals(shownId) ? ": showing this instant" : ""), dp, v -> { }));
        }
        col.addView(MotionSections.scroll(c, strip));
        LinearLayout fix = new LinearLayout(c);
        final String shown = shownId == null ? LimbOps.restId(js) : shownId;
        fix.addView(MotionSections.chip(c, "Flip " + low(pn[1]), false, "Bend the drawing that is showing right now the other way", dp,
                v -> host.limbEdit("Flip " + low(pn[1]), sid, (d, s) -> LimbOps.flip(LimbOps.find(s, shown)))));
        fix.addView(MotionSections.chip(c, "Mend its pins", false, "Go to Set up with this very drawing open", dp, v -> host.mend(sid, shown)));
        col.addView(MotionSections.scroll(c, fix));
        col.addView(MotionSections.note(c, "The cyan one is the drawing in use this instant. Move the character until the fault shows, then mend that drawing.", dp));

        col.addView(MotionSections.label(c, "How it bends", dp));
        LinearLayout bends = new LinearLayout(c);
        bends.addView(MotionSections.chip(c, "At the " + low(pn[1]), !hose, "Two stiff halves that fold at the " + low(pn[1]), dp, v -> host.limbEdit("Bends at the " + low(pn[1]), sid, (d, s) -> LimbOps.setHose(s, false))));
        bends.addView(MotionSections.chip(c, "Like a hose", hose, "No " + low(pn[1]) + ": it bows along its whole length, and can stretch. Old-cartoon arms, ropes, tentacles, a beam between two points", dp,
                v -> host.limbEdit("Bends like a hose", sid, (d, s) -> LimbOps.setHose(s, true))));
        col.addView(MotionSections.scroll(c, bends));
        if (many)
            col.addView(WalkSections.tick(c, "These drawings are frames of a loop", looped, "On: one " + limb + " that plays through its drawings as it moves (a glowing or flickering " + limb + "). Off: each drawing is the " + limb + " at a different angle", dp,
                    v -> host.limbEdit("Frames of a loop", sid, (d, s) -> LimbOps.setLoop(s, v ? 12 : 0))));
        if (looped)
            col.addView(MotionSections.slider(c, "Loop speed", 1, 30, 1, pick.optDouble("loop", 12), v -> Math.round(v) + " a second", "How many frames a second it plays",
                    v -> host.limbEdit("Loop speed", sid, (d, s) -> LimbOps.setLoop(s, (int) Math.round(v))), dp));
        boolean bendAll = true;
        for (JSONObject k : kids) if (k.optJSONObject("limb") != null && !k.optJSONObject("limb").optBoolean("bend", true)) bendAll = false;
        col.addView(WalkSections.tick(c, "Bend to reach", bendAll, "Off: the drawing only swings from the " + low(pn[0]), dp,
                v -> host.limbEdit("Bend to reach", sid, (d, s) -> LimbOps.setBend(s, v))));
        if (many && !looped) {
            col.addView(WalkSections.tick(c, "Swap drawings", pick == null || pick.optBoolean("swap", true), "Off: always the resting drawing, bent", dp,
                    v -> host.limbEdit("Swap drawings", sid, (d, s) -> s.getJSONObject("pick").put("swap", v))));
            col.addView(MotionSections.slider(c, "Cross-fade", 0, 300, 10, pick == null ? 110 : pick.optDouble("fade", 110), v -> v < 1 ? "cut" : Math.round(v) + " ms", "How softly one drawing gives way to the next",
                    v -> host.limbEdit("Cross-fade", sid, (d, s) -> LimbOps.setFade(s, (int) Math.round(v))), dp));
        }
        col.addView(MotionSections.slider(c, "Stretch", 0, hose ? 300 : 40, 1, Math.round(cur.optDouble("stretch", 0.12) * 100), v -> Math.round(v) + "%",
                "How far past its drawn length the " + limb + " may stretch to reach", v -> host.limbEdit("Stretch", sid, (d, s) -> LimbOps.setAll(s, "stretch", v / 100)), dp));
        if (hose) {
            col.addView(MotionSections.slider(c, "When the " + low(pn[2]) + " is close", 0, 100, 1, Math.round(cur.optDouble("give", 0) * 100), v -> v < 34 ? "it bows" : v > 66 ? "it shrinks" : "a bit of both",
                    "A hose keeps its length and bows out. A beam of light just gets shorter.", v -> host.limbEdit("Hose give", sid, (d, s) -> LimbOps.setAll(s, "give", v / 100)), dp));
            col.addView(MotionSections.slider(c, "Always arcs", 0, 40, 1, Math.round(cur.optDouble("bow", 0) * 100), v -> v < 1 ? "straight" : Math.round(v) + "%",
                    "A curve it keeps even at full reach", v -> host.limbEdit("Always arcs", sid, (d, s) -> LimbOps.setAll(s, "bow", v / 100)), dp));
            col.addView(MotionSections.slider(c, "Wobble", 0, 24, 1, cur.optDouble("wave", 0), v -> v < 1 ? "none" : Math.round(v) + " px",
                    "A wave that runs along it: a wiggly noodle, a crackling arc", v -> host.limbEdit("Wobble", sid, (d, s) -> LimbOps.setAll(s, "wave", Math.round(v))), dp));
            col.addView(MotionSections.slider(c, "Thickness", 30, 400, 5, Math.round(cur.optDouble("thick", 1) * 100), v -> Math.round(v) + "%",
                    "Make the whole limb fatter or thinner without redrawing it", v -> host.limbEdit("Thickness", sid, (d, s) -> LimbOps.setAll(s, "thick", v / 100)), dp));
        } else
            col.addView(MotionSections.slider(c, low(pn[1]).substring(0, 1).toUpperCase(Locale.US) + low(pn[1]).substring(1) + " softness", 5, 60, 1, Math.round(cur.optDouble("soft", 0.3) * 100), v -> Math.round(v) + "%",
                    "A soft " + low(pn[1]) + " curves like a noodle; a hard one creases", v -> host.limbEdit("Softness", sid, (d, s) -> LimbOps.setAll(s, "soft", v / 100)), dp));
        col.addView(WalkSections.tick(c, "Choose where the " + low(pn[2]) + " rests", pick != null && pick.has("restAt"),
                "Off: it rests where it was drawn. On: drag the amber pin to where it should hang when left alone.", dp,
                v -> host.limbEdit("Where it rests", sid, (d, s) -> LimbOps.setRestAt(s, v))));
        if (leg && !hose)
            col.addView(WalkSections.tick(c, "Foot bar (heel to toe)", cur.has("foot"), "Tells it where the sole is. The foot then stays level instead of tipping with the shin, and rolls from heel to toe as it walks. Drag the two green pins to the heel and the toe.", dp,
                    v -> host.limbEdit("Foot bar", sid, (d, s) -> LimbOps.setFootBar(s, v))));

        walking(c, col, doc, set, host, dp);
    }

    private static void walking(Context c, LinearLayout col, CharacterDoc doc, CharacterDoc.Node set, Host host, float dp) {
        final String sid = set.id;
        final JSONObject js = set.json;
        final boolean leg = LimbOps.isLeg(js);
        final boolean isRole = "legL".equals(set.role) || "legR".equals(set.role);
        final boolean walks = LimbOps.walksOn(js);
        col.addView(MotionSections.label(c, "Walking", dp));
        if (!leg) {
            final List<String> pair = new ArrayList<>();                      // the two body arms go together
            if ("armL".equals(set.role) || "armR".equals(set.role)) {
                for (String r : new String[]{"armL", "armR"}) {
                    final String[] hit = {null};
                    doc.walk((n, dd, p) -> {
                        if (hit[0] == null && r.equals(n.role) && "reach".equals(n.pickBy)) hit[0] = n.id;
                    });
                    if (hit[0] != null) pair.add(hit[0]);
                }
            }
            if (pair.isEmpty()) pair.add(sid);
            col.addView(WalkSections.tick(c, pair.size() > 1 ? "These arms can become feet" : "This arm can become a foot", walks,
                    "When the ground comes within reach of the hand (the body tipped onto all fours, say) the hand plants and steps like a foot. Lifted out of reach, it is a hand again. Nothing else to set.", dp,
                    v -> host.limbEdit("Arms can become feet", sid, (d, s) -> {
                        List<JSONObject> arms = new ArrayList<>();
                        for (String id : pair) arms.add(LimbOps.find(d.getJSONObject("root"), id));
                        LimbOps.setArmsWalk(arms, v);
                    })));
        } else if (!isRole)
            col.addView(WalkSections.tick(c, "This leg walks", walks, "Off: it only hangs where it was drawn", dp, v -> host.limbEdit("A leg walks", sid, (d, s) -> LimbOps.setLegWalks(s, v))));
        if (!walks) return;
        col.addView(MotionSections.slider(c, "Step timing", 0, 95, 5, Math.round(LimbOps.phase(js) * 100), v -> v < 1 ? "first" : Math.round(v) + "% round",
                "Its place in the round of steps. Feet with the same timing step together; the others take turns in order. Two legs: 0 and 50. Four: 0, 25, 50, 75. A long row: spread them out and they move as a wave.",
                v -> host.limbEdit("Step timing", sid, (d, s) -> LimbOps.setPhase(s, Math.round(v) / 100.0)), dp));
        JSONObject w = js.optJSONObject("pick") == null ? null : js.optJSONObject("pick").optJSONObject("walk");
        if (leg)
            col.addView(WalkSections.tick(c, "Lets go when lifted", w != null && w.optBoolean("lift", false), "On: lifted out of reach of the ground this leg hangs free, and plants again when it can reach. For the front legs of something that rears up.", dp,
                    v -> host.limbEdit("A leg lets go", sid, (d, s) -> LimbOps.setWalkValue(s, "lift", v))));
        else
            col.addView(MotionSections.slider(c, "Wrist above the ground", 0, 60, 1, w == null ? 0 : w.optDouble("palm", 0), v -> Math.round(v) + " px",
                    "How high the wrist pin stays when the hand is planted, so the palm or knuckles rest on the ground and do not sink into it",
                    v -> host.limbEdit("Wrist above the ground", sid, (d, s) -> LimbOps.setWalkValue(s, "palm", Math.round(v))), dp));
    }
}
