package cc.joycreator.textlab;

import androidx.annotation.NonNull;

import org.json.JSONObject;

/**
 * What belongs to a person's own look FILE and not to an edit of it: its name, the built-in look it stands in for,
 * the look it was made from. "Save as", Rename and Undo each handle the look as a whole, so without this the name
 * of the look it was copied from (or its name before a rename) came back and was saved into the new file.
 * Pure Java: the JVM harness tests it.
 */
final class TlLookIdentity {

    /** "name", {@code TlLookFiles.REPLACES} and where a copy came from. */
    private static final String[] KEYS = {"name", "replaces", "from"};

    private TlLookIdentity() {}

    /** Make {@code look}'s identity what {@code file}'s is; everything else of {@code look} stays. */
    static void keep(@NonNull JSONObject look, @NonNull JSONObject file) {
        for (String key : KEYS) {
            Object v = file.opt(key);
            if (v == null) {
                look.remove(key);
                continue;
            }
            try {
                look.put(key, v);
            } catch (org.json.JSONException e) {
                throw new IllegalStateException(e);   // a value just read from a look goes back into one
            }
        }
    }
}
