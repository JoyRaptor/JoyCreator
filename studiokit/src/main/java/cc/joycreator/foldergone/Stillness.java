package cc.joycreator.foldergone;

import com.fadcam.joyfolder.FolderIndex;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Since when nobody but this app has changed anything in the folder, as far as the looks of this run of the app can tell. Kept in
 * memory on purpose: a start of the app begins the wait again. The clock is one that nobody can set (time since the phone started).
 */
final class Stillness {
    private Map<String, String> before;
    private long since;

    /** The folder as it is listed now, at {@code elapsed}. */
    void saw(List<FolderIndex.Item> items, long elapsed) {
        Map<String, String> now = new HashMap<>();
        boolean changed = before == null || elapsed < since;
        for (FolderIndex.Item it : items) {
            String stamp = it.size + "|" + it.modified;
            now.put(it.path, stamp);
            if (!changed && !stamp.equals(before.get(it.path)) && !FolderIndex.isOurs(it)) changed = true;
        }
        if (!changed) for (String p : before.keySet()) if (!now.containsKey(p)) { changed = true; break; }
        if (changed) since = elapsed;
        before = now;
    }

    /** The folder could not be read: whatever happened to it, the wait begins again. */
    void lost() {
        before = null;
    }

    /** How long still until the folder has been still for {@code ms}; 0 when it has. */
    long left(long ms, long elapsed) {
        return before == null ? ms : Math.max(0, ms - (elapsed - since));
    }
}
