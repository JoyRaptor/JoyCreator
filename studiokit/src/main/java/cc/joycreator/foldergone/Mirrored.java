package cc.joycreator.foldergone;

import com.fadcam.joyfolder.FolderIndex;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.Placement;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What this device has seen in its place in this very Joy Creator folder. Only an item noted here can be "deleted from the
 * folder". Kept on the device, never in the folder. A list that can't be read is an empty one: then nothing is ever trashed.
 */
public final class Mirrored {

    static final String MARK = JoyFolder.HIDDEN + "/folder-mark.json";

    static final class Note {
        final String place, says, file;
        final long size, modified;
        final Set<String> uses;

        Note(String place, String says, String file, long size, long modified, Collection<String> uses) {
            this.place = place;
            this.says = says;
            this.file = file;
            this.size = size;
            this.modified = modified;
            this.uses = new LinkedHashSet<>(uses);
        }

        boolean same(Note o) {
            return o != null && place.equals(o.place) && says.equals(o.says) && file.equals(o.file) && size == o.size
                    && modified == o.modified && uses.equals(o.uses);
        }
    }

    private final File store, records;
    /** The date, as the sync tool writes it too. */
    java.util.function.LongSupplier wall = System::currentTimeMillis;
    private String place, mark;
    private final Map<String, Map<String, Note>> notes = new LinkedHashMap<>();
    /** What the person was asked about and has not answered: kind, a line feed, key. */
    private final Set<String> question = new LinkedHashSet<>();
    /** The kinds whose copies from before there were notes have been looked into ({@link #first}). */
    private final Set<String> first = new LinkedHashSet<>();
    /** Since when an item (as in {@link #question}) is known not to be in its place, while there is a record of the sync. */
    private final Map<String, Long> since = new HashMap<>();
    /** Lines of the sync's record that are over: a file was seen under that name after this time ({@link SyncRecord#fate}). */
    private final Map<String, Long> old = new HashMap<>();
    /** By kind, the items without a note that the sync's record may still say something of: not to be written yet. Made anew at each look. */
    private final Map<String, Set<String>> held = new HashMap<>();
    /** The folder {@link #held} is about. */
    private String heldAt;
    /** There is no first look any more: there have been notes, about this folder or another. */
    private boolean begun;
    private boolean dirty;

    public Mirrored(File store) {
        this(store, null);
    }

    /** @param records where the sync tool leaves its records of what it did ({@link SyncRecord}); null: there are none */
    public Mirrored(File store, File records) {
        this.store = store;
        this.records = records;
        load();
    }

    private static final Map<String, Mirrored> OPEN = new HashMap<>();

    /** The one list of this run of the app for {@code store}. */
    public static Mirrored at(File store, File records) {
        synchronized (OPEN) {
            return OPEN.computeIfAbsent(store.getAbsolutePath(), k -> new Mirrored(store, records));
        }
    }

    // ── which folder ─────────────────────────────────────────────────────

    /** The folder's mark; null when it has none. */
    static String markIn(JoyFolder jf) throws IOException {
        if (jf.fs.stat(MARK) == null) return null;
        byte[] data = jf.readAll(MARK);
        try {
            String m = JsonParser.parseString(new String(data, StandardCharsets.UTF_8)).getAsJsonObject().get("mark").getAsString();
            return m.isEmpty() ? null : m;
        } catch (RuntimeException damaged) {
            return null;
        }
    }

    static String mark(JoyFolder jf) throws IOException {
        JsonObject o = new JsonObject();
        String m = UUID.randomUUID().toString();
        o.addProperty("mark", m);
        jf.writeAtomic(MARK, o.toString().getBytes(StandardCharsets.UTF_8));
        return m;
    }

    /** The notes are about the folder at {@code place} with {@code mark}; those about any other are dropped. */
    synchronized void isAbout(String place, String mark) {
        if (place.equals(this.place) && mark.equals(this.mark)) return;
        if (this.place != null) begun = true;
        this.place = place;
        this.mark = mark;
        notes.clear();
        question.clear();
        since.clear();
        old.clear();
        dirty = true;
    }

    synchronized boolean isAt(String place) {
        return place != null && place.equals(this.place);
    }

    synchronized boolean any() {
        for (Map<String, Note> m : notes.values()) if (!m.isEmpty()) return true;
        return false;
    }

    /**
     * The items of {@code kind} that were in their place in this very folder, and those the sync's record may still say something of.
     * One of these that is not there now is {@link GonePass}'s to judge, and nobody else's to write again. Ask after {@link #first}.
     */
    public Set<String> here(JoyFolder jf, String kind) {
        String at = jf.fs.place();
        Set<String> out = noted(jf, at, kind);
        synchronized (this) {
            if (at != null && at.equals(heldAt)) out.addAll(held.getOrDefault(kind, new HashSet<>()));
        }
        return out;
    }

