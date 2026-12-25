package cc.joycreator.avatar.ui;

import android.content.Context;
import android.util.Log;

import cc.joycreator.avatar.perform.Take;
import cc.joycreator.avatar.scene.Scene;
import cc.joycreator.avatar.scene.SceneFile;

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
import java.util.Map;

/**
 * The person's scenes in the Joy Creator folder: one readable {@code <Name>.scene.json} each, the same pattern as
 * {@code CharacterStore}, so an uninstall never loses the work. Call on the folder thread ({@link JoyFolderHome#io()}).
 */
public final class SceneStore {
    private static final String TAG = "AvatarRoom";

    /** One scene file in the folder. */
    public static final class Entry {
        public final String path, name;
        public final long modified;

        Entry(String path, String name, long modified) {
            this.path = path;
            this.name = name;
            this.modified = modified;
        }
    }

    private SceneStore() {
    }

    /** Every scene in the folder, the one touched last first. Empty when the folder cannot be reached. */
    public static List<Entry> list(Context c) {
        List<Entry> out = new ArrayList<>();
        JoyFolder jf = JoyFolderHome.open(c);
        if (jf == null) return out;
        for (FolderIndex.Item it : jf.index.items()) {
            if (FileKind.of(Placement.nameOf(it.path)) != FileKind.SCENE) continue;
            out.add(new Entry(it.path, FileKind.baseOf(Placement.nameOf(it.path)), it.modified));
        }
        Collections.sort(out, (a, b) -> Long.compare(b.modified, a.modified));
        return out;
    }

    /** The path of the scene with this uid, or null. Reads the files one by one, the one touched last first. */
    public static String byUid(Context c, String uid) {
        if (uid == null || uid.isEmpty()) return null;
        for (Entry e : list(c)) {
            SceneFile.Parsed p = read(c, e.path);
            if (p != null && p.ok() && uid.equals(p.scene.doc.optString("uid"))) return e.path;
        }
        return null;
    }

    /** Reads one scene by its path; null (and a line in the log) when it cannot be read. {@code problems} of the result says what is wrong with a damaged file. */
    public static SceneFile.Parsed read(Context c, String path) {
        try {
            JoyFolder jf = JoyFolderHome.open(c);
            if (jf == null) return null;
            return SceneFile.read(new String(jf.readAll(cc.joycreator.avatar.file.RenamedFiles.now(c, path)), StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            Log.w(TAG, "scene not read: " + path, e);
            return null;
        }
    }

    /** Writes the scene into the folder: over {@code path}, else a new file named for it. Returns the path, or null. */
    public static String save(Context c, Scene s, Map<String, Take> takes, Map<String, JSONObject> voices, Map<String, JSONObject> characters, Map<String, String> pictures, String path) {
        return save(c, s, takes, voices, characters, pictures, path, false);
    }

    /** As above; {@code renamed}: the scene got another name since it was last kept, so its file is renamed to match (the path returned is the new one). */
    public static String save(Context c, Scene s, Map<String, Take> takes, Map<String, JSONObject> voices, Map<String, JSONObject> characters, Map<String, String> pictures, String path, boolean renamed) {
        try {
            JoyFolder jf = JoyFolderHome.open(c);
            if (jf == null) return null;
            JSONObject out = SceneFile.write(s, takes, voices, characters, pictures);
            String rel = cc.joycreator.avatar.file.RenamedFiles.now(c, path);             // (renamed in the Library while it was open here)
            if (rel == null || jf.fs.stat(rel) == null) {
                String dir = jf.prepareDir(Placement.What.NEW_WORK, null, null, FileKind.SCENE);
                rel = Placement.join(dir, jf.freeName(dir, ReadableNames.sanitize(s.name().isEmpty() ? "New scene" : s.name()) + FileKind.SCENE.ending()));
            }
            jf.writeAtomic(rel, out.toString(2).replace("\\/", "/").getBytes(StandardCharsets.UTF_8));
            JoyFs.Entry e = jf.fs.stat(rel);
            if (e != null) jf.index.put(rel, e.size, e.modified, null, null);
            try {
                jf.saveIndex();
            } catch (java.io.IOException noRoom) {      // (the scene is in its file; called not saved, it was written again under another name)
                Log.w(TAG, "the folder's list was not written", noRoom);
            }
            return renamed ? cc.joycreator.avatar.file.RenamedFiles.rename(c, jf, rel, s.name(), FileKind.SCENE) : rel;
        } catch (Exception | OutOfMemoryError e) {
            Log.w(TAG, "scene not saved", e);
            cc.joycreator.avatar.file.PhoneFull.note(c, e);
            return null;
        }
    }

    /** Puts a scene in the folder's Trash (the characters in it stay on the shelf). */
    public static boolean delete(Context c, String path) {
        try {
            JoyFolder jf = JoyFolderHome.open(c);
            if (jf == null || path == null) return false;
            path = cc.joycreator.avatar.file.RenamedFiles.now(c, path);
            jf.trash(path, System.currentTimeMillis());                // into the folder's own Trash: it can be put back
            jf.index.remove(path);
            try {
                jf.saveIndex();
            } catch (java.io.IOException noRoom) {                      // (it is in the Trash: called not deleted, it was looked for again)
                Log.w(TAG, "the folder's list was not written", noRoom);
            }
            return true;
        } catch (Exception e) {
            Log.w(TAG, "scene not deleted", e);
            return false;
        }
    }
}
