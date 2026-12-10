package cc.joycreator.avatar.file;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A character from the classic Avatar Studio, as a character file of the new room (cloud job 23; poses and pins P056).
 *
 * <p>The classic room kept a rig of parts drawn from sprite sheets; the new room keeps a tree of pictures. Each classic
 * part becomes one picture (its resting cell), named after the part and laid out as the "separate pictures" door
 * lays them out, back parts first, ready to be told what each one is. Its resting pins come along as the picture's
 * bend pins, and each classic pose (a cell of a pose grid) comes along as a stance with its own button. Pure JSON, so
 * it is tested on the PC. The classic files are only read, never changed or removed; {@code "classicFrom"} records
 * where the copy came from.</p>
 */
public final class ClassicCharacter {
    /**
     * One classic part: its id, its stacking order, its resting picture, its resting pins (each {x, y} 0..1) and, for a
     * mouth, one picture per sound by the room's shape names ("Aa", "Ee", "Oh", "M", "S"; the resting picture is "Neutral").
     */
    public static final class Part {
        public final String id;
        public final int z;
        public final LooseCharacter.Pic pic;
        public final List<float[]> restPins;
        public final Map<String, LooseCharacter.Pic> shapes = new LinkedHashMap<>();

        public Part(String id, int z, LooseCharacter.Pic pic) {
            this(id, z, pic, null);
        }

        public Part(String id, int z, LooseCharacter.Pic pic, List<float[]> restPins) {
            this.id = id;
            this.z = z;
            this.pic = pic;
            this.restPins = restPins == null ? Collections.<float[]>emptyList() : restPins;
        }
    }

    /**
     * One classic pose: a name and, per part id, {x, y, scale, rotationDeg}. The classic x and y are fractions of the
     * classic canvas; they become the character's own pixels.
     */
    public static final class Pose {
        public final String name;
        public final Map<String, float[]> parts = new LinkedHashMap<>();

        public Pose(String name) {
            this.name = name;
        }
    }

    private ClassicCharacter() {}

    /** The new character, or null when not one part had a picture (nothing to open). */
    public static JSONObject build(String name, String classicKey, List<Part> parts) throws JSONException {
        return build(name, classicKey, parts, Collections.<Pose>emptyList());
    }