    private Set<String> noted(JoyFolder jf, String at, String kind) {
        Set<String> out;
        synchronized (this) {
            if (!isAt(at)) return new HashSet<>();
            out = new HashSet<>(notes.getOrDefault(kind, new LinkedHashMap<>()).keySet());
        }
        if (out.isEmpty()) return out;
        try {
            String m = markIn(jf);
            synchronized (this) {
                return m != null && m.equals(mark) ? out : new HashSet<>();
            }
        } catch (IOException | RuntimeException unread) {
            return out;   // can't be told now: nothing is written again on a guess
        }
    }

    // ── the first look ───────────────────────────────────────────────────

    /** Two devices' clocks may differ by this much. */
    private static final long CLOCKS_MS = 60 * 60_000L;

    /**
     * Once for each kind, before anything of it is written into the folder again: which of the copies that are not there now were
     * deleted from this very folder before there were notes? Only what is proved gets a note, and then {@link GonePass} judges it as
     * any other; the rest is written again, as it always was. And each time: what the sync's record says of those without a note
     * ({@link #askTheSync}). Folder thread.
     */
    public void first(JoyFolder jf, Shelf shelf) {
        once(jf, shelf);
        askTheSync(jf, shelf);
    }

    private void once(JoyFolder jf, Shelf shelf) {
        String kind = shelf.kind();
        synchronized (this) {
            if (begun || first.contains(kind)) return;
        }
        try {
            String where = jf.fs.place();
            if (where == null) return;
            jf.index.scan(jf.fs);
            if (jf.index.items().isEmpty()) return;   // wholly empty: not to be believed, asked again
            String mark = markIn(jf);
            isAbout(where, mark == null ? mark(jf) : mark);
            synchronized (this) {
                if (begun) return;
            }
            List<Shelf.Thing> things = shelf.things(jf);
            if (things == null) return;
            for (Shelf.Thing t : things) {
                if (get(kind, t.key) != null || t.place != null && jf.index.get(t.place) != null) continue;
                Shelf.Before b;
                try {
                    b = shelf.before(jf, t);
                } catch (IOException | RuntimeException unread) {
                    continue;   // this one can't be read: nothing is proved of it
                }
                if (b == null || jf.index.get(b.place) != null || !wasHere(jf, shelf, b)) continue;
                put(kind, t.key, new Note(b.place, b.says, b.file, b.size, b.modified, b.uses));
            }
            synchronized (this) {
                first.add(kind);
                dirty = true;
            }
            save();
        } catch (IOException | RuntimeException away) {
            // the folder can't be read now: asked again at the next look
        }
    }

    /**
     * Was the copy in this very folder, on this device, after the folder was picked? Either the folder's own list still named it,
     * the same to the byte and the second, or the Trash holds just what it said, deleted from that place by another device.
     */
    private static boolean wasHere(JoyFolder jf, Shelf shelf, Shelf.Before b) {
        long picked = jf.fs.pickedAt();
        if (picked <= 0) return false;
        FolderIndex.Item listed = jf.listedAtOpening(b.place);
        if (listed != null && listed.modified > picked && listed.size == b.size && (b.modified < 0 || listed.modified == b.modified)) return true;
        for (JoyFolder.TrashItem t : jf.trashItems()) {
            if (t.from.equals(b.place) && t.at > picked + CLOCKS_MS
                    && b.file.equals(shelf.saysIn(jf, Placement.join(JoyFolder.TRASH, t.name)))) return true;
        }
        return false;
    }

    // ── the sync's record ────────────────────────────────────────────────

    /** The sync's record of the folder {@code jf}; null when there is none to go by. */
    SyncRecord record(JoyFolder jf) {
        return records == null ? null : SyncRecord.read(records, jf.fs.diskPath());
    }

