import cc.joycreator.avatar.file.MouthSheet;
import cc.joycreator.avatar.intake.MouthSort;
import cc.joycreator.avatar.intake.SheetCutter;
import cc.joycreator.avatar.solve.CharacterSolver;
import cc.joycreator.avatar.solve.Item;
import cc.joycreator.avatar.solve.Pics;
import cc.joycreator.avatar.solve.Signals;
import cc.joycreator.avatar.solve.SolveOut;
import org.json.JSONArray;
import org.json.JSONObject;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * P113, a sheet of mouths to a talking mouth, on the PC:
 * 1. the guess from the pixels (MouthSort) on Pip's own eight drawn mouths, laid out as a 4x4 sheet (on a see-through sheet and on a
 *    white one), cut by the room's own cutter (SheetCutter.cells + extract);
 * 2. one tap fixes a drawing (the shape moves, one drawing per shape);
 * 3. the cut mouths put on Pip (MouthSheet.attach): every head angle's mouth swapped, ids and depth kept, the resting one where the old
 *    one was;
 * 4. the room's solver (the same code the stage and the export draw with) then draws the sheet's mouth at every angle (turned, up,
 *    mirrored, tipped) on the old mouth's spot, and the voice's shape picks the sheet's drawing for that sound.
 *
 * Usage:  bash tools/jvm-harness/run-avatar-mouthsheet.sh [--write-sheet <png>]
 */
public class MouthSheetTest {
    static int pass, fail;

    static void ok(boolean c, String what) {
        if (c) pass++;
        else fail++;
        System.out.println((c ? "ok   " : "FAIL ") + what);
    }

    static final String PIP = "app/src/main/assets/avatar/pip.character.json";
    static final String[] PIP_SHAPES = {"Neutral", "Aa", "Ee", "Oh", "W-Oo", "M", "F", "Smile"};

