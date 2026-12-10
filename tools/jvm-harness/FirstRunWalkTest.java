import cc.joycreator.avatar.file.FirstRunRule;
import cc.joycreator.avatar.file.FormatCheck;
import cc.joycreator.avatar.file.GuidedWalk;
import cc.joycreator.avatar.file.StarterOps;
import cc.joycreator.avatar.file.StarterSet;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * AVA-i (owner 12-10, door C + path B): the first-run door's rule, the walk-through's order and stop-any-time, the starter set
 * (the seam for AVA-i2), and the three picks on the real Topps and Pip files: each changes the character, keeps it moving, keeps
 * the format, and its pictures make an undo safe.
 */
public class FirstRunWalkTest {
    static int pass, fail;

    static void ok(boolean c, String what) {
        if (c) {
            pass++;
            System.out.println("PASS " + what);
        } else {
            fail++;
            System.out.println("FAIL " + what);
        }
    }

    static JSONObject asset(String path) throws Exception {
        return new JSONObject(new String(Files.readAllBytes(Paths.get("app/src/main/assets", path)), StandardCharsets.UTF_8));
    }

    /** What an undo step keeps: everything but the pictures (as RoomEdit.tree()). */
    static String tree(JSONObject doc) throws Exception {
        JSONObject o = new JSONObject();
        for (java.util.Iterator<String> it = doc.keys(); it.hasNext(); ) {
            String k = it.next();
            if (!"pictures".equals(k)) o.put(k, doc.get(k));
        }
        return o.toString();
    }

    /** Every drawing's picture is in the file. */
    static boolean picturesWhole(JSONObject doc) {
        JSONObject pics = doc.optJSONObject("pictures");
        final boolean[] whole = {true};
        walk(doc.optJSONObject("root"), n -> {
            if ("art".equals(n.optString("type")) && !n.optString("img").isEmpty() && (pics == null || !pics.has(n.optString("img")))) whole[0] = false;
        });
        return whole[0];
    }

    interface At { void at(JSONObject n); }

