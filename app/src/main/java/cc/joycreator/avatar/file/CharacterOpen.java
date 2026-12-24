package cc.joycreator.avatar.file;

import org.json.JSONException;

import java.util.List;
import java.util.UUID;

/**
 * Turns text into a character the room will open, or null: a file that does not follow the format's rules is not
 * opened at all (the room says one plain sentence; the detail goes to the log only).
 */
public final class CharacterOpen {
    private CharacterOpen() {}

    public static CharacterDoc read(String text) {
        try {
            CharacterDoc doc = CharacterDoc.parse(text);
            int gone = CharacterDoc.letGo(doc.json);                // (saved before 12-24, after a part that others hung on was taken away)
            if (gone > 0) {
                android.util.Log.i("AvatarRoom", "let go of " + gone + " that named a part that is gone");
                doc = doc.reread();
            }
            List<FormatCheck.Problem> bad = FormatCheck.check(doc.json);
            if (!bad.isEmpty()) {
                android.util.Log.w("AvatarRoom", "character refused: " + bad.get(0));
                return null;
            }
            if (!Js.truthy(Js.get(doc.json, "uid"))) doc.json.put("uid", UUID.randomUUID().toString().replace("-", "").substring(0, 12));
            return doc;
        } catch (JSONException | RuntimeException e) {
            android.util.Log.w("AvatarRoom", "character not read", e);
            return null;
        }
    }
}
