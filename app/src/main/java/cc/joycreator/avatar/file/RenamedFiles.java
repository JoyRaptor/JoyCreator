package cc.joycreator.avatar.file;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.android.JoyFolderHome;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Characters, scenes and TitleScreen looks whose file was renamed, in the room or in the Library, so a path somebody kept before (a Studio project, the lobby's door, a part
 * on its way back from JoyBrush, a classic character's copy) still finds the file. Call on the folder thread.
 */
public final class RenamedFiles {
    private static final String TAG = "AvatarRoom", PREFS = "avatar_renamed_files", LIST = "list";

    private RenamedFiles() {
    }

    /** Where the file is now: {@code path} itself while there is a file at it (or no rename is known), else the name it was given since. */
    public static String now(Context c, String path) {
        if (path == null) return null;
        try {
            JoyFolder jf = JoyFolderHome.open(c);
            if (jf == null || jf.fs.stat(path) != null) return path;
            String to = read(c).get(path);
            return to != null && jf.fs.stat(to) != null ? to : path;
        } catch (java.io.IOException | RuntimeException e) {
            return path;
        }
    }

    /** The file at {@code rel} follows its new name. Never fails a save: the old path comes back when it could not be renamed. */
    public static String rename(Context c, JoyFolder jf, String rel, String name, FileKind kind) {
        String to = rel;
        try {
            to = FileMoves.rename(jf, rel, name, kind);
            if (to.equals(rel)) return rel;
            keep(c, FileMoves.with(read(c), rel, to));
            jf.saveIndex();
        } catch (java.io.IOException | RuntimeException e) {
            Log.w(TAG, "file not renamed: " + rel, e);
        }
        return to;
    }

    /** Folder thread: renamed or moved in the Library, while a room may have it open (or a draft may name it). */
    public static void moved(Context c, String from, String to) {
        if (!from.equals(to)) keep(c, FileMoves.with(read(c), from, to));
    }

    private static Map<String, String> read(Context c) {
        Map<String, String> out = new LinkedHashMap<>();
        try {
            JSONObject o = new JSONObject(prefs(c).getString(LIST, "{}"));
            for (Iterator<String> it = o.keys(); it.hasNext(); ) {
                String k = it.next();
                out.put(k, o.optString(k));
            }
        } catch (JSONException e) {
            Log.w(TAG, "renamed files not read", e);
        }
        return out;
    }

    private static void keep(Context c, Map<String, String> moves) {
        prefs(c).edit().putString(LIST, new JSONObject(moves).toString()).apply();
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
