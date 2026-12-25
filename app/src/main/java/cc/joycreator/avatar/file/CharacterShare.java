package cc.joycreator.avatar.file;

import cc.joycreator.avatar.perform.B64;

import com.fadcam.joyfolder.ReadableNames;
import com.fadcam.joyfolder.WholeFile;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

/**
 * The shareable character file (P054): one {@code <Name>.character.json} holding the sheet (every picture, inside the file),
 * the data (the layers, the settings, the take) and the rig (pins, angles, stances), so it can be sent to another phone and
 * opened there on its own. This is AVA_FORMAT.md rule 4's "travelling" packing; a character kept in the folder with its
 * pictures beside the file ({@code Name.pictures/id.png}) is read back in and written inside.
 *
 * <p>Pure Java (no Android), so the packing and the opening are checked on the PC. Nothing here keeps a person's identity
 * (format rule 6): the file is the character's own JSON and nothing else.</p>
 */
public final class CharacterShare {
    private CharacterShare() {}

    /** Reads one file that sits beside the character file (a picture the folder keeps apart). */
    public interface Beside {
        byte[] read(String relativePath) throws IOException;
    }

    /** What is ready to send. */
    public static final class Packed {
        public final String text, fileName;
        /** How many pictures were brought in from beside the file. */
        public final int inlined;

        Packed(String text, String fileName, int inlined) {
            this.text = text;
            this.fileName = fileName;
            this.inlined = inlined;
        }

        public byte[] bytes() {
            return text.getBytes(StandardCharsets.UTF_8);
        }
    }

    /**
     * The character as one travelling file. The JSON given is not changed. Throws {@link IOException} when a picture kept beside
     * the file cannot be read (a file with a picture missing would open blank on the other phone), and {@link JSONException}
     * when what remains is not a character the format accepts.
     */
    public static Packed pack(JSONObject json, Beside beside) throws IOException, JSONException {
        JSONObject out = Js.copy(json);
        int inlined = 0;
        JSONObject pics = out.optJSONObject("pictures");
        if (pics != null) {
            for (String k : Js.keys(pics)) {
                String v = pics.optString(k, "");
                if (v.startsWith("data:")) continue;
                if (beside == null) throw new IOException("picture " + k + " is beside the file and nothing can read it");
                byte[] b = beside.read(v);
                if (b == null || b.length == 0) throw new IOException("picture " + k + " is empty or missing");
                pics.put(k, "data:" + mime(v) + ";base64," + B64.encode(b));
                inlined++;
            }
        }
        JSONObject take = out.optJSONObject("take"), voice = take == null ? null : take.optJSONObject("voice");
        String wav = voice == null ? "" : voice.optString("wav", "");
        if (!wav.isEmpty() && !wav.startsWith("data:")) {          // a take's voice kept beside the file: silent on the other phone without it
            byte[] b = beside == null ? null : beside.read(wav);
            if (b == null || b.length == 0) throw new IOException("the take's voice is empty or missing");
            voice.put("wav", "data:audio/wav;base64," + B64.encode(b));
            inlined++;
        }
        List<FormatCheck.Problem> bad = FormatCheck.check(out);
        if (!bad.isEmpty()) throw new JSONException("not shareable: " + bad.get(0));
        String name = out.optString("name", "");
        String text = out.toString(2).replace("\\/", "/");          // readable by hand: no backslash before each slash
        return new Packed(text, fileName(name), inlined);
    }

    /** {@code <Name>.character.json}, the name made safe for a file. */
    public static String fileName(String name) {
        String n = name == null ? "" : name.trim();
        return ReadableNames.sanitize(n.isEmpty() ? "New character" : n) + ".character.json";
    }

    /**
     * A character that came from a file somebody sent: opened as a copy of its own, with a uid no other character has, so
     * the one on this phone (the same one sent back, or an older version) is never taken for it.
     */
    public static CharacterDoc asImport(CharacterDoc d) {
        try {
            d.json.put("uid", UUID.randomUUID().toString().replace("-", "").substring(0, 12));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        return d;
    }

    /** How long a copy that was sent is kept for the app that got it. */
    static final long KEEP_MS = 24L * 60 * 60 * 1000;

    /**
     * The packed file in {@code dir}, whole or not there at all. Copies sent more than a day ago go first: every character ever
     * sent stayed there, pictures and all.
     */
    public static File put(File dir, String fileName, byte[] bytes, long now, WholeFile.Opener opener) throws IOException {
        File[] old = dir.listFiles();
        if (old != null) for (File f : old) if (f.isFile() && now - f.lastModified() > KEEP_MS) f.delete();
        File out = new File(dir, fileName);
        WholeFile.write(out, bytes, opener);
        return out;
    }

    /** Why a file somebody sent does not open. */
    public enum Why { NEWER, CUT, OTHER }

    private static final String FAMILY = "joycreator.character/";

    /** The reason, from the file's own text: made by a newer app, only part of it arrived, or not a character at all. */
    public static Why whyNot(String text) {
        try {
            String f = new JSONObject(text).optString("format", "");
            return f.startsWith(FAMILY) && Integer.parseInt(f.substring(FAMILY.length()))
                    > Integer.parseInt(CharacterFile.CHARACTER.substring(FAMILY.length())) ? Why.NEWER : Why.OTHER;
        } catch (JSONException e) {
            return text.trim().startsWith("{") && text.replace("\\/", "/").contains(FAMILY) ? Why.CUT : Why.OTHER;
        } catch (NumberFormatException e) {
            return Why.OTHER;
        }
    }

    private static String mime(String path) {
        String p = path.toLowerCase(java.util.Locale.ROOT);
        return p.endsWith(".webp") ? "image/webp" : p.endsWith(".jpg") || p.endsWith(".jpeg") ? "image/jpeg" : "image/png";
    }
}
