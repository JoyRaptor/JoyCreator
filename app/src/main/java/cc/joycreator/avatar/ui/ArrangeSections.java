package cc.joycreator.avatar.ui;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;

import cc.joycreator.avatar.file.BodyAngles;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.LimbOps;
import cc.joycreator.avatar.file.PartOps;
import cc.joycreator.avatar.file.Stack;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The cards of any part that are not about one limb (PARITY rows 9, 18, 19, 23), from the pilot's al-cards.js and al-stack.js:
 * a drawing against the body, a limb that comes round, masks, carried by, its looks, Mirror. Each control is one named undo step
 * (the edits are {@link PartOps}); every control has a hover label.
 */
final class ArrangeSections {
    private ArrangeSections() {
    }

    interface Host {
        /** Runs {@code e} on part {@code nodeId} as ONE named undo step. */
        void partEdit(String stepName, String nodeId, LimbSections.Edit e);

        /** Look at one drawing of a set on the stage without a step; null puts it back. */
        void tryDrawing(String setId, String kidId);

        /** Pick a picture from the phone and put it in this look. */
        void changePicture(String lookId);

        /** Where the part is when everything under it is drawn: [x0, y0, x1, y1], or null. */
        double[] bounds(String id);

        /** After the card changed what it shows (a look tried, a part chosen): draw the card again. */
        void again();
    }

    private static String nameOf(JSONObject n) {
        String s = n.optString("name");
        return s.isEmpty() ? n.optString("id") : s;
    }

    // ── row 9: a drawing of a limb against the body ──────────────────────────────────────────────

    /** "This drawing and the body": In front / Behind / Half and half, with which end is behind and where it changes over. */
    static void drawingAndBody(Context c, LinearLayout col, CharacterDoc doc, CharacterDoc.Node set, JSONObject cur, Host host, float dp) {
        final JSONObject torso = PartOps.find(doc.json.optJSONObject("root"), roleId(doc, "torso"));
        if (torso == null || cur == null) return;
        final String sid = set.id, cid = cur.optString("id"), tid = torso.optString("id");
        final boolean leg = LimbOps.isLeg(set.json);
        final String[] pn = LimbOps.pinNames(set.json);
        final String mode = PartOps.side(cur);
        col.addView(MotionSections.label(c, "This drawing and the body", dp));
        LinearLayout seg = new LinearLayout(c);
        seg.addView(MotionSections.chip(c, "In front", PartOps.FRONT.equals(mode), "The whole drawing is in front of the body", dp,
                v -> host.partEdit("Where this drawing sits", sid, (d, s) -> PartOps.setSide(LimbOps.find(s, cid), tid, PartOps.FRONT))));
        seg.addView(MotionSections.chip(c, "Behind", PartOps.BEHIND.equals(mode), "The whole drawing passes behind the body", dp,
                v -> host.partEdit("Where this drawing sits", sid, (d, s) -> PartOps.setSide(LimbOps.find(s, cid), tid, PartOps.BEHIND))));
        seg.addView(MotionSections.chip(c, "Half and half", PartOps.HALF.equals(mode), "It comes round the body: one end behind it, the other end in front", dp,
                v -> host.partEdit("Where this drawing sits", sid, (d, s) -> PartOps.setSide(LimbOps.find(s, cid), tid, PartOps.HALF))));
        col.addView(MotionSections.scroll(c, seg));
        JSONObject sp = cur.optJSONObject("zSplit");
        if (sp == null) return;
        final String limb = leg ? "leg" : "arm";
        col.addView(MotionSections.label(c, "Behind is the", dp));
        LinearLayout end = new LinearLayout(c);
        final boolean tip = "tip".equals(sp.optString("behind"));
        end.addView(MotionSections.chip(c, pn[0], !tip, "The " + pn[0].toLowerCase(Locale.US) + " end is behind the body, the " + pn[2].toLowerCase(Locale.US) + " in front", dp,
                v -> host.partEdit("Which end is behind", sid, (d, s) -> PartOps.setSplitEnd(LimbOps.find(s, cid), "root"))));
        end.addView(MotionSections.chip(c, pn[2], tip, "The " + pn[2].toLowerCase(Locale.US) + " end is behind the body, the " + pn[0].toLowerCase(Locale.US) + " in front", dp,
                v -> host.partEdit("Which end is behind", sid, (d, s) -> PartOps.setSplitEnd(LimbOps.find(s, cid), "tip"))));
        col.addView(MotionSections.scroll(c, end));
        col.addView(MotionSections.slider(c, "Changes over at", 10, 90, 1, Math.round(sp.optDouble("at", 0.5) * 100),
                v -> v < 40 ? "near " + pn[0].toLowerCase(Locale.US) : v > 60 ? "near " + pn[2].toLowerCase(Locale.US) : pn[1].toLowerCase(Locale.US),
                "Where along it the drawing goes from behind the body to in front",
                v -> host.partEdit("Changes over at", sid, (d, s) -> PartOps.setSplitAt(LimbOps.find(s, cid), v)), dp));
        col.addView(MotionSections.note(c, "Put the change-over where the " + limb + " is clear of the body (usually the " + pn[1].toLowerCase(Locale.US) + ") and it cannot be seen.", dp));
    }