    /** The new character with its pins and poses carried over, or null when not one part had a picture. */
    public static JSONObject build(String name, String classicKey, List<Part> parts, List<Pose> poses) throws JSONException {
        List<Part> drawn = new ArrayList<>();
        for (Part p : parts) if (p != null && p.pic != null) drawn.add(p);
        if (drawn.isEmpty()) return null;
        Collections.sort(drawn, (a, b) -> Integer.compare(a.z, b.z));   // stable: equal z keeps the rig's order
        List<LooseCharacter.Pic> pics = new ArrayList<>();
        for (Part p : drawn) pics.add(new LooseCharacter.Pic(readable(p.id), p.pic.w, p.pic.h, p.pic.dataUrl));
        String n = name == null || name.trim().isEmpty() ? "Classic character" : name.trim();
        JSONObject doc = LooseCharacter.build(n, pics);
        if (classicKey != null) doc.put("classicFrom", classicKey);

        // The pictures, in the order they were laid out: node i is drawn part i.
        JSONArray laid = doc.getJSONObject("root").getJSONArray("kids").getJSONObject(0).getJSONArray("kids");
        Map<String, JSONObject> nodeOf = new LinkedHashMap<>();
        for (int i = 0; i < drawn.size() && i < laid.length(); i++) nodeOf.put(drawn.get(i).id, laid.getJSONObject(i));

        // Pins: fractions of the part's cell (its picture) become points in the character's space, where the room keeps them.
        for (Part p : drawn) {
            if (p.restPins.isEmpty()) continue;
            JSONObject node = nodeOf.get(p.id);
            double x0 = node.optDouble("x", 0), y0 = node.optDouble("y", 0);
            JSONArray pins = new JSONArray();
            int k = 0;
            for (float[] pin : p.restPins) {
                if (pin == null || pin.length < 2) continue;
                k++;
                pins.put(new JSONObject().put("id", "p" + k).put("name", "Pin " + k)
                        .put("x", Math.round(x0 + clamp01(pin[0]) * p.pic.w))
                        .put("y", Math.round(y0 + clamp01(pin[1]) * p.pic.h)));
            }
            if (pins.length() > 0) node.put("mesh", new JSONObject().put("pins", pins).put("quiet", true));
        }

        // Mouths: the classic mouth showed one sprite cell per sound; here it is a set the voice picks from, one
        // drawing per sound, the resting picture as Neutral. The set keeps the picture's id, so poses still move it.
        JSONObject pictures = doc.getJSONObject("pictures");
        for (Part p : drawn) {
            if (p.shapes.isEmpty()) continue;
            JSONObject node = nodeOf.get(p.id);
            String nid = node.getString("id"), restImg = node.getString("img");
            double x0 = node.optDouble("x", 0), y0 = node.optDouble("y", 0);
            JSONObject mesh = node.optJSONObject("mesh");
            JSONArray kids = new JSONArray();
            kids.put(shapeKid(nid + "s0", "Neutral", restImg, x0, y0, mesh));
            int k = 0;
            for (Map.Entry<String, LooseCharacter.Pic> e : p.shapes.entrySet()) {
                LooseCharacter.Pic pic = e.getValue();
                if (pic == null || e.getKey() == null || "Neutral".equals(e.getKey())) continue;
                k++;
                String img = pic.dataUrl.equals(p.pic.dataUrl) ? restImg : nid + "v" + k;   // the same cell twice: one picture
                if (!img.equals(restImg)) pictures.put(img, pic.dataUrl);
                kids.put(shapeKid(nid + "s" + k, e.getKey(), img, round1(x0 + (p.pic.w - pic.w) / 2.0), round1(y0 + (p.pic.h - pic.h) / 2.0), mesh));
            }
            if (k == 0) continue;                                       // only a resting picture: it stays a picture
            node.remove("img");
            node.remove("x");
            node.remove("y");
            node.remove("mesh");
            node.put("type", "set").put("role", "mouth").put("pick", new JSONObject().put("by", "viseme").put("rest", nid + "s0")).put("kids", kids);
        }

        // Poses: each becomes a stance with its own button; only the parts it moves are written.
        double w = doc.optDouble("w", 1), h = doc.optDouble("h", 1);
        for (Pose pose : poses == null ? Collections.<Pose>emptyList() : poses) {
            JSONObject d = new JSONObject();
            for (Map.Entry<String, float[]> e : pose.parts.entrySet()) {
                JSONObject node = nodeOf.get(e.getKey());
                float[] v = e.getValue();
                if (node == null || v == null || v.length < 4) continue;
                if (v[0] == 0f && v[1] == 0f && v[2] == 1f && v[3] == 0f) continue;   // at rest in this pose
                d.put(node.getString("id"), new JSONObject().put("x", round1(v[0] * w)).put("y", round1(v[1] * h))
                        .put("rot", round1(v[3])).put("sc", v[2] <= 0f ? 1.0 : round1(v[2] * 100) / 100.0));
            }
            if (d.length() == 0) continue;
            JSONObject stance = Stances.add(doc, pose.name == null || pose.name.trim().isEmpty() ? "Classic pose" : pose.name.trim());
            stance.put("d", d);
        }
        return doc;
    }

    private static JSONObject shapeKid(String id, String shape, String img, double x, double y, JSONObject mesh) throws JSONException {
        JSONObject kid = new JSONObject().put("type", "art").put("id", id).put("name", shape).put("shape", shape)
                .put("img", img).put("x", x).put("y", y);
        if (mesh != null) kid.put("mesh", new JSONObject(mesh.toString()));   // the pins sit on every drawing of the mouth
        return kid;
    }

    private static double clamp01(float v) {
        return Float.isNaN(v) ? 0 : Math.max(0, Math.min(1, v));
    }

    private static double round1(double v) {
        return Math.round(v * 10) / 10.0;
    }

    /** "armL" → "Arm L", "left_hand" → "Left hand": the classic ids were written for code, the layers are read by a person. */
    static String readable(String id) {
        if (id == null || id.isEmpty()) return "Part";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < id.length(); i++) {
            char c = id.charAt(i);
            if (c == '_' || c == '-') { b.append(' '); continue; }
            if (i > 0 && Character.isUpperCase(c) && b.length() > 0 && b.charAt(b.length() - 1) != ' ') b.append(' ');
            b.append(b.length() == 0 ? Character.toUpperCase(c) : c);
        }
        return b.toString().trim();
    }
}
