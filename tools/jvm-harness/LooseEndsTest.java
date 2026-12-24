import cc.joycreator.avatar.file.*;
import cc.joycreator.avatar.ui.RoomEdit;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * A character worked on impatiently (edge hunt 12-24): parts copied until there are sixty, parts others hang on taken away, drawings
 * swapped, and Undo through all of it. After every step the room must still be able to open what it would save, and Undo must bring
 * back the very same character, pictures included. Pure Java, on the app's own characters.
 */
public class LooseEndsTest {
    static int pass, fail, most;

    static void ok(boolean c, String what) {
        if (c) pass++;
        else {
            fail++;
            if (fail < 40) System.out.println("FAIL " + what);
        }
    }

    static CharacterDoc load(String f) throws Exception {
        return CharacterDoc.parse(new String(Files.readAllBytes(new File("app/src/main/assets/avatar/" + f).toPath()), StandardCharsets.UTF_8));
    }

    static JSONObject role(JSONObject n, String r) {
        for (JSONObject k : all(n)) if (r.equals(k.optString("role"))) return k;
        return null;
    }

    static List<JSONObject> all(JSONObject n) {
        List<JSONObject> out = new ArrayList<>();
        out.add(n);
        JSONArray k = n.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) out.addAll(all(k.optJSONObject(i)));
        return out;
    }

    static JSONObject part(RoomEdit e, String id) {
        return PartOps.find(e.doc().json.optJSONObject("root"), id);
    }

    /** What the room says of the file this character would be saved as: "" when it opens again. */
    static String opens(RoomEdit e) {
        List<FormatCheck.Problem> bad = FormatCheck.check(e.doc().json);
        return bad.isEmpty() ? "" : bad.get(0).toString();
    }

    static String png(int w, int h) throws Exception {
        java.awt.image.BufferedImage b = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(b, "png", o);
        return "data:image/png;base64," + java.util.Base64.getEncoder().encodeToString(o.toByteArray());
    }

    /** All of it but the pictures, the same text for the same character whatever order its keys stand in. */
    static String tree(RoomEdit e) {
        StringBuilder b = new StringBuilder();
        JSONObject j = e.doc().json;
        for (String k : sorted(j)) if (!k.equals("pictures")) b.append(k).append(':').append(text(j.opt(k))).append(',');
        return b.toString();
    }

    static java.util.TreeSet<String> sorted(JSONObject o) {
        java.util.TreeSet<String> ks = new java.util.TreeSet<>();
        for (java.util.Iterator<String> it = o.keys(); it.hasNext(); ) ks.add(it.next());
        return ks;
    }

    static String text(Object v) {
        StringBuilder b = new StringBuilder();
        if (v instanceof JSONObject) {
            for (String k : sorted((JSONObject) v)) b.append(k).append(':').append(text(((JSONObject) v).opt(k))).append(',');
            return "{" + b + "}";
        }
        if (v instanceof JSONArray) {
            for (int i = 0; i < ((JSONArray) v).length(); i++) b.append(text(((JSONArray) v).opt(i))).append(',');
            return "[" + b + "]";
        }
        return v instanceof Number ? String.valueOf(((Number) v).doubleValue()) : String.valueOf(v);
    }

    static void hung() throws Exception {
        final RoomEdit e = new RoomEdit(load("topps.character.json"), d -> { });
        final Random r = new Random(7);
        final String[] id = new String[4];
        final String armL = role(e.doc().json.getJSONObject("root"), "armL").getString("id"), armR = role(e.doc().json.getJSONObject("root"), "armR").getString("id");
        ok(opens(e).isEmpty(), "Topps opens: " + opens(e));
        e.apply("Copy a limb", d -> id[0] = LimbOps.copy(d.json, armL, r));
        String clean = tree(e);
        e.apply("Add to its hand", d -> id[1] = LimbOps.addRider(d.json, id[0], "Fan", 40, 30, "data:image/png;base64,AAAA", r));
        // the fan swings, and its tip carries a ribbon; the copy masks the head; a stance moves the copy
        e.apply("Swings", d -> PartOps.find(d.json.getJSONObject("root"), id[1]).put("swing", new JSONObject().put("tip", new JSONObject().put("x", 1).put("y", 2))));
        e.apply("Add to the other hand", d -> id[2] = LimbOps.addRider(d.json, armR, "Ribbon", 20, 60, "data:image/png;base64,BBBB", r));
        e.apply("Carried by", d -> PartOps.setCarrier(PartOps.find(d.json.getJSONObject("root"), id[2]), id[1]));
        final String head = role(e.doc().json.getJSONObject("root"), "head").getString("id");
        e.apply("Hide where a layer is", d -> PartOps.addMask(PartOps.find(d.json.getJSONObject("root"), head), id[0], true));
        e.apply("Add a stance", d -> {
            JSONObject p = Stances.add(d.json, "Wave");
            id[3] = p.getString("id");
            Stances.entry(p, id[0]).put("dx", 12);
            Stances.entry(p, head).put("dx", 3);
        });
        ok(opens(e).isEmpty(), "all hung together, it opens: " + opens(e));
        String before = tree(e);
        e.apply("Remove a limb", d -> LimbOps.remove(d.json, id[0]));
        ok(part(e, id[0]) == null, "the limb is gone");
        ok(opens(e).isEmpty(), "with the part gone that others hang on, it opens: " + opens(e));
        ok(part(e, id[2]) != null && !part(e, id[2]).has("ride"), "the ribbon stays, carried by nothing");
        ok(!part(e, head).has("clips"), "the mask that is gone hides nothing");
        ok(Stances.find(e.doc().json, id[3]).getJSONObject("d").has(head), "the stance keeps what it does to the others");
        e.undo();
        ok(tree(e).equals(before), "one Undo brings the part back, and everything hung on it");
        while (e.undoName() != null && !e.undoName().equals("Copy a limb")) e.undo();
        ok(tree(e).equals(clean), "back to the copy, exactly");
    }

    static void swapped() throws Exception {
        final RoomEdit e = new RoomEdit(load("topps.character.json"), d -> { });
        final Random r = new Random(3);
        final String[] id = new String[1];
        final String fan = png(40, 30), wide = png(300, 90);
        e.apply("Add to its hand", d -> id[0] = LimbOps.addRider(d.json, role(d.json.getJSONObject("root"), "armL").getString("id"), "Fan", 40, 30, fan, r));
        String was = part(e, id[0]).getString("img");
        double cx = part(e, id[0]).getDouble("x") + 20, cy = part(e, id[0]).getDouble("y") + 15;
        e.apply("Change the picture", d -> PartOps.changePicture(d.json, id[0], 300, 90, wide, new double[]{40, 30}, r));
        double nx = part(e, id[0]).getDouble("x") + 150, ny = part(e, id[0]).getDouble("y") + 45;
        ok(Math.abs(nx - cx) <= 1 && Math.abs(ny - cy) <= 1, "a drawing of another size sits where the old one was: its middle at " + nx + "," + ny + ", the old one's at " + cx + "," + cy);
        e.undo();
        ok(was.equals(part(e, id[0]).getString("img")) && fan.equals(e.doc().json.getJSONObject("pictures").optString(was)), "Undo brings the old drawing back, its picture too");
        ok(opens(e).isEmpty(), "after swap and Undo, it opens: " + opens(e));
        e.redo();
        JSONObject kept = CharacterDoc.parse(e.doc().json.toString()).json;
        StarterOps.dropUnusedTurns(kept);
        ok(!kept.getJSONObject("pictures").has(was) && kept.getJSONObject("pictures").has(part(e, id[0]).getString("img")) && FormatCheck.check(kept).isEmpty(),
                "the file keeps the new drawing and not the old one");
        ok(opens(e).isEmpty(), "after Redo, it opens: " + opens(e));
    }

    /** A turning part whose drawings are taken away one after another. */
    static void angles(String file) throws Exception {
        final RoomEdit e = new RoomEdit(load(file), d -> { });
        for (JSONObject s : all(e.doc().json.getJSONObject("root"))) {
            if (!AngleOps.isTurnSet(s)) continue;
            final String sid = s.getString("id");
            while (part(e, sid) != null && AngleOps.canRemove(part(e, sid))) {
                final String kid = AngleOps.angles(part(e, sid)).get(0).getString("id");
                e.apply("Stance", d -> Stances.entry(Stances.add(d.json, "At " + kid), kid).put("dx", 4));
                e.apply("Remove an angle", d -> AngleOps.remove(PartOps.find(d.json.getJSONObject("root"), sid), kid));
                ok(opens(e).isEmpty(), file + ", an angle of " + s.optString("name") + " gone, it opens: " + opens(e));
                if (part(e, kid) != null) break;
            }
        }
    }

    /** Anything at all, quickly: every step must leave a file that opens, and Undo must walk the same way back. */
    static void hurried(String file, long seed) throws Exception {
        final RoomEdit e = new RoomEdit(load(file), d -> { });
        final Random r = new Random(seed);
        List<String> trail = new ArrayList<>();
        trail.add(tree(e));
        for (int i = 0; i < 90; i++) {
            final String[] did = {""};
            String last = tree(e);
            e.apply("step " + i, d -> did[0] = any(d.json, r));
            String now = tree(e), say = opens(e);
            ok(say.isEmpty(), file + " seed " + seed + " step " + i + " (" + did[0] + ") opens: " + say);
            if (!say.isEmpty()) return;
            if (!now.equals(last)) trail.add(now);
            most = Math.max(most, all(e.doc().json.getJSONObject("root")).size());
        }
        for (int i = trail.size() - 2; i >= 0; i--) {
            if (!e.undo() || !tree(e).equals(trail.get(i)) || !opens(e).isEmpty()) {
                ok(false, file + " seed " + seed + ": Undo " + (trail.size() - 1 - i) + " did not come back to the step before. " + opens(e));
                return;
            }
        }
        ok(!e.undo(), file + " seed " + seed + ": as many Undos as steps");
    }

    static String any(JSONObject doc, Random r) throws org.json.JSONException {
        JSONObject root = doc.getJSONObject("root");
        List<JSONObject> parts = all(root), limbs = new ArrayList<>(), sets = new ArrayList<>();
        for (JSONObject p : parts) {
            if (LimbOps.isLimb(p)) limbs.add(p);
            if (AngleOps.isTurnSet(p) && !AngleOps.angles(p).isEmpty()) sets.add(p);
        }
        JSONArray ps = doc.optJSONArray("poses"), pals = doc.optJSONArray("palettes");
        int stances = ps == null ? 0 : ps.length();
        JSONObject p = parts.get(1 + r.nextInt(parts.size() - 1)), limb = limbs.isEmpty() ? null : limbs.get(r.nextInt(limbs.size()));
        JSONObject set = sets.isEmpty() ? null : sets.get(r.nextInt(sets.size()));
        String pic = "data:image/png;base64,AAAA";
        switch (r.nextInt(16)) {
            case 0: case 1: case 2:
                if (limb == null || parts.size() > 400) return "nothing";
                LimbOps.copy(doc, limb.getString("id"), r);
                return "copy a limb";
            case 3: case 4:
                if (limb == null || !LimbOps.remove(doc, limb.getString("id"))) return "nothing";
                return "remove a limb";
            case 5:
                if (limb == null) return "nothing";
                LimbOps.addRider(doc, limb.getString("id"), "Thing", 30, 40, pic, r);
                return "a thing in its hand";
            case 6: {
                List<JSONObject> c = PartOps.maskCandidates(root, p);
                if (c.isEmpty()) return "nothing";
                PartOps.addMask(p, c.get(r.nextInt(c.size())).getString("id"), r.nextBoolean());
                return "mask";
            }
            case 7: {
                List<JSONObject> c = PartOps.carriers(root, p);
                if (c.isEmpty() || p.optString("type").equals("mirror")) return "nothing";
                PartOps.setCarrier(p, c.get(r.nextInt(c.size())).getString("id"));
                return "carried by";
            }
            case 8: case 9:
                Stances.entry(stances == 0 || r.nextInt(3) == 0 ? Stances.add(doc, Stances.uniqueName(doc, "Wave")) : ps.getJSONObject(r.nextInt(stances)), p.getString("id")).put("dx", r.nextInt(40));
                return "stance";
            case 10:
                if (stances == 0) return "nothing";
                Stances.remove(doc, ps.getJSONObject(r.nextInt(stances)));
                return "remove a stance";
            case 11:
                PartOps.changePicture(doc, p.getString("id"), 10 + r.nextInt(300), 10 + r.nextInt(300), pic, null, r);
                return "change a picture of " + p.optString("type");
            case 12:
                if (set == null) return "nothing";
                AngleOps.remove(set, AngleOps.angles(set).get(r.nextInt(AngleOps.angles(set).size())).getString("id"));
                return "remove an angle";
            case 13:
                if (set == null) return "nothing";
                if (r.nextBoolean()) {
                    BodyAngles.removeMirrored(set);
                    return "remove mirrored";
                }
                AngleOps.copy(set, AngleOps.angles(set).get(0).getString("id"), () -> "k" + Integer.toString(r.nextInt(Integer.MAX_VALUE), 36));
                return "copy an angle";
            case 14:
                PartOps.setRole(root, p.getString("id"), PartOps.ROLE_CHOICES[r.nextInt(PartOps.ROLE_CHOICES.length)][0]);
                return "say what it is (" + p.optString("type") + ")";
            default:
                if (pals != null && pals.length() > 0 && r.nextBoolean()) {
                    Tone.remove(doc, pals.getJSONObject(0).getString("id"));
                    return "remove a colour set";
                }
                Tone.add(doc, "Blue", null, r);
                return "a colour set";
        }
    }

    public static void main(String[] a) throws Exception {
        hung();
        swapped();
        String[] who = {"topps.character.json", "starters/bolt.character.json", "starters/bramble.character.json", "starters/puddle.character.json", "starters/stripes.character.json"};
        for (String f : who) {
            angles(f);
            for (int s = 1; s <= 12; s++) hurried(f, s);
        }
        ok(most >= 60, "a character of sixty parts was among them (" + most + ")");
        System.out.println("LooseEndsTest: " + pass + " passed, " + fail + " failed; the biggest had " + most + " parts");
        System.exit(fail == 0 ? 0 : 1);
    }
}
