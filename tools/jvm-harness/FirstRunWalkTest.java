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
    static final String TOPPS = "avatar/topps.character.json", PIP = "avatar/pip.character.json";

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
        ok(w.at() == GuidedWalk.Step.BODY && w.open(), "the walk starts on the body");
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

        GuidedWalk h = new GuidedWalk();
        h.hair(true);
        ok(h.picked(GuidedWalk.Step.BODY) && h.at() == GuidedWalk.Step.FACE && h.picked(GuidedWalk.Step.FACE) && h.at() == GuidedWalk.Step.HAIR
                && h.picked(GuidedWalk.Step.HAIR) && h.at() == GuidedWalk.Step.COLOURS, "a character with hair: its hair is asked between the face and the colours");

        // ── 3. the characters that come with the app: data, the owner's first ──
        String[] mineFiles = Paths.get("app/src/main/assets", StarterSet.MINE).toFile().list();
        StarterSet set = new StarterSet(asset(StarterSet.LIST), mineFiles);
        for (GuidedWalk.Step st : new GuidedWalk.Step[]{GuidedWalk.Step.BODY, GuidedWalk.Step.FACE, GuidedWalk.Step.HAIR, GuidedWalk.Step.COLOURS})
            ok(set.of(st).size() >= 2, st + ": at least two choices (" + set.of(st).size() + ")");
        ok(set.of(GuidedWalk.Step.DONE).isEmpty(), "nothing is offered at the end");
        StarterSet plain = new StarterSet(asset(StarterSet.LIST), new String[]{"README.txt"});
        ok(plain.mine() == 0 && "topps".equals(plain.characters().get(0).id), "no file of the owner's in mine/: Topps is the default");
        StarterSet one = new StarterSet(asset(StarterSet.LIST), new String[]{"README.txt", "1 Zip Zap.character.json"});
        ok("Zip Zap".equals(one.characters().get(0).name) && "avatar/mine/1 Zip Zap.character.json".equals(one.characters().get(0).asset)
                && "topps".equals(one.characters().get(1).id) && one.characters().size() == plain.characters().size() + 1,
                "his file dropped into mine/ is the default, and nobody is lost");
        ok(one.of(GuidedWalk.Step.FACE).get(0).asset.equals(one.characters().get(0).asset) && one.of(GuidedWalk.Step.FACE).get(0).name.startsWith("Zip Zap"),
                "...and is offered as a face too");
        StarterSet more = new StarterSet(asset(StarterSet.LIST), new String[]{"2 Moth.character.json", "10 Zip Zap.character.json", "Old one.character.json", "1 Zip Zap.character.json"});
        ok("avatar/mine/10 Zip Zap.character.json".equals(more.characters().get(0).asset) && "Moth".equals(more.characters().get(1).name)
                && "Old one".equals(more.characters().get(2).name) && "topps".equals(more.characters().get(3).id) && more.mine() == 3,
                "the highest number is the default (10 before 2), a newer file of one name replaces the older, one without a number comes last of his");
        java.util.Set<String> ids = new java.util.HashSet<>();
        boolean unique = true;
        for (GuidedWalk.Step st : GuidedWalk.Step.values()) for (StarterSet.Entry e : more.of(st)) unique &= ids.add(e.id);
        ok(unique, "every choice has its own id");
        ok(plain.character("pip") != null && plain.character("nobody") == null && plain.ofAsset(TOPPS) == plain.character("topps"), "a scene's or a file's id finds its character");
        ok(new StarterSet(null, null).characters().isEmpty(), "a list that cannot be read is an empty set, not a crash");

        // every character works on its own, wears every face, and takes every colour's marks
        java.util.Map<String, JSONObject> read = new HashMap<>();
        for (GuidedWalk.Step st : new GuidedWalk.Step[]{GuidedWalk.Step.BODY, GuidedWalk.Step.FACE})
            for (StarterSet.Entry e : set.of(st)) {
                boolean there = Files.exists(Paths.get("app/src/main/assets", e.asset));
                ok(there, st + " " + e.id + ": its file ships in the app");
                if (there && !read.containsKey(e.asset)) read.put(e.asset, asset(e.asset));
            }
        for (StarterSet.Entry e : set.characters()) {
            JSONObject d = read.get(e.asset);
            ok(StarterOps.moves(d) && picturesWhole(d) && FormatCheck.check(d).isEmpty(), e.id + ": moves by itself, every drawing has its picture, the format is right " + FormatCheck.check(d));
        }
        int pairs = 0, bad = 0;
        String first = "";
        for (StarterSet.Entry body : set.characters()) for (StarterSet.Entry face : set.of(GuidedWalk.Step.FACE)) {
            JSONObject d = new JSONObject("{\"uid\":\"u\",\"pictures\":{}}");
            StarterOps.useBody(d, read.get(body.asset), "x", body.id);
            StarterOps.useFace(d, read.get(face.asset), face.id);
            pairs++;
            java.util.Set<String> seen = new java.util.HashSet<>();
            final boolean[] twice = {false}, big = {false};
            JSONObject fine = d.optJSONObject("fine"), srcFine = read.get(face.asset).optJSONObject("fine");
            walk(d.getJSONObject("root"), n -> { if (!seen.add(n.optString("id"))) twice[0] = true; });
            walk(StarterOps.find(d.getJSONObject("root"), "head"), n -> {
                String img = n.optString("img");
                if (srcFine != null && srcFine.has(img) && (fine == null || !srcFine.opt(img).toString().equals(String.valueOf(fine.opt(img))))) big[0] = true;
            });
            java.util.Set<String> buttons = new java.util.HashSet<>();
            boolean dupe = false;
            JSONArray trig = d.optJSONArray("triggers");
            boolean starters = body.asset.contains("/starters/") && face.asset.contains("/starters/");
            for (int i = 0; starters && trig != null && i < trig.length(); i++) dupe |= !buttons.add(trig.getJSONObject(i).optString("name"));
            String wrong = !StarterOps.moves(d) ? "does not move" : !picturesWhole(d) ? "a picture is missing" : twice[0] ? "two parts share an id"
                    : big[0] ? "the head is the wrong size (fine sizes lost)" : dupe ? "a button twice" : !FormatCheck.check(d).isEmpty() ? FormatCheck.check(d).toString() : null;
            if (wrong != null) {
                bad++;
                if (first.isEmpty()) first = " first: " + body.id + " + " + face.id + ": " + wrong;
            }
        }
        ok(bad == 0, "every face on every body: whole, moving, right size, no id or button twice (" + (pairs - bad) + " of " + pairs + ")" + first);

        // ── 3b. hair: natural when the clothes turn, its own colours ──
        JSONObject juno = new JSONObject(read.get(plain.character("puddle").asset).toString());
        ok(StarterOps.hasHair(juno) && !StarterOps.hasHair(asset(TOPPS)) && !StarterOps.hasHair(read.get(plain.character("bolt").asset)), "Puddle (Juno's head) has hair to ask about; Topps and the robot have none");
        Map<String, String> sea0 = new HashMap<>();
        for (String id : StarterOps.needed(juno, 180).keySet()) sea0.put(id, "t");
        StarterOps.recolour(juno, 180, sea0, "sea");
        final int[] hair = {0}, hairTurned = {0}, cloth = {0}, skin = {0};
        walk(juno.getJSONObject("root"), n -> {
            boolean turned = n.optString("img").endsWith("_h180");
            if (n.has(StarterOps.HAIR)) { hair[0]++; if (turned) hairTurned[0]++; }
            else if (turned) cloth[0]++;
            if ("Face".equals(n.optString("name")) && turned) skin[0]++;
        });
        ok(hair[0] > 0 && hairTurned[0] == 0 && cloth[0] > 0 && skin[0] == 0, "Sea turns the raincoat (" + cloth[0] + ") and leaves hair, brows (" + hair[0] + ") and skin alone");
        Map<String, StarterOps.Dye> pink = StarterOps.neededHair(juno, 0xFF7DB4);
        Map<String, String> pinkMade = new HashMap<>();
        for (Map.Entry<String, StarterOps.Dye> e : pink.entrySet()) pinkMade.put(e.getKey(), "dyed");
        ok(StarterOps.recolourHair(juno, 0xFF7DB4, pinkMade, "hair-pink") == hair[0] && picturesWhole(juno), "Hair: Pink dyes every hair drawing (" + hair[0] + ")");
        final int[] stillSea = {0}, sized = {0};
        final JSONObject jf = juno.getJSONObject("fine");
        walk(juno.getJSONObject("root"), n -> {
            if (n.optString("img").endsWith("_h180")) stillSea[0]++;
            String img = n.optString("img");
            if (img.contains("_d") && jf.has(img) && jf.opt(img).toString().equals(String.valueOf(jf.opt(StarterOps.baseOf(img, juno.optJSONObject("pictures")))))) sized[0]++;
        });
        ok(stillSea[0] == cloth[0], "...and the clothes stay Sea");
        ok(sized[0] == hair[0], "...each dyed drawing takes up the same size (" + sized[0] + ")");
        StarterOps.recolourHair(juno, 0x4C8EF0, null, "hair-blue");
        ok(StarterOps.neededHair(juno, 0x4C8EF0).keySet().stream().noneMatch(k2 -> k2.contains("_dff7db4")), "Blue is made from the hair as drawn, never from Pink");
        StarterOps.recolourHair(juno, -1, null, "hair-natural");
        final int[] dyed = {0};
        walk(juno.getJSONObject("root"), n -> { if (n.optString("img").contains("_d")) dyed[0]++; });
        ok(dyed[0] == 0 && "hair-natural".equals(juno.getJSONObject("starter").optString("hair")), "Natural: the hair as drawn again");
        int before3 = juno.getJSONObject("pictures").length(), gone3 = StarterOps.dropUnusedTurns(juno);
        ok(gone3 == pinkMade.size() && juno.getJSONObject("pictures").length() == before3 - gone3 && picturesWhole(juno), "saving leaves out the unused Pink drawings (" + gone3 + ")");
        // a character made in the walk is saved without the one it started from
        JSONObject made0 = asset(TOPPS);
        StarterOps.useBody(made0, read.get(plain.character("stripes").asset), "x", "stripes");
        StarterOps.useFace(made0, read.get(plain.character("puddle").asset), "juno-face");
        StarterOps.dropUnusedTurns(made0);
        final java.util.Set<String> used = new java.util.HashSet<>();
        walk(made0.getJSONObject("root"), n -> { if (n.has("img")) used.add(n.optString("img")); });
        ok(picturesWhole(made0) && made0.getJSONObject("pictures").keySet().stream().allMatch(used::contains) && !made0.getJSONObject("starter").has("spare"),
                "a saved character does not carry the pictures of the body and head it replaced (" + made0.getJSONObject("pictures").length() + " kept)");
        // the dye itself: fill, line, shine and a hair tie
        int[] d0 = {0xFF2C1B28, 0xFF27162B, 0xFFFFC531, 0x802C1B28, 0x00123456, 0xFF5A4B57};
        StarterOps.dye(d0, 0x2C1B28, 0xEDBE62);
        ok(d0[0] == 0xFFEDBE62, "the hair's own colour becomes the new one exactly (" + Integer.toHexString(d0[0]) + ")");
        ok(lum(d0[1]) < lum(d0[0]) - 40, "...its line is darker (" + Integer.toHexString(d0[1]) + ")");
        ok(lum(d0[5]) > lum(d0[0]), "...its shine is lighter");
        ok(d0[2] == 0xFFFFC531, "...the yellow hair tie stays yellow");
        ok(d0[3] == 0x80EDBE62 && d0[4] == 0x00123456, "...see-through stays as see-through");

        // ── 4. the picks on the real files ──
        JSONObject topps = asset(TOPPS);
        topps.put("uid", "uid-of-mine");
        ok(StarterOps.moves(topps), "Topps moves before any pick (the walk starts on him)");
        int problemsBefore = FormatCheck.check(topps).size();

        // body: Pip
        JSONObject doc = topps;
        String before = tree(doc);
        Object picsBefore = doc.get("pictures");
        int picCount = doc.getJSONObject("pictures").length();
        StarterOps.useBody(doc, asset(PIP), "My character", "pip");
        JSONObject pip = asset(PIP);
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
        JSONObject toppsSrc = asset(TOPPS);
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
        JSONObject plainPip = asset(PIP);
        StarterOps.useFace(plainPip, asset(TOPPS), "topps-face");
        ok(picturesWhole(plainPip) && StarterOps.moves(plainPip), "Topps's face on a plain Pip brings its own pictures (every drawing has its picture)");

        // a character that neither idles, breathes nor blinks does not count as moving
        JSONObject still = asset(PIP);
        still.getJSONObject("settings").put("idle", false).put("breathe", false).put("blinkAuto", false);
        ok(!StarterOps.moves(still), "a character with idling, breathing and blinking off does not count as moving");
        JSONObject headless = asset(PIP);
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
        ok(turnedBefore > 0 && gone >= turnedBefore && turnedAfter == 0, "save after Sea, Moss, As drawn: the " + turnedBefore + " unused turned pictures go, and the replaced body's and head's (" + gone + ")");
        ok(saved.getJSONObject("pictures").length() == allBefore - gone && picturesWhole(saved), "...and every drawing still has its picture");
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
        JSONObject keeps = asset(PIP);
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
            StarterOps.useFace(noHead, asset(PIP), "pip-face");
        } catch (org.json.JSONException e) {
            refused = true;
        }
        ok(refused, "a face for a character with no head is refused (no half step)");

        System.out.println("FirstRunWalkTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    static int lum(int c) {
        return (((c >> 16) & 255) * 3 + ((c >> 8) & 255) * 6 + (c & 255)) / 10;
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