    /**
     * Items without a note whose copy is not where the app had it: without a record they are written again. While it does not reach
     * past the moment that was noticed, they wait. One that the sync removed or renamed was in this folder: it gets a note, and
     * {@link GonePass} sees to it. When the record says nothing of it, it is written as ever.
     */
    private void askTheSync(JoyFolder jf, Shelf shelf) {
        String kind = shelf.kind(), at = jf.fs.place();
        SyncRecord record = at == null ? null : record(jf);   // read before the folder is listed
        Set<String> wait = new HashSet<>();
        if (record != null) {
            try {
                List<Shelf.Thing> things = shelf.things(jf);
                if (things == null) return;
                Map<String, Set<String>> names = new HashMap<>();   // a listing for each folder, not one for each item
                Map<String, String> there = null;
                for (Shelf.Thing t : things) {
                    if (get(kind, t.key) != null) continue;
                    Shelf.Before b = t.place == null ? before(jf, shelf, t) : null;
                    String place = t.place != null ? t.place : b == null ? null : b.place;
                    if (place == null) continue;   // it never had a copy
                    String dir = Placement.parentOf(place);
                    if (!names.containsKey(dir)) {
                        Set<String> in = new HashSet<>();
                        for (JoyFs.Entry e : jf.fs.list(dir)) in.add(e.name);
                        names.put(dir, in);
                    }
                    if (names.get(dir).contains(Placement.nameOf(place))) {
                        notMissing(kind, t.key);
                        continue;
                    }
                    if (there == null) {
                        jf.index.scan(jf.fs);
                        there = SyncRecord.byName(jf.index.items());
                    }
                    long noticed = missingSince(kind, t.key);
                    SyncRecord.Fate fate = fate(record, place, shelf.copiedAt(jf, t), there);
                    if (fate == null) {
                        if (record.completeTo <= noticed) wait.add(t.key);
                        continue;
                    }
                    if (shelf.changedSinceCopy(jf, t)) continue;   // newer work wins over a deletion of what it was: written again
                    wait.add(t.key);
                    if (b == null) b = before(jf, shelf, t);
                    String says = b != null ? b.says : shelf.says(t);
                    if (says == null) continue;   // it can't be read now
                    SyncRecord.Line gone = fate.removed;
                    put(kind, t.key, b != null ? new Note(place, says, b.file, b.size, b.modified, b.uses)
                            : new Note(place, says, says, gone == null ? -1 : gone.size, gone == null ? -1 : gone.modified, new HashSet<>()));
                }
            } catch (IOException | RuntimeException away) {
                return;   // the folder can't be read now
            }
        }
        synchronized (this) {
            if (at == null || !at.equals(heldAt)) held.clear();
            heldAt = at;
            held.put(kind, wait);
        }
    }

    private static Shelf.Before before(JoyFolder jf, Shelf shelf, Shelf.Thing t) {
        try {
            return shelf.before(jf, t);
        } catch (IOException | RuntimeException unread) {
            return null;
        }
    }

    /** Does anything wait for the record that {@link GonePass} has no note of? */
    synchronized boolean holding() {
        for (Set<String> k : held.values()) if (!k.isEmpty()) return true;
        return false;
    }

    /** When this item was first found not to be in its place. */
    synchronized long missingSince(String kind, String key) {
        long now = wall.getAsLong();
        Long was = since.get(kind + "\n" + key);
        if (was != null && was <= now) return was;   // a later one was noted by a clock that has been put back
        since.put(kind + "\n" + key, now);
        dirty = true;
        return now;
    }

    synchronized void notMissing(String kind, String key) {
        if (since.remove(kind + "\n" + key) != null) dirty = true;
    }

    synchronized SyncRecord.Fate fate(SyncRecord record, String place, long since, Map<String, String> there) {
        return record.fate(place, since, there, old);
    }

    /** What lies in the folder now makes the lines about earlier files under the same names old, for good. */
    synchronized void overtaken(SyncRecord record, Map<String, String> there) {
        long before = wall.getAsLong() - GonePass.STILL_MS;   // a line of just now may be about the very file that was listed
        for (String name : record.names()) {
            long last = there.containsKey(name) ? record.overtakenAt(name, before) : -1;
            if (last <= old.getOrDefault(name, -1L)) continue;
            old.put(name, last);
            dirty = true;
        }
        if (old.keySet().retainAll(record.names())) dirty = true;
    }

    // ── notes ────────────────────────────────────────────────────────────

    synchronized Note get(String kind, String key) {
        Map<String, Note> m = notes.get(kind);
        return m == null ? null : m.get(key);
    }

    synchronized void put(String kind, String key, Note n) {
        Map<String, Note> m = notes.computeIfAbsent(kind, k -> new LinkedHashMap<>());
        if (n.same(m.get(key))) return;
        m.put(key, n);
        dirty = true;
    }

    /** Its copy is being written, or it left the app: nothing is known of it until the next look. */
    public synchronized void forget(String kind, String key) {
        Map<String, Note> m = notes.get(kind);
        if (m != null && m.remove(key) != null) dirty = true;
        if (question.remove(kind + "\n" + key)) dirty = true;
        notMissing(kind, key);
    }

    synchronized void keepOnly(String kind, Set<String> keys) {
        if (since.keySet().removeIf(k -> k.startsWith(kind + "\n") && !keys.contains(k.substring(kind.length() + 1)))) dirty = true;
        Map<String, Note> m = notes.get(kind);
        if (m == null) return;
        for (String k : new java.util.ArrayList<>(m.keySet())) if (!keys.contains(k)) forget(kind, k);
    }

