package cc.joycreator.avatar.ui;

import android.util.Log;

import cc.joycreator.avatar.file.CharacterDoc;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * The room's one way to change a character: a named step that is checked, can be taken back and put back, and is
 * exactly one press of Undo (rule: one press = one undo step; a drag, a batch and a slider drag are one step each).
 *
 * <p>A step keeps the character's tree before and after as text (the pictures never change in a step, so they are not
 * copied: an undo of a picture being brought in leaves the picture in the file until it is saved without it).
 * Joybot's tools go through {@link #apply} too, with their own names (spec A12).</p>
 */
public final class RoomEdit {
    private static final String TAG = "AvatarRoom";
    private static final int KEEP = 100;

    /** A change to the tree; runs on the live JSON of {@link CharacterDoc#json}. */
    public interface Change {
        void run(CharacterDoc doc) throws JSONException;
    }

    /** Who needs to know the character or the undo list changed. */
    public interface Listener {
        void changed(CharacterDoc doc);
    }

    private static final class Step {
        final String name;
        final Kept before, after;
        /** Joybot made it: his "undo that" may take it back without asking. */
        final boolean joybot;

        Step(String name, Kept before, Kept after, boolean joybot) {
            this.joybot = joybot;
            this.name = name;
            this.before = before;
            this.after = after;
        }
    }

    /**
     * The character at one moment: the tree, and beside it the take. A take that talks holds its voice in the file, up to 8 MB of
     * text; steps that leave the take alone share one copy of it (each held two: a two-minute take and some forty steps filled the
     * phone's memory).
     */
    private static final class Kept {
        final String tree, take;                                    // take: null when there is none

        Kept(String tree, String take) {
            this.tree = tree;
            this.take = take;
        }

        boolean same(Kept o) {
            return take == null ? o.take == null && tree.equals(o.tree) : tree.equals(o.tree) && take.equals(o.take);
        }
    }

    /** All the different takes the steps hold, in characters, before the oldest steps go: about six two-minute voices. */
    private static final long TAKES = 48_000_000;

    private CharacterDoc doc;
    private final List<Step> undo = new ArrayList<>(), redo = new ArrayList<>();
    private final Listener listener;

    public RoomEdit(CharacterDoc doc, Listener listener) {
        this.doc = doc;
        this.listener = listener;
    }

    public CharacterDoc doc() {
        return doc;
    }

    /** A different character on the stage: the steps of the last one are gone with it. */
    public void reset(CharacterDoc d) {
        doc = d;
        undo.clear();
        redo.clear();
        lastTake = null;
        saved = null;
        savedReachable = true;
        openReachable = true;
        listener.changed(doc);
    }

    /** Runs the change as one named step. Returns false (and changes nothing) when it fails. */
    public boolean apply(String name, Change change) {
        if (doc == null) return false;
        Kept before = tree();
        try {
            change.run(doc);
            CharacterDoc.letGo(doc.json);                          // (a part taken away: nothing may go on naming it, or the file is refused)
            doc = doc.reread();
        } catch (JSONException | RuntimeException e) {
            Log.w(TAG, "step refused: " + name, e);
            restore(before);
            return false;
        }
        Kept after = tree();
        if (after.same(before)) return true;                      // nothing changed: no step, so Undo never needs an extra press
        if (join && !undo.isEmpty()) {                              // one press, one step: it belongs to the step before it
            Step first = undo.remove(undo.size() - 1);
            before = first.before;
            name = first.name;
        }
        join = false;
        undo.add(new Step(name, before, after, joybot));
        if (undo.size() > KEEP) dropOldest();
        while (undo.size() > 1 && takesHeld() > TAKES) dropOldest();
        if (redo.contains(saved)) savedReachable = false;          // the saved point was undone past, and this step replaces it
        redo.clear();
        listener.changed(doc);
        return true;
    }

    private void dropOldest() {
        Step gone = undo.remove(0);
        openReachable = false;
        if (gone == saved) saved = null;                            // its result is now the bottom of the list
        else if (saved == null) savedReachable = false;             // the state before it can no longer be reached
    }

    private long takesHeld() {
        java.util.Set<String> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        long sum = 0;
        for (Step s : undo) for (Kept k : new Kept[]{s.before, s.after}) if (k.take != null && seen.add(k.take)) sum += k.take.length();
        return sum;
    }

    /** The step on top of Undo when the file last matched the stage (null: none, the state it opened in). */
    private Step saved;
    /** False once the saved point fell off the end of the kept steps: no undo can reach it any more. */
    private boolean savedReachable = true;

