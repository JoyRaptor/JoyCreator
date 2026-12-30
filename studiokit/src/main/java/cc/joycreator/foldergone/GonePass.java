package cc.joycreator.foldergone;

import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.FolderIndex;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.SharedCopy;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * What is deleted from the synced Joy Creator folder goes to the Trash (tasks/specs/FOLDER_DELETE.md). One rule for every
 * {@link Shelf}: an item this device has seen in its place in this very folder ({@link Mirrored}), and whose copy is gone while the
 * folder is there and readable, and stays gone until the folder has been still for {@link #STILL_MS}. In any doubt the item is kept.
 * A copy is whole in the Trash before anything leaves the app. Folder thread only.
 */
public final class GonePass {

    /** The folder has to be this long without a change by anybody else before a missing file is a deleted one. */
    public static final long STILL_MS = 10 * 60_000L;
    /** More files than this are not trashed without asking. */
    public static final int HANDFUL = 10;
    /** The same contents in the Trash count as this deletion's when they are no older than this. */
    private static final long TRASHED_LATELY_MS = 7 * 24 * 60 * 60_000L;

    /** Memory cards keep the date of a file to two seconds only. */
    private static final long DATES_MS = 2_000L;

    /** What one look came to. */
    public static final class Outcome {
        /** Items that went to the Trash. */
        public int trashed;
        /** Items changed here since, or put back by the person, whose copy was written again. */
        public int written;
        /** Items found under another name or in another place. */
        public int moved;
        /** Items that could not be put into the Trash, or back, now; they are where they were. */
        public int failed;
        /** The person has to be asked: so many items, so many files. 0: nothing to ask. */
        public int askItems, askFiles;
        /** Look again after so many milliseconds; -1: no need. */
        public long again = -1;
    }

    private final Mirrored notes;
    private final List<Shelf> shelves;
    private final Stillness still = new Stillness();

    public GonePass(Mirrored notes, Shelf... shelves) {
        this.notes = notes;
        this.shelves = Arrays.asList(shelves);
    }

    /** An item whose copy is not where it was. */
    private static final class Missing {
        final Shelf shelf;
        final Shelf.Thing thing;
        final Mirrored.Note note;
        /** Something in the folder says that its file may be on its way. */
        boolean doubt;

        Missing(Shelf shelf, Shelf.Thing thing, Mirrored.Note note) {
            this.shelf = shelf;
            this.thing = thing;
            this.note = note;
        }

        void forget(Mirrored notes) {
            notes.forget(shelf.kind(), thing.key);
        }
    }

    /**
     * One look.
     *
     * @param elapsed a clock nobody can set (time since the phone started)
     * @param now     the date, for the Trash
     */
    public synchronized Outcome look(JoyFolder jf, long elapsed, long now) {
        Outcome o = new Outcome();
        try {
            SyncRecord record = notes.record(jf);   // before the folder is listed: what goes after this is not in it, and waits
            Map<String, FolderIndex.Item> there = read(jf);
            if (there == null) {
                still.lost();
                return o;
            }
            still.saw(new ArrayList<>(there.values()), elapsed);
            if (record != null) notes.overtaken(record, SyncRecord.byName(there.values()));
            List<Missing> missing = missing(jf, there, record, o);
            onlyMissingOnesAreAsked(missing);
            question(missing, there, o);
            if (notes.holding()) o.again = STILL_MS;
            if (!missing.isEmpty()) {
                long left = still.left(STILL_MS, elapsed);
                if (left > 0) o.again = left;
                else judge(jf, missing, there, now, o);
            }
        } catch (IOException | RuntimeException away) {
            still.lost();   // the folder went away in the middle: whatever is missing now is not deleted
        }
        save();
        return o;
    }

    /** What was deleted before there were notes, of every kind ({@link Mirrored#first}): before anything is written into the folder. */
    public void first(JoyFolder jf) {
        for (Shelf shelf : shelves) notes.first(jf, shelf);
    }

    /** The folder can't be opened now: when it can be again, the wait begins again. */
    public synchronized void away() {
        still.lost();
    }

    /** The person's answer to {@link Outcome#askItems}: all of those into the Trash, or all back into the folder. */
    public synchronized Outcome answer(JoyFolder jf, boolean toTrash, long now) {
        Outcome o = new Outcome();
        try {
            SyncRecord record = notes.record(jf);
            Map<String, FolderIndex.Item> there = read(jf);
            if (there == null) return o;
            List<Missing> missing = missing(jf, there, record, o);
            onlyMissingOnesAreAsked(missing);
            for (Missing m : missing) {
                String kind = m.shelf.kind(), key = m.thing.key;
                if (!notes.asked(kind, key)) continue;
                if (toTrash) {
                    if (m.doubt || m.shelf.busy(m.thing)) notes.answered(kind, key);   // the next look sees to it
                    else if (settled(jf, m, now, o)) notes.answered(kind, key);
                    else if (trash(jf, m, now, o)) notes.answered(kind, key);
                } else if (putBack(jf, m, o)) notes.answered(kind, key);
            }
            question(missing, there, o);
        } catch (IOException | RuntimeException away) {
            // nothing more now; what is not answered is asked again
        }
        save();
        return o;
    }

    private void save() {
        try {
            notes.save();
        } catch (IOException | RuntimeException noRoom) {
            // the next look saves them; without them nothing is trashed
        }
    }

    /** The folder's files as they are now; null when nothing may be told from it. */
    private Map<String, FolderIndex.Item> read(JoyFolder jf) throws IOException {
        String place = jf.fs.place();
        if (place == null) return null;
        jf.index.scan(jf.fs);
        Map<String, FolderIndex.Item> there = new HashMap<>();
        for (FolderIndex.Item it : jf.index.items()) there.put(it.path, it);
        String mark = Mirrored.markIn(jf);
        boolean ours = notes.isAt(place) && notes.any();
        if (mark == null) {
            // The lists write into a folder made anew at their next look; then it is not empty any more, and gets its mark.
            if (there.isEmpty() && ours) return null;
            mark = Mirrored.mark(jf);
        }
        notes.isAbout(place, mark);
        return there.isEmpty() && notes.any() ? null : there;   // wholly empty: not to be believed
    }

    /** Notes what is in its place, finds what was moved, and gives what is missing. */
    private List<Missing> missing(JoyFolder jf, Map<String, FolderIndex.Item> there, SyncRecord record, Outcome o) throws IOException {
        List<Missing> all = new ArrayList<>();
        for (Shelf shelf : shelves) {
            notes.first(jf, shelf);
            List<Shelf.Thing> things = shelf.things(jf);
            if (things == null) continue;
            String kind = shelf.kind();
            Set<String> keys = new HashSet<>(), claimed = new HashSet<>();
            List<Missing> gone = new ArrayList<>();
            for (Shelf.Thing t : things) {
                keys.add(t.key);
                Mirrored.Note n = notes.get(kind, t.key);
                FolderIndex.Item item = t.place == null ? null : there.get(t.place);
                if (item == null && n != null) item = there.get(n.place);
                if (item == null) {
                    if (n != null) gone.add(new Missing(shelf, t, n));
                    continue;
                }
                claimed.add(item.path);
                notes.notMissing(kind, t.key);
                Shelf.Step s = shelf.inStep(jf, t, item);
                if (s == null) continue;
                boolean same = n != null && n.place.equals(item.path) && n.size == item.size && n.modified == item.modified;
                notes.put(kind, t.key, new Mirrored.Note(item.path, s.says, s.file, item.size, item.modified,
                        same ? n.uses : shelf.uses(jf, item.path)));
            }
            notes.keepOnly(kind, keys);
            if (!gone.isEmpty()) all.addAll(notMoved(jf, shelf, gone, claimed, there, record, o));
        }
        return all;
    }

    /** Those of {@code gone} that are nowhere else in the folder; the new place of the others is told to their shelf. */
    private List<Missing> notMoved(JoyFolder jf, Shelf shelf, List<Missing> gone, Set<String> claimed,
                                   Map<String, FolderIndex.Item> there, SyncRecord record, Outcome o) throws IOException {
        Map<String, String> idAt = new HashMap<>();   // the files nobody has; a null: one that can't be read
        List<String> free = new ArrayList<>();
        for (String path : there.keySet()) if (shelf.holds(path) && !claimed.contains(path)) free.add(path);
        // A sync app's losing side of a clash holds the same id: it is the item only when nothing else is.
        free.sort((a, b) -> {
            boolean ca = SharedCopy.clashOf(Placement.nameOf(a)) != null, cb = SharedCopy.clashOf(Placement.nameOf(b)) != null;
            return ca != cb ? (ca ? 1 : -1) : a.compareTo(b);
        });
        for (String path : free) idAt.put(path, shelf.idIn(jf, path));
        Map<String, String> byName = record == null ? null : SyncRecord.byName(there.values());
        List<Missing> left = new ArrayList<>();
        for (Missing m : gone) {
            String at = null;
            for (String path : free) {
                if (m.thing.id != null ? m.thing.id.equals(idAt.get(path))
                        : (!shelf.sameSize() || there.get(path).size == m.note.size) && m.note.file.equals(shelf.saysIn(jf, path))) {
                    at = path;
                    break;
                }
            }
            if (at == null && record != null) at = bySync(m, record, byName, there, free, idAt);
            if (at != null) {
                free.remove(at);
                String key = shelf.moved(jf, m.thing, at);
                FolderIndex.Item item = there.get(at);
                m.forget(notes);
                notes.put(shelf.kind(), key, new Mirrored.Note(at, m.note.says, m.note.file, item.size, item.modified, m.note.uses));
                o.moved++;
                continue;
            }
            m.doubt |= onItsWay(jf, shelf, m.note.place, claimed, idAt);
            left.add(m);
        }
        return left;
    }

    /**
     * What the sync's record says of one that is nowhere to be found by itself: the file it is now, or null. It is kept, in doubt, as
     * long as the record does not reach past the moment it was first noticed, and when it was renamed and is not to be found there.
     */
    private String bySync(Missing m, SyncRecord record, Map<String, String> byName, Map<String, FolderIndex.Item> there,
                          List<String> free, Map<String, String> idAt) {
        long noticed = notes.missingSince(m.shelf.kind(), m.thing.key);
        SyncRecord.Fate fate = notes.fate(record, m.note.place, m.note.modified, byName);
        boolean byId = m.thing.id != null;   // then a file that can be read is another's: its own was looked for by now
        if (fate != null && fate.removed == null) {
            if (!byId && fate.now != null && free.contains(fate.now)) return fate.now;
            m.doubt = true;
        } else if (fate != null) {
            List<String> like = new ArrayList<>();   // a rename can come as one made and one removed
            for (String path : free) {
                FolderIndex.Item it = there.get(path);
                if (it.size == fate.removed.size && Math.abs(it.modified - fate.removed.modified) < DATES_MS
                        && !(byId && idAt.get(path) != null)) like.add(path);
            }
            if (!byId && like.size() == 1) return like.get(0);
            if (!like.isEmpty()) m.doubt = true;   // which of them, or whose it is, can't be told now
        }
        if (record.completeTo <= noticed) m.doubt = true;
        return null;
    }

    /** Is there anything beside its place that looks like a copy of it still being written? */
    private static boolean onItsWay(JoyFolder jf, Shelf shelf, String place, Set<String> claimed, Map<String, String> idAt) throws IOException {
        String dir = Placement.parentOf(place), name = Placement.nameOf(place).toLowerCase(Locale.ROOT);
        for (JoyFs.Entry e : jf.fs.list(dir)) {
            if (e.dir) continue;
            String other = e.name.toLowerCase(Locale.ROOT), path = Placement.join(dir, e.name);
            String was = SharedCopy.clashOf(e.name);
            if (!other.contains(name) && !(was != null && was.toLowerCase(Locale.ROOT).equals(name))) continue;
            boolean partial = e.name.startsWith(".") || e.name.startsWith("~") || FileKind.of(e.name) == FileKind.OTHER;
            if (partial || shelf.holds(path) && !claimed.contains(path) && idAt.get(path) == null) return true;
        }
        return false;
    }

    // ── the question ─────────────────────────────────────────────────────

    private void onlyMissingOnesAreAsked(List<Missing> missing) {
        Set<String> open = new HashSet<>();
        for (Missing m : missing) open.add(m.shelf.kind() + "\n" + m.thing.key);
        notes.askOnly(open);
    }

    private void question(List<Missing> missing, Map<String, FolderIndex.Item> there, Outcome o) {
        List<Missing> asked = new ArrayList<>();
        for (Missing m : missing) if (notes.asked(m.shelf.kind(), m.thing.key)) asked.add(m);
        o.askItems = asked.size();
        o.askFiles = files(asked, there);
    }

    /** The files that went: the items' own, and those of the folder they used. */
    private static int files(List<Missing> missing, Map<String, FolderIndex.Item> there) {
        Set<String> gone = new LinkedHashSet<>();
        for (Missing m : missing) {
            gone.add(m.note.place);
            for (String u : m.note.uses) if (!there.containsKey(u)) gone.add(u);
        }
        return gone.size();
    }

    // ── what becomes of them ─────────────────────────────────────────────

    private void judge(JoyFolder jf, List<Missing> missing, Map<String, FolderIndex.Item> there, long now, Outcome o) {
        List<Missing> deleted = new ArrayList<>(), vanished = new ArrayList<>();
        for (Missing m : missing) {
            if (m.doubt || m.shelf.busy(m.thing)) {
                o.again = STILL_MS;
                vanished.add(m);   // left alone, but it counts: much is gone at once
                continue;
            }
            if (!settled(jf, m, now, o)) deleted.add(m);
        }
        vanished.addAll(deleted);
        if (notes.asking() || files(vanished, there) > HANDFUL) {
            for (Missing m : deleted) notes.ask(m.shelf.kind(), m.thing.key);
            question(missing, there, o);
            return;
        }
        for (Missing m : deleted) if (!trash(jf, m, now, o)) o.again = STILL_MS;
    }

    /** Is there nothing to put into the Trash: it changed here since, it can't be read, or the Trash has it already? */
    private boolean settled(JoyFolder jf, Missing m, long now, Outcome o) {
        String says = m.shelf.says(m.thing);
        if (says == null) return true;   // it can't be read now: kept
        if (!says.equals(m.note.says)) {
            putBack(jf, m, o);   // the person's newer work wins over a deletion of what it was
            return true;
        }
        String inTrash = inTrash(jf, m, now);
        if (inTrash == null) return false;
        try {
            m.shelf.takeOut(jf, m.thing, says, inTrash);
            m.forget(notes);
            o.trashed++;
        } catch (IOException | RuntimeException e) {
            o.failed++;
            o.again = STILL_MS;
        }
        return true;
    }

    /** Its name in the Trash, when these very contents were put there lately; else null. */
    private static String inTrash(JoyFolder jf, Missing m, long now) {
        try {
            Map<String, Long> sizes = new HashMap<>();
            for (JoyFs.Entry e : jf.fs.list(JoyFolder.TRASH)) if (!e.dir) sizes.put(e.name, e.size);
            for (JoyFolder.TrashItem t : jf.trashItems()) {
                Long size = sizes.get(t.name);
                if (size == null || now - t.at > TRASHED_LATELY_MS || !m.shelf.holds(t.from)) continue;
                if (m.shelf.sameSize() && size != m.note.size) continue;
                if (m.note.file.equals(m.shelf.saysIn(jf, Placement.join(JoyFolder.TRASH, t.name)))) return t.name;
            }
        } catch (IOException | RuntimeException unread) {
            // then it gets a copy of its own
        }
        return null;
    }

    private boolean trash(JoyFolder jf, Missing m, long now, Outcome o) {
        try {
            String name = m.shelf.trash(jf, m.thing, m.note.place, now);
            m.shelf.takeOut(jf, m.thing, m.note.says, name);
            m.forget(notes);
            o.trashed++;
            return true;
        } catch (IOException | RuntimeException e) {
            o.failed++;   // still in the app; a copy that did reach the Trash is found there at the next look
            return false;
        }
    }

    private boolean putBack(JoyFolder jf, Missing m, Outcome o) {
        try {
            m.shelf.putBack(jf, m.thing);
            m.forget(notes);
            o.written++;
            return true;
        } catch (IOException | RuntimeException e) {
            o.failed++;
            return false;
        }
    }
}
