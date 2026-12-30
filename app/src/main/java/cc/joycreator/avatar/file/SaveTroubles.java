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
        final long turn;

        Owed(String uid, D doc, String path, long turn) {
            this.turn = turn;
            this.uid = uid;
            this.doc = doc;
            this.path = path;
        }
    }

    private final Map<String, Owed<D>> owed = new LinkedHashMap<>();
    private boolean told;
    private long turns;

    /** The place of a save in the row of saves, taken when it is asked for: a later one has a higher number. */
    public long turn() {
        return ++turns;
    }

    /** A changed character leaves the stage, its save only asked for: it is owed from now on, not from when that save has failed. */
    public void leaves(String uid, D doc, String path) {
        owed.put(uid, new Owed<>(uid, doc, path, turn()));
    }

    /** A save did not work. {@code away}: the character is off the stage, so it is kept here. True when the person should be told now. */
    public boolean failed(String uid, D doc, String path, boolean away, long turn) {
        Owed<D> had = owed.get(uid);
        if (away && (had == null || had.turn <= turn)) owed.put(uid, new Owed<>(uid, doc, path, turn));
        boolean say = !told;
        told = true;
        return say;
    }

    /** A save worked: nothing is owed for this one (unless it left the stage changed since that save was asked for), and a later failure is news again. */
    public void kept(String uid, long turn) {
        Owed<D> had = owed.get(uid);
        if (had != null && had.turn <= turn) owed.remove(uid);
        told = false;
    }

    /** What is owed for this one, or null: newer than its file. */
    public Owed<D> owed(String uid) {
        return owed.get(uid);
    }

    /** Nothing is to be written for this one any more: its change was undone, or it was deleted. The outage goes on. */
    public void forget(String uid) {
        owed.remove(uid);
    }

    /** As above, for the one whose file this is. */
    public void forgetFile(String path) {
        owed.values().removeIf(o -> path != null && path.equals(o.path));
    }

    /** What is still owed (a copy: trying one again changes the list). */
    public List<Owed<D>> owed() {
        return new ArrayList<>(owed.values());
    }
}
