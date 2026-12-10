package cc.joycreator.avatar.intake;

import cc.joycreator.avatar.ui.SignalMap;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The character board (W1-P026): a JoyBrush drawing's extra boards, staged beside {@code art.png} and listed in puppet.json's
 * {@code "drawings"}, become the other looks of the drawing. A mouth shape is a look the voice picks by its sound (a set picked
 * {@code by: "viseme"}, each look's {@code shape} one of {@link SignalMap#SHAPES}, as the room's own mouths are); an expression
 * is a look with its own button (a trigger and the look's {@code trig}, as the sheet cutter's swap looks are). Pure Java.
 *
 * <pre>"drawings": [ {"slot": "Aa", "file": "mouth-Aa.png"}, {"slot": "button", "name": "Happy", "file": "button-1.png"} ]</pre>
 */
public final class BoardDrawings {
    /** The slot of an expression: the look gets a button of its own, called by its {@code name}. */
    public static final String BUTTON = "button";
    /** More looks than this is not a drawing from JoyBrush. */
    static final int MAX = 64;
    /** A staged file is a plain name inside the stage: never a path out of it. */
    private static final Pattern PLAIN = Pattern.compile("[A-Za-z0-9_-][A-Za-z0-9._-]{0,80}\\.png");

    private BoardDrawings() {
    }

    /** One checked drawing: its sound (or {@link #BUTTON}), the button's name (expressions only) and the PNG. */
    public static final class Drawing {
        public final String slot, name;
        public final byte[] png;

        Drawing(String slot, String name, byte[] png) {
            this.slot = slot;
            this.name = name;
            this.png = png;
        }

        public boolean isSound() {
            return !BUTTON.equals(slot);
        }
    }

    /** The checked drawings, or why there are none. */
    public static final class Checked {
        public final List<Drawing> drawings;
        public final JoyBrushDoor.Problem problem;

        private Checked(List<Drawing> drawings, JoyBrushDoor.Problem problem) {
            this.drawings = drawings;
            this.problem = problem;
        }
    }

    public static boolean isSound(String slot) {
        return slot != null && Arrays.asList(SignalMap.SHAPES).contains(slot);
    }

    /**
     * Reads and checks puppet.json's {@code "drawings"} ([raw]: its value, absent = none) against the stage: each file is a PNG
     * inside [stage] the size of art.png ([w] x [h]); each slot is a sound the room knows or a named button; no sound and no
     * button name twice. The first fault refuses them all (nothing half-made).
     */
    public static Checked read(File stage, Object raw, int w, int h) {
        List<Drawing> out = new ArrayList<>();
        if (raw == null || raw == JSONObject.NULL) return new Checked(out, null);
        if (!(raw instanceof JSONArray) || ((JSONArray) raw).length() > MAX) return bad(JoyBrushDoor.Problem.BAD_DRAWING);
        JSONArray in = (JSONArray) raw;
        Set<String> sounds = new HashSet<>(), names = new HashSet<>();
        for (int i = 0; i < in.length(); i++) {
            JSONObject d = in.optJSONObject(i);
            if (d == null) return bad(JoyBrushDoor.Problem.BAD_DRAWING);
            String slot = d.optString("slot", ""), name = d.optString("name", "").trim(), file = d.optString("file", "");
            boolean button = BUTTON.equals(slot);
            if (!button && !isSound(slot)) return bad(JoyBrushDoor.Problem.BAD_SLOT);
            if (button && name.isEmpty()) return bad(JoyBrushDoor.Problem.BAD_SLOT);
            if (button ? !names.add(name.toLowerCase(Locale.ROOT)) : !sounds.add(slot)) return bad(JoyBrushDoor.Problem.SAME_SLOT);
            if (!PLAIN.matcher(file).matches() || "art.png".equals(file)) return bad(JoyBrushDoor.Problem.BAD_DRAWING);
            File f = new File(stage, file);
            byte[] png;
            try {
                png = f.isFile() ? readAll(f) : null;
            } catch (IOException e) {
                png = null;
            }
            int[] size = JoyBrushDoor.pngSize(png);
            if (size == null || size[0] != w || size[1] != h) return bad(JoyBrushDoor.Problem.BAD_DRAWING);
            out.add(new Drawing(slot, button ? name : null, png));
        }
        return new Checked(out, null);
    }

    /**
     * Turns the drawing's own node (the first of the root, {@link WholeDrawing#art}) into a set of looks: the drawing is the
     * resting look and each [drawings] look is a copy of it (same place, same bend pins, fresh ids) with its own picture. With a
     * mouth shape among them the set is picked by the voice; with buttons only, by its buttons. No drawings: unchanged.
     */
    public static void attach(JSONObject doc, List<Drawing> drawings, JoyBrushDoor.Base64Text base64) throws JSONException {
        if (drawings == null || drawings.isEmpty()) return;
        JSONArray top = doc.getJSONObject("root").getJSONArray("kids");
        JSONObject art = top.getJSONObject(0);
        JSONObject pictures = doc.getJSONObject("pictures");
        JSONArray triggers = doc.optJSONArray("triggers");
        if (triggers == null) doc.put("triggers", triggers = new JSONArray());
        JSONArray looks = new JSONArray().put(art);
        boolean anySound = false;
        for (Drawing d : drawings) {
            String img = id("i");
            pictures.put(img, "data:image/png;base64," + base64.encode(d.png));
            JSONObject look = new JSONObject(art.toString()).put("id", id("n")).put("img", img);
            JSONObject mesh = look.optJSONObject("mesh");
            JSONArray pins = mesh == null ? null : mesh.optJSONArray("pins");
            for (int i = 0; pins != null && i < pins.length(); i++) pins.getJSONObject(i).put("id", id("p"));
            if (d.isSound()) {
                anySound = true;
                look.put("name", "Mouth " + d.slot).put("shape", d.slot);
            } else {
                JSONObject t = new JSONObject().put("id", id("t")).put("name", d.name);
                triggers.put(t);
                look.put("name", d.name).put("trig", t.getString("id"));
            }
            looks.put(look);
        }
        JSONObject pick = new JSONObject().put("by", anySound ? "viseme" : "default").put("rest", art.getString("id"));
        JSONObject set = new JSONObject().put("id", id("n")).put("name", art.optString("name")).put("type", "set")
                .put("role", art.optString("role", "torso")).put("pick", pick).put("kids", looks);
        top.put(0, set);
    }

    private static String id(String p) {
        return p + Long.toString((long) (new Random().nextDouble() * 60466176L), 36);
    }

    private static Checked bad(JoyBrushDoor.Problem p) {
        return new Checked(null, p);
    }

    private static byte[] readAll(File f) throws IOException {
        try (InputStream in = new FileInputStream(f); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }
}