    /** What is on the stage is what the file holds now (it opened, or a save finished): this is the saved point. */
    public void markSaved() {
        saved = undo.isEmpty() ? null : undo.get(undo.size() - 1);
        savedReachable = true;
    }

    /** False once the first steps fell off the end of the kept steps: an empty Undo no longer means "as opened". */
    private boolean openReachable = true;

    /** True when Undo has taken back every step: the character is exactly as it was opened. */
    public boolean atOpen() {
        return undo.isEmpty() && openReachable;
    }

    /** What is on the stage is not what the file holds, and no undo leads back to it (opened with changes not kept). */
    public void markUnsaved() {
        savedReachable = false;
    }

    /** True when Undo and Redo have brought the stage back to the saved point: nothing is left to keep. */
    public boolean atSaved() {
        return savedReachable && (undo.isEmpty() ? saved == null : undo.get(undo.size() - 1) == saved);
    }

    private boolean join;

    /** The next step belongs to the one on top: they are undone together, under its name. */
    public void joinNext() {
        join = true;
    }

    private boolean joybot;

    /** Runs {@code change}: the steps it makes are Joybot's. */
    public void asJoybot(Runnable change) {
        joybot = true;
        try {
            change.run();
        } finally {
            joybot = false;
        }
    }

    /** The step Undo (or Redo) would take now, to tell it from another; null when there is none. */
    public Object top(boolean again) {
        List<Step> from = again ? redo : undo;
        return from.isEmpty() ? null : from.get(from.size() - 1);
    }

    /** Whether Joybot made that step. */
    public boolean byJoybot(boolean again) {
        Object top = top(again);
        return top != null && ((Step) top).joybot;
    }

    public String undoName() {
        return undo.isEmpty() ? null : undo.get(undo.size() - 1).name;
    }

    public String redoName() {
        return redo.isEmpty() ? null : redo.get(redo.size() - 1).name;
    }

    public boolean undo() {
        if (undo.isEmpty()) return false;
        Step s = undo.remove(undo.size() - 1);
        restore(s.before);
        redo.add(s);
        listener.changed(doc);
        return true;
    }

    public boolean redo() {
        if (redo.isEmpty()) return false;
        Step s = redo.remove(redo.size() - 1);
        restore(s.after);
        undo.add(s);
        listener.changed(doc);
        return true;
    }

    /** Never copied by a step: the pictures (they never change in one, and they are the bulk of the file). */
    private static final String PICTURES = "pictures";

    /**
     * What a step keeps: everything in the file but the pictures: the tree, the take, and what lives beside the tree (the
     * settings, the stances, the colour sets, the buttons, the face pins). (The face session, 11-28: an undone face pin left its
     * record behind, and an undone setting stayed, while only the tree and the take were kept.)
     */
    private Kept tree() {
        try {
            JSONObject o = new JSONObject();
            for (java.util.Iterator<String> it = doc.json.keys(); it.hasNext(); ) {
                String k = it.next();
                if (!PICTURES.equals(k) && !TAKE.equals(k)) o.put(k, doc.json.get(k));
            }
            if (!o.has("root")) o.put("root", new JSONObject());
            Object take = doc.json.opt(TAKE);
            if (take == null) lastTake = null;
            else {
                String now = take.toString();
                if (!now.equals(lastTake)) lastTake = now;          // (the same take: the copy the last step has)
            }
            return new Kept(o.toString(), lastTake);
        } catch (JSONException e) {
            return new Kept("{}", null);
        }
    }

    private static final String TAKE = "take";
    private String lastTake;

    private void restore(Kept was) {
        try {
            JSONObject o = new JSONObject(was.tree);
            if (was.take != null) o.put(TAKE, was.take.startsWith("{") ? new JSONObject(was.take) : was.take);
            lastTake = was.take;
            List<String> gone = new ArrayList<>();
            for (java.util.Iterator<String> it = doc.json.keys(); it.hasNext(); ) {
                String k = it.next();
                if (!PICTURES.equals(k) && !o.has(k)) gone.add(k);
            }
            for (String k : gone) doc.json.remove(k);
            for (java.util.Iterator<String> it = o.keys(); it.hasNext(); ) {
                String k = it.next();
                doc.json.put(k, o.get(k));
            }
            doc = doc.reread();
        } catch (JSONException e) {
            Log.w(TAG, "undo could not restore", e);
        }
    }
}
