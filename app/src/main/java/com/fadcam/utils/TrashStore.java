package com.fadcam.utils;

import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.Placement;
import com.fadcam.model.TrashItem;
import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * REB-TRASH: the app's Trash on disk, with no Android in it (so it is tested on a plain JVM: tools/jvm-harness/TrashStoreTest).
 * {@link TrashManager} is the Android shell around it (Context folders, the auto-empty preference, SAF, the media scanner).
 *
 * The files are FadCam's, unchanged, because people have recordings in them:
 * - the Trash folder ({@code <external files>/Trash/}), files in a kind folder ({@code VideoRecordings/}, {@code ForensicsEvidence/},
 *   {@code MiniApps/}) or, for old items, at its root;
 * - the list ({@code <files>/trash_metadata.json}): a Gson array of {@link TrashItem}, field names as they are (renaming one hides
 *   every recording already in the Trash: tools/trash-tests/TrashFormatTest), with {@code .tmp} while writing and {@code .bak} the
 *   list as it was one save ago.
 * Nothing is deleted before its time: an item expires only when it is strictly older than the rule.
 */
public final class TrashStore {

    /** Bytes copied so far, of {@code total} (0: not known). */
    public interface Progress {
        void at(long copied, long total);
    }

    /** Puts one Trash file somewhere outside the Trash; true when it is there (the Trash copy may remain, the row goes). */
    public interface Sink {
        boolean take(TrashItem item, File inTrash) throws IOException;
    }

    /** What the list file is called, and its two siblings. */
    public static final String TMP = ".tmp", BAK = ".bak";
    /** "Delete at once" and "keep forever" (SharedPreferencesManager's values). */
    public static final int AT_ONCE = 0;

    private static final Type LIST = new TypeToken<ArrayList<TrashItem>>() {
    }.getType();

    /** One lock for every list change in the app, whichever store object makes it (the app-start sweep and a screen may run together). */
    private static final Object LOCK = new Object();

    /** Tests only: move as across volumes (rename refused), so the copy route and a crash in it can be checked. */
    public boolean moveByCopy;

    public final File dir;
    public final File list;

    public TrashStore(File trashDir, File listFile) {
        this.dir = trashDir;
        this.list = listFile;
    }

    // ── the list ──

    /** The list; its backup when the list is missing, empty or does not read; else nothing. Never "empty" for a list that did not read. */
    public List<TrashItem> load() {
        synchronized (LOCK) {
            List<TrashItem> main = read(list);
            if (main != null) return main;
            List<TrashItem> bak = read(new File(list.getPath() + BAK));
            return bak != null ? bak : new ArrayList<>();
        }
    }

