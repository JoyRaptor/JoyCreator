import cc.joycreator.avatar.file.CharacterFile;
import cc.joycreator.avatar.file.PartOps;
import cc.joycreator.avatar.intake.PartPaint;
import cc.joycreator.avatar.intake.PartPaintQueue;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * AVA-k: a part painted in JoyBrush and back, on Topps's real file. Which picture a part in hand paints; the painting in its
 * place as ONE change that one Undo takes back (the old picture is still there); a part that is gone gets the painting as a
 * new part (never lost); the folder queue that keeps a painting until the character holding it is saved. Pure Java.
 */
public class PartPaintTest {
    static int pass, fail;

    static void ok(boolean c, String what) {
        if (c) {
            pass++;
            System.out.println("PASS  " + what);
        } else {
            fail++;
            System.out.println("FAIL  " + what);
        }
    }

    static JSONObject role(JSONObject n, String r) {
        if (r.equals(n.optString("role"))) return n;
        JSONArray k = n.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) {
            JSONObject f = role(k.optJSONObject(i), r);
            if (f != null) return f;
        }
        return null;
    }

    static JSONObject firstArt(JSONObject n) {
        if ("art".equals(n.optString("type")) && !n.optString("img").isEmpty()) return n;
        JSONArray k = n.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) {
            JSONObject f = firstArt(k.optJSONObject(i));
            if (f != null) return f;
        }
        return null;
    }

    /** What RoomEdit keeps for a step: everything but the pictures. */
    static String tree(JSONObject doc) throws Exception {
        JSONObject o = new JSONObject();
        for (Iterator<String> it = doc.keys(); it.hasNext(); ) {
            String k = it.next();
            if (!"pictures".equals(k)) o.put(k, doc.get(k));
        }
        return o.toString();
    }

    /** RoomEdit's undo: the tree put back, the pictures left as they are. */
    static JSONObject undo(JSONObject doc, String before) throws Exception {
        JSONObject o = new JSONObject(before);
        o.put("pictures", doc.get("pictures"));
        return o;
    }

    static final String URL = "data:image/png;base64,iVBORw0KGgo=";

    public static void main(String[] a) throws Exception {
        JSONObject doc = CharacterFile.upgrade(new JSONObject(new String(Files.readAllBytes(new File("app/src/main/assets/avatar/topps.character.json").toPath()), StandardCharsets.UTF_8))).doc;
        JSONObject root = doc.getJSONObject("root");

        // ── which picture a part paints ──
        JSONObject art = firstArt(root);
        ok(art != null && PartPaint.target(root, art.getString("id"), null) == art, "a picture part paints its own picture");
        JSONObject head = role(root, "head");
        ok(head != null && "set".equals(head.optString("type")) && head.getJSONArray("kids").length() > 1, "(Topps's head is a part with several drawings)");
        JSONObject k1 = head.getJSONArray("kids").getJSONObject(1);
        JSONObject tried = PartPaint.target(root, head.getString("id"), k1.getString("id"));
        ok(tried != null && tried == PartOps.pictureOf(k1), "a part with drawings paints the drawing being tried");
        JSONObject pick = head.optJSONObject("pick");
        String rest = pick != null && pick.has("rest") ? pick.getString("rest") : head.getJSONArray("kids").getJSONObject(0).getString("id");
        ok(PartPaint.target(root, head.getString("id"), null) == PartOps.pictureOf(PartOps.find(root, rest)), "...and its usual drawing when none is tried");
        ok(PartPaint.target(root, root.optString("id", "root"), null) == null, "the whole character (many pictures) is no one picture: no chip");
        ok(PartPaint.target(root, "no-such-part", null) == null, "an unknown part paints nothing");
        JSONObject loneGroup = new JSONObject("{\"type\":\"group\",\"id\":\"g1\",\"kids\":[{\"type\":\"art\",\"id\":\"lone\",\"img\":\"x\"}]}");
        ok(PartPaint.target(new JSONObject().put("type", "group").put("id", "r").put("kids", new JSONArray().put(loneGroup)), "g1", null).optString("id").equals("lone"),
                "a folder holding one picture paints that picture");

        // ── back in place, same size ──
        String artId = art.getString("id"), oldImg = art.getString("img");
        double x0 = art.optDouble("x", 0), y0 = art.optDouble("y", 0);
        Object picsBefore = doc.get("pictures");
        if (doc.optJSONObject("fine") == null) doc.put("fine", new JSONObject());
        doc.getJSONObject("fine").put(oldImg, new JSONArray().put(50).put(40));
        String before = tree(doc);
        PartPaint.Placed p = PartPaint.place(doc, artId, URL, 100, 80, 100, 80, "Left arm", new Random(1));
        JSONObject now = PartOps.find(doc.getJSONObject("root"), artId);
        ok(p.replaced && artId.equals(p.id), "a painting comes back in place of the picture it was painted from");
        ok(!oldImg.equals(now.getString("img")) && URL.equals(doc.getJSONObject("pictures").getString(now.getString("img"))), "...as a NEW picture in the file");
        ok(doc.getJSONObject("pictures").has(oldImg), "...the old picture is still in the file (nothing overwritten in place)");
        ok(doc.get("pictures") != picsBefore, "...in a new pictures object, so the stage reads the painting (the puppet refreshes)");
        ok(now.optDouble("x", 0) == x0 && now.optDouble("y", 0) == y0, "...the same size sits exactly where the old one was");
        ok(doc.getJSONObject("fine").optJSONArray(now.getString("img")) != null && doc.getJSONObject("fine").getJSONArray(now.getString("img")).getInt(0) == 50,
                "...and keeps the old picture's fine size");
        JSONObject undone = undo(doc, before);
        ok(oldImg.equals(PartOps.find(undone.getJSONObject("root"), artId).getString("img")) && undone.getJSONObject("pictures").has(oldImg),
                "one Undo (the step's tree put back) shows the old picture again");

        // ── another size: centred, same scale ──
        JSONObject d2 = new JSONObject("{\"root\":{\"type\":\"group\",\"id\":\"r\",\"kids\":[{\"type\":\"art\",\"id\":\"a\",\"img\":\"p\",\"x\":10,\"y\":20,\"w\":50,\"h\":40}]},\"pictures\":{\"p\":\"" + URL + "\"}}");
        PartPaint.place(d2, "a", URL, 200, 160, 100, 80, "x", new Random(2));
        JSONObject a2 = PartOps.find(d2.getJSONObject("root"), "a");
        ok(a2.getDouble("w") == 100 && a2.getDouble("h") == 80, "a bigger painting keeps the drawn scale (half size stays half size)");
        ok(a2.getLong("x") == -15 && a2.getLong("y") == 0, "...centred on the old picture");

        // ── the part is gone: a new part, never dropped ──
        int extrasBefore = countExtras(doc.getJSONObject("root"));
        PartPaint.Placed q;
        try {
            q = PartPaint.place(doc, "gone-part", URL, 64, 64, 0, 0, "Painted hat", new Random(3));
        } catch (org.json.JSONException e) {
            q = null;
        }
        JSONObject made = q == null ? null : PartOps.find(doc.getJSONObject("root"), q.id);
        ok(q != null && !q.replaced && made != null && "Painted hat".equals(made.optString("name")), "a part that is gone: the painting comes in as a new part, by its name");
        ok(made != null && URL.equals(doc.getJSONObject("pictures").optString(made.optString("img"))) && countExtras(doc.getJSONObject("root")) == extrasBefore + 1,
                "...in Extras, with its picture");
        boolean refused = false;
        try {
            PartPaint.place(doc, artId, "not a picture", 10, 10, 10, 10, "x", new Random(4));
        } catch (org.json.JSONException e) {
            refused = true;
        }
        ok(refused, "no painting: the change is refused (the room keeps it waiting)");

        // ── the stage JoyBrush wrote ──
        File tmp = Files.createTempDirectory("partpaint").toFile();
        File cache = new File(tmp, "cache");
        File stage = new File(cache, PartPaintQueue.STAGE_PREFIX + "abc");
        stage.mkdirs();
        File png = new File(stage, "Topps - Left arm.png");
        write(png, "png bytes");
        ok(png.getCanonicalFile().equals(PartPaintQueue.stagedPicture(cache, stage.getPath())), "a jb-board-export- folder in the cache with one PNG is read");
        File other = new File(tmp, PartPaintQueue.STAGE_PREFIX + "x");
        other.mkdirs();
        write(new File(other, "a.png"), "x");
        ok(PartPaintQueue.stagedPicture(cache, other.getPath()) == null && !PartPaintQueue.ownsStage(cache, other.getPath()), "a folder outside the cache is not ours: not read, not deleted");
        File named = new File(cache, "elsewhere");
        named.mkdirs();
        write(new File(named, "a.png"), "x");
        ok(PartPaintQueue.stagedPicture(cache, named.getPath()) == null, "a cache folder of another kind is not read");
        File two = new File(cache, PartPaintQueue.STAGE_PREFIX + "two");
        two.mkdirs();
        write(new File(two, "a.png"), "x");
        write(new File(two, "b.png"), "x");
        ok(PartPaintQueue.stagedPicture(cache, two.getPath()) == null && PartPaintQueue.ownsStage(cache, two.getPath()), "two pictures: not read (but ours to delete)");
        ok(PartPaintQueue.stagedPicture(cache, cache.getPath() + "/" + PartPaintQueue.STAGE_PREFIX + "abc/../elsewhere") == null, "a path that climbs out is not read");

        // ── the waiting folder ──
        File dir = new File(tmp, "files/avatar-painted");
        PartPaintQueue.Entry e2 = PartPaintQueue.put(dir, "Characters/Topps.character.json", "arm1", "Topps - Left arm", png, 2000);
        PartPaintQueue.Entry e1 = PartPaintQueue.put(dir, "Characters/Topps.character.json", "arm2", "Topps - Right arm", png, 1000);
        PartPaintQueue.put(dir, "Characters/Pip.character.json", "x", "Pip", png, 1500);
        List<PartPaintQueue.Entry> got = PartPaintQueue.take(dir, "Characters/Topps.character.json");
        ok(got.size() == 2 && "arm2".equals(got.get(0).item) && "arm1".equals(got.get(1).item), "the room takes its character's paintings, oldest first (and not Pip's)");
        ok(e1.picture.isFile() && new String(Files.readAllBytes(e1.picture.toPath()), StandardCharsets.UTF_8).equals("png bytes"), "...each a copy of the picture JoyBrush wrote");
        ok(PartPaintQueue.take(dir, "Characters/Topps.character.json").isEmpty(), "taken once: a second take (resume and door at once) gets none");
        PartPaintQueue.giveBack(got.get(0));
        List<PartPaintQueue.Entry> again = PartPaintQueue.take(dir, "Characters/Topps.character.json");
        ok(again.size() == 1 && "arm2".equals(again.get(0).item), "given back (not put in, or not saved): it is handed out again");
        PartPaintQueue.forget(got.get(1));
        ok(!e2.picture.exists() && !e2.card.exists(), "forgotten once saved: its picture and card are gone");
        ok(PartPaintQueue.take(dir, "Characters/Pip.character.json").size() == 1, "Pip's painting still waits for Pip");
        boolean noChar = false;
        try {
            PartPaintQueue.put(dir, "", "x", "x", png, 1);
        } catch (java.io.IOException ex) {
            noChar = true;
        }
        ok(noChar, "a painting with no character to go to is refused, not kept for nobody");

        System.out.println(pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }

    static int countExtras(JSONObject root) {
        JSONArray kids = root.optJSONArray("kids");
        for (int i = 0; kids != null && i < kids.length(); i++) {
            JSONObject g = kids.optJSONObject(i);
            if ("Extras".equals(g.optString("name")) && "group".equals(g.optString("type"))) return g.optJSONArray("kids").length();
        }
        return 0;
    }

    static void write(File f, String s) throws Exception {
        try (FileOutputStream o = new FileOutputStream(f)) {
            o.write(s.getBytes(StandardCharsets.UTF_8));
        }
    }
}