    static void walk(JSONObject n, At at) {
        if (n == null) return;
        at.at(n);
        JSONArray k = n.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) walk(k.optJSONObject(i), at);
    }

    static int count(JSONObject root) {
        final int[] c = {0};
        walk(root, n -> c[0]++);
        return c[0];
    }

    public static void main(String[] a) throws Exception {
        // ── 1. the first-run door's rule ──
        ok(FirstRunRule.showDoor(true, false, false, 0), "first visit (plain door, never shown, nothing of your own): the door shows");
        ok(!FirstRunRule.showDoor(true, false, true, 0), "second visit (the flag is set): no door");
        ok(!FirstRunRule.showDoor(true, false, false, 1), "a character of your own: no door");
        ok(!FirstRunRule.showDoor(false, false, false, 0), "a door that asked for something (a character, a scene, New): no door");
        ok(!FirstRunRule.showDoor(true, true, false, 0), "a launcher-style start (the older emulator tests): no door");

        // ── 2. the walk: body, face, colours, one at a time, stop any time ──
        GuidedWalk w = new GuidedWalk();
        ok(w.at() == GuidedWalk.Step.BODY && w.number() == 1 && w.open(), "the walk starts on the body (question 1)");
        ok(!w.picked(GuidedWalk.Step.FACE) && w.at() == GuidedWalk.Step.BODY, "a face before the body is refused (one question at a time)");
        ok(w.picked(GuidedWalk.Step.BODY) && w.at() == GuidedWalk.Step.FACE, "a body picked: the face is next");
        ok(w.picked(GuidedWalk.Step.FACE) && w.at() == GuidedWalk.Step.COLOURS, "a face picked: the colours are next");
        ok(w.picked(GuidedWalk.Step.COLOURS) && w.at() == GuidedWalk.Step.DONE && !w.open() && w.picks() == 3, "colours picked: done, three picks");
        ok(!w.picked(GuidedWalk.Step.COLOURS) && !w.keep(), "nothing is asked after the end");
        GuidedWalk s = new GuidedWalk();
        s.picked(GuidedWalk.Step.BODY);
        s.stop();
        ok(s.stopped() && !s.open() && !s.picked(GuidedWalk.Step.FACE) && s.picks() == 1, "Stop here after the body: stopped, no more questions, the body stays");
        GuidedWalk k = new GuidedWalk();
        ok(k.keep() && k.at() == GuidedWalk.Step.FACE && k.picks() == 0, "Keep this one: the next question without a change");
        GuidedWalk z = new GuidedWalk();
        z.stop();
        ok(z.stopped() && z.picks() == 0, "Stop before any pick (the character on the stage, Topps, already moves)");

        // ── 3. the starter set (the seam for AVA-i2) ──
        for (GuidedWalk.Step st : new GuidedWalk.Step[]{GuidedWalk.Step.BODY, GuidedWalk.Step.FACE, GuidedWalk.Step.COLOURS})
            ok(StarterSet.of(st).size() >= 2, st + ": at least two choices (" + StarterSet.of(st).size() + ")");
        ok(StarterSet.of(GuidedWalk.Step.DONE).isEmpty(), "nothing is offered at the end");
        for (StarterSet.Entry e : StarterSet.of(GuidedWalk.Step.BODY)) ok(e.asset != null && Files.exists(Paths.get("app/src/main/assets", e.asset)), "body " + e.id + ": its file ships in the app");
        for (StarterSet.Entry e : StarterSet.of(GuidedWalk.Step.FACE)) ok(e.asset != null && Files.exists(Paths.get("app/src/main/assets", e.asset)), "face " + e.id + ": its file ships in the app");

        // ── 4. the picks on the real files ──
        JSONObject topps = asset(StarterSet.TOPPS);
        topps.put("uid", "uid-of-mine");
        ok(StarterOps.moves(topps), "Topps moves before any pick (the walk starts on him)");
        int problemsBefore = FormatCheck.check(topps).size();

        // body: Pip
        JSONObject doc = topps;
        String before = tree(doc);
        Object picsBefore = doc.get("pictures");
        int picCount = doc.getJSONObject("pictures").length();
        StarterOps.useBody(doc, asset(StarterSet.PIP), "My character", "pip");
        JSONObject pip = asset(StarterSet.PIP);
        ok(!tree(doc).equals(before), "Body: Pip changes the character (an undo step is made: before and after differ)");
        ok(doc.getJSONObject("root").optString("id").equals(pip.getJSONObject("root").optString("id")), "...its body is Pip's");
        ok("uid-of-mine".equals(doc.optString("uid")) && "My character".equals(doc.optString("name")), "...it keeps its own uid and takes the walk's name");
        ok(doc.get("pictures") != picsBefore, "...the pictures are a NEW object (the stage reloads)");
        ok(doc.getJSONObject("pictures").length() == picCount + pip.getJSONObject("pictures").length(), "...holding the old pictures too (an Undo shows Topps whole)");
        ok(picturesWhole(doc) && StarterOps.moves(doc), "...every drawing has its picture and it moves");
        ok(FormatCheck.check(doc).size() <= Math.max(problemsBefore, FormatCheck.check(pip).size()), "...the format check finds nothing new (" + FormatCheck.check(doc) + ")");
        ok("pip".equals(doc.getJSONObject("starter").optString("body")), "...the walk's record says body pip");

        // undo, as RoomEdit restores the tree on the same pictures: Topps whole again
        JSONObject undone = new JSONObject(before);
        undone.put("pictures", doc.get("pictures"));
        ok(picturesWhole(undone) && StarterOps.moves(undone), "Undo of the body: the old tree finds every picture it needs");

        // face: Topps's face on Pip
        JSONObject pipHead = StarterOps.find(doc.getJSONObject("root"), "head");
        String headId = pipHead.optString("id"), attach = pipHead.optString("attach");
        double px0 = pipHead.getJSONObject("pivot").getDouble("x"), py0 = pipHead.getJSONObject("pivot").getDouble("y");
        int nodesBefore = count(doc.getJSONObject("root"));
        before = tree(doc);
        picsBefore = doc.get("pictures");
        JSONObject toppsSrc = asset(StarterSet.TOPPS);
        StarterOps.useFace(doc, toppsSrc, "topps-face");
        JSONObject head = StarterOps.find(doc.getJSONObject("root"), "head");
        JSONObject toppsHead = StarterOps.find(toppsSrc.getJSONObject("root"), "head");
        ok(!tree(doc).equals(before), "Face: Topps's face changes the character");
        ok(head.optString("id").equals(headId) && head.optString("attach").equals(attach), "...the head keeps its place: its id and what it hangs from");
        ok(head.getJSONArray("kids").length() == toppsHead.getJSONArray("kids").length()
                && head.getJSONArray("kids").getJSONObject(0).optString("id").equals(toppsHead.getJSONArray("kids").getJSONObject(0).optString("id")), "...its drawings are Topps's");
        ok(Math.abs(head.getJSONObject("pivot").getDouble("x") - px0) < 1e-6 && Math.abs(head.getJSONObject("pivot").getDouble("y") - py0) < 1e-6, "...its neck lands on the old neck");
        double dx = px0 - toppsHead.getJSONObject("pivot").getDouble("x");
        JSONObject firstArt = firstArt(head), firstArtSrc = firstArt(toppsHead);
        ok(Math.abs(firstArt.getDouble("x") - (firstArtSrc.getDouble("x") + dx)) < 1e-6, "...and every drawing moved with it (" + dx + " px across)");
        ok(doc.get("pictures") != picsBefore && picturesWhole(doc) && StarterOps.moves(doc), "...new pictures object, every picture there, it moves");
        ok(count(doc.getJSONObject("root")) != nodesBefore, "...the tree is a different one (" + nodesBefore + " parts before, " + count(doc.getJSONObject("root")) + " after)");
        ok("topps-face".equals(doc.getJSONObject("starter").optString("face")) && "pip".equals(doc.getJSONObject("starter").optString("body")), "...the record keeps the body and adds the face");
        ok(FormatCheck.check(doc).size() <= Math.max(problemsBefore, FormatCheck.check(pip).size()), "...the format check finds nothing new (" + FormatCheck.check(doc) + ")");
        undone = new JSONObject(before);
        undone.put("pictures", doc.get("pictures"));
        ok(picturesWhole(undone), "Undo of the face: Pip's head finds its pictures");

        // a face on a character that never had the starter's pictures: they come with it
        JSONObject plainPip = asset(StarterSet.PIP);
        StarterOps.useFace(plainPip, asset(StarterSet.TOPPS), "topps-face");
        ok(picturesWhole(plainPip) && StarterOps.moves(plainPip), "Topps's face on a plain Pip brings its own pictures (every drawing has its picture)");

        // a character that neither idles, breathes nor blinks does not count as moving
        JSONObject still = asset(StarterSet.PIP);
        still.getJSONObject("settings").put("idle", false).put("breathe", false).put("blinkAuto", false);
        ok(!StarterOps.moves(still), "a character with idling, breathing and blinking off does not count as moving");
        JSONObject headless = asset(StarterSet.PIP);
        headless.getJSONObject("root").put("kids", new JSONArray());
        ok(!StarterOps.moves(headless), "...nor one with no head or body");

        // colours: Sea, then Moss (from the drawings as drawn, never stacked), then As drawn
        Map<String, String> need = StarterOps.needed(doc, 180);
        ok(!need.isEmpty(), "Sea needs turned pictures (" + need.size() + ")");
        Map<String, String> made = new HashMap<>();
        for (Map.Entry<String, String> e : need.entrySet()) made.put(e.getKey(), "turned:" + e.getKey());
        before = tree(doc);
        int changed = StarterOps.recolour(doc, 180, made, "sea");
        ok(changed > 0 && !tree(doc).equals(before), "Colours: Sea changes the character (" + changed + " drawings)");
        ok(picturesWhole(doc) && StarterOps.moves(doc), "...every drawing has its picture and it moves");
        final boolean[] allSea = {true};
        walk(doc.getJSONObject("root"), n -> { if ("art".equals(n.optString("type")) && !n.optString("img").isEmpty() && !n.optBoolean("noTone") && !n.optString("img").endsWith("_h180")) allSea[0] = false; });
        ok(allSea[0], "...every drawing that takes colours shows its Sea picture");
        Map<String, String> need2 = StarterOps.needed(doc, 100);
        boolean fromBase = true;
        for (String id : need2.keySet()) if (id.contains("_h180")) fromBase = false;
        ok(!need2.isEmpty() && fromBase, "Moss is made from the drawings as drawn (never a turn of a turn)");
        Map<String, String> made2 = new HashMap<>();
        for (String id : need2.keySet()) made2.put(id, "turned:" + id);
        StarterOps.recolour(doc, 100, made2, "moss");
        ok(StarterOps.needed(doc, 0).isEmpty(), "As drawn needs no new picture");
        StarterOps.recolour(doc, 0, null, "as-drawn");
        final boolean[] drawn = {true};
        walk(doc.getJSONObject("root"), n -> { if (n.optString("img").contains("_h")) drawn[0] = false; });
        ok(drawn[0], "As drawn: every drawing shows its own picture again");
        ok("as-drawn".equals(doc.getJSONObject("starter").optString("colour")), "...the record says as-drawn");

        // AVA-i3: at save the turned pictures nothing uses any more go; every other picture stays
        JSONObject saved = new JSONObject(doc.toString());
        int turnedBefore = 0, allBefore = saved.getJSONObject("pictures").length();
        for (String pk : saved.getJSONObject("pictures").keySet()) if (pk.matches(".*_h\\d+")) turnedBefore++;
        int gone = StarterOps.dropUnusedTurns(saved);
        int turnedAfter = 0;
        for (String pk : saved.getJSONObject("pictures").keySet()) if (pk.matches(".*_h\\d+")) turnedAfter++;
        ok(turnedBefore > 0 && gone == turnedBefore && turnedAfter == 0, "save after Sea, Moss, As drawn: the " + turnedBefore + " unused turned pictures go (" + gone + ")");
        ok(saved.getJSONObject("pictures").length() == allBefore - gone && picturesWhole(saved), "...every other picture stays and every drawing still has its picture");
        // a turned picture the file still uses stays: Sea on, then saved
        JSONObject sea = new JSONObject(doc.toString());
        Map<String, String> m4 = new HashMap<>();
        for (String id : StarterOps.needed(sea, 180).keySet()) m4.put(id, "turned:" + id);
        StarterOps.recolour(sea, 180, null, "sea");                          // (the pictures are already in the file from before)
        int seaUsed = 0;
        for (String pk : sea.getJSONObject("pictures").keySet()) if (pk.endsWith("_h180")) seaUsed++;
        int seaGone = StarterOps.dropUnusedTurns(sea);
        int seaLeft = 0;
        for (String pk : sea.getJSONObject("pictures").keySet()) if (pk.endsWith("_h180")) seaLeft++;
        ok(seaUsed > 0 && seaLeft == seaUsed && picturesWhole(sea), "...with Sea on, its pictures stay (" + seaLeft + "), only Moss's go (" + seaGone + ")");
        // a turned picture named only outside the tree (a pose, a frame) stays too
        JSONObject posed = new JSONObject(doc.toString());
        String anyTurn = null;
        for (String pk : posed.getJSONObject("pictures").keySet()) if (pk.endsWith("_h100")) { anyTurn = pk; break; }
        posed.put("poses", new JSONArray().put(new JSONObject().put("id", "p1").put("img", anyTurn)));
        StarterOps.dropUnusedTurns(posed);
        ok(anyTurn != null && posed.getJSONObject("pictures").has(anyTurn), "...and one a pose still names stays");

        // a part that keeps its own colours is left alone
        JSONObject keeps = asset(StarterSet.PIP);
        JSONObject kept = StarterOps.find(keeps.getJSONObject("root"), "head");
        kept.put("noTone", true);
        Map<String, String> m3 = new HashMap<>();
        for (String id : StarterOps.needed(keeps, 180).keySet()) m3.put(id, "t");
        StarterOps.recolour(keeps, 180, m3, "sea");
        final boolean[] headPlain = {true};
        walk(kept, n -> { if (n.optString("img").contains("_h")) headPlain[0] = false; });
        ok(headPlain[0], "a part ticked Keeps its own colours (and everything in it) keeps them");

        // pixels: red turned 120 degrees is green; greys, alpha and the clear stay
        int[] px = {0xFFFF0000, 0x80FF0000, 0xFF808080, 0x00000000, 0xFF000000};
        StarterOps.hueShift(px, 120);
        ok(px[0] == 0xFF00FF00, "red turned 120 degrees is green (" + Integer.toHexString(px[0]) + ")");
        ok(px[1] == 0x8000FF00, "...half see-through stays half see-through");
        ok(px[2] == 0xFF808080 && px[3] == 0 && px[4] == 0xFF000000, "...greys, black and the clear stay");
        int[] back = {0xFF3366CC};
        StarterOps.hueShift(back, 0);
        ok(back[0] == 0xFF3366CC, "a turn of 0 changes nothing");

        // a face swap where there is no head is refused (the room's step then changes nothing)
        JSONObject noHead = new JSONObject().put("root", new JSONObject().put("id", "r").put("type", "group").put("kids", new JSONArray()));
        boolean refused = false;
        try {
            StarterOps.useFace(noHead, asset(StarterSet.PIP), "pip-face");
        } catch (org.json.JSONException e) {
            refused = true;
        }
        ok(refused, "a face for a character with no head is refused (no half step)");

        System.out.println("FirstRunWalkTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    static JSONObject firstArt(JSONObject n) {
        if ("art".equals(n.optString("type")) && n.has("x")) return n;
        JSONArray k = n.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) {
            JSONObject hit = firstArt(k.optJSONObject(i));
            if (hit != null) return hit;
        }
        return null;
    }
}