    /** The list in {@code f}, or null when there is no such file, it is cut to 0 bytes or it does not read. */
    static List<TrashItem> read(File f) {
        if (!f.isFile() || f.length() == 0) return null;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            List<TrashItem> items = new Gson().fromJson(r, LIST);
            if (items == null) return null;
            items.removeIf(it -> it == null || it.getTrashFileName() == null);
            return items;
        } catch (IOException | JsonParseException e) {
            return null;
        }
    }

    /** Writes the list beside itself, keeps the old one (if it reads) as the backup, then moves the new one into place. */
    public boolean save(List<TrashItem> items) {
        synchronized (LOCK) {
            if (items == null) items = new ArrayList<>();
            File tmp = new File(list.getPath() + TMP), bak = new File(list.getPath() + BAK);
            File parent = list.getParentFile();
            if (parent != null && !parent.isDirectory() && !parent.mkdirs()) return false;
            try (FileOutputStream fos = new FileOutputStream(tmp); OutputStreamWriter w = new OutputStreamWriter(fos, StandardCharsets.UTF_8)) {
                new Gson().toJson(items, LIST, w);
                w.flush();
                fos.getFD().sync();
            } catch (IOException | RuntimeException e) {
                tmp.delete();
                return false;
            }
            if (read(list) != null) {
                bak.delete();
                list.renameTo(bak);
            }
            if (!tmp.renameTo(list)) {
                if (list.exists()) list.delete();                    // a list that did not read, or no rename-over here
                if (!tmp.renameTo(list)) {
                    if (!list.exists() && bak.exists()) bak.renameTo(list);
                    tmp.delete();
                    return false;
                }
            }
            return true;
        }
    }

    /** Adds a row and saves. */
    public boolean add(TrashItem item) {
        synchronized (LOCK) {
            List<TrashItem> all = load();
            all.add(item);
            return save(all);
        }
    }

    // ── files ──

    /** Where an item's file sits. */
    public File fileOf(TrashItem item) {
        return new File(dir, item.getTrashFileName());
    }

    /**
     * A free name for {@code displayName} in the kind folder {@code sub}, relative to the Trash folder with "/" (as the list keeps it):
     * the name, then "name (1).ext" up to 1000, then a random one. The kind folder is made; when it cannot be, the Trash's root.
     */
    public String freeName(String displayName, String sub) {
        String s = sub == null ? "" : sub.trim();
        File in = s.isEmpty() ? dir : new File(dir, s);
        if (!in.isDirectory() && !in.mkdirs()) {
            in = dir;
            s = "";
        }
        String name = uniqueIn(in, displayName, 1000);
        return s.isEmpty() ? name : s + "/" + name;
    }

    /** {@code name}, or "name (n).ext" for the first n that is free in {@code in}; past {@code limit} tries, a random name (limit 0: no limit). */
    public static String uniqueIn(File in, String name, int limit) {
        return unique(n -> new File(in, n).exists(), name, limit);
    }

    private static String unique(Predicate<String> taken, String name, int limit) {
        if (!taken.test(name)) return name;
        int dot = name.lastIndexOf('.');
        String base = dot > 0 && dot < name.length() - 1 ? name.substring(0, dot) : name;
        String ext = dot > 0 && dot < name.length() - 1 ? name.substring(dot) : "";
        for (int n = 1; limit <= 0 || n <= limit; n++) {
            String c = base + " (" + n + ")" + ext;
            if (!taken.test(c)) return c;
        }
        return UUID.randomUUID() + ext;
    }

    /**
     * Moves a plain file into the Trash under a free name (a rename, else a copy and then the original removed; a copy whose
     * original will not go is taken back out, so the file is never in two places). Returns the name in the Trash, or null.
     */
    public String moveIn(File src, String displayName, String sub, Progress p) {
        if (src == null || !src.isFile()) return null;
        String name = freeName(displayName, sub);
        return moveTo(src, new File(dir, name), p) ? name : null;
    }

    private boolean moveTo(File src, File to, Progress p) {
        if (!moveByCopy && src.renameTo(to)) return true;
        try {
            copy(new FileInputStream(src), to, src.length(), p);         // the original is only touched once the copy is whole
        } catch (IOException | RuntimeException e) {
            return false;
        }
        to.setLastModified(src.lastModified());                          // the day it was filmed, for when it comes back
        if (to.length() == src.length() && src.delete()) return true;
        to.delete();
        return false;
    }

    /**
     * Moves many plain files in at once, the list saved twice in all instead of once a file (hundreds took minutes). They are listed
     * first and moved after: killed halfway, a listed one is still where it was, and none lies in the Trash unlisted.
     * Returns the files that went.
     */
    public List<File> moveInAll(List<File> files, String sub, long now) {
        synchronized (LOCK) {
            List<File> went = new ArrayList<>();
            List<TrashItem> all = load(), rows = new ArrayList<>();
            List<File> from = new ArrayList<>();
            java.util.Set<String> taken = new java.util.HashSet<>();
            for (File f : files) {
                if (f == null || !f.isFile()) continue;
                String name = freeName(f.getName(), sub);
                if (!taken.add(name)) continue;                          // two of one name in one go: the second stays, for the next go
                from.add(f);
                rows.add(new TrashItem(f.toURI().toString().replaceFirst("^file:/(?!/)", "file:///"), f.getName(), name, now, false, f.length()));
            }
            if (rows.isEmpty()) return went;
            all.addAll(rows);
            if (!save(all)) return went;
            for (int i = 0; i < rows.size(); i++) {
                File to = fileOf(rows.get(i));
                if (moveTo(from.get(i), to, null)) went.add(from.get(i));
                else all.remove(rows.get(i));
            }
            if (went.size() < rows.size()) save(all);
            return went;
        }
    }

    /** Copies {@code in} (closed after) into {@code to}, telling {@code p} as it goes. A part copy is removed on failure. */
    public static long copy(InputStream in, File to, long total, Progress p) throws IOException {
        long n = 0;
        try (InputStream i = in; OutputStream o = new FileOutputStream(to)) {
            byte[] buf = new byte[8192];
            for (int len; (len = i.read(buf)) > 0; ) {
                o.write(buf, 0, len);
                n += len;
                if (p != null) p.at(n, total);
            }
        } catch (IOException | RuntimeException | Error e) {             // a crash part-way: no half file left looking like the recording
            to.delete();
            throw e;
        }
        return n;
    }

    // ── what the screens do ──

    /**
     * Deletes these items' files and their rows. A row goes even when its file will not delete (the person asked for it gone from
     * the Trash). True when every file went (or was already gone) and the list saved.
     */
    public boolean delete(List<TrashItem> items) {
        synchronized (LOCK) {
            if (items == null || items.isEmpty()) return true;
            List<TrashItem> all = load();
            boolean ok = true;
            for (TrashItem it : items) {
                if (it == null || it.getTrashFileName() == null) continue;
                File f = fileOf(it);
                if (f.exists() && !f.delete()) ok = false;
                all.remove(it);
            }
            return save(all) && ok;
        }
    }

    /** Everything in the Trash folder goes (listed or not) and the list is emptied. True when the list saved empty. */
    public boolean emptyAll() {
        synchronized (LOCK) {
            File[] kids = dir.listFiles();
            if (kids != null) for (File k : kids) deleteTree(k);
            return save(new ArrayList<>());
        }
    }

    private static boolean deleteTree(File f) {
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) if (!deleteTree(k)) return false;
        }
        return f.delete() || !f.exists();
    }

    /** What a restore did: how many files really came back, and the items whose file is no longer in the Trash. */
    public static final class Restored {
        public int back;
        public final List<TrashItem> gone = new ArrayList<>();
        /** False when a file that is there would not come back, or the list would not save. */
        public boolean ok = true;
        /** As {from, to}: each one that is back, but not under its own name in its own folder. For the person to be told. */
        public final List<String[]> elsewhere = new ArrayList<>();

        public boolean all() { return ok && gone.isEmpty(); }
    }

    /** Each item through {@code sink}; true when every one came back and the list saved. */
    public boolean restore(List<TrashItem> items, Sink sink) {
        return restoreCounted(items, sink).all();
    }

    /**
     * Each item through {@code sink}; its row goes when the sink took it. A row whose file is no longer in the Trash stays and is
     * told in {@link Restored#gone}, for the person to clear: it used to vanish and be counted as restored (12-22).
     */
    public Restored restoreCounted(List<TrashItem> items, Sink sink) {
        synchronized (LOCK) {
            Restored r = new Restored();
            if (items == null || items.isEmpty()) return r;
            List<TrashItem> all = load();
            for (TrashItem it : items) {
                if (it == null || it.getTrashFileName() == null) continue;
                if (isGone(it)) {
                    r.gone.add(it);
                    continue;
                }
                boolean took;
                try {
                    took = sink.take(it, fileOf(it));
                } catch (IOException | RuntimeException e) {       // a picked folder has its own ways to fail; the others' rows are still saved
                    took = false;
                }
                if (took) {
                    all.remove(it);
                    r.back++;
                } else r.ok = false;
            }
            if (!save(all)) r.ok = false;
            return r;
        }
    }

    /** Its file is not in the Trash folder. Never said when the folder itself cannot be seen (storage away). */
    public boolean isGone(TrashItem it) {
        return dir.isDirectory() && !fileOf(it).exists();
    }

    /** Drops the rows of these items whose file is gone; one whose file is there after all is left alone. How many went. */
    public int clearGone(List<TrashItem> items) {
        synchronized (LOCK) {
            List<TrashItem> all = load();
            int n = 0;
            for (TrashItem it : items) if (it != null && it.getTrashFileName() != null && isGone(it) && all.remove(it)) n++;
            return n == 0 || save(all) ? n : 0;
        }
    }

    /**
     * The sink for a plain folder: the file goes under its old name in {@code to} ("name (1).ext" when taken), moved, else copied
     * (a copy whose Trash original will not go still counts: the person has the file). {@code done} hears each restored file.
     */
    public static Sink intoFolder(File to, java.util.function.Consumer<File> done) {
        return intoFolder(to, done, null);
    }

    /** As above; {@code elsewhere} (may be null) hears of a taken name ({@link Restored#elsewhere}). */
    public static Sink intoFolder(File to, java.util.function.Consumer<File> done, List<String[]> elsewhere) {
        return (it, inTrash) -> {
            if (!to.isDirectory()) to.mkdirs();
            File out = new File(to, uniqueIn(to, it.getOriginalDisplayName(), 0));
            if (!inTrash.renameTo(out)) {
                long filmed = inTrash.lastModified();
                copy(new FileInputStream(inTrash), out, inTrash.length(), null);
                out.setLastModified(filmed);
                inTrash.delete();
            }
            tell(elsewhere, path(new File(to, it.getOriginalDisplayName())), path(out));
            if (done != null) done.accept(out);
            return true;
        };
    }

    /** The sink for Undo: back in the folder the item came from, or {@code fallback} when that is not a plain folder. */
    public static Sink whereItWas(File fallback) {
        return whereItWas(fallback, null);
    }

    /** As above; {@code elsewhere} (may be null) hears of a taken name and of the other folder ({@link Restored#elsewhere}). */
    public static Sink whereItWas(File fallback, List<String[]> elsewhere) {
        return (it, inTrash) -> {
            File was = plainFile(it.getOriginalUriString());
            File dir = was == null ? null : was.getParentFile();
            if (dir != null && !dir.isDirectory()) dir.mkdirs();
            File to = dir != null && dir.isDirectory() ? dir : fallback;
            return intoFolder(to, out -> tell(elsewhere, path(new File(dir == null ? to : dir, it.getOriginalDisplayName())), path(out))).take(it, inTrash);
        };
    }

    private static String path(File f) {
        return f.getPath().replace(File.separatorChar, '/');
    }

    private static void tell(List<String[]> elsewhere, String from, String to) {
        if (elsewhere != null && !from.equals(to)) elsewhere.add(new String[]{from, to});
    }

    /** Where in a picked folder something from another one is said to come from. */
    private static final String ANOTHER = "another folder/";

    /**
     * The sink for a folder the person picked: back in the folder in it where it was ({@code was}: its path there, null when it came
     * from elsewhere), or at its top. It is written beside its name first, so a phone that fills up, or an app that is stopped, leaves
     * no half film that looks like the recording (12-25). A folder that cannot rename gets it written straight under its name.
     */
    public static Sink intoPicked(JoyFs fs, Function<TrashItem, String> was, List<String[]> elsewhere) {
        return (it, inTrash) -> {
            String own = it.getOriginalDisplayName(), rel = was.apply(it), dir = rel == null ? "" : Placement.parentOf(rel);
            try {
                fs.mkdirs(dir);
            } catch (IOException | RuntimeException e) {
                dir = "";
            }
            Set<String> there = new HashSet<>();                        // a.mp4 is A.mp4 on a phone or a card
            for (JoyFs.Entry e : fs.list(dir)) there.add(e.name.toLowerCase(Locale.ROOT));
            String name = unique(n -> there.contains(n.toLowerCase(Locale.ROOT)), own, 0);
            String out = Placement.join(dir, name), part = out + ".joytmp";
            write(fs, inTrash, part);
            boolean named = false;
            try {
                named = fs.rename(part, name);
            } catch (IOException | RuntimeException noRename) {
                // told by named
            } finally {
                if (!named) drop(fs, part);
            }
            if (!named) {
                if (fs.stat(out) != null) throw new IOException("The name was taken meanwhile: " + out);
                write(fs, inTrash, out);
            }
            inTrash.delete();
            tell(elsewhere, rel == null ? ANOTHER + own : Placement.join(Placement.parentOf(rel), own), out);
            return true;
        };
    }

    /** The whole of {@code from} at {@code rel}, or nothing of it there and the reason thrown. */
    private static void write(JoyFs fs, File from, String rel) throws IOException {
        OutputStream made = fs.create(rel);                             // when this fails, what lies there is not ours to delete
        boolean whole = false;
        try {
            try (OutputStream out = made; InputStream in = new FileInputStream(from)) {
                byte[] buf = new byte[256 * 1024];
                for (int len; (len = in.read(buf)) > 0; ) out.write(buf, 0, len);
            }
            JoyFs.Entry e = fs.stat(rel);
            // Not every folder says how big a file is, or says it at once: then it is read back. The Trash copy goes after this.
            whole = e != null && (e.size == from.length() || bytesOf(fs, rel) == from.length());
            if (!whole) throw new IOException("Not all of it was written: " + rel);
        } finally {
            if (!whole) drop(fs, rel);
        }
    }

    private static long bytesOf(JoyFs fs, String rel) throws IOException {
        long n = 0;
        try (InputStream in = fs.open(rel)) {
            byte[] buf = new byte[256 * 1024];
            for (int len; (len = in.read(buf)) > 0; ) n += len;
        }
        return n;
    }

    private static void drop(JoyFs fs, String rel) {
        try {
            fs.delete(rel);
        } catch (IOException | RuntimeException ignored) {
            // the first failure is the one to report
        }
    }

    /** The file a plain path or file:// link names; null for any other link. */
    private static File plainFile(String link) {
        if (link == null) return null;
        if (link.startsWith("/")) return new File(link);
        if (!link.startsWith("file:")) return null;
        try {
            return new File(java.net.URI.create(link).getPath());
        } catch (IllegalArgumentException plain) {              // spaces written as they are
            return link.startsWith("file:///") ? new File(link.substring("file://".length())) : null;
        }
    }

    /**
     * The auto-empty rule. {@code minutes}: {@link #AT_ONCE} empties the list now; {@code never} keeps everything; otherwise an item
     * goes once it is strictly older than that. Returns how many went (0 when any of them could not).
     */
    public int expire(long now, int minutes, int never) {
        synchronized (LOCK) {
            if (minutes == never || (minutes < 0 && minutes != AT_ONCE)) return 0;
            List<TrashItem> all = load(), old = new ArrayList<>();
            long keep = minutes * 60_000L;
            for (TrashItem it : all) if (minutes == AT_ONCE || now - it.getDateTrashed() > keep) old.add(it);
            if (old.isEmpty()) return 0;
            return delete(old) ? old.size() : 0;
        }
    }
}
