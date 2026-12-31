package cc.joycreator.foldergone;

import com.fadcam.joyfolder.FolderIndex;
import com.fadcam.joyfolder.StorageIds;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * What the sync tool wrote down of what it removed and renamed in this very folder (tasks/specs/FOLDER_DELETE.md, "The sync tool's
 * record"). It writes the file whole and puts it in place by a rename; this app only ever reads it. One that can't be read, is of
 * another version or about another folder is no record at all: then everything is as it was before there were any.
 */
final class SyncRecord {

    /** One thing the sync did to the file at {@link #path}. */
    static final class Line {
        final String path;
        /** The name it has since; null: it was removed. */
        final String to;
        final long at, size, modified;

        Line(String path, String to, long at, long size, long modified) {
            this.path = path;
            this.to = to;
            this.at = at;
            this.size = size;
            this.modified = modified;
        }
    }

    /** What became of a file that is not in its place. */
    static final class Fate {
        /** The line that says it was removed; null: it was renamed. */
        final Line removed;
        /** The file it is now, as it lies in the folder; null when it was removed, or nothing lies under its new name. */
        final String now;

        Fate(Line removed, String now) {
            this.removed = removed;
            this.now = now;
        }
    }

    interface Opens {
        InputStream open(File f) throws IOException;
    }

    /** For the tests: a file that changes while it is read. */
    static Opens opens = FileInputStream::new;

    /** All that the sync did until then is in it. */
    final long completeTo;
    private final Map<String, List<Line>> lines = new HashMap<>();

    private SyncRecord(long completeTo) {
        this.completeTo = completeTo;
    }

    private static String low(String path) {
        return path.toLowerCase(Locale.ROOT);
    }

    /** The files of a listing by their names without regard to capitals. */
    static Map<String, String> byName(Collection<FolderIndex.Item> items) {
        Map<String, String> out = new HashMap<>();
        for (FolderIndex.Item i : items) out.put(low(i.path), i.path);
        return out;
    }

    /** The record in {@code dir} about the folder that lies at {@code disk}; null when there is none to go by. */
    static SyncRecord read(File dir, String disk) {
        String[] names = dir == null || disk == null ? null : dir.list();
        if (names == null) return null;
        SyncRecord best = null;
        for (String n : names) {
            if (!n.startsWith("synced-") || !n.endsWith(".json")) continue;
            try {
                SyncRecord r = parse(text(new File(dir, n)), disk);
                if (r != null && (best == null || r.completeTo > best.completeTo)) best = r;
            } catch (IOException | RuntimeException unread) {
                // no record
            }
        }
        return best;
    }

    /** In one go, from one opening: when it is replaced meanwhile, this is still the whole of the old one. */
    private static String text(File f) throws IOException {
        try (InputStream in = opens.open(f)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[1 << 16];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static SyncRecord parse(String text, String disk) {
        JsonObject o = JsonParser.parseString(text).getAsJsonObject();
        if (o.get("v").getAsInt() != 1 || !StorageIds.sameFolder(o.get("root").getAsString(), disk)) return null;
        SyncRecord r = new SyncRecord(o.get("complete_to").getAsLong());
        for (JsonElement e : o.getAsJsonArray("removed")) {
            JsonObject l = e.getAsJsonObject();
            r.add(new Line(l.get("path").getAsString(), null, l.get("at").getAsLong(), l.get("size").getAsLong(), l.get("mtime").getAsLong()));
        }
        for (JsonElement e : o.getAsJsonArray("renamed")) {
            JsonObject l = e.getAsJsonObject();
            r.add(new Line(l.get("was").getAsString(), l.get("path").getAsString(), l.get("at").getAsLong(), -1, -1));
        }
        return r;
    }

    private void add(Line l) {
        lines.computeIfAbsent(low(l.path), k -> new ArrayList<>()).add(l);
    }

    private List<Line> of(String name) {
        return lines.getOrDefault(name, Collections.emptyList());
    }

    /** The names (without regard to capitals) that have a line. */
    Set<String> names() {
        return Collections.unmodifiableSet(lines.keySet());
    }

    /**
     * What the sync did to the file that was at {@code place}; null when nothing is written of it, or a file lies there again.
     *
     * @param since what was done before this is about an earlier file; -1 when not known
     * @param there the files in the folder now ({@link #byName})
     * @param old   the lines up to these times are over: a file was seen under that name after them
     */
    Fate fate(String place, long since, Map<String, String> there, Map<String, Long> old) {
        String at = place;
        long from = since;
        boolean renamed = false;
        Set<Line> used = new HashSet<>();
        while (true) {
            String name = low(at), lies = there.get(name);
            if (lies != null) return renamed || onlyCapitals(name, lies) ? new Fate(null, lies) : null;
            Line next = null;
            for (Line l : of(name)) {
                if (used.contains(l) || l.at <= old.getOrDefault(name, Long.MIN_VALUE) || from > 0 && l.at < from) continue;
                // Known since when: the first thing that befell it. Not known: the last.
                if (next == null || (from > 0 ? l.at < next.at : l.at > next.at) || l.at == next.at && l.to != null) next = l;
            }
            if (next == null) return renamed ? new Fate(null, null) : null;
            if (next.to == null) return new Fate(next, null);
            used.add(next);
            at = next.to;
            from = next.at;
            renamed = true;
        }
    }

    /** Is what lies there the same file, renamed in its capitals only? */
    private boolean onlyCapitals(String name, String lies) {
        for (Line l : of(name)) if (lies.equals(l.to) && !lies.equals(l.path)) return true;
        return false;
    }

    /** The time of the last line for {@code name}, from before {@code before}, that a file lying there now makes old; -1: none. */
    long overtakenAt(String name, long before) {
        long last = -1;
        for (Line l : of(name)) if (l.at < before && !(l.to != null && low(l.to).equals(name))) last = Math.max(last, l.at);
        return last;
    }
}