    private static String roleId(CharacterDoc doc, String role) {
        final String[] id = {""};
        doc.walk((n, d, p) -> {
            if (id[0].isEmpty() && role.equals(n.role)) id[0] = n.id;
        });
        return id[0];
    }

    /** "The hand comes in front" and "Comes in front from", for a limb that is behind another part (the stack's word is "under"). */
    static void comesRound(Context c, LinearLayout col, CharacterDoc doc, CharacterDoc.Node node, JSONObject z, StackHost host, float dp) {
        if (z == null || !"under".equals(z.optString("how")) || !LimbOps.isLimb(node.json)) return;
        final String end = LimbOps.isLeg(node.json) ? "foot" : "hand";
        JSONObject tn = PartOps.find(doc.json.optJSONObject("root"), z.optString("of"));
        final String tnm = tn == null ? "it" : nameOf(tn);
        final boolean on = z.has("tip");
        col.addView(WalkSections.tick(c, "The " + end + " comes in front", on, "The near end stays behind " + tnm + " and the " + end + " passes in front of it, like an arm coming round", dp,
                v -> host.stack("The " + end + " in front of " + tnm, node.id, (ch, pid, n, drawn) -> PartOps.setTipFront(Stack.getZ(ch, pid, n), v))));
        if (on)
            col.addView(MotionSections.slider(c, "Comes in front from", 10, 90, 1, Math.round(z.optDouble("tip", 0.5) * 100),
                    v -> v < 40 ? "near the top" : v > 60 ? "near the " + end : "the middle",
                    "Where along it the drawing goes from behind to in front. Put it where the limb is clear of the other part.",
                    v -> host.stack("Comes in front from", node.id, (ch, pid, n, drawn) -> PartOps.setTipAt(Stack.getZ(ch, pid, n), v)), dp));
    }

    interface StackHost {
        void stack(String stepName, String nodeId, Stack.Step step);
    }

    // ── row 18: masks ────────────────────────────────────────────────────────────────────────────

