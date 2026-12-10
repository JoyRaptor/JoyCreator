import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.intake.PartReturnSwap;
import cc.joycreator.avatar.intake.PngPeek;
import cc.joycreator.avatar.ui.RoomEdit;
import org.json.JSONArray;
import org.json.JSONObject;

import java.awt.image.BufferedImage;
import java.awt.image.IndexColorModel;
import java.io.ByteArrayOutputStream;
import java.util.Random;

/** AVA-k: a part sent to JoyBrush and back (PartReturnSwap, PngPeek). Pure Java; the pictures are made with ImageIO here only. */
public class PartReturnSwapTest {
    static int pass, fail;
    static void ok(boolean c, String what) { if (c) pass++; else { fail++; System.out.println("FAIL: " + what); } }

    static final PartReturnSwap.Codec CODEC = new PartReturnSwap.Codec() {
        public String encode(byte[] b) { return java.util.Base64.getEncoder().encodeToString(b); }
        public byte[] decode(String t) { return java.util.Base64.getDecoder().decode(t); }
    };

    static byte[] png(BufferedImage b) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(b, "png", o);
        return o.toByteArray();
    }

    /** A noisy see-through picture (so every PNG filter is used); returns how many pixels have alpha >= 16 through {@code seen[0]}. */
    static byte[] noisy(int w, int h, long seed, long[] seen) throws Exception {
        BufferedImage b = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Random r = new Random(seed);
        long n = 0;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int a = r.nextInt(3) == 0 ? 0 : 100 + r.nextInt(156);
            if (x > w / 2) a = a / 20;                                  // part of the picture is nearly clear
            if (a >= PngPeek.VISIBLE) n++;
            b.setRGB(x, y, (a << 24) | ((x * 7) & 255) << 16 | ((y * 5) & 255) << 8 | ((x + y) & 255));
        }
        if (seen != null) seen[0] = n;
        return png(b);
    }

    static byte[] blank(int w, int h) throws Exception { return png(new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)); }

    static byte[] solid(int w, int h) throws Exception {
        BufferedImage b = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) b.setRGB(x, y, 0xff3366 + x);
        return png(b);
    }


    /** A PNG made by hand (RGBA, 8-bit): row y uses filter y % 5, and the header may claim more rows than there are. */
    static byte[] handmade(int[][] alpha, int claimedH, int cut) throws Exception {
        int h = alpha.length, w = alpha[0].length, row = w * 4;
        byte[][] raw = new byte[h][row];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            raw[y][x * 4] = (byte) (x * 40 + y * 3); raw[y][x * 4 + 1] = (byte) (y * 50 + x); raw[y][x * 4 + 2] = (byte) (x * y * 9); raw[y][x * 4 + 3] = (byte) alpha[y][x];
        }
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        for (int y = 0; y < h; y++) {
            int f = y % 5;
            data.write(f);
            for (int i = 0; i < row; i++) {
                int A = i >= 4 ? raw[y][i - 4] & 255 : 0, B = y > 0 ? raw[y - 1][i] & 255 : 0, C = i >= 4 && y > 0 ? raw[y - 1][i - 4] & 255 : 0;
                int pa = Math.abs(B - C), pb = Math.abs(A - C), pc = Math.abs(A + B - 2 * C);
                int pred = f == 0 ? 0 : f == 1 ? A : f == 2 ? B : f == 3 ? (A + B) / 2 : (pa <= pb && pa <= pc ? A : pb <= pc ? B : C);
                data.write((raw[y][i] - pred) & 255);
            }
        }
        java.util.zip.Deflater df = new java.util.zip.Deflater();
        byte[] all = data.toByteArray();
        df.setInput(all, 0, all.length - cut);
        df.finish();
        byte[] buf = new byte[65536];
        int n = df.deflate(buf);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(new byte[]{(byte) 137, 80, 78, 71, 13, 10, 26, 10});
        java.io.DataOutputStream d = new java.io.DataOutputStream(o);
        d.writeInt(13); d.writeBytes("IHDR"); d.writeInt(w); d.writeInt(claimedH); d.write(new byte[]{8, 6, 0, 0, 0}); d.writeInt(0);
        d.writeInt(n); d.writeBytes("IDAT"); d.write(buf, 0, n); d.writeInt(0);
        d.writeInt(0); d.writeBytes("IEND"); d.writeInt(0);
        return o.toByteArray();
    }

    static final String FORMAT = "joycreator.character/2";

    static JSONObject doc(byte[] armPng, byte[] legPng) throws Exception {
        JSONObject arm = new JSONObject().put("id", "arm").put("type", "art").put("name", "Arm").put("img", "iA");
        JSONObject legA = new JSONObject().put("id", "legA").put("type", "art").put("img", "iL");
        JSONObject leg = new JSONObject().put("id", "leg").put("type", "set").put("kids", new JSONArray().put(legA));
        JSONObject empty = new JSONObject().put("id", "air").put("type", "group").put("kids", new JSONArray());
        JSONObject root = new JSONObject().put("id", "root").put("type", "group").put("name", "T")
                .put("kids", new JSONArray().put(arm).put(leg).put(empty));
        return new JSONObject().put("format", FORMAT).put("name", "T").put("w", 400).put("h", 400).put("root", root)
                .put("triggers", new JSONArray()).put("settings", new JSONObject()).put("poses", new JSONArray()).put("palettes", new JSONArray())
                .put("pictures", new JSONObject().put("iA", "data:image/png;base64," + CODEC.encode(armPng)).put("iL", "data:image/png;base64," + CODEC.encode(legPng)));
    }

    static String imgOf(JSONObject d, String id) { return PartReturnSwap.imgOf(d, id); }

    public static void main(String[] a) throws Exception {
        // ── the token ──
        String t = PartReturnSwap.token("Characters/Topps.joychar", "arm", "iA");
        PartReturnSwap.Token tk = PartReturnSwap.parse(t);
        ok(tk != null && tk.character.equals("Characters/Topps.joychar") && tk.part.equals("arm") && tk.img.equals("iA"), "a token reads back whole");
        ok(PartReturnSwap.parse(null) == null && PartReturnSwap.parse("") == null && PartReturnSwap.parse("nonsense") == null, "no token, an empty one and nonsense read as none");
        ok(PartReturnSwap.parse("{\"c\":\"x\",\"p\":\"arm\"}") == null, "a token with a piece missing reads as none");
        ok(PartReturnSwap.token("a", "b", "c").equals(PartReturnSwap.token("a", "b", "c")) && !PartReturnSwap.token("a", "b", "c").equals(PartReturnSwap.token("a", "z", "c")), "the part id is in the token");
        PartReturnSwap.Token odd = PartReturnSwap.parse(PartReturnSwap.token("My \"best\" friend/é.joychar", "p 1", "i"));
        ok(odd != null && odd.character.equals("My \"best\" friend/é.joychar") && odd.part.equals("p 1"), "quotes, spaces and accents in the path survive");

        // ── the PNG reader against ImageIO's own pixels ──
        long[] seen = {0};
        byte[] arm = noisy(64, 40, 1, seen);
        PngPeek.Info in = PngPeek.read(arm, 4096);
        ok(in.status == PngPeek.Status.OK && in.w == 64 && in.h == 40, "size read: " + in.w + "x" + in.h);
        ok(in.hasAlpha, "a picture with an alpha channel says so");
        ok(in.visible == seen[0], "seen pixels counted exactly through every filter: " + in.visible + " vs " + seen[0]);
        ok(PngPeek.size(arm)[0] == 64 && PngPeek.size(arm)[1] == 40, "header size");
        ok(PngPeek.size(new byte[]{1, 2, 3}) == null && PngPeek.size(null) == null, "no size from rubbish");
        // palette picture with a see-through entry (a tRNS chunk)
        byte[] r = {0, (byte) 255}, g = {0, 0}, bl = {0, 0}, al = {0, (byte) 255};
        BufferedImage pal = new BufferedImage(10, 10, BufferedImage.TYPE_BYTE_INDEXED, new IndexColorModel(8, 2, r, g, bl, al));
        for (int y = 0; y < 10; y++) for (int x = 0; x < 5; x++) pal.getRaster().setSample(x, y, 0, 1);
        PngPeek.Info pi = PngPeek.read(png(pal), 4096);
        ok(pi.status == PngPeek.Status.OK && pi.hasAlpha && pi.visible == 50, "a palette picture's clear entry is not counted: " + pi.visible);
        ok(PngPeek.read(solid(8, 8), 4096).hasAlpha == false, "a plain colour picture has no alpha");
        ok(PngPeek.read(new byte[100], 4096).status == PngPeek.Status.NOT_PNG, "rubbish is not a PNG");
        byte[] cut = java.util.Arrays.copyOf(arm, arm.length - 40);
        ok(PngPeek.read(cut, 4096).status == PngPeek.Status.CORRUPT, "a cut-off PNG is corrupt");
        ok(PngPeek.read(blank(5000, 2), 4096).status == PngPeek.Status.TOO_BIG, "a side over the cap is too big, unread");

        int[][] alp = new int[25][40];
        long wantSeen = 0;
        Random rr = new Random(5);
        for (int y = 0; y < 25; y++) for (int x = 0; x < 40; x++) { alp[y][x] = rr.nextBoolean() ? 0 : 150 + rr.nextInt(100); if (alp[y][x] >= PngPeek.VISIBLE) wantSeen++; }
        PngPeek.Info hm = PngPeek.read(handmade(alp, 25, 0), 4096);
        ok(hm.status == PngPeek.Status.OK && hm.visible == wantSeen, "all five filters (none, sub, up, average, Paeth) read right: " + hm.visible + " vs " + wantSeen);
        ok(PngPeek.read(handmade(alp, 26, 0), 4096).status == PngPeek.Status.CORRUPT, "a PNG that holds fewer rows than it claims is corrupt");
        ok(PngPeek.read(handmade(alp, 25, 3), 4096).status == PngPeek.Status.CORRUPT, "a PNG whose last row is cut short is corrupt");

        // ── check ──
        int[] size = {64, 40};
        ok(PartReturnSwap.check(arm, size) == PartReturnSwap.Problem.NONE, "a good picture passes");
        ok(PartReturnSwap.check(blank(64, 40), size) == PartReturnSwap.Problem.BLANK, "a picture with nothing in it is refused");
        ok(PartReturnSwap.check(solid(64, 40), size) == PartReturnSwap.Problem.NO_ALPHA, "a picture without transparency is refused");
        ok(PartReturnSwap.check(new byte[]{9, 9, 9}, size) == PartReturnSwap.Problem.UNREADABLE, "rubbish is refused");
        ok(PartReturnSwap.check(blank(4097, 4), size) == PartReturnSwap.Problem.TOO_BIG, "too big is refused");
        ok(PartReturnSwap.check(noisy(40, 64, 2, null), size) == PartReturnSwap.Problem.SHAPE, "another shape is refused");
        ok(PartReturnSwap.check(noisy(128, 80, 3, null), size) == PartReturnSwap.Problem.NONE, "twice as fine, same shape, passes");
        ok(PartReturnSwap.check(noisy(130, 80, 3, null), size) == PartReturnSwap.Problem.NONE, "a shape within the slack passes (130x80 vs 64x40)");
        ok(PartReturnSwap.check(noisy(160, 80, 3, null), size) == PartReturnSwap.Problem.SHAPE, "a shape well outside the slack is refused");
        ok(PartReturnSwap.check(arm, null) == PartReturnSwap.Problem.NONE, "no old size known: no shape check");
        // a few specks are not a drawing, but a small real drawing is
        BufferedImage speck = new BufferedImage(200, 200, BufferedImage.TYPE_INT_ARGB);
        speck.setRGB(3, 3, 0xff000000);
        ok(PartReturnSwap.check(png(speck), null) == PartReturnSwap.Problem.BLANK, "one speck on 200x200 is blank");
        BufferedImage dot = new BufferedImage(200, 200, BufferedImage.TYPE_INT_ARGB);
        for (int y = 90; y < 110; y++) for (int x = 90; x < 110; x++) dot.setRGB(x, y, 0xff112233);
        ok(PartReturnSwap.check(png(dot), null) == PartReturnSwap.Problem.NONE, "a small real mark is not blank");

        // ── which picture is a part ──
        byte[] leg = noisy(30, 90, 4, null);
        JSONObject d = doc(arm, leg);
        ok("iA".equals(imgOf(d, "arm")), "a drawing's picture");
        ok("iL".equals(imgOf(d, "leg")), "a set shows its first drawing's picture");
        ok(imgOf(d, "air") == null && imgOf(d, "nope") == null, "a part with no drawing, or no such part, has no picture");
        ok(java.util.Arrays.equals(PartReturnSwap.outgoing(d, "arm", CODEC), arm), "the part's own bytes go out");
        ok(PartReturnSwap.outgoing(d, "air", CODEC) == null, "nothing goes out for an empty part");
        int[] ws = PartReturnSwap.workingSize(d, "iA", CODEC);
        ok(ws != null && ws[0] == 64 && ws[1] == 40, "the working size is the picture's own");

        // ── apply: the right part, once, and nothing else ──
        byte[] painted = noisy(64, 40, 9, null);
        String before = d.toString();
        PartReturnSwap.Problem p = PartReturnSwap.apply(d, PartReturnSwap.parse(PartReturnSwap.token("c", "arm", "iA")), painted, CODEC, new Random(5));
        ok(p == PartReturnSwap.Problem.NONE, "applied: " + p);
        String newImg = imgOf(d, "arm");
        ok(newImg != null && !newImg.equals("iA"), "the part now shows a new picture id");
        ok(java.util.Arrays.equals(PartReturnSwap.pictureBytes(d, newImg, CODEC), painted), "the painted picture is stored under it");
        ok(java.util.Arrays.equals(PartReturnSwap.pictureBytes(d, "iA", CODEC), arm), "the old picture is still in the file");
        ok("iL".equals(imgOf(d, "leg")) && java.util.Arrays.equals(PartReturnSwap.pictureBytes(d, "iL", CODEC), leg), "another part is untouched");
        ok(d.optJSONObject("fine") == null, "same size: no fine entry");

        // finer picture keeps the room the part took up
        JSONObject d2 = doc(arm, leg);
        byte[] fineArm = noisy(128, 80, 10, null);
        ok(PartReturnSwap.apply(d2, PartReturnSwap.parse(PartReturnSwap.token("c", "arm", "iA")), fineArm, CODEC, new Random(6)) == PartReturnSwap.Problem.NONE, "a finer picture applies");
        JSONArray f = d2.optJSONObject("fine") == null ? null : d2.getJSONObject("fine").optJSONArray(imgOf(d2, "arm"));
        ok(f != null && f.getInt(0) == 64 && f.getInt(1) == 40, "the part still takes up 64 x 40");

        // the set's drawing
        JSONObject d3 = doc(arm, leg);
        ok(PartReturnSwap.apply(d3, PartReturnSwap.parse(PartReturnSwap.token("c", "leg", "iL")), noisy(30, 90, 11, null), CODEC, new Random(7)) == PartReturnSwap.Problem.NONE, "a set takes the picture on its first drawing");
        ok("iA".equals(imgOf(d3, "arm")) && !"iL".equals(imgOf(d3, "leg")), "only the set changed");

        // refusals change nothing
        String[] names = {"no such part", "the part changed", "blank", "no alpha", "shape", "rubbish", "empty part"};
        PartReturnSwap.Token[] toks = {PartReturnSwap.parse(PartReturnSwap.token("c", "ghost", "iA")), PartReturnSwap.parse(PartReturnSwap.token("c", "arm", "iOld")),
                PartReturnSwap.parse(PartReturnSwap.token("c", "arm", "iA")), PartReturnSwap.parse(PartReturnSwap.token("c", "arm", "iA")),
                PartReturnSwap.parse(PartReturnSwap.token("c", "arm", "iA")), PartReturnSwap.parse(PartReturnSwap.token("c", "arm", "iA")),
                PartReturnSwap.parse(PartReturnSwap.token("c", "air", "iA"))};
        byte[][] pngs = {painted, painted, blank(64, 40), solid(64, 40), noisy(40, 64, 12, null), new byte[]{1, 2}, painted};
        PartReturnSwap.Problem[] want = {PartReturnSwap.Problem.NO_PART, PartReturnSwap.Problem.PART_CHANGED, PartReturnSwap.Problem.BLANK,
                PartReturnSwap.Problem.NO_ALPHA, PartReturnSwap.Problem.SHAPE, PartReturnSwap.Problem.UNREADABLE, PartReturnSwap.Problem.NO_PART};
        for (int i = 0; i < names.length; i++) {
            JSONObject x = doc(arm, leg);
            String was = x.toString();
            PartReturnSwap.Problem got = PartReturnSwap.apply(x, toks[i], pngs[i], CODEC, new Random(1));
            ok(got == want[i], names[i] + " says " + want[i] + ", got " + got);
            ok(x.toString().equals(was), names[i] + " changes nothing in the file");
        }
        ok(!"x".equals(before), "(before kept)");

        // ── the room's one undo step ──
        CharacterDoc cd = CharacterDoc.parse(doc(arm, leg).toString());
        final int[] heard = {0};
        RoomEdit edit = new RoomEdit(cd, doc -> heard[0]++);
        final PartReturnSwap.Token token = PartReturnSwap.parse(PartReturnSwap.token("c", "arm", "iA"));
        PartReturnSwap.Problem said = PartReturnSwap.applyStep(edit, "Part painted in JoyBrush", token, painted, CODEC, new Random(3));
        boolean did = said == PartReturnSwap.Problem.NONE;
        ok(did, "the swap is a step in the room's edit");
        ok("Part painted in JoyBrush".equals(edit.undoName()), "the step has its name");
        ok(!"iA".equals(imgOf(edit.doc().json, "arm")), "after the step the new picture is on show");
        ok(edit.undo(), "one Undo");
        ok("iA".equals(imgOf(edit.doc().json, "arm")), "one Undo brings the old picture back");
        ok(edit.undoName() == null && !edit.undo(), "and that was the only step: a second Undo has nothing");
        ok(edit.redo() && !"iA".equals(imgOf(edit.doc().json, "arm")), "Redo puts the painting back");
        // a refused swap makes no step
        CharacterDoc cd2 = CharacterDoc.parse(doc(arm, leg).toString());
        RoomEdit e2 = new RoomEdit(cd2, doc -> { });
        final byte[] empty = blank(64, 40);
        boolean refused = PartReturnSwap.applyStep(e2, "Part painted in JoyBrush", token, empty, CODEC, new Random(3)) == PartReturnSwap.Problem.NONE;
        ok(!refused && e2.undoName() == null, "a refused picture leaves no undo step");

        System.out.println("PartReturnSwapTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
