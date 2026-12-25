import cc.joycreator.avatar.file.AngleOps;
import cc.joycreator.avatar.file.FormatCheck;
import cc.joycreator.avatar.file.MouthFit;
import cc.joycreator.avatar.intake.MouthSort;
import cc.joycreator.avatar.intake.SheetCutter;
import cc.joycreator.avatar.solve.Pics;

import org.json.JSONArray;
import org.json.JSONObject;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.imageio.ImageIO;

/** P113: a sheet of mouths becomes a talking mouth. The sheets are made of the starters' own mouths, whose sounds are known. */
public class MouthSheetTest {
    static int pass, fail, id;
    static final String A = "app/src/main/assets/avatar/", OUT = "tools/jvm-harness/out-avatar-mouthsheet/";

    static void ok(boolean c, String what) {
        if (c) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what);
        }
    }

    static JSONObject read(String f) throws Exception {
        return new JSONObject(new String(Files.readAllBytes(new File(A + f).toPath()), StandardCharsets.UTF_8));
    }

    static BufferedImage img(JSONObject doc, String key) throws Exception {
        return ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(doc.getJSONObject("pictures").getString(key).split(",")[1])));
    }

    static JSONObject find(JSONObject n, String key, String val) {
        if (val.equals(n.optString(key))) return n;
        JSONArray k = n.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) {
            JSONObject q = find(k.optJSONObject(i), key, val);
            if (q != null) return q;
        }
        return null;
    }

    static void all(JSONObject n, String role, List<JSONObject> out) {
        if (role.equals(n.optString("role"))) out.add(n);
        JSONArray k = n.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) all(k.optJSONObject(i), role, out);
    }

    /** A character's own mouths on a sheet of {@code across} columns, on {@code paper} (0: see-through), in the order given. */
    static BufferedImage sheet(JSONObject doc, int across, int paper, List<String> sounds, List<String> order) throws Exception {
        List<JSONObject> m = new ArrayList<>();
        all(doc.getJSONObject("root"), "mouth", m);
        Map<String, BufferedImage> by = new LinkedHashMap<>();
        JSONArray k = m.get(0).getJSONArray("kids");
        for (int i = 0; i < k.length(); i++) by.put(k.getJSONObject(i).optString("shape", "frown"), img(doc, k.getJSONObject(i).getString("img")));
        if (order == null) order = new ArrayList<>(by.keySet());
        int cell = 0;
        for (BufferedImage b : by.values()) cell = Math.max(cell, Math.max(b.getWidth(), b.getHeight()));
        int z = 300 / cell + 1, c = cell * z + 60, down = (order.size() + across - 1) / across;
        BufferedImage s = new BufferedImage(c * across, c * down, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = s.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        if (paper != 0) {
            g.setColor(new java.awt.Color(paper));
            g.fillRect(0, 0, s.getWidth(), s.getHeight());
        }
        for (int i = 0; i < order.size(); i++) {
            BufferedImage b = by.get(order.get(i));
            int w = b.getWidth() * z, h = b.getHeight() * z;
            g.drawImage(b, i % across * c + (c - w) / 2, i / across * c + (c - h) / 2, w, h, null);
            sounds.add(order.get(i));
        }
        g.dispose();
        return s;
    }

    static List<MouthSort.Cut> cut(BufferedImage b, int across, int down) {
        int w = b.getWidth(), h = b.getHeight();
        return MouthSort.cut(SheetCutter.read(b.getRGB(0, 0, w, h, null, 0, w), w, h), across, down);
    }

    static List<MouthFit.Mouth> mouths(List<MouthSort.Cut> cuts, MouthSort.Sorted s) throws Exception {
        List<MouthFit.Mouth> out = new ArrayList<>();
        for (Map.Entry<String, Integer> e : s.of.entrySet()) {
            SheetCutter.Piece p = cuts.get(e.getValue()).piece;
            BufferedImage b = new BufferedImage(p.w, p.h, BufferedImage.TYPE_INT_ARGB);
            b.setRGB(0, 0, p.w, p.h, p.px, 0, p.w);
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            ImageIO.write(b, "png", o);
            out.add(new MouthFit.Mouth(e.getKey(), cuts.get(e.getValue()).n, "data:image/png;base64," + Base64.getEncoder().encodeToString(o.toByteArray()), p.w, p.h));
        }
        return out;
    }

    /** The character's pictures at the size they take up. */
    static Pics pics(JSONObject doc) {
        Map<String, BufferedImage> had = new HashMap<>();
        return new Pics() {
            BufferedImage of(String k) {
                BufferedImage got = had.get(k);
                if (got != null) return got;
                try {
                    got = img(doc, k);
                    JSONArray f = doc.optJSONObject("fine") == null ? null : doc.getJSONObject("fine").optJSONArray(k);
                    if (f != null) {
                        BufferedImage s = new BufferedImage(f.getInt(0), f.getInt(1), BufferedImage.TYPE_INT_ARGB);
                        Graphics2D g = s.createGraphics();
                        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                        g.drawImage(got, 0, 0, s.getWidth(), s.getHeight(), null);
                        g.dispose();
                        got = s;
                    }
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
                had.put(k, got);
                return got;
            }
            public boolean has(String k) { return doc.optJSONObject("pictures").has(k); }
            public int w(String k) { return of(k).getWidth(); }
            public int h(String k) { return of(k).getHeight(); }
            public int ver(String k) { return 1; }
            public byte[] alpha(String k) {
                BufferedImage b = of(k);
                int[] px = b.getRGB(0, 0, b.getWidth(), b.getHeight(), null, 0, b.getWidth());
                byte[] a = new byte[px.length];
                for (int i = 0; i < a.length; i++) a[i] = (byte) (px[i] >>> 24);
                return a;
            }
        };
    }

    /** One head angle drawn flat, its mouth saying a sound (a look at the result, not the room's renderer). */
    static void draw(Graphics2D g, JSONObject doc, JSONObject n, String sound) throws Exception {
        if (n.optBoolean("hidden")) return;
        if ("art".equals(n.optString("type"))) {
            BufferedImage b = img(doc, n.getString("img"));
            JSONArray f = doc.optJSONObject("fine") == null ? null : doc.getJSONObject("fine").optJSONArray(n.getString("img"));
            g.drawImage(b, (int) Math.round(n.optDouble("x")), (int) Math.round(n.optDouble("y")), f == null ? b.getWidth() : f.getInt(0), f == null ? b.getHeight() : f.getInt(1), null);
            return;
        }
        JSONArray k = n.getJSONArray("kids");
        if ("set".equals(n.optString("type"))) {
            JSONObject pk = n.getJSONObject("pick"), one = k.getJSONObject(0);
            for (int i = 0; i < k.length(); i++) if (k.getJSONObject(i).getString("id").equals(pk.optString("rest"))) one = k.getJSONObject(i);
            if ("viseme".equals(pk.optString("by"))) for (int i = k.length() - 1; i >= 0; i--) if (sound.equals(k.getJSONObject(i).optString("shape"))) one = k.getJSONObject(i);
            draw(g, doc, one, sound);
        } else for (int i = k.length() - 1; i >= 0; i--) draw(g, doc, k.getJSONObject(i), sound);          // (the first is in front)
    }

    static void picture(JSONObject doc, String file) throws Exception {
        JSONObject head = find(doc.getJSONObject("root"), "role", "head");
        List<JSONObject> views = new ArrayList<>();
        if (AngleOps.isTurnSet(head)) {
            for (JSONObject v : AngleOps.angles(head)) if (!"mirror".equals(v.optString("type"))) views.add(v);
        } else views.add(head);
        String[] says = {"Neutral", "Aa", "Ee", "Oh", "W-Oo", "F"};
        int W = doc.getInt("w"), H = doc.getInt("h");
        BufferedImage b = new BufferedImage(W / 2 * says.length, H / 2 * views.size(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = b.createGraphics();
        g.setColor(new java.awt.Color(0x9AB0CC));
        g.fillRect(0, 0, b.getWidth(), b.getHeight());
        for (int y = 0; y < views.size(); y++) for (int x = 0; x < says.length; x++) {
            Graphics2D q = (Graphics2D) g.create(x * W / 2, y * H / 2, W / 2, H / 2);
            q.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            q.scale(0.5, 0.5);
            draw(q, doc, views.get(y), says[x]);
            q.dispose();
        }
        ImageIO.write(b, "png", new File(OUT + file + ".png"));
    }

    static MouthFit.Done wear(JSONObject doc, List<MouthFit.Mouth> m, String angle) throws Exception {
        return MouthFit.wear(doc, pics(doc), m, angle, () -> "q" + id++);
    }

    static void clean(JSONObject doc, String what) {
        ok(FormatCheck.check(doc).isEmpty(), what + ": the room can open it (" + FormatCheck.check(doc) + ")");
    }

    public static void main(String[] a) throws Exception {
        sorting();
        List<MouthSort.Cut> tc = cut(sheet(read("starters/nan-face.character.json"), 4, 0, new ArrayList<>(), null), 4, 3);
        List<MouthFit.Mouth> set = mouths(tc, MouthSort.sortCuts(tc, null));
        topps(set);
        bare(set);
        for (int i = 0; i + 2 < a.length; i += 3) {                          // an own sheet, to look at
            List<MouthSort.Cut> c = cut(ImageIO.read(new File(a[i])), Integer.parseInt(a[i + 1]), Integer.parseInt(a[i + 2]));
            MouthSort.Sorted got = MouthSort.sortCuts(c, null);
            System.out.println(a[i] + ": " + c.size() + " " + got.of + " none for " + got.empty);
            JSONObject t = read("topps.character.json");
            wear(t, mouths(c, got), null);
            picture(t, "own-" + i / 3);
        }
        System.out.println(pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }

    /** Six faces with six kinds of mouth, their sounds known: on a see-through sheet, on white paper found without a grid, on cream paper. */
    static void sorting() throws Exception {
        int right = 0, of = 0;
        for (String f : new String[]{"starters/bolt", "starters/bramble", "starters/nan-face", "starters/otis-face", "starters/puddle", "starters/stripes", "pip"}) {
            JSONObject d = read(f + ".character.json");
            for (int way = 0; way < 3; way++) {
                List<String> is = new ArrayList<>();
                BufferedImage s = sheet(d, 4, way == 0 ? 0 : way == 1 ? 0xFFFFFF : 0xFFF5E0, is, null);
                List<MouthSort.Cut> c = way == 1 ? cut(s, 0, 0) : cut(s, 4, (is.size() + 3) / 4);
                ok(c.size() == is.size(), f + ", way " + way + ": every mouth is cut (" + c.size() + " of " + is.size() + ")");
                MouthSort.Sorted got = MouthSort.sortCuts(c, null);
                for (String need : MouthSort.NEEDED) {
                    of++;
                    Integer i = got.of.get(need);
                    if (i != null && is.get(c.get(i).n - 1).equals(need)) right++;
                    else System.out.println("     " + f + " way " + way + ": " + need + " is " + (i == null ? "none" : is.get(c.get(i).n - 1)));
                }
            }
        }
        System.out.println(right + " of " + of + " of the needed sounds sorted right");
        ok(right >= of * 0.94, "the sounds a voice needs are sorted right (" + right + " of " + of + ")");

        // the order on the sheet does not matter, an empty cell keeps its number, and what somebody names stays named
        List<String> is = new ArrayList<>();
        BufferedImage s = sheet(read("starters/otis-face.character.json"), 4, 0, is, Arrays.asList("Oh", "F", "Neutral", "Smile", "M", "Aa", "W-Oo", "Ee"));
        List<MouthSort.Cut> c = cut(s, 4, 2);
        MouthSort.Sorted got = MouthSort.sortCuts(c, null);
        ok(got.of.get("Neutral") == 2 && got.of.get("Oh") == 0 && got.of.get("Ee") == 7, "shuffled: " + got.of);
        Graphics2D g = s.createGraphics();
        g.setComposite(java.awt.AlphaComposite.Clear);
        g.fillRect(s.getWidth() / 4, 0, s.getWidth() / 4, s.getHeight() / 2);
        g.dispose();
        c = cut(s, 4, 2);
        ok(c.size() == 7 && c.get(1).n == 3 && c.get(6).n == 8, "an empty cell: the others keep their numbers");
        Map<Integer, String> named = new HashMap<>();
        named.put(8, "Smile");
        named.put(4, "Ee");
        got = MouthSort.sortCuts(c, named);
        ok(c.get(got.of.get("Smile")).n == 8 && c.get(got.of.get("Ee")).n == 4, "named ones are what they were named: " + got.of);
        ok("M".equals(MouthSort.sound("MBP")) && "W-Oo".equals(MouthSort.sound("oo")) && "Aa".equals(MouthSort.sound(" Ah! ")) && "Neutral".equals(MouthSort.sound("rest"))
                && "F".equals(MouthSort.sound("F/V")) && MouthSort.sound("banana") == null, "the words people use for sounds");
        for (String q : MouthSort.SOUNDS) ok(q.equals(MouthSort.sound(q)), q + " means itself");
    }

    /** On Topps: a mouth at every angle already, one of them hidden, each with buttons of its own. */
    static void topps(List<MouthFit.Mouth> set) throws Exception {
        JSONObject topps = read("topps.character.json");
        Object before = topps.get("pictures");
        int nodes = topps.toString().split("\"trig\"").length;
        MouthFit.Done d = wear(topps, set, null);
        ok(d.why == null && !d.guessed && d.on.size() == 7 && d.without.isEmpty(), "Topps talks at all 7 angles: " + d.on + d.without);
        ok(topps.get("pictures") != before, "a new pictures object, so the stage loads them");
        clean(topps, "Topps");
        ok(topps.toString().split("\"trig\"").length == nodes, "the mouth's buttons are all still there");
        JSONObject fresh = read("topps.character.json");
        List<JSONObject> now = new ArrayList<>(), was = new ArrayList<>();
        all(topps.getJSONObject("root"), "mouth", now);
        all(fresh.getJSONObject("root"), "mouth", was);
        ok(now.size() == was.size(), "as many mouths as before");
        Pics tp = pics(topps), fp = pics(fresh);
        for (int i = 0; i < now.size(); i++) {
            JSONObject m = now.get(i), rest = find(m, "id", m.getJSONObject("pick").getString("rest")), old = find(was.get(i), "id", was.get(i).getJSONObject("pick").getString("rest"));
            ok("viseme".equals(m.getJSONObject("pick").getString("by")) && "Neutral".equals(rest.optString("shape")) && m.getString("id").equals(was.get(i).getString("id")), "mouth " + i + " is picked by the voice and rests shut");
            double x = rest.getDouble("x") + tp.w(rest.getString("img")) / 2.0, ox = old.getDouble("x") + fp.w(old.getString("img")) / 2.0;
            ok(Math.abs(x - ox) < 14 && rest.getDouble("y") > old.getDouble("y") - 6 && rest.getDouble("y") < old.getDouble("y") + fp.h(old.getString("img")), "mouth " + i + " is where the old one was (" + Math.round(x - ox) + " px off)");
            ok(m.optBoolean("hidden") == was.get(i).optBoolean("hidden"), "a hidden one stays hidden");
        }
        picture(topps, "topps");
        int kids = now.get(0).getJSONArray("kids").length();
        wear(topps, set, null);
        now.clear();
        all(topps.getJSONObject("root"), "mouth", now);
        ok(now.get(0).getJSONArray("kids").length() == kids && talks(topps) == 7, "worn again, the first sheet's mouths make way");

        ok(MouthFit.say(topps.getJSONObject("root"), 4, "Surprised") && find(now.get(2), "shape", "Surprised").getInt("sheet") == 4 && find(now.get(2), "shape", "Oh").getInt("sheet") == 10
                && find(now.get(5), "shape", "Surprised").getInt("sheet") == 4, "drawing 4 is Surprised at every angle, and the two swap");
        ok(!MouthFit.say(topps.getJSONObject("root"), 99, "Oh"), "no drawing 99");

        JSONObject one = read("topps.character.json");
        d = wear(one, set, "left profile");
        ok(d.on.equals(Arrays.asList("Left Profile")) && talks(one) == 1, "a sheet for one angle: " + d.on);
        String same = one.toString();
        ok("angle".equals(wear(one, set, "sideways").why) && same.equals(one.toString()), "no such angle: nothing changes");
    }

    /** A head without a mouth: one that turns, and one of a single drawing. */
    static void bare(List<MouthFit.Mouth> set) throws Exception {
        JSONObject bare = read("pip.character.json");
        strip(bare.getJSONObject("root"));
        MouthFit.Done d = wear(bare, set, null);
        ok(d.guessed && d.on.size() == 6, "a head without mouths gets one at each angle: " + d.on);
        clean(bare, "Pip");
        picture(bare, "pip-bare");

        BufferedImage round = new BufferedImage(300, 360, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = round.createGraphics();
        g.setColor(new java.awt.Color(0xE8B48C));
        g.fillOval(0, 0, 300, 360);
        g.dispose();
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        ImageIO.write(round, "png", o);
        JSONObject flat = read("starters/otis-face.character.json");
        JSONObject face = new JSONObject().put("type", "art").put("id", "f1").put("name", "Face").put("role", "head").put("x", 100).put("y", 80)
                .put("links", new JSONArray().put(new JSONObject().put("sig", "roll").put("prop", "rot").put("amt", 16))).put("img", "face");
        flat.put("w", 512).put("h", 512).put("root", new JSONObject().put("type", "group").put("id", "r").put("name", "Me").put("kids", new JSONArray().put(face)))
                .put("pictures", new JSONObject().put("face", "data:image/png;base64," + Base64.getEncoder().encodeToString(o.toByteArray())))
                .put("triggers", new JSONArray()).put("poses", new JSONArray()).put("palettes", new JSONArray());
        flat.remove("fine");
        d = wear(flat, set, null);
        JSONObject head = find(flat.getJSONObject("root"), "role", "head");
        ok(d.guessed && d.on.size() == 1 && "group".equals(head.getString("type")) && "f1".equals(head.getString("id")) && head.has("links") && head.getJSONArray("kids").length() == 2
                && !head.getJSONArray("kids").getJSONObject(1).has("links"), "a head of one drawing becomes a head with a mouth, and turns as before");
        clean(flat, "one drawing");
        picture(flat, "one-drawing");
        JSONObject none = new JSONObject(flat.toString());
        find(none.getJSONObject("root"), "role", "head").remove("role");
        strip(none.getJSONObject("root"));
        String same = none.toString();
        ok("head".equals(wear(none, set, null).why) && same.equals(none.toString()), "nothing is called the head: nothing changes");

        // a mouth that is one drawing keeps it, with its own hinge, among the new ones
        JSONObject solo = new JSONObject(flat.toString()), hd = find(solo.getJSONObject("root"), "role", "head");
        JSONObject first = find(hd, "role", "mouth").getJSONArray("kids").getJSONObject(0);
        first.put("role", "mouth").put("depth", 0.8).put("hinge", new JSONObject().put("rest", "open").put("angle", 30)).put("id", "m1");
        first.remove("shape");
        first.remove("sheet");
        hd.put("kids", new JSONArray().put(first).put(hd.getJSONArray("kids").getJSONObject(1)));
        d = wear(solo, set, null);
        JSONObject m = find(solo.getJSONObject("root"), "id", "m1");
        ok(!d.guessed && "set".equals(m.getString("type")) && "mouth".equals(m.getString("role")) && m.getJSONArray("kids").length() == set.size() + 1
                && m.getJSONArray("kids").getJSONObject(set.size()).has("hinge"), "a mouth of one drawing becomes a set and keeps it");
        clean(solo, "one mouth");
    }

    /** How many mouths have a resting shape for the voice. */
    static int talks(JSONObject doc) {
        int n = 0;
        List<JSONObject> m = new ArrayList<>();
        all(doc.optJSONObject("root"), "mouth", m);
        for (JSONObject q : m) if (find(q, "shape", "Neutral") != null) n++;
        return n;
    }

    static void strip(JSONObject n) throws Exception {
        JSONArray k = n.optJSONArray("kids"), keep = new JSONArray();
        if (k == null) return;
        for (int i = 0; i < k.length(); i++) if (!"mouth".equals(k.getJSONObject(i).optString("role"))) {
            strip(k.getJSONObject(i));
            keep.put(k.getJSONObject(i));
        }
        n.put("kids", keep);
    }
}
