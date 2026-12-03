package cc.joycreator.avatar.file;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A character from the classic Avatar Studio, as a character file of the new room (cloud job 23).
 *
 * <p>The classic room kept a rig of parts drawn from sprite sheets; the new room keeps a tree of pictures. Each classic
 * part becomes one picture (its resting cell), named after the part and laid out as the "separate pictures" door
 * lays them out, back parts first, ready to be told what each one is. Pure JSON, so it is tested on the PC. The classic
 * files are only read, never changed or removed; {@code "classicFrom"} records where the copy came from.</p>
 */
public final class ClassicCharacter {
    /** One classic part: its id, its stacking order and its resting picture. */
    public static final class Part {
        public final String id;
        public final int z;
        public final LooseCharacter.Pic pic;

        public Part(String id, int z, LooseCharacter.Pic pic) {
            this.id = id;
            this.z = z;
            this.pic = pic;
        }
    }

    private ClassicCharacter() {}

    /** The new character, or null when not one part had a picture (nothing to open). */
    public static JSONObject build(String name, String classicKey, List<Part> parts) throws JSONException {
        List<Part> drawn = new ArrayList<>();
        for (Part p : parts) if (p != null && p.pic != null) drawn.add(p);
        if (drawn.isEmpty()) return null;
        Collections.sort(drawn, (a, b) -> Integer.compare(a.z, b.z));   // stable: equal z keeps the rig's order
        List<LooseCharacter.Pic> pics = new ArrayList<>();
        for (Part p : drawn) pics.add(new LooseCharacter.Pic(readable(p.id), p.pic.w, p.pic.h, p.pic.dataUrl));
        String n = name == null || name.trim().isEmpty() ? "Classic character" : name.trim();
        JSONObject doc = LooseCharacter.build(n, pics);
        if (classicKey != null) doc.put("classicFrom", classicKey);
        return doc;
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