    // ── the question ─────────────────────────────────────────────────────

    synchronized boolean asking() {
        return !question.isEmpty();
    }

    synchronized boolean asked(String kind, String key) {
        return question.contains(kind + "\n" + key);
    }

    synchronized void ask(String kind, String key) {
        if (question.add(kind + "\n" + key)) dirty = true;
    }

    /** Only what is in {@code open} is still to be asked about. */
    synchronized void askOnly(Set<String> open) {
        if (question.retainAll(open)) dirty = true;
    }

    synchronized void answered(String kind, String key) {
        if (question.remove(kind + "\n" + key)) dirty = true;
    }

    // ── the file ─────────────────────────────────────────────────────────

    private void load() {
        try {
            if (!store.isFile()) return;
            begun = true;
            JsonObject o = JsonParser.parseString(new String(Files.readAllBytes(store.toPath()), StandardCharsets.UTF_8)).getAsJsonObject();
            Map<String, Map<String, Note>> read = new LinkedHashMap<>();
            for (Map.Entry<String, JsonElement> k : o.getAsJsonObject("notes").entrySet()) {
                Map<String, Note> m = new LinkedHashMap<>();
                for (Map.Entry<String, JsonElement> e : k.getValue().getAsJsonObject().entrySet()) {
                    JsonObject n = e.getValue().getAsJsonObject();
                    Set<String> uses = new LinkedHashSet<>();
                    if (n.has("uses")) for (JsonElement u : n.getAsJsonArray("uses")) uses.add(u.getAsString());
                    m.put(e.getKey(), new Note(n.get("place").getAsString(), n.get("says").getAsString(), n.get("file").getAsString(),
                            n.get("size").getAsLong(), n.get("modified").getAsLong(), uses));
                }
                read.put(k.getKey(), m);
            }
            Set<String> open = new LinkedHashSet<>();
            for (JsonElement e : o.getAsJsonArray("question")) open.add(e.getAsString());
            place = o.get("place").getAsString();
            mark = o.get("mark").getAsString();
            notes.putAll(read);
            question.addAll(open);
            times(o, "since", since);
            times(o, "old", old);
            if (o.has("first")) {
                for (JsonElement e : o.getAsJsonArray("first")) first.add(e.getAsString());
                begun = false;
            }
        } catch (IOException | RuntimeException damaged) {
            place = mark = null;
            notes.clear();
            question.clear();
            since.clear();
            old.clear();
        }
    }

    private static void times(JsonObject o, String name, Map<String, Long> into) {
        if (o.has(name)) for (Map.Entry<String, JsonElement> e : o.getAsJsonObject(name).entrySet()) into.put(e.getKey(), e.getValue().getAsLong());
    }

    private static void add(JsonObject o, String name, Map<String, Long> times) {
        if (times.isEmpty()) return;
        JsonObject j = new JsonObject();
        for (Map.Entry<String, Long> e : times.entrySet()) j.addProperty(e.getKey(), e.getValue());
        o.add(name, j);
    }

    synchronized void save() throws IOException {
        if (!dirty || place == null || mark == null) return;
        JsonObject o = new JsonObject();
        o.addProperty("place", place);
        o.addProperty("mark", mark);
        JsonObject all = new JsonObject();
        for (Map.Entry<String, Map<String, Note>> k : notes.entrySet()) {
            JsonObject m = new JsonObject();
            for (Map.Entry<String, Note> e : k.getValue().entrySet()) {
                Note n = e.getValue();
                JsonObject j = new JsonObject();
                j.addProperty("place", n.place);
                j.addProperty("says", n.says);
                j.addProperty("file", n.file);
                j.addProperty("size", n.size);
                j.addProperty("modified", n.modified);
                if (!n.uses.isEmpty()) {
                    JsonArray a = new JsonArray();
                    for (String u : n.uses) a.add(u);
                    j.add("uses", a);
                }
                m.add(e.getKey(), j);
            }
            all.add(k.getKey(), m);
        }
        o.add("notes", all);
        JsonArray q = new JsonArray();
        for (String s : question) q.add(s);
        o.add("question", q);
        add(o, "since", since);
        add(o, "old", old);
        if (!begun) {
            JsonArray done = new JsonArray();
            for (String s : first) done.add(s);
            o.add("first", done);
        }
        File tmp = new File(store.getPath() + ".tmp");
        File dir = store.getParentFile();
        if (dir != null) dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(o.toString().getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        }
        if (!tmp.renameTo(store) && !(store.delete() && tmp.renameTo(store))) throw new IOException("The folder notes could not be saved");
        dirty = false;
    }
}
