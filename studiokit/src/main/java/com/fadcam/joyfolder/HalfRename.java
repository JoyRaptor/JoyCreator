package com.fadcam.joyfolder;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

/**
 * A rename or move the app was closed in the middle of (LIB-KILL, 12-24). The file gets its new name first and everything
 * that uses it is pointed there after, so an app killed in between left looks and edits pointing at a name that is gone.
 * {@link #note} is kept by the app before the first step; {@link #after} finds, on the next start, where the file went.
 */
public final class HalfRename {
    /** The in-between name of a change of capitals only ({@link JoyFolder#renameFile}). */
    static final String VIA = " renaming";
    /** A folder with more files of one size than this: the note stays small, and a twin could be taken for the file. */
    private static final int MOST_TWINS = 3000;

    private HalfRename() {}

    /** What the file is, by its contents, and which others of its size were there already. */
    public static String note(JoyFolder jf, String rel) throws IOException {
        String fp = Fingerprint.of(jf.fs, rel);
        long size = Fingerprint.sizeOf(fp);
        JsonObject o = new JsonObject();
        o.addProperty("from", rel);
        o.addProperty("fp", fp);
        JsonArray twins = new JsonArray();
        for (FolderIndex.Item it : jf.index.items()) {
            if (it.size == size && !it.path.equals(rel) && twins.size() < MOST_TWINS) twins.add(it.path);
        }
        o.add("twins", twins);
        return o.toString();
    }

    /** The path the note is about, or null when it can't be read. */
    public static String from(String note) {
        try {
            return JsonParser.parseString(note).getAsJsonObject().get("from").getAsString();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * Where the file is now when it left its place, its versions brought along; null when it never left, when a half-made
     * change of capitals was put back, or when it is nowhere in the folder. A folder that can't be read throws: ask again later.
     */
    public static String after(JoyFolder jf, String note) throws IOException {
        String from = from(note);
        if (from == null) return null;
        JsonObject o = JsonParser.parseString(note).getAsJsonObject();
        String fp = o.get("fp").getAsString();
        JoyFs.Entry there = jf.fs.stat(from);
        if (there != null && !there.dir) return null;
        Set<String> twins = new HashSet<>();
        for (JsonElement e : o.getAsJsonArray("twins")) twins.add(e.getAsString());
        jf.index.scan(jf.fs);
        String to = null;
        for (FolderIndex.Item it : jf.index.items()) {
            if (it.plugin || it.size != Fingerprint.sizeOf(fp) || it.path.equals(from) || twins.contains(it.path)) continue;
            if (!fp.equals(jf.index.fingerprintOf(jf.fs, it.path))) continue;
            to = it.path;
            if (Placement.parentOf(to).equals(Placement.parentOf(from))) break;   // a copy elsewhere made since is not it
        }
        if (to == null) return null;
        String name = Placement.nameOf(from), ext = FileKind.endingOf(name);
        if (Placement.parentOf(to).equals(Placement.parentOf(from))
                && FileKind.baseOf(Placement.nameOf(to)).matches("(?s).*" + VIA + "( \\d+)?") && jf.fs.rename(to, name)) {
            jf.index.scan(jf.fs);
            return null;
        }
        Versions.follow(jf, from, to);
        return to;
    }
}
