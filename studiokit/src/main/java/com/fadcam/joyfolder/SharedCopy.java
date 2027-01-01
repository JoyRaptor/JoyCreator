package com.fadcam.joyfolder;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * BAK-2 (12-23): two devices, one synced folder. A piece of work is edited in the app's own copy and written to the folder
 * after each save. The folder's copy used to be written over without a look, so whichever phone saved last silently threw
 * away what the other had done; and a phone never noticed that the folder held something newer than its own copy.
 *
 * <p>Each phone keeps a private note ({@link Seen}) of the folder copy it last wrote or read. When the folder holds anything
 * else, somebody else changed it, and {@link #turn} says what to do. Two edits of one piece of work are never merged and
 * never dropped: both are kept, side by side. Pure Java.</p>
 */
public final class SharedCopy {

    private SharedCopy() {}

    /** What this device last knew of one piece of work's copy in the folder. Kept on the device, never in the folder. */
    public static final class Seen {
        public final String place;
        public final long size, modified;
        /** What the work said (its content, not where its files are). */
        public final String hash;
        /** How many times each device had written it. Empty for work whose file cannot carry it (drawings). */
        public final Map<String, Integer> saves;
        /** Contents this device knew before that one, latest first: finding one of these again is finding the past. */
        public final List<String> past;

        /** Which folder this is about ({@link FolderNames}); null in a note from before folders had names. */
        final String in;
        /** What was last seen in the folders used before this one, the latest first; none of these has any of its own. */
        final List<Seen> elsewhere;

        public Seen(String place, long size, long modified, String hash, Map<String, Integer> saves, List<String> past) {
            this(place, size, modified, hash, saves, past, null, null);
        }

        private Seen(String place, long size, long modified, String hash, Map<String, Integer> saves, List<String> past, String in, List<Seen> elsewhere) {
            this.place = place;
            this.size = size;
            this.modified = modified;
            this.hash = hash;
            this.saves = saves == null ? Collections.emptyMap() : saves;
            this.past = past == null ? Collections.emptyList() : past;
            this.in = in;
            this.elsewhere = elsewhere == null ? Collections.emptyList() : elsewhere;
        }

        /**
         * This note as it holds in the folder {@code jf} (FOLD-whichfolder). About that folder: as it is. About another: what it
         * says is past, and what was last seen in this one, if anything was, is the note; never {@link #isAt} the file there, so
         * that it is read. Without that there is no {@link #place} and no {@link #hash}.
         */
        public Seen here(JoyFolder jf) {
            if (jf == null) return this;
            String about = in == null ? jf.nameless : in;
            if (isAbout(jf)) return in != null ? this : new Seen(place, size, modified, hash, saves, past, about, elsewhere);
            List<Seen> others = new ArrayList<>();
            others.add(new Seen(place, size, modified, hash, saves, null, about == null ? "" : about, null));
            List<String> known = new ArrayList<>();
            known.add(hash);
            for (String h : past) if (!known.contains(h)) known.add(h);
            Seen was = null;
            for (Seen s : elsewhere) {
                if (!known.contains(s.hash)) known.add(s.hash);
                if (was == null && !jf.name.isEmpty() && jf.name.equals(s.in)) was = s;
                else if (others.size() < FOLDERS) others.add(s);
            }
            return was != null ? new Seen(was.place, -1, was.modified, was.hash, was.saves, known, jf.name, others)
                    : new Seen(null, -1, -1, null, allSaves(others), known, jf.name, others);
        }

        /** Is this note about the folder {@code jf}, for sure? */
        public boolean isAbout(JoyFolder jf) {
            return !jf.name.isEmpty() && jf.name.equals(in == null ? jf.nameless : in);
        }

        /** Everything this device had of anybody's saves, in any folder. */
        private static Map<String, Integer> allSaves(List<Seen> of) {
            Map<String, Integer> all = new LinkedHashMap<>();
            for (Seen s : of) for (Map.Entry<String, Integer> e : s.saves.entrySet()) all.merge(e.getKey(), e.getValue(), Math::max);
            return all;
        }

        public boolean isAt(String path, long size, long modified) {
            return path.equals(place) && size == this.size && modified == this.modified;
        }

        /** {@link #next} for the folder {@code jf}; {@code was} is the note as it holds there ({@link #here}), or null. */
        public static Seen next(JoyFolder jf, Seen was, String place, long size, long modified, String hash, Map<String, Integer> saves) {
            Seen n = next(was, place, size, modified, hash, saves);
            return new Seen(n.place, n.size, n.modified, n.hash, n.saves, n.past, jf.name, n.elsewhere);
        }

        /** The note after the folder's copy became {@code hash}; what it was goes into the past. */
        public static Seen next(Seen was, String place, long size, long modified, String hash, Map<String, Integer> saves) {
            List<String> past = new ArrayList<>();
            if (was != null) {
                if (was.hash != null && !was.hash.equals(hash)) past.add(was.hash);
                for (String h : was.past) if (!h.equals(hash) && !past.contains(h) && past.size() < PAST) past.add(h);
            }
            return new Seen(place, size, modified, hash, saves, past, was == null ? null : was.in, was == null ? null : was.elsewhere);
        }

        public String toJson() {
            JsonObject o = json();
            if (!elsewhere.isEmpty()) {
                JsonArray a = new JsonArray();
                for (Seen s : elsewhere) a.add(s.json());
                o.add("elsewhere", a);
            }
            return o.toString();
        }

        private JsonObject json() {
            JsonObject o = new JsonObject();
            if (in != null) o.addProperty("in", in);
            o.addProperty("place", place);
            o.addProperty("size", size);
            o.addProperty("modified", modified);
            o.addProperty("hash", hash);
            if (!saves.isEmpty()) o.add("saves", countsJson(saves));
            if (!past.isEmpty()) {
                JsonArray a = new JsonArray();
                for (String h : past) a.add(h);
                o.add("past", a);
            }
            return o;
        }

        public static Seen fromJson(String s) {
            if (s == null || s.isEmpty()) return null;
            try {
                JsonObject o = JsonParser.parseString(s).getAsJsonObject();
                List<Seen> others = new ArrayList<>();
                if (o.has("elsewhere")) for (JsonElement e : o.getAsJsonArray("elsewhere")) others.add(of(e.getAsJsonObject(), null));
                return of(o, others);
            } catch (RuntimeException e) {
                return null;
            }
        }

        private static Seen of(JsonObject o, List<Seen> others) {
            List<String> past = new ArrayList<>();
            if (o.has("past")) for (JsonElement e : o.getAsJsonArray("past")) past.add(e.getAsString());
            return new Seen(o.get("place").getAsString(), o.get("size").getAsLong(), o.get("modified").getAsLong(),
                    o.get("hash").getAsString(), countsOf(o.get("saves")), past, o.has("in") ? o.get("in").getAsString() : null, others);
        }
    }

    private static final int PAST = 64;
    /** So many folders used before are remembered; one that falls out is as if it had never been used. */
    static final int FOLDERS = 8;

    public enum Turn {
        /** The folder already says the same. */
        SAME,
        /** Ours is the newer one: write it. */
        WRITE,
        /** Only the folder's changed: it replaces ours (kept as an earlier version). */
        TAKE,
        /** Both changed: theirs becomes work of its own beside ours, then ours is written. */
        BOTH
    }

    /**
     * @param seen       this device's note, or null (a first run after the update, or work it never wrote to this folder)
     * @param ours       what the app's copy says now
     * @param theirs     what the folder's copy says now; null when there is none
     * @param theirSaves the counts inside the folder's copy
     * @param newer      above 0 when the folder's copy says it was edited later than ours, below 0 earlier, 0 can't tell
     */
    public static Turn turn(Seen seen, String ours, String theirs, Map<String, Integer> theirSaves, int newer) {
        if (theirs == null) return Turn.WRITE;
        if (theirs.equals(ours)) return Turn.SAME;
        if (seen == null) return theirSaves.isEmpty() && newer <= 0 ? Turn.WRITE : Turn.BOTH;
        if (theirs.equals(seen.hash)) return Turn.WRITE;
        if (seen.past.contains(theirs)) return Turn.WRITE;   // an older one came back: a slow sync, a folder used before
        boolean changed = !ours.equals(seen.hash);
        if (theirSaves.isEmpty()) return changed || newer < 0 ? Turn.BOTH : Turn.TAKE;
        boolean theyHaveOurs = covers(theirSaves, seen.saves), weHaveTheirs = covers(seen.saves, theirSaves);
        if (weHaveTheirs && !theyHaveOurs) return Turn.WRITE;
        if (!theyHaveOurs) return Turn.BOTH;
        return changed ? Turn.BOTH : Turn.TAKE;
    }

    private static boolean covers(Map<String, Integer> a, Map<String, Integer> b) {
        for (Map.Entry<String, Integer> e : b.entrySet()) {
            Integer n = a.get(e.getKey());
            if (n == null || n < e.getValue()) return false;
        }
        return true;
    }

    /** The counts to write with ours: everything either side had, and one more for this device. */
    public static Map<String, Integer> counted(Seen seen, Map<String, Integer> theirs, String me) {
        Map<String, Integer> out = new LinkedHashMap<>(theirs);
        if (seen != null) {
            for (Map.Entry<String, Integer> e : seen.saves.entrySet()) out.merge(e.getKey(), e.getValue(), Math::max);
            for (Map.Entry<String, Integer> e : Seen.allSaves(seen.elsewhere).entrySet()) out.merge(e.getKey(), e.getValue(), Math::max);
        }
        out.merge(me, 1, Integer::sum);
        return out;
    }

    public static JsonObject countsJson(Map<String, Integer> saves) {
        JsonObject o = new JsonObject();
        for (Map.Entry<String, Integer> e : saves.entrySet()) o.addProperty(e.getKey(), e.getValue());
        return o;
    }

    public static Map<String, Integer> countsOf(JsonElement el) {
        Map<String, Integer> out = new LinkedHashMap<>();
        if (el == null || !el.isJsonObject()) return out;
        for (Map.Entry<String, JsonElement> e : el.getAsJsonObject().entrySet()) {
            try {
                out.put(e.getKey(), e.getValue().getAsInt());
            } catch (RuntimeException notACount) {
                // edited by hand: as if it were not there
            }
        }
        return out;
    }

    /** What a file says, all of it; {@code to} (may be null) gets a copy on the way. Neither stream is closed. */
    public static String hashOf(InputStream in, OutputStream to) throws IOException {
        MessageDigest md;
        try {
            md = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
        byte[] buf = new byte[256 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) {
            md.update(buf, 0, n);
            if (to != null) to.write(buf, 0, n);
        }
        StringBuilder sb = new StringBuilder();
        byte[] d = md.digest();
        for (int i = 0; i < 12; i++) sb.append(String.format(java.util.Locale.ROOT, "%02x", d[i] & 0xff));
        return sb.toString();
    }

    // ── Names ────────────────────────────────────────────────────────────

    /** "Promo.joyproject" → "Promo (other device 2026-12-23 14.05).joyproject". */
    public static String besideName(String fileName, long at, TimeZone zone) {
        return FileKind.baseOf(fileName) + " (other device " + ReadableNames.stamp(at, zone) + ")" + FileKind.endingOf(fileName);
    }

    /**
     * What sync apps call the losing side of a clash: Syncthing "Promo.sync-conflict-20261223-140501-ABCDEFG.joyproject",
     * Dropbox and Nextcloud "Promo (Ann's conflicted copy 2026-12-23).joyproject", FolderSync and others "Promo_conflict-…".
     */
    private static final Pattern CLASH = Pattern.compile(
            "\\.sync-conflict-[0-9A-Za-z-]+| ?\\([^()]*conflicted copy[^()]*\\)| ?\\([^()]*sync conflict[^()]*\\)"
                    + "|[ _-]conflict[ _-]?[0-9][0-9A-Za-z_.-]*", Pattern.CASE_INSENSITIVE);

    /** The name the file had before a sync app marked it as the losing side of a clash; null when it is not one. */
    public static String clashOf(String fileName) {
        String base = FileKind.baseOf(fileName);
        Matcher m = CLASH.matcher(base);
        if (!m.find()) return null;
        String was = (base.substring(0, m.start()) + base.substring(m.end())).trim();
        return was.isEmpty() ? null : was + FileKind.endingOf(fileName);
    }

    /**
     * The id of the work that a clashing copy of {@code id} becomes. Made from what it says, so that the same copy set aside
     * by two devices, or twice by one, is one piece of work and never two.
     */
    public static String idBeside(String id, String says) {
        return UUID.nameUUIDFromBytes((id + "|" + says).getBytes(StandardCharsets.UTF_8)).toString();
    }

    /**
     * Write the folder's copy at {@code rel} beside itself as work of its own, under {@code newId} ({@link #idBeside}). The
     * path it got; {@code rel} is left as it is.
     */
    public static String setAside(JoyFolder jf, String rel, String newId, long at, TimeZone zone) throws IOException {
        String dir = Placement.parentOf(rel), name = Placement.nameOf(rel), was = clashOf(name);
        String to = Placement.join(dir, jf.freeName(dir, besideName(was != null ? was : name, at, zone)));
        try (InputStream in = jf.fs.open(rel)) {
            NewWork.write(jf, to, in, newId);
        }
        JoyFs.Entry e = jf.fs.stat(to);
        if (e == null || e.size == 0 && jf.fs.stat(rel).size > 0) throw new IOException("Could not keep " + rel);
        jf.index.put(to, e.size, e.modified, null, "mirror");
        return to;
    }
}
