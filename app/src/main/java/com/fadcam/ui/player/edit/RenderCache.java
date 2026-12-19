package com.fadcam.ui.player.edit;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Where the player toolkit's heavy edits are baked (PTK-r, owner 12-18): ONE render per source, replaced by the next
 * tweak, never piling up; the whole cache kept under a budget ({@link #budget}: 2 GB, or 5% of the free space when
 * that is less), the least recently watched render going first. "Clear edit cache" empties it; nothing in it is the
 * person's work (the recipe and the original are), so any render can be made again.
 *
 * <p>Pure {@code java.io}; one index file beside the renders. Not thread-safe: the runner's one worker uses it.</p>
 */
public final class RenderCache {

    private static final String INDEX = "index.tsv";
    private static final long MAX_BUDGET = 2L << 30;

    private static final class Slot {
        final String fingerprint, file;
        long used;

        Slot(String fingerprint, String file, long used) {
            this.fingerprint = fingerprint;
            this.file = file;
            this.used = used;
        }
    }

    private final File dir;
    private final Map<String, Slot> slots = new LinkedHashMap<>();

    public RenderCache(File dir) {
        this.dir = dir;
        load();
    }

    /** The cache's size limit for this much free space. */
    public static long budget(long freeBytes) {
        if (freeBytes <= 0) return 0;
        return Math.min(MAX_BUDGET, freeBytes / 20);
    }

    /** The render of exactly this recipe, or null. Counts as watched now. */
    public File get(String key, String fingerprint, long now) {
        Slot s = slots.get(key);
        if (s == null || !s.fingerprint.equals(fingerprint)) return null;
        File f = new File(dir, s.file);
        if (!f.isFile()) { slots.remove(key); save(); return null; }
        s.used = now;
        save();
        return f;
    }

    /** The fingerprint this source's render was made from, or null when it has none. */
    public String fingerprintOf(String key) {
        Slot s = slots.get(key);
        return s == null || !new File(dir, s.file).isFile() ? null : s.fingerprint;
    }

    /** The render this source has now (any recipe), or null. */
    public File fileOf(String key) {
        Slot s = slots.get(key);
        File f = s == null ? null : new File(dir, s.file);
        return f != null && f.isFile() ? f : null;
    }

    /**
     * Takes {@code made} into the cache as this source's render (moved, not copied), drops the render it had, and
     * makes room under {@code budget} by dropping the least recently watched others. The new one always stays.
     */
    public File put(String key, String fingerprint, File made, long now, long budget) throws IOException {
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("no room for the edit cache");
        String ext = made.getName().contains(".") ? made.getName().substring(made.getName().lastIndexOf('.')) : "";
        String name = "r" + Long.toHexString(now) + "-" + Integer.toHexString(key.hashCode() & 0x7fffffff)
                + Integer.toHexString(fingerprint.hashCode() & 0xfff) + ext;
        File to = new File(dir, name);
        if (!made.renameTo(to)) {
            copy(made, to);
            if (!made.delete()) made.deleteOnExit();
        }
        Slot old = slots.remove(key);
        if (old != null && !old.file.equals(name)) new File(dir, old.file).delete();
        slots.put(key, new Slot(fingerprint, name, now));
        evict(budget, key);
        save();
        return to;
    }

    /** Drops the least recently watched renders until the cache fits {@code budget}; {@code keep} always stays. */
    public void evict(long budget, String keep) {
        while (bytes() > budget) {
            String oldest = null;
            long t = Long.MAX_VALUE;
            for (Map.Entry<String, Slot> e : slots.entrySet())
                if (!e.getKey().equals(keep) && e.getValue().used < t) { t = e.getValue().used; oldest = e.getKey(); }
            if (oldest == null) break;
            new File(dir, slots.remove(oldest).file).delete();
        }
        save();
    }

    /** This source's render goes (its recipe was reverted or the file is gone). */
    public void forget(String key) {
        Slot s = slots.remove(key);
        if (s != null) new File(dir, s.file).delete();
        save();
    }

    /** A Library rename: the render follows its file. */
    public void renamed(String from, String to) {
        Slot s = slots.remove(from);
        if (s != null) { slots.put(to, s); save(); }
    }

    /** "Clear edit cache": every render, and anything stray in the folder. */
    public void clear() {
        slots.clear();
        File[] all = dir.listFiles();
        if (all != null) for (File f : all) if (!f.getName().equals(INDEX)) f.delete();
        save();
    }

    /** Bytes of renders the cache holds. */
    public long bytes() {
        long n = 0;
        for (Slot s : slots.values()) n += new File(dir, s.file).length();
        return n;
    }

    public int count() { return slots.size(); }

    // ── the index ───────────────────────────────────────────────────────────

    private void load() {
        File f = new File(dir, INDEX);
        if (!f.isFile()) { sweep(); return; }
        try (InputStream in = new FileInputStream(f)) {
            String text = new String(readAll(in), StandardCharsets.UTF_8);
            for (String line : text.split("\n")) {
                String[] p = line.split("\t");
                if (p.length < 4) continue;
                try {
                    if (new File(dir, p[2]).isFile()) slots.put(un(p[0]), new Slot(un(p[1]), p[2], Long.parseLong(p[3])));
                } catch (NumberFormatException ignored) { }
            }
        } catch (IOException ignored) { }
        sweep();
    }

    /** Files the index does not know (a crash mid-render) are dropped, so nothing piles up unseen. */
    private void sweep() {
        File[] all = dir.listFiles();
        if (all == null) return;
        List<String> known = new ArrayList<>();
        for (Slot s : slots.values()) known.add(s.file);
        for (File f : all) if (!f.getName().equals(INDEX) && !known.contains(f.getName())) f.delete();
    }

    private void save() {
        if (!dir.isDirectory() && !dir.mkdirs()) return;
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, Slot> e : slots.entrySet())
            b.append(esc(e.getKey())).append('\t').append(esc(e.getValue().fingerprint)).append('\t')
                    .append(e.getValue().file).append('\t').append(e.getValue().used).append('\n');
        File tmp = new File(dir, INDEX + ".tmp");
        try (OutputStream o = new FileOutputStream(tmp)) {
            o.write(b.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) { return; }
        File to = new File(dir, INDEX);
        if (!tmp.renameTo(to)) { to.delete(); tmp.renameTo(to); }
    }

    private static String esc(String s) { return s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n"); }

    private static String un(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                b.append(n == 't' ? '\t' : n == 'n' ? '\n' : n);
            } else b.append(c);
        }
        return b.toString();
    }

    private static void copy(File from, File to) throws IOException {
        try (InputStream in = new FileInputStream(from); OutputStream o = new FileOutputStream(to)) {
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        return b.toByteArray();
    }
}
