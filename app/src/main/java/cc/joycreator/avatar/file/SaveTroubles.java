package cc.joycreator.avatar.file;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Saves that did not work: what is still owed to the folder once it is no longer on the stage (another character came on, the room was
 * left), and whether the person has been told. Told once per outage: the next save that works ends it. Call on the main thread.
 */
public final class SaveTroubles<D> {
    /** One character that is off the stage and not in the folder as it was last. */
    public static final class Owed<D> {
        public final String uid, path;
        public final D doc;

        Owed(String uid, D doc, String path) {
            this.uid = uid;
            this.doc = doc;
            this.path = path;
        }
    }

    private final Map<String, Owed<D>> owed = new LinkedHashMap<>();
    private boolean told;

    /** A save did not work. {@code away}: the character is off the stage, so it is kept here. True when the person should be told now. */
    public boolean failed(String uid, D doc, String path, boolean away) {
        if (away) owed.put(uid, new Owed<>(uid, doc, path));
        boolean say = !told;
        told = true;
        return say;
    }

    /** A save worked: nothing is owed for this one, and a later failure is news again. */
    public void kept(String uid) {
        owed.remove(uid);
        told = false;
    }

    /** What is still owed (a copy: trying one again changes the list). */
    public List<Owed<D>> owed() {
        return new ArrayList<>(owed.values());
    }
}
