import cc.joycreator.avatar.file.CharacterDoc;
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

        System.out.println("JoyBrushDoorTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
