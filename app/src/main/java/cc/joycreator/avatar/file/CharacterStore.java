package cc.joycreator.avatar.file;

import android.content.Context;
import android.util.Log;

import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.FolderIndex;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.ReadableNames;
import com.fadcam.joyfolder.android.JoyFolderHome;

import org.json.JSONObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * The person's characters in the Joy Creator folder: one readable {@code <Name>.character.json} each (the same
 * pattern as {@code AvatarBundleFile}: a file in the folder, so an uninstall never loses the work).
 * Every call is on the folder thread ({@link JoyFolderHome#io()}).
 */
public final class CharacterStore {
    private static final String TAG = "AvatarRoom";

    /** One character file in the folder. */
    public static final class Entry {
        public final String path, name;
        public final long modified;

        Entry(String path, String name, long modified) {
            this.path = path;
            this.name = name;
            this.modified = modified;
        }
    }

    private CharacterStore() {}

    /** Every character in the folder, the one touched last first. Empty when the folder cannot be reached. */
    public static List<Entry> list(Context c) {
        List<Entry> out = new ArrayList<>();
        JoyFolder jf = JoyFolderHome.open(c);
        if (jf == null) return out;
        for (FolderIndex.Item it : jf.index.items()) {
            if (FileKind.of(Placement.nameOf(it.path)) != FileKind.CHARACTER) continue;
            out.add(new Entry(it.path, FileKind.baseOf(Placement.nameOf(it.path)), it.modified));
        }
        Collections.sort(out, (a, b) -> Long.compare(b.modified, a.modified));
        return out;
    }

    /** Opens one by its path; null (and a line in the log only) when it cannot be read. */
    public static CharacterDoc read(Context c, String path) {
        try {
            JoyFolder jf = JoyFolderHome.open(c);
            if (jf == null) return null;
            String at = RenamedFiles.now(c, path);
            CharacterDoc d = CharacterAssets.upgradeOldTopps(c, CharacterOpen.read(new String(jf.readAll(at), StandardCharsets.UTF_8)), path);   // TOPPS-1
            seen(jf, at, d);
            return d;
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            Log.w(TAG, "character not read: " + path, e);
            return null;
        }
    }

    /** Whose file each path was when it was last read here (the entry's name is the uid), so a search by uid need not read them all again. */
    private static final java.util.Map<String, Entry> SEEN = new java.util.concurrent.ConcurrentHashMap<>();

    /** True when the file is known to be another character's than {@code uid}'s: read here before, and not written since. */
    public static boolean isAnother(Entry e, String uid) {
        Entry had = SEEN.get(e.path);
        return had != null && had.modified == e.modified && !had.name.equals(uid);
    }

    private static void seen(JoyFolder jf, String path, CharacterDoc d) {
        FolderIndex.Item it = d == null ? null : jf.index.get(path);
        if (it != null) SEEN.put(path, new Entry(path, d.json.optString("uid"), it.modified));
    }

    /** The character with this uid, or null. Reads the files one by one, the one touched last first. Call on the folder thread. */
    public static Entry byUid(Context c, String uid) {
        if (uid == null || uid.isEmpty()) return null;
        for (Entry e : list(c)) {
            if (isAnother(e, uid)) continue;
            CharacterDoc d = read(c, e.path);
            if (d != null && uid.equals(d.json.optString("uid"))) return e;
        }
        return null;
    }

    /** A copy of a character in the folder, named "... copy" and with a uid of its own. Returns the new path, or null. Call on the folder thread. */
    public static String copy(Context c, String path) {
        CharacterDoc d = read(c, path);
        if (d == null) return null;
        try {
            d.json.put("name", (d.name.isEmpty() ? "New character" : d.name) + " copy");
            d.json.put("uid", UUID.randomUUID().toString().replace("-", "").substring(0, 12));
            return save(c, CharacterOpen.read(d.json.toString()), null);
        } catch (Exception | OutOfMemoryError e) {
            Log.w(TAG, "character not copied", e);
            return null;
        }
    }

    /** Gives a character in the folder another name (its file is renamed to match). Returns the new path, or null. Call on the folder thread. */
    public static String rename(Context c, String path, String newName) {
        CharacterDoc d = read(c, path);
        if (d == null || newName == null || newName.trim().isEmpty()) return null;
        try {
            d.json.put("name", newName.trim());
            JSONObject r = d.json.optJSONObject("root");
            if (r != null) r.put("name", newName.trim());                    // (as the room's own rename: the character and its top part)
            return save(c, CharacterOpen.read(d.json.toString()), path, true);
        } catch (Exception | OutOfMemoryError e) {
            Log.w(TAG, "character not renamed", e);
            return null;
        }
    }

    /** Takes a character out of the folder, into the trash of the folder (it can be got back). True when done. Call on the folder thread. */
    public static boolean remove(Context c, String path) {
        try {
            JoyFolder jf = JoyFolderHome.open(c);
            if (jf == null) return false;
            return jf.trash(path, System.currentTimeMillis()) != null;
        } catch (Exception e) {
            Log.w(TAG, "character not removed", e);
            return false;
        }
    }

    /**
     * Writes the character into the folder: over {@code path} when it has one, else as a new file named for it.
     * Returns the path, or null when the folder could not be reached (the caller says one plain sentence).
     */
    public static String save(Context c, CharacterDoc doc, String path) {
        return save(c, doc, path, false);
    }

    /** As above; {@code renamed}: the character got another name since it was last kept, so its file is renamed to match (the path returned is the new one). */
    public static String save(Context c, CharacterDoc doc, String path, boolean renamed) {
        try {
            JoyFolder jf = JoyFolderHome.open(c);
            if (jf == null) return null;
            JSONObject out = Js.copy(doc.json);
            if (!Js.truthy(Js.get(out, "uid"))) out.put("uid", UUID.randomUUID().toString().replace("-", "").substring(0, 12));
            out.put("edited", System.currentTimeMillis());
            int dropped = StarterOps.dropUnusedTurns(out);                   // AVA-i3: colours the walk-through left behind
            if (dropped > 0) Log.i(TAG, "save: " + dropped + " unused turned pictures left out");
            String rel = RenamedFiles.now(c, path);             // (renamed in the Library while it was open here)
            if (rel == null || jf.fs.stat(rel) == null) {
                String dir = jf.prepareDir(Placement.What.NEW_WORK, null, null, FileKind.CHARACTER);
                String name = doc.name.isEmpty() ? "New character" : doc.name;
                rel = Placement.join(dir, jf.freeName(dir, ReadableNames.sanitize(name) + FileKind.CHARACTER.ending()));
            }
            // readable by hand: org.json writes every slash with a backslash before it, which no person would
            jf.writeAtomic(rel, out.toString(2).replace("\\/", "/").getBytes(StandardCharsets.UTF_8));
            JoyFs.Entry e = jf.fs.stat(rel);
            if (e != null) jf.index.put(rel, e.size, e.modified, null, null);
            try {
                jf.saveIndex();
            } catch (java.io.IOException noRoom) {      // (the character is in its file; called not saved, it was written again under another name)
                Log.w(TAG, "the folder's list was not written", noRoom);
            }
            return renamed ? RenamedFiles.rename(c, jf, rel, doc.name, FileKind.CHARACTER) : rel;
        } catch (Exception | OutOfMemoryError e) {
            Log.w(TAG, "character not saved", e);
            cc.joycreator.avatar.file.PhoneFull.note(c, e);
            return null;
        }
    }
}
