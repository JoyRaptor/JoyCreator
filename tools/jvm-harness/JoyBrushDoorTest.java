import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.FormatCheck;
import cc.joycreator.avatar.intake.BoardDrawings;
import cc.joycreator.avatar.intake.JoyBrushDoor;
import cc.joycreator.avatar.intake.WholeDrawing;

import org.json.JSONArray;
import org.json.JSONObject;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Base64;

/** W1-P026: a JoyBrush puppet stage becomes a pinned character, or is refused with a reason (nothing half-made). */
public class JoyBrushDoorTest {
    static int pass, fail;
    static final JoyBrushDoor.Base64Text B64 = b -> Base64.getEncoder().encodeToString(b);

    static void ok(boolean c, String what) {
        if (c) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what);
        }
    }

    static byte[] png(int w, int h) throws Exception {
        BufferedImage im = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 2; y < h - 2; y++) for (int x = 2; x < w - 2; x++) im.setRGB(x, y, 0xFF3366CC);
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(im, "png", bo);
        return bo.toByteArray();
    }

    static File stage(File root, String name, byte[] art, String puppet) throws Exception {
        File d = new File(root, name);
        d.mkdirs();
        if (art != null) Files.write(new File(d, "art.png").toPath(), art);
        if (puppet != null) Files.write(new File(d, "puppet.json").toPath(), puppet.getBytes(StandardCharsets.UTF_8));
        return d;
    }

    static String puppet(String format, int w, int h, JSONArray pins) throws Exception {
        return new JSONObject().put("format", format).put("name", "Fox").put("w", w).put("h", h).put("pins", pins).toString();
    }

    static JSONObject pin(String role, double x, double y) throws Exception {
        return new JSONObject().put("role", role).put("x", x).put("y", y);
    }

    static JSONObject pinOf(CharacterDoc doc, String role) {
        JSONArray pins = WholeDrawing.art(doc.json).optJSONObject("mesh").optJSONArray("pins");
        for (int i = 0; i < pins.length(); i++) if (role.equals(pins.optJSONObject(i).optString("role"))) return pins.optJSONObject(i);
        return null;
    }

    static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-6;
    }

    // ── the character board: extra boards become mouth shapes and expression buttons ──

    static JSONObject drawing(String slot, String name, String file) throws Exception {
        JSONObject d = new JSONObject().put("slot", slot).put("file", file);
        return name == null ? d : d.put("name", name);
    }

    /** A stage with art.png, the given extra files and a puppet.json listing [drawings]. */
    static File boardStage(File root, String name, byte[] art, JSONArray pins, Object drawings, String[] files, byte[][] bytes) throws Exception {
        JSONObject p = new JSONObject(puppet(JoyBrushDoor.FORMAT, 60, 120, pins)).put("drawings", drawings);
        File d = stage(root, name, art, p.toString());
        for (int i = 0; i < files.length; i++) Files.write(new File(d, files[i]).toPath(), bytes[i]);
        return d;
    }

    static JSONObject kidWith(JSONObject set, String key, String value) {
        JSONArray kids = set.optJSONArray("kids");
        for (int i = 0; kids != null && i < kids.length(); i++) if (value.equals(kids.optJSONObject(i).optString(key))) return kids.optJSONObject(i);
        return null;
    }

    static JoyBrushDoor.Problem refused(File root, String name, byte[] art, JSONArray pins, Object drawings, String[] files, byte[][] bytes) throws Exception {
        return JoyBrushDoor.read(boardStage(root, name, art, pins, drawings, files, bytes), B64).problem;
    }

    static void boards(File root, byte[] art, JSONArray pins) throws Exception {
        byte[] other = png(60, 120), small = png(30, 60);
        JSONArray ds = new JSONArray().put(drawing("Aa", null, "mouth-Aa.png")).put(drawing("W-Oo", null, "mouth-W-Oo.png"))
                .put(drawing(BoardDrawings.BUTTON, "Happy", "button-1.png"));
        String[] files = {"mouth-Aa.png", "mouth-W-Oo.png", "button-1.png"};
        byte[][] bytes = {other, other, other};
        JoyBrushDoor.Result r = JoyBrushDoor.read(boardStage(root, "boards", art, pins, ds, files, bytes), B64);
        ok(r.problem == null && r.doc != null, "a stage with mouth and face boards makes a character (problem " + r.problem + ")");
        if (r.doc != null) {
            JSONObject set = WholeDrawing.art(r.doc.json);
            ok("set".equals(set.optString("type")), "with boards the drawing becomes a set of looks");
            ok("viseme".equals(set.optJSONObject("pick").optString("by")), "a mouth shape among them: the voice picks the look (by viseme)");
            JSONObject rest = kidWith(set, "id", set.optJSONObject("pick").optString("rest"));
            ok(rest != null && "art".equals(rest.optString("type")) && !rest.has("shape") && !rest.has("trig"), "the drawing itself is the resting look");
            ok(set.optJSONArray("kids").length() == 4, "rest + two mouths + one face: four looks");
            JSONObject aa = kidWith(set, "shape", "Aa"), oo = kidWith(set, "shape", "W-Oo");
            ok(aa != null && oo != null, "each mouth board is a look named by its sound");
            ok(aa != null && rest != null && aa.optDouble("x") == rest.optDouble("x") && aa.optDouble("y") == rest.optDouble("y"), "a mouth look sits where the drawing does");
            ok(aa != null && rest != null && !aa.optString("img").equals(rest.optString("img"))
                    && r.doc.json.optJSONObject("pictures").optString(aa.optString("img")).startsWith("data:image/png;base64,"), "a mouth look shows its own picture");
            JSONArray rp = rest == null ? null : rest.optJSONObject("mesh").optJSONArray("pins"), ap = aa == null ? null : aa.optJSONObject("mesh").optJSONArray("pins");
            boolean same = rp != null && ap != null && rp.length() == 3 && ap.length() == 3;
            for (int i = 0; same && i < 3; i++)
                same = rp.optJSONObject(i).optString("role").equals(ap.optJSONObject(i).optString("role")) && rp.optJSONObject(i).optDouble("x") == ap.optJSONObject(i).optDouble("x")
                        && rp.optJSONObject(i).optDouble("y") == ap.optJSONObject(i).optDouble("y") && !rp.optJSONObject(i).optString("id").equals(ap.optJSONObject(i).optString("id"));
            ok(same, "a mouth look bends on the same pins (fresh ids), so it moves with the body");
            JSONObject happy = kidWith(set, "name", "Happy");
            JSONArray trig = r.doc.json.optJSONArray("triggers");
            ok(happy != null && trig.length() == 1 && trig.optJSONObject(0).optString("id").equals(happy.optString("trig")) && "Happy".equals(trig.optJSONObject(0).optString("name")),
                    "a face board is a look with its own button, named for the board");
            ok(FormatCheck.check(r.doc.json).isEmpty(), "the character follows every rule of the format");
        }
        JoyBrushDoor.Result faces = JoyBrushDoor.read(boardStage(root, "faces", art, pins, new JSONArray().put(drawing(BoardDrawings.BUTTON, "Cross", "button-1.png")),
                new String[]{"button-1.png"}, new byte[][]{other}), B64);
        ok(faces.doc != null && "default".equals(WholeDrawing.art(faces.doc.json).optJSONObject("pick").optString("by")), "face boards only: the buttons pick the look");
        JoyBrushDoor.Result plain = JoyBrushDoor.read(boardStage(root, "plain", art, pins, new JSONArray(), new String[0], new byte[0][]), B64);
        ok(plain.doc != null && "art".equals(WholeDrawing.art(plain.doc.json).optString("type")), "no boards: the drawing stays one look, as before");

        String[] one = {"mouth-Aa.png"};
        JSONArray aaOnly = new JSONArray().put(drawing("Aa", null, "mouth-Aa.png"));
        ok(refused(root, "b-missing", art, pins, aaOnly, new String[0], new byte[0][]) == JoyBrushDoor.Problem.BAD_DRAWING, "a board's picture missing: refused");
        ok(refused(root, "b-notpng", art, pins, aaOnly, one, new byte[][]{"hello".getBytes(StandardCharsets.UTF_8)}) == JoyBrushDoor.Problem.BAD_DRAWING, "a board's picture not a PNG: refused");
        ok(refused(root, "b-size", art, pins, aaOnly, one, new byte[][]{small}) == JoyBrushDoor.Problem.BAD_DRAWING, "a board's picture not art.png's size: refused");
        ok(refused(root, "b-path", art, pins, new JSONArray().put(drawing("Aa", null, "../good/art.png")), new String[0], new byte[0][]) == JoyBrushDoor.Problem.BAD_DRAWING,
                "a board file outside the stage: refused");
        ok(refused(root, "b-notlist", art, pins, "mouth-Aa.png", one, new byte[][]{other}) == JoyBrushDoor.Problem.BAD_DRAWING, "drawings that are not a list: refused");
        ok(refused(root, "b-slot", art, pins, new JSONArray().put(drawing("Ah", null, "mouth-Aa.png")), one, new byte[][]{other}) == JoyBrushDoor.Problem.BAD_SLOT, "a sound the room does not know: refused");
        ok(refused(root, "b-noname", art, pins, new JSONArray().put(drawing(BoardDrawings.BUTTON, " ", "mouth-Aa.png")), one, new byte[][]{other}) == JoyBrushDoor.Problem.BAD_SLOT, "a button with no name: refused");
        ok(refused(root, "b-twice", art, pins, new JSONArray().put(drawing("Aa", null, "mouth-Aa.png")).put(drawing("Aa", null, "mouth-Aa.png")), one, new byte[][]{other})
                == JoyBrushDoor.Problem.SAME_SLOT, "one sound on two boards: refused");
        ok(refused(root, "b-twins", art, pins, new JSONArray().put(drawing(BoardDrawings.BUTTON, "Happy", "mouth-Aa.png")).put(drawing(BoardDrawings.BUTTON, "happy", "mouth-Aa.png")), one, new byte[][]{other})
                == JoyBrushDoor.Problem.SAME_SLOT, "two buttons of one name: refused");
    }

    /** W1-P026 way back: the drawing note goes on a made character, survives a save copy and the format check; bad names never. */
    static void drawingNote(JoyBrushDoor.Result r) throws Exception {
        ok(JoyBrushDoor.drawingOf(r.doc.json) == null, "a character from the door has no drawing until JoyBrush names one");
        JoyBrushDoor.markDrawing(r.doc.json, "Drawing 3.joybrush");
        ok("Drawing 3.joybrush".equals(JoyBrushDoor.drawingOf(r.doc.json)), "the drawing JoyBrush named is noted");
        ok(FormatCheck.check(r.doc.json).isEmpty(), "the noted character still follows every rule of the format");
        JSONObject saved = new JSONObject(r.doc.json.toString());                // what the folder file holds
        ok("Drawing 3.joybrush".equals(JoyBrushDoor.drawingOf(saved)), "the note survives being written and read back");
        for (String bad : new String[] {null, "", "../x.joybrush", "a/b.joybrush", "a\\b.joybrush", ".joybrush", ".hidden.joybrush", "pic.png"}) {
            JSONObject j = new JSONObject();
            JoyBrushDoor.markDrawing(j, bad);
            ok(JoyBrushDoor.drawingOf(j) == null && !j.has(JoyBrushDoor.DRAWING_KEY), "not a JoyBrush list name, never noted: " + bad);
        }
        JSONObject hand = new JSONObject().put(JoyBrushDoor.DRAWING_KEY, "../../secret.joybrush");   // a damaged or hand-made note
        ok(JoyBrushDoor.drawingOf(hand) == null, "a note that points outside JoyBrush's list is not used");
    }

    /** JoyBrush cannot see the app: its copy of the room's sounds (PuppetSlots.SOUNDS) must be SignalMap.SHAPES, in order. */
    static void soundsMatchJoyBrush() throws Exception {
        String kt = new String(Files.readAllBytes(new File("joybrush/core/src/commonMain/kotlin/cc/joycreator/joybrush/core/puppet/PuppetBoards.kt").toPath()), StandardCharsets.UTF_8);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("val SOUNDS: List<String> = listOf\\(([^)]*)\\)").matcher(kt);
        java.util.List<String> got = new java.util.ArrayList<>();
        if (m.find()) for (String s : m.group(1).split(",")) got.add(s.trim().replace("\"", ""));
        ok(got.equals(java.util.Arrays.asList(cc.joycreator.avatar.ui.SignalMap.SHAPES)), "JoyBrush's sounds are the room's SignalMap.SHAPES, in order (got " + got + ")");
    }

    public static void main(String[] a) throws Exception {
        File root = Files.createTempDirectory("jb-door-test").toFile();
        byte[] art = png(60, 120);
        JSONArray pins = new JSONArray()
                .put(pin("head", 0.5, 0.2))
                .put(pin("hips", 0.5, 0.6))
                .put(pin("wing", 0.3, 0.3))            // not a role: ignored
                .put(pin("footL", -0.5, 1.7))          // out of range: held to the picture's corner
                .put(pin("head", 0.9, 0.9));           // a second head: the first wins

        JoyBrushDoor.Result r = JoyBrushDoor.read(stage(root, "good", art, puppet(JoyBrushDoor.FORMAT, 60, 120, pins)), B64);
        ok(r.problem == null && r.doc != null, "a good stage makes a character (problem " + r.problem + ")");
        if (r.doc != null) {
            JSONObject node = WholeDrawing.art(r.doc.json);
            double ax = node.optDouble("x"), ay = node.optDouble("y");
            ok("Fox".equals(r.doc.name), "named for the drawing");
            ok(r.doc.json.optJSONObject("pictures").optString(node.optString("img")).startsWith("data:image/png;base64,"), "art.png is the body picture");
            JSONObject head = pinOf(r.doc, "head"), hips = pinOf(r.doc, "hips"), foot = pinOf(r.doc, "footL");
            ok(head != null && near(head.optDouble("x"), ax + 30) && near(head.optDouble("y"), ay + 24), "head lands at 0.5,0.2 of the picture in pixels");
            ok(head != null && "Head".equals(head.optString("name")), "head pin carries the wizard's word");
            ok(hips != null && near(hips.optDouble("x"), ax + 30) && near(hips.optDouble("y"), ay + 72), "hips land at 0.5,0.6 in pixels");
            ok(foot != null && near(foot.optDouble("x"), ax) && near(foot.optDouble("y"), ay + 120), "out-of-range left foot clamped to 0,1");
            ok(pinOf(r.doc, "wing") == null, "unknown role ignored");
            ok(WholeDrawing.art(r.doc.json).optJSONObject("mesh").optJSONArray("pins").length() == 3, "three pins: head once, hips, foot");
            drawingNote(r);
            ok(pinOf(r.doc, "tail") == null, "a missing role is simply not pinned");
        }

        ok(JoyBrushDoor.read(stage(root, "fmt", art, puppet("joybrush.puppet/9", 60, 120, pins)), B64).problem == JoyBrushDoor.Problem.NOT_PUPPET, "wrong format refused");
        ok(JoyBrushDoor.read(stage(root, "junk", art, "not json {"), B64).problem == JoyBrushDoor.Problem.NOT_PUPPET, "unreadable puppet refused");
        ok(JoyBrushDoor.read(stage(root, "nopup", art, null), B64).problem == JoyBrushDoor.Problem.NOT_PUPPET, "missing puppet refused");
        ok(JoyBrushDoor.read(stage(root, "noart", null, puppet(JoyBrushDoor.FORMAT, 60, 120, pins)), B64).problem == JoyBrushDoor.Problem.NO_ART, "missing art refused");
        ok(JoyBrushDoor.read(stage(root, "fakeart", "hello".getBytes(StandardCharsets.UTF_8), puppet(JoyBrushDoor.FORMAT, 60, 120, pins)), B64).problem == JoyBrushDoor.Problem.NO_ART, "art that is not a PNG refused");
        ok(JoyBrushDoor.read(stage(root, "zero", art, puppet(JoyBrushDoor.FORMAT, 0, 120, pins)), B64).problem == JoyBrushDoor.Problem.BAD_SIZE, "zero width refused");
        ok(JoyBrushDoor.read(stage(root, "mismatch", art, puppet(JoyBrushDoor.FORMAT, 61, 120, pins)), B64).problem == JoyBrushDoor.Problem.BAD_SIZE, "size not the picture's refused");
        ok(JoyBrushDoor.read(new File(root, "gone"), B64).problem == JoyBrushDoor.Problem.NO_STAGE, "missing stage refused");
        ok(JoyBrushDoor.read(null, B64).problem == JoyBrushDoor.Problem.NO_STAGE, "no stage path refused");
        JoyBrushDoor.Result none = JoyBrushDoor.read(stage(root, "nopins", art, new JSONObject().put("format", JoyBrushDoor.FORMAT).put("w", 60).put("h", 120).toString()), B64);
        ok(none.doc != null && "New character".equals(none.doc.name), "no pins and no name: an unpinned 'New character'");

        boards(root, art, pins);
        soundsMatchJoyBrush();

        System.out.println("JoyBrushDoorTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