    public static void main(String[] args) throws Exception {
        JSONObject pip = new JSONObject(new String(Files.readAllBytes(Paths.get(PIP)), StandardCharsets.UTF_8));
        JSONObject frontMouth = find(pip.getJSONObject("root"), "n4zfjb");
        Map<String, BufferedImage> art = new HashMap<>();
        JSONArray fk = frontMouth.getJSONArray("kids");
        for (int i = 0; i < fk.length(); i++)
            art.put(fk.getJSONObject(i).getString("shape"), decode(pip.getJSONObject("pictures").getString(fk.getJSONObject(i).getString("img"))));

        // ── 1. the guess, on a 4x4 sheet of Pip's mouths (3x, centred in 120 px cells, the last eight cells empty) ──
        for (boolean white : new boolean[]{false, true}) {
            int cell = 120, W = cell * 4, H = cell * 4;
            int[] px = sheet(art, cell, white);
            if (white && args.length > 1 && args[0].equals("--write-sheet")) writePng(px, W, H, args[1]);
            SheetCutter.Sheet s = SheetCutter.read(px, W, H);
            List<SheetCutter.Comp> cells = SheetCutter.cells(s, 4, 4);
            ok(cells.size() == 16, (white ? "white" : "see-through") + " sheet: 16 cells for a 4x4 grid");
            List<MouthSort.Measure> ms = new ArrayList<>();
            List<SheetCutter.Piece> pieces = new ArrayList<>();
            for (SheetCutter.Comp c : cells) {
                SheetCutter.Piece p = SheetCutter.extract(s, c);
                pieces.add(p);
                ms.add(p == null ? new MouthSort.Measure() : MouthSort.measure(p.px, p.w, p.h));
            }
            String[] g = MouthSort.guess(ms);
            int right = 0;
            StringBuilder said = new StringBuilder();
            for (int i = 0; i < PIP_SHAPES.length; i++) {
                if (PIP_SHAPES[i].equals(g[i])) right++;
                said.append(PIP_SHAPES[i]).append("->").append(g[i]).append(' ');
            }
            boolean emptyLeft = true;
            for (int i = 8; i < 16; i++) if (g[i] != null || pieces.get(i) != null) emptyLeft = false;
            ok(emptyLeft, (white ? "white" : "see-through") + " sheet: the eight empty cells are no drawing and get no shape");
            ok(right >= 7, (white ? "white" : "see-through") + " sheet: " + right + " of 8 of Pip's drawn mouths sorted right  [" + said.toString().trim() + "]");
            ok("Neutral".equals(g[0]) && "Aa".equals(g[1]) && "Ee".equals(g[2]) && "Oh".equals(g[3]),
                    (white ? "white" : "see-through") + " sheet: the voice's main shapes (Neutral, Aa, Ee, Oh) are right");
        }
        // a sheet with no resting mouth among the best fits still gets one
        List<MouthSort.Measure> two = new ArrayList<>();
        two.add(MouthSort.measure(argb(art.get("Aa")), art.get("Aa").getWidth(), art.get("Aa").getHeight()));
        two.add(MouthSort.measure(argb(art.get("Oh")), art.get("Oh").getWidth(), art.get("Oh").getHeight()));
        String[] g2 = MouthSort.guess(two);
        ok("Neutral".equals(g2[0]) || "Neutral".equals(g2[1]), "two open mouths only: one of them still becomes the resting mouth (" + g2[0] + ", " + g2[1] + ")");

        // ── 2. one tap fixes a drawing ──
        String[] fix = {"Neutral", "Aa", "Ee", null};
        MouthSort.set(fix, 3, "Aa");
        ok("Aa".equals(fix[3]) && fix[1] == null, "one tap: drawing 4 becomes Aa and drawing 2 gives Aa up");
        MouthSort.set(fix, 0, null);
        ok(fix[0] == null, "one tap: a drawing can be left unsorted");

        // ── 3. the cut mouths on Pip ──
        int cell = 120;
        SheetCutter.Sheet s = SheetCutter.read(sheet(art, cell, false), cell * 4, cell * 4);
        List<SheetCutter.Comp> cells = SheetCutter.cells(s, 4, 4);
        List<MouthSort.Measure> ms = new ArrayList<>();
        List<SheetCutter.Piece> pieces = new ArrayList<>();
        for (SheetCutter.Comp c : cells) {
            SheetCutter.Piece p = SheetCutter.extract(s, c);
            if (p == null) continue;
            pieces.add(p);
            ms.add(MouthSort.measure(p.px, p.w, p.h));
        }
        String[] g = MouthSort.guess(ms);
        for (int i = 0; i < g.length; i++) MouthSort.set(g, i, PIP_SHAPES[i]);         // (the person fixed any wrong ones)
        List<MouthSheet.Cut> cuts = new ArrayList<>();
        for (int i = 0; i < pieces.size(); i++) {
            SheetCutter.Piece p = pieces.get(i);
            SheetCutter.Comp c = cells.get(i);
            cuts.add(new MouthSheet.Cut(png(p.px, p.w, p.h), p.w, p.h, p.sx - c.cell[0], p.sy - c.cell[1], g[i]));
        }
        JSONObject before = new JSONObject(pip.toString());
        JSONObject doc = new JSONObject(pip.toString());
        TestPics oldPics = new TestPics(doc);
        int[] n = {0};
        MouthSheet.Result r = MouthSheet.attach(doc, cuts, img -> oldPics.has(img) ? new int[]{oldPics.w(img), oldPics.h(img)} : null, () -> "q" + (n[0]++));
        ok(r.refused == null && r.places == 6, "attach: Pip's six drawn head angles (three more are mirrors of them) each get the sheet's mouth (" + r.places + " places" + (r.refused != null ? ", refused: " + r.refused : "") + ")");
        String[] angleMouths = {"n4zfjb", "n5pih0", "n6fsca", "n759wz", "n7vles", "n8l2hm"};
        int kept = 0;
        for (String id : angleMouths) {
            JSONObject m = find(doc.getJSONObject("root"), id);
            if (m != null && "viseme".equals(m.getJSONObject("pick").getString("by")) && m.getJSONArray("kids").length() == 8 && m.has("depth")
                    && "mouth".equals(m.optString("role")) && !before.getJSONObject("pictures").has(m.getJSONArray("kids").getJSONObject(0).getString("img"))) kept++;
        }
        ok(kept == 6, "attach: every angle's mouth keeps its id, role and depth, and now holds the sheet's 8 drawings picked by sound (" + kept + " of 6)");
        JSONObject front = find(doc.getJSONObject("root"), "n4zfjb");
        String restId = front.getJSONObject("pick").getString("rest");
        ok("Neutral".equals(kidById(front, restId).optString("shape")), "attach: the resting drawing is the sheet's Neutral");
        ok(doc.getJSONObject("pictures").length() == before.getJSONObject("pictures").length() + 8, "attach: 8 pictures added once (shared by every angle), none lost");
        ok(doc.optJSONObject("fine") != null && doc.getJSONObject("fine").length() == 8, "attach: the 3x painted drawings are kept sharp (fine sizes)");

        // ── 4. the solver: every angle, and the voice ──
        TestPics newPics = new TestPics(doc), pipPics = new TestPics(before);
        String[][] poses = {{"rest", "0", "0", "0"}, {"turned left", "-1", "0", "0"}, {"turned right (mirrored)", "1", "0", "0"}, {"looking up", "0", "-1", "0"},
                {"looking down left", "-1", "1", "0"}, {"tipped 25", "0", "0", "25"}, {"turned left and tipped -20", "-1", "0", "-20"}};
        for (String[] p : poses) {
            double[] a = mouthCentre(before, pipPics, p, null), b = mouthCentre(doc, newPics, p, null);
            String drawnImg = mouthImg(doc, newPics, p, null);
            boolean sheets = drawnImg != null && !before.getJSONObject("pictures").has(drawnImg);      // the sheet's drawing, not the old one
            boolean near = sheets && a != null && b != null && Math.hypot(a[0] - b[0], a[1] - b[1]) < 2.0;
            ok(near, "solver, " + p[0] + ": the sheet's resting mouth is drawn on the old mouth's spot ("
                    + (a == null || b == null ? "not drawn" : String.format("%.1f px apart", Math.hypot(a[0] - b[0], a[1] - b[1]))) + ")");
        }
        Map<String, String> imgOfShape = new HashMap<>();
        JSONArray k = front.getJSONArray("kids");
        for (int i = 0; i < k.length(); i++) imgOfShape.put(k.getJSONObject(i).optString("shape"), k.getJSONObject(i).getString("img"));
        for (String vis : new String[]{"Aa", "Ee", "Oh", "W-Oo", "S"}) {
            String drawn = mouthImg(doc, newPics, new String[]{"talk", "0", "0", "0"}, vis);
            String want = imgOfShape.get(vis.equals("S") ? "Ee" : vis);                  // (S falls back to Ee: the room's own fallbacks)
            ok(want != null && want.equals(drawn), "solver, the voice says " + vis + ": the sheet's " + (vis.equals("S") ? "Ee (S falls back to it)" : vis) + " drawing is drawn");
        }
        String leftTalk = mouthImg(doc, newPics, new String[]{"talk left", "-1", "0", "0"}, "Oh");
        ok(imgOfShape.get("Oh").equals(leftTalk), "solver, turned left and saying Oh: the sheet's Oh at that angle too");

        // ── refusals in words ──
        JSONObject noHead = new JSONObject("{\"format\":\"joycreator.character/2\",\"root\":{\"type\":\"group\",\"id\":\"r\",\"kids\":[{\"type\":\"art\",\"id\":\"a\",\"img\":\"i\",\"x\":0,\"y\":0}]},\"pictures\":{}}");
        MouthSheet.Result nr = MouthSheet.attach(noHead, cuts, img -> new int[]{10, 10}, () -> "z");
        ok(nr.refused != null && nr.places == 0 && noHead.getJSONObject("pictures").length() == 0, "no head and no mouth: refused in words, nothing changed");
        // a head group with a face and no mouth: one is put in, low in the middle of the face
        JSONObject faceOnly = new JSONObject("{\"format\":\"joycreator.character/2\",\"root\":{\"type\":\"group\",\"id\":\"r\",\"kids\":[{\"type\":\"group\",\"id\":\"h\",\"role\":\"head\",\"kids\":[{\"type\":\"art\",\"id\":\"f\",\"role\":\"face\",\"img\":\"face\",\"x\":100,\"y\":50}]}]},\"pictures\":{\"face\":\"x\"}}");
        MouthSheet.Result fr = MouthSheet.attach(faceOnly, cuts, img -> img.equals("face") ? new int[]{200, 200} : null, () -> "y" + (n[0]++));
        JSONArray hk = find(faceOnly.getJSONObject("root"), "h").getJSONArray("kids");
        JSONObject added = hk.getJSONObject(hk.length() - 1);
        JSONObject restKid = kidById(added, added.getJSONObject("pick").getString("rest"));
        double fineW = faceOnly.getJSONObject("fine").getJSONArray(restKid.getString("img")).getDouble(0);
        double cx = restKid.getDouble("x") + fineW / 2;
        ok(fr.places == 1 && "mouth".equals(added.optString("role")) && Math.abs(cx - 200) < 1.5 && restKid.getDouble("y") > 170,
                "a face with no mouth: the sheet's mouth goes in, centred low on the face (centre x " + Math.round(cx) + ", y " + restKid.getDouble("y") + ")");

        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    /** Centre of the drawn mouth for a pose (null shape: nobody talking, the resting drawing). */
    static double[] mouthCentre(JSONObject ch, Pics pics, String[] pose, String vis) throws Exception {
        Item it = mouthItem(ch, pics, pose, vis);
        if (it == null) return null;
        double minX = 1e9, minY = 1e9, maxX = -1e9, maxY = -1e9;
        for (int i = 0; i < it.v.length; i += 2) {
            minX = Math.min(minX, it.v[i]);
            maxX = Math.max(maxX, it.v[i]);
            minY = Math.min(minY, it.v[i + 1]);
            maxY = Math.max(maxY, it.v[i + 1]);
        }
        return new double[]{(minX + maxX) / 2, (minY + maxY) / 2};
    }

    static String mouthImg(JSONObject ch, Pics pics, String[] pose, String vis) throws Exception {
        Item it = mouthItem(ch, pics, pose, vis);
        return it == null ? null : it.img;
    }

    /** The drawn piece that belongs to a mouth set, after 8 frames at 30 a second (as the room's golden checks). */
    static Item mouthItem(JSONObject ch, Pics pics, String[] pose, String vis) throws Exception {
        java.util.Set<String> mouthKids = new java.util.HashSet<>();
        walk(ch.getJSONObject("root"), q -> {
            if ("mouth".equals(q.optString("role"))) {
                JSONArray k = q.optJSONArray("kids");
                for (int i = 0; k != null && i < k.length(); i++) mouthKids.add(k.optJSONObject(i).optString("id"));
                mouthKids.add(q.optString("id"));
            }
        });
        CharacterSolver sv = new CharacterSolver(new JSONObject(ch.toString()), pics);
        CharacterSolver.Opt opt = new CharacterSolver.Opt();
        opt.live = true;
        opt.dt = 1 / 30.0;
        Signals S = new Signals();
        S.turnX = Double.parseDouble(pose[1]);
        S.turnY = Double.parseDouble(pose[2]);
        S.roll = Double.parseDouble(pose[3]);
        if (vis != null) {
            S.mouth = 0.8;
            S.viseme = vis;
        }
        SolveOut o = null;
        for (int i = 0; i < 8; i++) {
            S.t = i / 30.0;
            o = sv.eval(S, opt);
        }
        Item hit = null;
        for (Item it : o.items) if (!it.ghost && mouthKids.contains(it.id) && it.a > 0.5) hit = it;
        return hit;
    }

    // ── helpers ──

    static int[] sheet(Map<String, BufferedImage> art, int cell, boolean white) {
        int W = cell * 4, H = cell * 4;
        int[] px = new int[W * H];
        if (white) java.util.Arrays.fill(px, 0xFFFFFFFF);
        for (int i = 0; i < PIP_SHAPES.length; i++) {
            BufferedImage im = art.get(PIP_SHAPES[i]);
            int sw = im.getWidth() * 3, sh = im.getHeight() * 3;
            int ox = (i % 4) * cell + (cell - sw) / 2, oy = (i / 4) * cell + (cell - sh) / 2;
            for (int y = 0; y < sh; y++)
                for (int x = 0; x < sw; x++) {
                    int c = im.getRGB(x / 3, y / 3), a = c >>> 24;
                    int q = (oy + y) * W + ox + x;
                    if (!white) px[q] = c;
                    else if (a > 0) {                                                        // over white
                        int r = ((c >> 16 & 255) * a + 255 * (255 - a)) / 255, gg = ((c >> 8 & 255) * a + 255 * (255 - a)) / 255, b = ((c & 255) * a + 255 * (255 - a)) / 255;
                        px[q] = 0xFF000000 | (r << 16) | (gg << 8) | b;
                    }
                }
        }
        return px;
    }

    static int[] argb(BufferedImage im) {
        int w = im.getWidth(), h = im.getHeight();
        int[] px = new int[w * h];
        im.getRGB(0, 0, w, h, px, 0, w);
        return px;
    }

    static BufferedImage decode(String dataUrl) throws Exception {
        return ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(dataUrl.substring(dataUrl.indexOf(',') + 1))));
    }

    static String png(int[] px, int w, int h) throws Exception {
        BufferedImage im = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        im.setRGB(0, 0, w, h, px, 0, w);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        ImageIO.write(im, "png", o);
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(o.toByteArray());
    }

    static void writePng(int[] px, int w, int h, String path) throws Exception {
        BufferedImage im = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        im.setRGB(0, 0, w, h, px, 0, w);
        ImageIO.write(im, "png", new java.io.File(path));
    }

    static JSONObject kidById(JSONObject set, String id) throws Exception {
        JSONArray k = set.getJSONArray("kids");
        for (int i = 0; i < k.length(); i++) if (id.equals(k.getJSONObject(i).optString("id"))) return k.getJSONObject(i);
        return new JSONObject();
    }

    interface V {
        void at(JSONObject n);
    }

    static void walk(JSONObject n, V v) {
        v.at(n);
        JSONArray k = n.optJSONArray("kids");
        if (k != null) for (int i = 0; i < k.length(); i++) if (k.optJSONObject(i) != null) walk(k.optJSONObject(i), v);
    }

    static JSONObject find(JSONObject n, String id) {
        JSONObject[] hit = {null};
        walk(n, q -> {
            if (hit[0] == null && id.equals(q.optString("id"))) hit[0] = q;
        });
        return hit[0];
    }

    /** The character's pictures decoded on the PC, honouring {@code fine} as the phone's BitmapPics does. */
    static final class TestPics implements Pics {
        final Map<String, int[]> size = new HashMap<>();
        final Map<String, byte[]> alpha = new HashMap<>();

        TestPics(JSONObject ch) throws Exception {
            JSONObject pics = ch.optJSONObject("pictures"), fine = ch.optJSONObject("fine");
            if (pics == null) return;
            for (String key : pics.keySet()) {
                String u = pics.getString(key);
                BufferedImage im = u.startsWith("data:") ? decode(u) : null;
                if (im == null) continue;
                int w = im.getWidth(), h = im.getHeight();
                JSONArray f = fine == null ? null : fine.optJSONArray(key);
                int ww = w, hh = h;
                if (f != null && f.optInt(0, 0) > 0 && f.optInt(1, 0) > 0 && f.optInt(0) < w) {
                    ww = f.optInt(0);
                    hh = f.optInt(1);
                }
                byte[] al = new byte[ww * hh];
                for (int y = 0; y < hh; y++) for (int x = 0; x < ww; x++) al[y * ww + x] = (byte) ((im.getRGB(x * w / ww, y * h / hh) >>> 24) & 0xff);
                size.put(key, new int[]{ww, hh});
                alpha.put(key, al);
            }
        }

        public boolean has(String img) {
            return size.containsKey(img);
        }

        public int w(String img) {
            return size.get(img)[0];
        }

        public int h(String img) {
            return size.get(img)[1];
        }

        public int ver(String img) {
            return 1;
        }

        public byte[] alpha(String img) {
            return alpha.get(img);
        }
    }
}
