package cc.joycreator.avatar.intake;

import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.CharacterOpen;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The JoyBrush door (W1-P026): a puppet board staged by JoyBrush ({@code art.png} + {@code puppet.json}, see the hand-off
 * contract) becomes a character pinned where the artist put the pins; the drawing's other boards listed in its
 * {@code "drawings"} become its mouth shapes and expression buttons ({@link BoardDrawings}). Pure Java: reads the stage,
 * never saves or shows.
 */
public final class JoyBrushDoor {
    public static final String FORMAT = "joybrush.puppet/1";
    /** A staged puppet is a small file; anything bigger is not one. */
    private static final long MAX_PUPPET = 256 * 1024;
    private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'};

    /** Why a stage did not become a character (the room says each in plain words). */
    public enum Problem {
        /** No stage folder, or it is gone. */
        NO_STAGE,
        /** No picture in the stage, or it is not a PNG. */
        NO_ART,
        /** No puppet.json, or not the JoyBrush puppet format. */
        NOT_PUPPET,
        /** The puppet's size is missing, zero, or not the picture's size. */
        BAD_SIZE,
        /** Everything was there but the character could not be made. */
        NOT_MADE,
        /** A board's drawing (a mouth shape or an expression) is missing, not a PNG, or not the picture's size. */
        BAD_DRAWING,
        /** A board was given a mouth shape the room does not know, or a button with no name. */
        BAD_SLOT,
        /** Two boards were given the same mouth shape, or two buttons the same name. */
        SAME_SLOT
    }

    /** Turns bytes into base64 text (the caller's own: android.util.Base64 on the phone, java.util.Base64 on the PC). */
    public interface Base64Text {
        String encode(byte[] bytes);
    }

    /** Either a character or the reason there is none. */
    public static final class Result {
        public final CharacterDoc doc;
        public final Problem problem;

        private Result(CharacterDoc doc, Problem problem) {
            this.doc = doc;
            this.problem = problem;
        }
    }

    private JoyBrushDoor() {
    }

    /** W1-P026 way back: the character's top-level note of the JoyBrush drawing it was pinned from (a file in JoyBrush's list). */
    public static final String DRAWING_KEY = "joybrushDrawing";

    /** Notes {@code file} on the character when it is a plain JoyBrush list name ("Drawing 3.joybrush"); anything else is ignored. */
    public static void markDrawing(JSONObject character, String file) {
        String f = plainDrawing(file);
        if (character == null || f == null) return;
        try {
            character.put(DRAWING_KEY, f);
        } catch (Exception ignored) {
            // (a JSONObject put of a string cannot fail; the way back is a convenience either way)
        }
    }

    /** The drawing a character was pinned from, or null (made another way, or a damaged note). */
    public static String drawingOf(JSONObject character) {
        return character == null ? null : plainDrawing(character.optString(DRAWING_KEY, null));
    }

    private static String plainDrawing(String f) {
        if (f == null) return null;
        f = f.trim();
        return f.endsWith(".joybrush") && f.length() > ".joybrush".length() && f.indexOf('/') < 0 && f.indexOf('\\') < 0
                && !f.startsWith(".") ? f : null;
    }

    /** Reads a stage folder into a character, or says why not. Never throws. */
    public static Result read(File stage, Base64Text base64) {
        if (stage == null || !stage.isDirectory()) return fail(Problem.NO_STAGE);
        File artFile = new File(stage, "art.png"), puppetFile = new File(stage, "puppet.json");
        byte[] art;
        try {
            art = artFile.isFile() ? readAll(artFile, Long.MAX_VALUE) : null;
        } catch (IOException e) {
            art = null;
        }
        int[] size = pngSize(art);
        if (size == null) return fail(Problem.NO_ART);
        JSONObject puppet;
        try {
            puppet = puppetFile.isFile() ? new JSONObject(new String(readAll(puppetFile, MAX_PUPPET), StandardCharsets.UTF_8)) : null;
        } catch (Exception e) {
            puppet = null;
        }
        if (puppet == null || !FORMAT.equals(puppet.optString("format"))) return fail(Problem.NOT_PUPPET);
        int w = puppet.optInt("w", 0), h = puppet.optInt("h", 0);
        if (w <= 0 || h <= 0 || w != size[0] || h != size[1]) return fail(Problem.BAD_SIZE);
        BoardDrawings.Checked boards = BoardDrawings.read(stage, puppet.opt("drawings"), w, h);
        if (boards.problem != null) return fail(boards.problem);
        String name = puppet.optString("name", "").trim();
        if (name.isEmpty()) name = "New character";
        try {
            JSONObject doc = WholeDrawing.build(name, w, h, "data:image/png;base64," + base64.encode(art));
            WholeDrawing.pin(doc, pins(puppet.optJSONArray("pins"), w, h));
            BoardDrawings.attach(doc, boards.drawings, base64);
            CharacterDoc made = CharacterOpen.read(doc.toString());
            return made == null ? fail(Problem.NOT_MADE) : new Result(made, null);
        } catch (Exception e) {
            return fail(Problem.NOT_MADE);
        }
    }

    /** The puppet's pins on the drawing's own pixels: known roles only (the first of each), x and y held to the picture. */
    static List<WholeDrawing.Pin> pins(JSONArray in, int w, int h) {
        List<WholeDrawing.Pin> out = new ArrayList<>();
        if (in == null) return out;
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < in.length(); i++) {
            JSONObject p = in.optJSONObject(i);
            if (p == null) continue;
            String role = p.optString("role", ""), label = label(role);
            double x = p.optDouble("x", Double.NaN), y = p.optDouble("y", Double.NaN);
            if (label == null || Double.isNaN(x) || Double.isNaN(y) || !seen.add(role)) continue;
            out.add(new WholeDrawing.Pin(role, label, clamp01(x) * w, clamp01(y) * h));
        }
        return out;
    }

    /** The wizard's word for a role, or null when it is not one of {@link WholeDrawing#STEPS}. */
    private static String label(String role) {
        for (String[] s : WholeDrawing.STEPS) if (s[0].equals(role)) return s[1];
        return null;
    }

    static double clamp01(double v) {
        return v < 0 ? 0 : v > 1 ? 1 : v;
    }

    /** Width and height from a PNG's header, or null when the bytes are not a PNG. */
    static int[] pngSize(byte[] b) {
        if (b == null || b.length < 24) return null;
        for (int i = 0; i < PNG_SIGNATURE.length; i++) if (b[i] != PNG_SIGNATURE[i]) return null;
        int w = int32(b, 16), h = int32(b, 20);
        return w > 0 && h > 0 ? new int[]{w, h} : null;
    }

    private static int int32(byte[] b, int at) {
        return ((b[at] & 0xff) << 24) | ((b[at + 1] & 0xff) << 16) | ((b[at + 2] & 0xff) << 8) | (b[at + 3] & 0xff);
    }

    private static byte[] readAll(File f, long max) throws IOException {
        if (f.length() > max) throw new IOException("too big");
        try (InputStream in = new FileInputStream(f); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    private static Result fail(Problem p) {
        return new Result(null, p);
    }
}
