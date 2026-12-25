import cc.joycreator.avatar.file.PinName;
import cc.joycreator.avatar.file.PinTalk;
import cc.joycreator.avatar.file.ShapeOps;
import cc.joycreator.avatar.solve.CharacterSolver;
import cc.joycreator.avatar.solve.Item;
import cc.joycreator.avatar.solve.Pics;
import cc.joycreator.avatar.solve.Signals;
import cc.joycreator.avatar.solve.SolveOut;

import org.json.JSONArray;
import org.json.JSONObject;

import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.List;

/** Rigging by talking (P112): a person's words to pins, to what they follow, to places; and what a set of pins still lacks. */
public class PinTalkTest {
    static int pass, fail;

    static void ok(boolean good, String what) {
        if (good) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what);
        }
    }

    static void eq(Object want, Object got, String what) {
        ok(String.valueOf(want).equals(String.valueOf(got)), what + ": wanted " + want + ", got " + got);
    }

    static final double[] BOX = {100, 100, 300, 400};
    /** As on the owner's Topps: the character's left arm is on the picture's right. */
    static final double[][] ARMS = {{280, 140}, {120, 140}};

    static JSONObject part(double... xy) throws Exception {
        JSONArray pins = new JSONArray();
        for (int i = 0; i < xy.length; i += 2) pins.put(new JSONObject().put("id", "p" + (i / 2 + 1)).put("name", "Pin " + (i / 2 + 1)).put("x", xy[i]).put("y", xy[i + 1]));
        return new JSONObject().put("id", "body").put("type", "art").put("name", "Body").put("mesh", new JSONObject().put("pins", pins).put("quiet", true));
    }

    static JSONObject doc(JSONObject part) throws Exception {
        return new JSONObject().put("root", new JSONObject().put("id", "root").put("type", "group").put("kids", new JSONArray().put(part)))
                .put("triggers", new JSONArray().put(new JSONObject().put("id", "t1").put("name", "Big hat")).put(new JSONObject().put("id", "t2").put("name", "Smile")));
    }

    /** What a pin does: "sig dx,dy" of each shape that moves it, in order. */
    static String does(JSONObject part, String pin) {
        StringBuilder b = new StringBuilder();
        JSONArray s = part.optJSONArray("shapes");
        for (int i = 0; s != null && i < s.length(); i++) {
            JSONArray d = s.optJSONObject(i).optJSONObject("d").optJSONArray(pin);
            if (d != null) b.append(b.length() == 0 ? "" : " | ").append(s.optJSONObject(i).optString("sig")).append(' ').append(Math.round(d.optDouble(0))).append(',').append(Math.round(d.optDouble(1)));
        }
        return b.toString();
    }

    static PinTalk.Told say(JSONObject doc, JSONObject part, String pins, String what) throws Exception {
        return PinTalk.follow(doc, part, PinTalk.which(part, pins).at, what, 100, null, false, BOX, ARMS, 40);
    }

    static void which(JSONObject part, String said, String at, String missing) {
        PinTalk.Which w = PinTalk.which(part, said);
        eq(at, w.at, "\"" + said + "\" pins");
        eq(missing, w.missing, "\"" + said + "\" missing");
    }

    /** Where the drawing is at this spot of the part when the character is solved: the vertex that rests nearest to it. */
    static double[] at(CharacterSolver sv, Signals s, String id, double[] rest, int[] which) {
        CharacterSolver.Opt o = new CharacterSolver.Opt();
        o.live = true;
        o.dt = 1 / 30.0;
        SolveOut out = null;
        double t = s.t;
        for (int i = 0; i < 4; i++) {
            s.t = t - (3 - i) / 30.0;
            out = sv.eval(s, o);
        }
        for (Item it : out.items) if (id.equals(it.id)) {
            if (which[0] < 0) {
                double best = 1e9;
                for (int i = 0; i < it.v.length; i += 2) {
                    double d = Math.hypot(it.v[i] - rest[0], it.v[i + 1] - rest[1]);
                    if (d < best) {
                        best = d;
                        which[0] = i;
                    }
                }
            }
            return new double[]{it.v[which[0]], it.v[which[0] + 1]};
        }
        return null;
    }

    /** On the owner's Topps, through the room's own solver: his body bends at the pins that were told to, and only there. */
    static void moves(JSONObject topps) throws Exception {
        JSONObject root = topps.getJSONObject("root"), body = cc.joycreator.avatar.face.Shrugs.firstRole(root, "torso");
        Pics pics = pics(topps);
        String img = body.getString("img");
        double[] box = {body.optDouble("x"), body.optDouble("y"), body.optDouble("x") + pics.w(img), body.optDouble("y") + pics.h(img)};
        double[][] arms = PinTalk.shoulders(root);
        byte[] a = pics.alpha(img);
        PinTalk.Solid on = (x, y) -> {
            int ix = (int) (x - box[0]), iy = (int) (y - box[1]);
            return ix >= 0 && iy >= 0 && ix < pics.w(img) && iy < pics.h(img) && (a[iy * pics.w(img) + ix] & 255) > 60;
        };
        JSONArray pins = new JSONArray();
        body.put("mesh", new JSONObject().put("pins", pins).put("quiet", true));
        String[] places = {"left shoulder", "right shoulder", "bottom", "bottom left"};
        double[][] at = new double[4][];
        for (int i = 0; i < 4; i++) {
            at[i] = PinTalk.place(body, places[i], box, arms, on);
            ok(on.at(at[i][0], at[i][1]), places[i] + " is on Topps' body " + Arrays.toString(at[i]) + " box " + Arrays.toString(box));
            pins.put(new JSONObject().put("id", "p" + (i + 1)).put("x", at[i][0]).put("y", at[i][1]));
        }
        ok(PinTalk.follow(topps, body, Arrays.asList(0, 1), "my shoulders", 100, null, false, box, arms, 40).why == null, "shoulders");
        ok(PinTalk.follow(topps, body, Arrays.asList(3), "sway", 100, null, false, box, arms, 40).why == null, "sway");
        CharacterSolver sv = new CharacterSolver(topps, pics);
        double[] hip = PinTalk.place(body, "bottom right", box, arms, on);
        JSONObject copy = new JSONObject(body.toString());
        cc.joycreator.avatar.file.Reshape.Warp warp = (n, x, y, m) -> sv.warpAt(n, x, y, m);
        String rode = cc.joycreator.avatar.file.Reshape.dropPin(copy, null, hip[0], hip[1], warp).getString("id");
        ok(!does(copy, rode).isEmpty(), "(a pin put in by hand rides along with every shape: " + does(copy, rode) + ")");
        String hold = PinTalk.add(body, hip[0], hip[1], warp).getString("id");
        eq("", does(body, hold), "a pin added by talking holds still, whatever its neighbours were told to follow");
        ok(PinTalk.follows(topps, body, hold).isEmpty(), "and says so");
        Signals s = new Signals();
        int[][] w = {{-1}, {-1}, {-1}, {-1}};
        double[][] rest = new double[4][], up = new double[4][], sway = new double[4][];
        String id = body.getString("id");
        s.t = 0.2;
        for (int i = 0; i < 4; i++) rest[i] = at(sv, s, id, at[i], w[i]);
        s.extra.put("shrugL", 1.0);
        for (int i = 0; i < 4; i++) up[i] = at(sv, s, id, at[i], w[i]);
        s.extra.clear();
        s.t = 0.2 + Math.PI / 2.6;
        for (int i = 0; i < 4; i++) sway[i] = at(sv, s, id, at[i], w[i]);
        double full = 0.12 * (box[3] - box[1]);
        ok(rest[0][1] - up[0][1] > full * 0.6 && Math.abs(rest[1][1] - up[1][1]) < full * 0.4 && Math.abs(rest[2][1] - up[2][1]) < full * 0.4,
                "his left shoulder lifts " + (rest[0][1] - up[0][1]) + " of " + full + ", his right " + (rest[1][1] - up[1][1]) + ", his hips " + (rest[2][1] - up[2][1]));
        ok(Math.abs(sway[3][0] - rest[3][0]) > 3 && Math.abs(sway[0][0] - rest[0][0]) < Math.abs(sway[3][0] - rest[3][0]) * 0.6,
                "the hem sways " + (sway[3][0] - rest[3][0]) + ", the shoulder " + (sway[0][0] - rest[0][0]));
        System.out.println("Topps: shoulder up " + Math.round(rest[0][1] - up[0][1]) + " px, hem sways " + Math.round(Math.abs(sway[3][0] - rest[3][0])) + " px");
    }

    static BufferedImage image(JSONObject doc, String k) {
        try {
            String u = doc.getJSONObject("pictures").getString(k);
            BufferedImage b = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(java.util.Base64.getDecoder().decode(u.substring(u.indexOf(',') + 1))));
            JSONArray f = doc.optJSONObject("fine") == null ? null : doc.getJSONObject("fine").optJSONArray(k);
            if (f == null) return b;
            BufferedImage n = new BufferedImage(f.getInt(0), f.getInt(1), BufferedImage.TYPE_INT_ARGB);
            n.createGraphics().drawImage(b, 0, 0, n.getWidth(), n.getHeight(), null);
            return n;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    static Pics pics(JSONObject doc) {
        java.util.Map<String, BufferedImage> had = new java.util.HashMap<>();
        return new Pics() {
            BufferedImage of(String k) { return had.computeIfAbsent(k, q -> image(doc, q)); }
            public boolean has(String k) { return doc.optJSONObject("pictures").has(k); }
            public int w(String k) { return of(k).getWidth(); }
            public int h(String k) { return of(k).getHeight(); }
            public int ver(String k) { return 1; }
            public byte[] alpha(String k) {
                int[] px = of(k).getRGB(0, 0, w(k), h(k), null, 0, w(k));
                byte[] o = new byte[px.length];
                for (int i = 0; i < o.length; i++) o[i] = (byte) (px[i] >>> 24);
                return o;
            }
        };
    }

    public static void main(String[] args) throws Exception {
        // which pins
        JSONObject five = part(130, 130, 270, 130, 200, 250, 140, 380, 260, 380);
        PinName.set(five, "p3", "Belly");
        PinName.set(five, "p4", "Left hem");
        PinName.set(five, "p5", "Hem");
        which(five, "1 and 2", "[0, 1]", "[]");
        which(five, "pins 1, 2", "[0, 1]", "[]");
        which(five, "2-4", "[1, 2, 3]", "[]");
        which(five, "1 to 3 and 5", "[0, 1, 2, 4]", "[]");
        which(five, "all of them", "[0, 1, 2, 3, 4]", "[]");
        which(five, "the belly pin and left hem", "[2, 3]", "[]");
        which(five, "hem", "[4]", "[]");
        which(five, "2, 7 and 9", "[1]", "[7, 9]");
        which(five, "0", "[]", "[0]");
        which(five, "belly and the sleeve", "[2]", "[sleeve]");
        which(five, "", "[]", "[]");
        which(part(), "1", "[]", "[1]");

        // the owner's own sentence
        JSONObject d = doc(five);
        PinTalk.Told t = say(d, five, "1 and 2", "my shoulders");
        eq("[Pin 1 follows your left shoulder., Pin 2 follows your right shoulder.]", t.did, "each pin takes the shoulder on its side, as in a mirror");
        eq("shrugR 0,-36", does(five, "p1"), "the pin by the character's right arm (the picture's left) goes with it");
        eq("shrugL 0,-36", does(five, "p2"), "and the other with the other");
        t = say(d, five, "4 and 5", "sway");
        eq("[Pin 4 (Left hem) sways to and fro by itself., Pin 5 (Hem) sways to and fro by itself.]", t.did, "4 and 5 sway");
        eq("rock 14,0", does(five, "p4"), "to and fro, sideways");
        eq("1, top left, follows your left shoulder; 2, top right, follows your right shoulder; 3 (Belly), middle, holds still; 4 (Left hem), bottom left, follows all the time, to and fro;"
                + " 5 (Hem), bottom right, follows all the time, to and fro", PinTalk.list(d, five, BOX), "the list says it all");
        eq("[]", PinTalk.lacks(d, five, BOX), "nothing is missing here");
        ok(ShapeOps.named(five).size() == 4 && ShapeOps.named(five).get(0).getString("name").equals("Pin 1: your left shoulder"), "each is a shape by name on Set up");

        // said again, said otherwise
        say(d, five, "1", "my shoulders");
        eq("shrug 0,-36", does(five, "p1"), "one pin alone goes with both; the old one is replaced, not added to");
        say(d, five, "1", "my left shoulder");
        eq("shrugR 0,-36", does(five, "p1"), "my left is the picture's left");
        say(d, five, "2", "my left shoulder");
        eq("shrugR 0,-36", does(five, "p2"), "whichever pin it is");
        say(d, five, "1", "my head");
        eq("shrugR 0,-36 | turnX 20,0 | turnY 0,18", does(five, "p1"), "a pin can follow two things");
        eq("[your left shoulder, the head turning]", PinTalk.follows(d, five, "p1"), "and says both, each once");
        say(d, five, "1", "nothing");
        eq("", does(five, "p1"), "nothing: it holds still");
        eq("[Pin 1 followed nothing already: it holds still.]", say(d, five, "1", "stay still").did, "and twice is no fault");
        eq("rock 14,0", does(five, "p4"), "the others go on");

        // each kind
        String[][] all = {{"the mouth", "mouth 0,24"}, {"when I talk", "mouth 0,24"}, {"my smile", "face.smile -10,-15"}, {"my cheeks when I puff them", "face.cheekPuff -16,0"},
                {"breathing", "breath 0,-9"}, {"the body leaning", "sway 20,0"}, {"bounce", "bounce 0,-30"}, {"head tilt", "roll 20,0"}, {"my eyebrows", "browL 0,-18"}, {"blinks", "blinkL 0,15"},
                {"the eyes", "lookX 12,0 | lookY 0,15"}, {"swing back and forth", "rock 14,0"}, {"the big hat button", "trig:t1 0,-36"}, {"Big hat", "trig:t1 0,-36"}, {"the smile button", "trig:t2 0,-36"}};
        for (String[] a : all) {
            JSONObject p = part(110, 200, 200, 300), q = doc(p);
            PinTalk.Told r = say(q, p, "1", a[0]);
            eq(a[1], does(p, "p1"), "\"" + a[0] + "\" " + r.did + r.why);
        }
        // points of the face
        String[][] pts = {{"my left mouth corner", "291"}, {"the right corner of my mouth", "61"}, {"my nose", "1"}, {"my chin", "152"}, {"my cheek", "425"}, {"my upper lip", "0"}, {"my right nostril", "98"}};
        for (String[] a : pts) {
            JSONObject p = part(110, 200, 200, 300), q = doc(p);
            PinTalk.Told r = say(q, p, "1", a[0]);
            eq(a[1], q.getJSONArray("facePins").getJSONObject(0).optInt("point"), "\"" + a[0] + "\" " + r.did);
            say(q, p, "1", a[0]);
            ok(q.getJSONArray("facePins").length() == 1 && p.getJSONArray("shapes").length() == 2, "said twice it is there once");
            say(q, p, "1", "nothing");
            ok(!q.has("facePins") && ShapeOps.pins(p).length() == 2, "and nothing takes it off, the pin stays");
        }

        // how far, which way, bouncy; words nobody knows
        JSONObject p = part(110, 200, 290, 200), q = doc(p);
        PinTalk.follow(q, p, Arrays.asList(0, 1), "the mouth", 50, "out", true, BOX, ARMS, 40);
        eq("mouth -10,-6", does(p, "p1"), "half as far, outwards");
        eq("mouth 11,-6", does(p, "p2"), "and the other the other way");
        ok(p.getJSONArray("shapes").getJSONObject(0).optBoolean("bounce"), "bouncy");
        String was = p.toString();
        t = say(q, p, "1", "the moon");
        ok(t.why != null && t.why.contains("the moon") && t.why.contains("my shoulders") && p.toString().equals(was), "the moon is refused in words, nothing changes: " + t.why);
        t = PinTalk.follow(q, p, Arrays.asList(0), "the mouth", 100, "sideways", false, BOX, ARMS, 40);
        ok(t.why != null && p.toString().equals(was), "sideways is no way");
        ok(PinTalk.follow(q, p, new java.util.ArrayList<>(), "sway", 100, null, false, BOX, ARMS, 40).why != null, "no pins is refused");
        JSONObject no = part(130, 130, 270, 130);
        PinTalk.follow(doc(no), no, Arrays.asList(0, 1), "shoulders", 100, null, false, BOX, new double[][]{null, null}, 40);
        eq("shrugR 0,-36", does(no, "p1"), "without arms the picture's sides decide");

        // a shape made by hand, and the standing shape
        JSONObject hand = part(110, 200, 200, 300);
        hand.put("shapes", new JSONArray().put(new JSONObject().put("id", "fix").put("sig", "always").put("d", new JSONObject().put("p1", new JSONArray().put(5).put(5))))
                .put(new JSONObject().put("id", "s1").put("name", "Gulp").put("sig", "mouth").put("d", new JSONObject().put("p1", new JSONArray().put(9).put(0)).put("p2", new JSONArray().put(1).put(0)))));
        eq("[the shape Gulp]", PinTalk.follows(doc(hand), hand, "p1"), "a shape made by hand counts, the standing one does not");
        say(doc(hand), hand, "1", "nothing");
        ok(does(hand, "p1").equals("always 5,5") && does(hand, "p2").equals("mouth 1,0"), "nothing takes the pin out of it, and leaves the standing shape and the other pin");

        // what is missing
        ok(PinTalk.lacks(doc(part()), part(), BOX).get(0).contains("no pins yet"), "no pins at all");
        JSONObject one = part(130, 130, 200, 380), o = doc(one);
        say(o, one, "1", "my left shoulder");
        List<String> l = PinTalk.lacks(o, one, BOX);
        ok(l.size() == 1 && l.get(0).contains("follows your left one") && l.get(0).contains("opposite 1") && l.get(0).contains("my right shoulder"), "a shoulder without its other: " + l);
        JSONObject two = part(130, 130, 270, 130);
        o = doc(two);
        say(o, two, "1, 2", "my shoulders");
        l = PinTalk.lacks(o, two, BOX);
        ok(l.size() == 1 && l.get(0).contains("slides along") && l.get(0).contains("“bottom”"), "nothing holds it still: " + l);
        l = PinTalk.lacks(doc(two), part(200, 200, 203, 201), BOX);
        ok(l.size() == 1 && l.get(0).contains("almost on one spot"), "two on one spot: " + l);

        // places
        PinTalk.Solid none = null;
        String[][] at = {{"left shoulder", "[280.0, 140.0]"}, {"the right shoulder", "[120.0, 140.0]"}, {"opposite 1", "[270.0, 130.0]"}, {"opposite pin 2", "[270.0, 380.0]"}, {"top left", "[124.0, 130.0]"},
                {"bottom", "[200.0, 370.0]"}, {"middle", "[200.0, 250.0]"}, {"lower right", "[276.0, 370.0]"}, {"opposite 9", "null"}, {"shoulder", "null"}, {"Narnia", "null"}};
        JSONObject pl = part(130, 130, 130, 380);
        for (String[] a : at) eq(a[1], Arrays.toString(PinTalk.place(pl, a[0], BOX, ARMS, none)), "place \"" + a[0] + "\"");
        eq("[160.0, 187.0]", Arrays.toString(PinTalk.place(pl, "top left", BOX, ARMS, (x, y) -> x >= 160)), "a spot beside the drawing moves in until it is on it");

        // the owner's own Topps: his shoulders are where his arms join
        JSONObject topps = new JSONObject(new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/main/assets/avatar/topps.character.json")), "UTF-8"));
        double[][] s = PinTalk.shoulders(topps.getJSONObject("root"));
        ok(s[0] != null && s[1] != null && s[0][0] > s[1][0], "Topps' shoulders " + Arrays.deepToString(s));
        ok(!new JSONObject(PinTalk.bare(topps)).has("pictures") && topps.has("pictures"), "bare: a copy without pictures");

        moves(topps);

        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