    static void masks(Context c, LinearLayout col, CharacterDoc doc, CharacterDoc.Node n, Host host, float dp) {
        final String nid = n.id;
        col.addView(MotionSections.label(c, "Masks", dp));
        org.json.JSONArray clips = n.json.optJSONArray("clips");
        final JSONObject root = doc.json.optJSONObject("root");
        boolean any = false;
        for (int i = 0; clips != null && i < clips.length(); i++) {
            final int at = i;
            final JSONObject q = clips.optJSONObject(i), by = q == null ? null : PartOps.find(root, q.optString("by"));
            if (by == null) continue;
            any = true;
            final String byId = by.optString("id");
            final String nm = nameOf(by);
            LinearLayout r = new LinearLayout(c);
            r.addView(MotionSections.text(c, q.optBoolean("cut") ? "Hidden where " + nm + " is" : "Shows only inside " + nm, 13, com.fadcam.ui.faditor.Studio.INK_DIM),
                    new LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            final boolean maskOnly = by.optBoolean("maskOnly");
            r.addView(MotionSections.chip(c, maskOnly ? "invisible" : "drawn", !maskOnly, "Is " + nm + " drawn as well, or only used as a mask?", dp,
                    v -> host.partEdit("Mask drawn or invisible", byId, (d, s) -> PartOps.setMaskDrawn(s, maskOnly))));
            r.addView(MotionSections.chip(c, "Remove", false, "Remove this mask", dp, v -> host.partEdit("Remove a mask", nid, (d, s) -> PartOps.removeMask(s, at))));
            col.addView(r);
        }
        if (!any)
            col.addView(MotionSections.note(c, "Keep this inside another shape (a pupil inside the white of an eye, teeth inside a mouth), or hide it where another shape is (an eyelid, a muzzle).", dp));
        LinearLayout add = new LinearLayout(c);
        add.addView(MotionSections.chip(c, "Show only inside…", false, "Pick the shape this must stay inside", dp, v -> pickMask(c, doc, n, false, host)));
        add.addView(MotionSections.chip(c, "Hide where…", false, "Pick the shape that hides this", dp, v -> pickMask(c, doc, n, true, host)));
        col.addView(MotionSections.scroll(c, add));
    }

    private static void pickMask(Context c, CharacterDoc doc, CharacterDoc.Node n, boolean cut, Host host) {
        final List<JSONObject> list = PartOps.maskCandidates(doc.json.optJSONObject("root"), n.json);
        final String title = cut ? "Hide “" + nameOf(n.json) + "” where which layer is?" : "Show “" + nameOf(n.json) + "” only inside which layer?";
        choose(c, title, list, ArrangeSections::nameOf, q -> host.partEdit(cut ? "Hide where a layer is" : "Show only inside a layer", n.id, (d, s) -> PartOps.addMask(s, q.optString("id"), cut)));
    }

    // ── row 21: the round shape, per layer ───────────────────────────────────────────────────────

    /** "On the round shape": only for a layer of a head that turns like a ball. Stays put / Painted on / Sticks out, flat, stands off, keeps its shape, on the back. */
    static void roundShape(Context c, LinearLayout col, CharacterDoc doc, CharacterDoc.Node n, Host host, float dp) {
        if (n.id.isEmpty() || PartOps.roundHead(doc.json.optJSONObject("root"), n.id) == null) return;
        final String nid = n.id;
        final String mode = PartOps.wrapMode(n.json);
        col.addView(MotionSections.label(c, "On the round shape", dp));
        LinearLayout seg = new LinearLayout(c);
        seg.addView(MotionSections.chip(c, "Stays put", mode.isEmpty(), "It does not move when the head turns", dp,
                v -> host.partEdit("Round shape: stays put", nid, (d, s) -> PartOps.setWrapMode(s, ""))));
        seg.addView(MotionSections.chip(c, "Painted on", PartOps.WRAP_ON.equals(mode), "It slides over the head as the head turns, and squashes toward the edge", dp,
                v -> host.partEdit("Round shape: painted on", nid, (d, s) -> PartOps.setWrapMode(s, PartOps.WRAP_ON))));
        seg.addView(MotionSections.chip(c, "Sticks out", PartOps.WRAP_OUT.equals(mode), "It rides the head's surface in one piece, and goes behind the head on the far side (ears, horns, hair)", dp,
                v -> host.partEdit("Round shape: sticks out", nid, (d, s) -> PartOps.setWrapMode(s, PartOps.WRAP_OUT))));
        col.addView(MotionSections.scroll(c, seg));
        if (mode.isEmpty()) return;
        if (PartOps.WRAP_OUT.equals(mode))
            col.addView(WalkSections.tick(c, "It lies flat against the head", n.json.optBoolean("flat"), "A disc or plate on the side of the head: thin from the front, round from the side", dp,
                    v -> host.partEdit("Lies flat", nid, (d, s) -> PartOps.setFlat(s, v))));
        col.addView(MotionSections.slider(c, "Stands off the surface", 0, 50, 1, Math.round(n.json.optDouble("lift", 0) * 100),
                v -> v < 1 ? "flat on it" : Math.round(v) + "%", "A nose stands off the face, so it moves further and shows in profile",
                v -> host.partEdit("Stands off", nid, (d, s) -> PartOps.setLift(s, v)), dp));
        if (PartOps.WRAP_ON.equals(mode) && !"art".equals(n.type))
            col.addView(MotionSections.slider(c, "Keeps its shape", 0, 100, 5, Math.round(n.json.optDouble("keep", 0.6) * 100),
                    v -> v < 3 ? "a sticker" : v > 97 ? "never squashes" : Math.round(v) + "%", "A sticker squashes and leans exactly as the surface does. A cartoon eye stays upright and only narrows as it nears the edge",
                    v -> host.partEdit("Keeps its shape", nid, (d, s) -> PartOps.setKeep(s, v)), dp));
        col.addView(WalkSections.tick(c, "It is on the back", n.json.optBoolean("back"), "A backpack, a tail, the back of the hair: it comes into view when the character is turned right round", dp,
                v -> host.partEdit("On the back", nid, (d, s) -> PartOps.setBack(s, v))));
    }

    // ── row 19: carried by, its looks ────────────────────────────────────────────────────────────

    static void carriedBy(Context c, LinearLayout col, CharacterDoc doc, CharacterDoc.Node n, Host host, float dp) {
        final JSONObject root = doc.json.optJSONObject("root");
        final List<JSONObject> hosts = PartOps.carriers(root, n.json);
        final JSONObject rd = n.json.optJSONObject("ride");
        if (hosts.isEmpty() && rd == null) return;
        final String nid = n.id;
        col.addView(MotionSections.label(c, "Carried by", dp));
        final JSONObject now = rd == null ? null : PartOps.find(root, rd.optString("of"));
        LinearLayout r = new LinearLayout(c);
        r.addView(MotionSections.chip(c, now == null ? "Nothing: it stays where it is" : carrierName(doc, now), now != null,
                "Choose what carries this part: the hand of an arm, the foot of a leg, or the tip of something that swings", dp, v -> {
                    List<JSONObject> opts = new ArrayList<>(hosts);
                    opts.add(0, null);
                    choose(c, "What carries “" + nameOf(n.json) + "”?", opts, q -> q == null ? "Nothing: it stays where it is" : carrierName(doc, q),
                            q -> host.partEdit("Carried by", nid, (d, s) -> PartOps.setCarrier(s, q == null ? null : q.optString("id"))));
                }));
        col.addView(MotionSections.scroll(c, r));
        if (rd == null) return;
        col.addView(MotionSections.slider(c, "Turns with it", 0, 100, 5, Math.round(rd.optDouble("turn", 1) * 100),
                v -> v < 5 ? "stays upright" : v > 95 ? "fully" : Math.round(v) + "%", "A hand turns with its arm. A lantern on a tail stays upright.",
                v -> host.partEdit("Turns with it", nid, (d, s) -> PartOps.setRide(s, "turn", v)), dp));
        col.addView(MotionSections.slider(c, "Loose wrist", 0, 100, 5, Math.round(rd.optDouble("loose", 0) * 100),
                v -> v < 5 ? "stiff" : v > 70 ? "floppy" : Math.round(v) + "%", "It lags behind the arm and overshoots when the arm stops, the way a real wrist does",
                v -> host.partEdit("Loose wrist", nid, (d, s) -> PartOps.setRide(s, "loose", v)), dp));
        final boolean front = rd.optBoolean("front");
        col.addView(WalkSections.tick(c, "Always in front", front, "Off: it goes behind the body when its arm does", dp,
                v -> host.partEdit("Always in front", nid, (d, s) -> PartOps.setRideFront(s, v))));
    }

    private static String carrierName(CharacterDoc doc, JSONObject q) {
        CharacterDoc.Node k = doc.find(q.optString("id"));
        return PartOps.carrierName(q, k == null || k.role.isEmpty() ? null : RoleNames.of(k.role, k.name));
    }

    /** Its looks: a drawing to look at, "Make this its usual look", "Change its picture". {@code tryingId}: the look being looked at. */
    static void looks(Context c, LinearLayout col, CharacterDoc doc, CharacterDoc.Node set, String tryingId, Host host, float dp) {
        if (!"set".equals(set.json.optString("type")) || set.kids.size() < 2) return;
        JSONObject pick = set.json.optJSONObject("pick");
        if (pick != null && !"default".equals(pick.optString("by", "default"))) return;       // only a part that swaps by look
        final String sid = set.id;
        final String restId = pick != null && pick.has("rest") ? pick.optString("rest") : set.kids.get(0).id;
        CharacterDoc.Node sel = null;
        for (CharacterDoc.Node k : set.kids) if (k.id.equals(tryingId)) sel = k;
        if (sel == null) sel = doc.find(restId) == null ? set.kids.get(0) : doc.find(restId);
        final CharacterDoc.Node look = sel;
        col.addView(MotionSections.label(c, "Its looks", dp));
        LinearLayout r = new LinearLayout(c);
        for (CharacterDoc.Node k : set.kids) {
            final String kid = k.id;
            r.addView(MotionSections.chip(c, nameOf(k.json) + (kid.equals(restId) ? " (usual)" : ""), kid.equals(look.id),
                    kid.equals(restId) ? "Its usual look" : "Look at this one on the picture", dp, v -> {
                        host.tryDrawing(sid, kid);
                        host.again();
                    }));
        }
        col.addView(MotionSections.scroll(c, r));
        LinearLayout act = new LinearLayout(c);
        if (!look.id.equals(restId))
            act.addView(MotionSections.chip(c, "Make this its usual look", false, "Show this look when the part is left alone", dp,
                    v -> host.partEdit("Usual look", sid, (d, s) -> PartOps.setUsualLook(s, look.id))));
        if (PartOps.pictureOf(look.json) != null)
            act.addView(MotionSections.chip(c, "Change its picture", false, "Put a different picture in this look. Its place, its button and its settings are kept.", dp,
                    v -> host.changePicture(look.id)));
        col.addView(MotionSections.scroll(c, act));
    }

    // ── row 23: Mirror ───────────────────────────────────────────────────────────────────────────

    static void mirror(Context c, LinearLayout col, CharacterDoc.Node n, Host host, float dp) {
        final boolean on = n.json.optBoolean("flip");
        final String nid = n.id;
        LinearLayout r = new LinearLayout(c);
        r.addView(MotionSections.chip(c, "Mirror", on, "Flip this part left to right (use one glove for both hands)", dp, v -> {
            final double[] b = host.bounds(nid);
            final double[] centre = b == null ? null : new double[]{(b[0] + b[2]) / 2, (b[1] + b[3]) / 2};
            host.partEdit("Mirror", nid, (d, s) -> PartOps.toggleMirror(s, centre));
        }));
        col.addView(MotionSections.scroll(c, r));
    }

    // ── row 33: the body's own angles ────────────────────────────────────────────────────────────

    private static String freshId(java.util.Random rnd) {
        return "n" + Long.toString((long) (rnd.nextDouble() * 60466176L), 36);
    }

    /** The body's own turn drawings: Give the body its own angles, Follows the head, Mirror the other side. One undo step each. */
    static void bodyAngles(Context c, LinearLayout col, CharacterDoc.Node n, Host host, float dp) {
        if (!"torso".equals(n.role)) return;
        final String nid = n.id;
        col.addView(MotionSections.label(c, "Its own turn drawings", dp));
        if (!BodyAngles.hasAngles(n.json)) {
            if (!"art".equals(n.type)) return;
            col.addView(MotionSections.note(c, "One drawing of the body for now. Give it its own angles (a front view, the other side) and it turns through them as the head turns, instead of only flipping.", dp));
            LinearLayout r = new LinearLayout(c);
            r.addView(MotionSections.chip(c, "Give the body its own angles", false, "The drawing you have becomes the first angle. Then add more, or mirror it.", dp, v ->
                    host.partEdit("Give the body its own angles", nid, (d, s) -> {
                        JSONObject st = d.optJSONObject("settings");
                        BodyAngles.giveOwnAngles(s, st == null ? "" : st.optString("facing"), freshId(new java.util.Random()));
                    })));
            col.addView(MotionSections.scroll(c, r));
            return;
        }
        col.addView(MotionSections.slider(c, "Follows the head", 0, 150, 5, BodyAngles.follows(n.json), v -> Math.round(v) + "%",
                "How far the body turns when the head turns all the way. Less than 100%: the head leads and the body follows a little.",
                v -> host.partEdit("Follows the head", nid, (d, s) -> BodyAngles.setFollows(s, (int) Math.round(v))), dp));
        final int auto = BodyAngles.mirroredCount(n.json);
        if (auto > 0 || BodyAngles.canMirrorOtherSide(n.json)) {
            LinearLayout r = new LinearLayout(c);
            if (auto > 0)
                r.addView(MotionSections.chip(c, "Remove the " + auto + " mirrored", false, "Take away the angles that were made by mirroring", dp,
                        v -> host.partEdit("Remove the mirrored angles", nid, (d, s) -> BodyAngles.removeMirrored(s))));
            else
                r.addView(MotionSections.chip(c, "Mirror the other side", false, "Make the missing side by flipping the drawings you have", dp, v ->
                        host.partEdit("Mirror the other side", nid, (d, s) -> {
                            java.util.Random rnd = new java.util.Random();
                            String[] ids = new String[s.optJSONArray("kids").length()];
                            for (int i = 0; i < ids.length; i++) ids[i] = freshId(rnd);
                            BodyAngles.mirrorOtherSide(s, ids);
                        })));
            col.addView(MotionSections.scroll(c, r));
        }
    }

    // ── a small list to choose from ──────────────────────────────────────────────────────────────

    interface Namer {
        String of(JSONObject q);
    }

    interface Chosen {
        void to(JSONObject q);
    }

    private static void choose(Context c, String title, List<JSONObject> list, Namer namer, Chosen done) {
        if (list.isEmpty()) {
            android.widget.Toast.makeText(c, com.fadcam.R.string.avatar_no_other_layer, android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        final String[] names = new String[list.size()];
        for (int i = 0; i < names.length; i++) names[i] = list.get(i) == null ? namer.of(null) : namer.of(list.get(i));
        new android.app.AlertDialog.Builder(c, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(title)
                .setItems(names, (dl, which) -> done.to(list.get(which)))
                .show();
    }
}
