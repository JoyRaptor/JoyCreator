package com.fadcam.joyfolder;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * The whole Joy Creator folder as one zip, and the way back (BAK-1, 2026-12-18).
 *
 * <p><b>Backing up.</b> {@link #survey} walks the folder; {@link #write} writes {@link #MANIFEST} first (every
 * file's path, size, modified time and {@link Fingerprint}) and then each file. Earlier versions and the folder's
 * roles go in; the folder's Trash, its index (rebuilt from the files), half-written exports and temp files stay out.</p>
 *
 * <p><b>Restoring never replaces a file</b> (the folder's "nothing saves over newer work" rule). {@link #plan} sorts
 * every file in the backup: missing here → {@link Action#ADD}; the same here → {@link Action#SAME}; different →
 * {@link Action#BESIDE}, written next to it as "Promo (backup 2026-12-18 14.03).joyproject", a piece of work of its own
 * ({@link NewWork}). Which is newer is not asked: on a new phone every file here is newer, and the backup's "Drawing 1" is
 * another drawing altogether; skipping it lost it without a word (edge hunt 12-22). The folder's own files are only
 * ever added when missing ({@link Action#LEAVE}). A path that climbs out of the folder is refused. A file that appears
 * between the plan and the restore is left alone.</p>
 *
 * <p>Pure Java over {@link JoyFs}: tested on a plain JVM (tools/jvm-harness/run-folderbackup.sh).</p>
 */
public final class FolderBackup {

    private FolderBackup() {}

    /** The backup's first entry: what it holds. */
    public static final String MANIFEST = "joycreator-backup.json";
    static final int FORMAT = 1;

    /** Progress through the bytes being copied; {@link #cancelled} stops the copy (it then throws). */
    public interface Progress {
        void at(long doneBytes, long totalBytes);
        boolean cancelled();
    }

    /** One file in a backup. */
    public static final class Item {
        public final String rel;
        public final long size, modified;
        /** {@link Fingerprint} of its contents, or null. */
        public final String fingerprint;

        Item(String rel, long size, long modified, String fingerprint) {
            this.rel = rel;
            this.size = size;
            this.modified = modified;
            this.fingerprint = fingerprint;
        }
    }

    /** What a backup holds, and when it was made. */
    public static final class Contents {
        public final long made;
        public final List<Item> items;
        /** Entries of a read backup that were refused (a path out of the folder). */
        public final int refused;

        Contents(long made, List<Item> items, int refused) {
            this.made = made;
            this.items = Collections.unmodifiableList(items);
            this.refused = refused;
        }

        public long totalBytes() {
            long t = 0;
            for (Item it : items) t += it.size;
            return t;
        }
    }

    public enum Action {
        /** Missing here: it comes back. */
        ADD,
        /** The same file is here. */
        SAME,
        /** Different here: it comes back beside the one here, under a dated name. */
        BESIDE,
        /** The folder's own bookkeeping, already here: left as it is. */
        LEAVE
    }

    /** What a restore will do with each file of a backup. */
    public static final class Plan {
        public final Contents backup;
        final Map<String, Action> actions = new LinkedHashMap<>();
        /** Ids of the projects and drawings that are here in places the backup doesn't know. */
        final java.util.Set<String> elsewhere = new java.util.HashSet<>();

        Plan(Contents backup) {
            this.backup = backup;
        }

        public int count(Action a) {
            int n = 0;
            for (Action x : actions.values()) if (x == a) n++;
            return n;
        }

        /** Bytes the restore will write. */
        public long bytesToWrite() {
            long t = 0;
            for (Item it : backup.items) {
                Action a = actions.get(it.rel);
                if (a == Action.ADD || a == Action.BESIDE) t += it.size;
            }
            return t;
        }
    }

    /** What a restore did. */
    public static final class Result {
        /** Files the backup holds damaged, or not at all (cut short): not brought back. */
        public final List<String> lost = new ArrayList<>();
        public int added, beside, keptHere, same, refused;
    }

    // ── What goes in ─────────────────────────────────────────────────────

    /** Whether a file of the folder belongs in a backup. */
    static boolean backsUp(String rel) {
        if (!safe(rel)) return false;
        String name = Placement.nameOf(rel);
        if (name.endsWith(JoyFolder.TMP_SUFFIX) || name.endsWith(JoyFolder.OLD_SUFFIX)) return false;
        if (rel.equals(MANIFEST)) return false;
        if (rel.equals(JoyFolder.INDEX_FILE) || rel.equals(JoyFolder.TRASH_FILE) || rel.equals(JoyFolder.ROOM_FILE)) return false;
        if (leftOut(rel)) return false;
        return true;
    }

    /** Where the folder's sync tool keeps its half files and set-aside versions: its own business, never read here. */
    private static final String SYNC_TOOL = ".joy-portal";

    /** Trash, what waits there with it, files still being written, and the sync tool's own folder. */
    private static boolean leftOut(String rel) {
        return under(rel, SYNC_TOOL) || under(rel, JoyFolder.TRASH) || under(rel, JoyFolder.TRASH_VERSIONS) || under(rel, JoyFolder.WRITING);
    }

    private static boolean under(String rel, String dir) {
        return rel.equals(dir) || rel.startsWith(dir + "/");
    }

    /** A relative path that stays inside the folder: no climbing, no root, no backslashes, no empty parts. */
    static boolean safe(String rel) {
        if (rel == null || rel.isEmpty() || rel.startsWith("/") || rel.indexOf('\\') >= 0) return false;
        for (String part : rel.split("/", -1)) {
            if (part.isEmpty() || part.equals(".") || part.equals("..")) return false;
        }
        return true;
    }

    private static boolean hidden(String rel) {
        return under(rel, JoyFolder.HIDDEN);
    }

    /** Every file the backup will hold. Null when the folder holds nothing. */
    public static Contents survey(JoyFs fs, long now) throws IOException {
        List<Item> items = new ArrayList<>();
        walk(fs, "", items);
        if (items.isEmpty()) return null;
        return new Contents(now, items, 0);
    }

    private static void walk(JoyFs fs, String dir, List<Item> out) throws IOException {
        List<JoyFs.Entry> kids = new ArrayList<>(fs.list(dir));
        Collections.sort(kids, (a, b) -> a.name.compareTo(b.name));
        for (JoyFs.Entry e : kids) {
            String rel = Placement.join(dir, e.name);
            if (e.dir) {
                if (leftOut(rel)) continue;
                walk(fs, rel, out);
            } else if (backsUp(rel)) {
                String fp;
                try {
                    fp = Fingerprint.of(fs, rel);
                } catch (IOException | RuntimeException ex) {
                    fp = null;
                }
                out.add(new Item(rel, e.size, e.modified, fp));
            }
        }
    }

    /** Endings that are compressed already: stored as they are, which is much faster than squeezing them again. */
    private static final String[] PACKED = {".mp4", ".m4a", ".mp3", ".aac", ".ogg", ".opus", ".webm", ".mkv", ".mov",
            ".jpg", ".jpeg", ".png", ".webp", ".gif", ".heic", ".zip", ".joybrush", ".joypack", ".joy"};

    private static boolean packed(String rel) {
        String lower = rel.toLowerCase(Locale.ROOT);
        for (String p : PACKED) if (lower.endsWith(p)) return true;
        return false;
    }

    /** Write the backup: {@link #MANIFEST}, then each file. The stream is finished, not closed. */
    public static void write(JoyFs fs, Contents c, OutputStream out, Progress p) throws IOException {
        ZipOutputStream z = new ZipOutputStream(out);
        z.setLevel(Deflater.DEFAULT_COMPRESSION);
        z.putNextEntry(new ZipEntry(MANIFEST));
        z.write(manifestOf(c).getBytes(StandardCharsets.UTF_8));
        z.closeEntry();
        long total = c.totalBytes(), done = 0;
        byte[] buf = new byte[256 * 1024];
        for (Item it : c.items) {
            if (p != null && p.cancelled()) throw new IOException("cancelled");
            InputStream in;
            try {
                in = fs.open(it.rel);
            } catch (IOException gone) {
                continue;   // removed since the survey: the restore skips what the zip lacks
            }
            try {
                z.setLevel(packed(it.rel) ? Deflater.NO_COMPRESSION : Deflater.DEFAULT_COMPRESSION);
                ZipEntry e = new ZipEntry(it.rel);
                if (it.modified > 0) e.setTime(it.modified);
                z.putNextEntry(e);
                int n;
                while ((n = in.read(buf)) > 0) {
                    z.write(buf, 0, n);
                    done += n;
                    if (p != null) {
                        p.at(done, total);
                        if (p.cancelled()) throw new IOException("cancelled");
                    }
                }
                z.closeEntry();
            } finally {
                in.close();
            }
        }
        z.finish();
        z.flush();
    }

    static String manifestOf(Contents c) {
        JsonObject o = new JsonObject();
        o.addProperty("format", FORMAT);
        o.addProperty("made", c.made);
        JsonArray arr = new JsonArray();
        for (Item it : c.items) {
            JsonObject j = new JsonObject();
            j.addProperty("path", it.rel);
            j.addProperty("size", it.size);
            j.addProperty("modified", it.modified);
            if (it.fingerprint != null) j.addProperty("fp", it.fingerprint);
            arr.add(j);
        }
        o.add("items", arr);
        return o.toString();
    }

    /** What a backup holds, from its first entry; null when the zip is no Joy Creator backup. The stream is not closed. */
    public static Contents readContents(InputStream zip) throws IOException {
        ZipInputStream z = new ZipInputStream(new NoClose(zip));
        ZipEntry first = z.getNextEntry();
        if (first == null || !MANIFEST.equals(first.getName())) return null;
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[64 * 1024];
        int n;
        while ((n = z.read(buf)) > 0) {
            b.write(buf, 0, n);
            if (b.size() > 64L * 1024 * 1024) return null;   // no real list is this big
        }
        JsonObject o;
        try {
            JsonElement el = JsonParser.parseString(new String(b.toByteArray(), StandardCharsets.UTF_8));
            if (!el.isJsonObject()) return null;
            o = el.getAsJsonObject();
        } catch (RuntimeException bad) {
            return null;
        }
        if (!o.has("format") || !o.has("items") || !o.get("items").isJsonArray()) return null;
        long made = o.has("made") ? o.get("made").getAsLong() : 0;
        List<Item> items = new ArrayList<>();
        int refused = 0;
        for (JsonElement el : o.getAsJsonArray("items")) {
            try {
                JsonObject j = el.getAsJsonObject();
                String rel = j.get("path").getAsString();
                if (!backsUp(rel)) {
                    refused++;
                    continue;
                }
                items.add(new Item(rel, j.get("size").getAsLong(), j.get("modified").getAsLong(),
                        j.has("fp") ? j.get("fp").getAsString() : null));
            } catch (RuntimeException bad) {
                refused++;
            }
        }
        return new Contents(made, items, refused);
    }

    // ── The way back ─────────────────────────────────────────────────────

    /** What a restore of {@code backup} into this folder will do with each file. Reads the folder only. */
    public static Plan plan(JoyFs fs, Contents backup) throws IOException {
        Plan plan = new Plan(backup);
        for (Item it : backup.items) plan.actions.put(it.rel, actionFor(fs, it, backup.made));
        if (plan.count(Action.ADD) > 0) lookElsewhere(fs, plan);
        return plan;
    }

    /**
     * BAK-2: what is missing from its place may only have been moved or renamed since the backup. The same file somewhere
     * the backup doesn't know is that file: it is not brought back a second time. And a project or drawing that is here under
     * another name, worked on since, is noted, so that the backup's becomes work of its own ({@link NewWork}): brought back
     * with the same id it would be on no list.
     */
    private static void lookElsewhere(JoyFs fs, Plan plan) throws IOException {
        java.util.Set<String> known = new java.util.HashSet<>();
        java.util.Set<Long> sizes = new java.util.HashSet<>();
        for (Item it : plan.backup.items) {
            known.add(it.rel);
            if (plan.actions.get(it.rel) == Action.ADD) sizes.add(it.size);
        }
        java.util.Set<String> moved = new java.util.HashSet<>();
        lookIn(fs, "", known, sizes, moved, plan.elsewhere);
        for (Item it : plan.backup.items) {
            if (plan.actions.get(it.rel) == Action.ADD && !hidden(it.rel) && it.size > 0 && it.fingerprint != null
                    && moved.contains(it.fingerprint)) plan.actions.put(it.rel, Action.SAME);
        }
    }

    private static void lookIn(JoyFs fs, String dir, java.util.Set<String> known, java.util.Set<Long> sizes,
                               java.util.Set<String> prints, java.util.Set<String> ids) throws IOException {
        for (JoyFs.Entry e : fs.list(dir)) {
            String rel = Placement.join(dir, e.name);
            if (hidden(rel) || leftOut(rel)) continue;
            if (e.dir) {
                lookIn(fs, rel, known, sizes, prints, ids);
                continue;
            }
            if (known.contains(rel) || e.name.endsWith(JoyFolder.TMP_SUFFIX) || e.name.endsWith(JoyFolder.OLD_SUFFIX)) continue;
            try {
                if (sizes.contains(e.size)) prints.add(Fingerprint.of(fs, rel));
                String id = NewWork.idOf(fs, rel);
                if (id != null) ids.add(id);
            } catch (IOException | RuntimeException unreadable) {
                // can't tell: what is missing is brought back
            }
        }
    }

    private static Action actionFor(JoyFs fs, Item it, long made) throws IOException {
        JoyFs.Entry here = fs.stat(it.rel);
        String beside = Placement.join(Placement.parentOf(it.rel), besideName(it.rel, made, TimeZone.getDefault()));
        FileKind kind = FileKind.of(Placement.nameOf(it.rel));
        if (here == null) return (kind == FileKind.PROJECT || kind == FileKind.DRAWING) && fs.stat(beside) != null ? Action.SAME : Action.ADD;
        if (hidden(it.rel)) return Action.LEAVE;
        if (!here.dir && here.size == it.size) {
            if (it.fingerprint != null) {
                try {
                    if (it.fingerprint.equals(Fingerprint.of(fs, it.rel))) return Action.SAME;
                } catch (IOException | RuntimeException unreadable) {
                    // can't tell: brought back beside it, which loses nothing
                }
            } else if (here.modified == it.modified) {
                return Action.SAME;
            }
        }
        // This backup was restored before: its copy is beside already.
        return fs.stat(beside) != null ? Action.SAME : Action.BESIDE;
    }

    /** The name a backup's different copy comes back under, beside the file here: "Promo (backup 2026-12-18 14.03).joyproject". */
    static String besideName(String rel, long made, TimeZone zone) {
        String name = Placement.nameOf(rel);
        return FileKind.baseOf(name) + " (backup " + ReadableNames.stamp(made, zone) + ")" + FileKind.endingOf(name);
    }

    /** The backup's bytes, from their start, as often as asked: a damaged backup is read again past the damage. */
    public interface Source {
        InputStream open() throws IOException;
    }

    /** How many damaged places are stepped over before the rest is given up (each one reads the file again). */
    private static final int MAX_DAMAGE = 50;

    /**
     * Carry out a plan, reading the same backup again from its start. A damaged place loses the file it is in and no other:
     * reading goes on at the next one, and what could not be read is named in {@link Result#lost} (EDGE-b, 12-22).
     */
    public static Result restore(JoyFolder jf, Plan plan, Source zip, Progress p) throws IOException {
        Result r = new Result();
        r.same = plan.count(Action.SAME);
        r.refused = plan.backup.refused;
        long[] done = {0};
        java.util.LinkedHashSet<String> left = new java.util.LinkedHashSet<>();
        for (Item it : plan.backup.items) {
            Action a = plan.actions.get(it.rel);
            if (a == Action.ADD || a == Action.BESIDE) left.add(it.rel);
        }
        String after = null;   // the last file read, or tried: the next start is searched for past it
        for (int damage = 0; !left.isEmpty() && damage <= MAX_DAMAGE; damage++) {
            try (InputStream in = zip.open()) {
                String[] found = {null};
                InputStream at = damage == 0 ? in : nextFile(in, after, left, found);
                if (at == null) break;   // nothing more in the file: cut short
                String[] last = {after};
                walk(jf, plan, at, p, r, left, done, last);
                if (found[0] != null && left.contains(found[0])) {   // its own start is damaged: past it, or it is found for ever
                    left.remove(found[0]);
                    r.lost.add(found[0]);
                    last[0] = found[0];
                }
                after = last[0] == null ? MANIFEST : last[0];
            }
        }
        r.lost.addAll(left);
        return r;
    }

    /** Restore what {@code in} holds from here on, until its end or a damaged place. A file the folder refuses is thrown. */
    private static void walk(JoyFolder jf, Plan plan, InputStream in, Progress p, Result r, java.util.Set<String> left,
                             long[] done, String[] last) throws IOException {
        long total = plan.bytesToWrite();
        TimeZone zone = TimeZone.getDefault();
        ZipInputStream z = new ZipInputStream(new NoClose(in));
        while (true) {
            if (p != null && p.cancelled()) throw new IOException("cancelled");
            ZipEntry e;
            try {
                e = z.getNextEntry();
            } catch (IOException | IllegalArgumentException damaged) {
                return;
            }
            if (e == null) return;
            String rel = e.getName();
            if (e.isDirectory() || MANIFEST.equals(rel)) continue;
            Action a = plan.actions.get(rel);   // only safe paths are in the plan
            if (a == null) {
                if (!safe(rel)) r.refused++;
                continue;
            }
            last[0] = rel;
            if (!left.contains(rel)) continue;
            Counted counted = new Counted(z, done, total, p);
            try {
                if (a == Action.ADD) {
                    if (jf.fs.stat(rel) != null) {   // appeared since the plan: never written over
                        r.keptHere++;
                    } else {
                        String parent = Placement.parentOf(rel);
                        String to = plan.elsewhere.isEmpty() ? null
                                : Placement.join(parent, jf.freeName(parent, besideName(rel, plan.backup.made, zone)));
                        if (to != null && NewWork.writeUnlessHere(jf, rel, counted, plan.elsewhere, to)) r.beside++;
                        else {
                            if (to == null) jf.writeAtomicFrom(rel, counted);
                            r.added++;
                        }
                    }
                } else {
                    String parent = Placement.parentOf(rel);
                    String to = Placement.join(parent, jf.freeName(parent, besideName(rel, plan.backup.made, zone)));
                    NewWork.write(jf, to, counted);
                    r.beside++;
                }
                left.remove(rel);
            } catch (IOException failed) {
                if (!counted.damaged) throw failed;   // the folder's trouble, or Cancel: not the backup's
                left.remove(rel);
                r.lost.add(rel);
                return;
            }
        }
    }

    /**
     * The backup from the first file still wanted that comes after {@code after}, or null when there is none: the zip's own
     * marks ("PK 3 4", then the file's name) are looked for, so what lies between does not have to make sense.
     */
    private static InputStream nextFile(InputStream in, String after, java.util.Set<String> left, String[] found) throws IOException {
        java.io.BufferedInputStream b = new java.io.BufferedInputStream(in, 1 << 20);
        boolean past = false;
        int seen = 0;   // how much of the mark the last bytes make
        int c;
        final int[] mark = {'P', 'K', 3, 4};
        while ((c = b.read()) >= 0) {
            if (c != mark[seen]) {
                seen = c == 'P' ? 1 : 0;
                continue;
            }
            if (++seen < 4) continue;
            seen = 0;
            b.mark(1 << 17);
            byte[] head = new byte[26];
            if (fill(b, head) == head.length) {
                byte[] name = new byte[(head[22] & 0xff) | (head[23] & 0xff) << 8];
                if (fill(b, name) == name.length) {
                    String rel = new String(name, StandardCharsets.UTF_8);
                    if (past && left.contains(rel)) {
                        found[0] = rel;
                        ByteArrayOutputStream start = new ByteArrayOutputStream();
                        start.write(new byte[]{'P', 'K', 3, 4});
                        start.write(head);
                        start.write(name);
                        return new java.io.SequenceInputStream(new java.io.ByteArrayInputStream(start.toByteArray()), b);
                    }
                    if (rel.equals(after)) past = true;
                }
            }
            b.reset();
        }
        return null;
    }

    private static int fill(InputStream in, byte[] to) throws IOException {
        int n = 0;
        while (n < to.length) {
            int k = in.read(to, n, to.length - n);
            if (k < 0) break;
            n += k;
        }
        return n;
    }

    /** The backup's file name: "Joy Creator backup 2026-12-18 14.03.zip". */
    public static String suggestedName(long made, TimeZone zone) {
        return "Joy Creator backup " + ReadableNames.stamp(made, zone) + ".zip";
    }

    /** Keeps the zip reader from closing the caller's stream. */
    private static final class NoClose extends FilterInputStream {
        NoClose(InputStream in) {
            super(in);
        }

        @Override
        public void close() {
        }
    }

    /** Reports the bytes read through it. */
    private static final class Counted extends FilterInputStream {
        private final long[] done;
        private final long total;
        private final Progress p;
        /** The backup itself could not be read here (not the folder, not Cancel). */
        boolean damaged;

        Counted(InputStream in, long[] done, long total, Progress p) {
            super(in);
            this.done = done;
            this.total = total;
            this.p = p;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (p != null && p.cancelled()) throw new IOException("cancelled");
            int n;
            try {
                n = super.read(b, off, len);
            } catch (IOException e) {
                damaged = true;
                throw e;
            }
            if (n > 0) {
                done[0] += n;
                if (p != null) p.at(done[0], total);
            }
            return n;
        }

        @Override
        public void close() {
        }
    }
}
