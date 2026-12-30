package com.fadcam.joyfolder;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Moves the recordings kept only inside the app ({@link InsideTakes}) into the person's Joy Creator folder, where an uninstall
 * does not reach them (FR2-d, {@code tasks/specs/FR2D_recordings_move_plan.md}). Plain Java, tested off the phone.
 *
 * <p>The rule: at every moment the original is whole, or the checked copy is, or both, and whatever names the take names one of
 * them. A take is copied, read back, named, and put to use; its original goes to the app's Trash a day or more later, on another
 * start. Everything can be stopped or die at any point and is picked up from the log. {@link LegacyFolderMove} does the same for
 * plain folders; here the folder is reached through {@link JoyFs}, and there is a way back.</p>
 */
public final class RecordingsMove {

    /** How long an original waits after its copy came into use. Never shortened, however full the phone is. */
    public static final long WAIT_MS = 24L * 60 * 60 * 1000;
    /** Room that is always left free. */
    public static final long SPARE = 500L * 1000 * 1000;
    /** A film that changed this recently may still be being written. */
    public static final long SETTLED_MS = 10L * 60 * 1000;

    /** What the app does around a move: the parts that need Android. */
    public interface Phone {
        /** Bytes free where the folder is. */
        long free();

        /** The person stopped it, a recording or an export began, or a project is open. Asked before every take and while copying. */
        boolean stop();

        /**
         * Everything that names this take names the copy at {@code rel} from now on. {@code before} is where the copy was when it
         * has moved since, else null. Doing it twice changes nothing. Throws when any one thing could not be told.
         */
        void point(File original, String rel, String before) throws IOException;

        /**
         * The other way round: everything names the original again, but for the projects in {@code leave}: they played the
         * folder's own film before the take came to be the same one, and go on playing it.
         */
        void pointBack(File original, String rel, Set<String> leave) throws IOException;

        /** The projects that play the film at {@code rel} in the folder now. Throws when it cannot tell. */
        List<String> usersOf(String rel) throws IOException;

        /** Whether anything saved still names the original. Throws when it cannot tell. */
        boolean named(File original) throws IOException;

        /** The original goes to the app's Trash. False when it stays where it is. */
        boolean toTrash(File original);

        /** The original comes back from the app's Trash to where it was. False when it is not there any more. */
        boolean fromTrash(File original);

        /** The copy gets the film's own date, if Android lets us. */
        void keepDate(String rel, long modified);

        void progress(int done, int of, String name, long bytes, long ofBytes);
    }

    /** One take in the log. */
    public static final class Line {
        /** copying, copied, trashed, kept (stays inside the app, see the note), undoing, back. */
        public String state;
        public final String from;
        public String rel = "";
        public String sha = "";
        public long size, modified, at;
        /** The copy was made by the move; false when the folder had the same film already. */
        public boolean ours = true;
        public String note = "";
        /**
         * Only where the folder had the film already: the projects that played it there before this take was pointed at it, one
         * to a line. Putting back leaves them on the folder's film.
         */
        public String others = "";

        Line(String from) {
            this.from = from;
        }

        String format() {
            return String.join("\t", state, esc(from), esc(rel), sha, "" + size, "" + modified, "" + at, ours ? "1" : "0", esc(note), esc(others));
        }

        static Line parse(String s) {
            String[] p = s.split("\t", -1);
            if (s.startsWith("#") || p.length < 9) return null;
            try {
                Line l = new Line(unesc(p[1]));
                l.state = p[0];
                l.rel = unesc(p[2]);
                l.sha = p[3];
                l.size = Long.parseLong(p[4]);
                l.modified = Long.parseLong(p[5]);
                l.at = Long.parseLong(p[6]);
                l.ours = p[7].equals("1");
                l.note = unesc(p[8]);
                if (p.length > 9) l.others = unesc(p[9]);
                return l;
            } catch (NumberFormatException e) {
                return null;
            }
        }

        private static String esc(String s) {
            return s.replace("%", "%25").replace("\t", "%09").replace("\n", "%0A").replace("\r", "%0D");
        }

        private static String unesc(String s) {
            return s.replace("%0D", "\r").replace("%0A", "\n").replace("%09", "\t").replace("%25", "%");
        }
    }

    /** What there is to do, said before anything starts. */
    public static final class Plan {
        public final List<File> takes = new ArrayList<>();
        /** Bigger than all the room there is: named, and left where they are. */
        public final List<File> tooBig = new ArrayList<>();
        public long bytes, free;
        /** In how many goes it can be done; each waits for the originals of the one before to be gone for good. */
        public int goes;
    }

    public static final class Result {
        /** {@code left}: did not fit this time. {@code busy}: just made. {@code waiting}: originals not gone yet. */
        public int copied, trashed, kept, left, busy, waiting, back;
        public boolean stopped;
    }

    private final JoyFolder jf;
    private final LegacyFolderMove.LogStore store;
    private final Phone phone;
    private final Map<String, Line> lines = new LinkedHashMap<>();
    /** Lines this build does not understand (written by a later one): kept as they are. */
    private final List<String> strange = new ArrayList<>();
    /** The folder is walked once in a start, and only when something has to be looked for. */
    private boolean walked;

    /** Reads the log. Throws when there is one that cannot be read: then nothing may be touched. */
    public RecordingsMove(JoyFolder jf, LegacyFolderMove.LogStore store, Phone phone) throws IOException {
        this.jf = jf;
        this.store = store;
        this.phone = phone;
        for (String s : store.read()) {
            Line l = Line.parse(s);
            if (l != null) lines.put(l.from, l);
            else if (!s.isEmpty() && !s.startsWith("#")) strange.add(s);
        }
    }

    public Collection<Line> lines() {
        return lines.values();
    }

    /** The originals whose checked copy is in use: the Library shows the copy, not these. */
    public Set<String> hidden() {
        Set<String> out = new HashSet<>();
        for (Line l : lines.values()) if (l.state.equals("copied")) out.add(l.from);
        return out;
    }

    /**
     * The copies that are takes now, each with the original it stands for: where it lies in the folder, and where the original
     * lay inside the app. A list of takes shows these whatever they are called; the name is the person's.
     */
    public Map<String, String> copies() {
        Map<String, String> out = new LinkedHashMap<>();
        for (Line l : lines.values()) {
            if (!l.rel.isEmpty() && (l.state.equals("copied") || l.state.equals("trashed"))) out.put(l.rel, l.from);
        }
        return out;
    }

    /** True while there is anything a later start has to finish. */
    public boolean unfinished() {
        for (Line l : lines.values()) {
            if (l.state.equals("copied") || l.state.equals("copying") || l.state.equals("undoing")) return true;
        }
        return false;
    }

    // ── what there is to do ───────────────────────────────────────────────────────────────────────

    /** Touches nothing. */
    public Plan plan(List<File> takes) {
        Plan p = new Plan();
        p.free = phone.free();
        List<Long> left = new ArrayList<>();
        for (File f : oldestFirst(takes)) {
            Line l = lines.get(f.getPath());
            if (l != null && l.state.equals("copied")) continue;
            p.takes.add(f);
            p.bytes += f.length();
            if (f.length() > p.free - SPARE) p.tooBig.add(f);
            else left.add(f.length());
        }
        while (!left.isEmpty()) {
            long room = p.free - SPARE;
            List<Long> next = new ArrayList<>();
            for (long n : left) {
                if (n <= room) room -= n;
                else next.add(n);
            }
            p.goes++;
            left = next;
        }
        return p;
    }

    // ── one start's work ──────────────────────────────────────────────────────────────────────────

    /**
     * Finishes what an earlier start began, lets go of originals whose day has passed, then copies as many takes as fit.
     *
     * @param again the person asked just now: takes that were kept or put back are tried once more
     */
    public Result run(List<File> takes, long now, boolean again) throws IOException {
        Result r = new Result();
        walked = false;
        for (Line l : new ArrayList<>(lines.values())) {
            if (phone.stop()) {
                r.stopped = true;
                return r;
            }
            if (l.state.equals("copying")) {
                clearHalfDone(l);
                if (!new File(l.from).isFile()) {   // the person took it away before it was copied
                    lines.remove(l.from);
                    save();
                }
                continue;
            }
            try {
                if (l.state.equals("undoing")) undo(l, now, r);
                else if (l.state.equals("copied")) settle(l, now, r);
            } catch (IOException notNow) {
                r.waiting++;      // both are still there: another start
            }
        }
        List<File> todo = new ArrayList<>();
        for (File f : oldestFirst(takes)) {
            Line l = lines.get(f.getPath());
            if (l == null || l.state.equals("copying") || (again && !l.state.equals("copied") && !l.state.equals("undoing"))) todo.add(f);
        }
        int n = 0;
        for (File f : todo) {
            if (phone.stop()) {
                r.stopped = true;
                break;
            }
            phone.progress(n++, todo.size(), f.getName(), 0, f.length());
            long age = now - f.lastModified();
            if (age >= 0 && age < SETTLED_MS) r.busy++;
            else if (f.length() > phone.free() - SPARE) r.left++;
            else if (!take(f, now, r, n - 1, todo.size())) {
                r.stopped = true;
                break;
            }
        }
        return r;
    }

    /** A copy that is in use: still there? Its day passed? Then the original can go. */
    private void settle(Line l, long now, Result r) throws IOException {
        File from = new File(l.from);
        if (!from.isFile()) {
            File dir = from.getParentFile();
            if (dir != null && !dir.isDirectory()) {    // not the take alone: the storage it lies on is away (a card, a phone
                r.waiting++;                            // just started). It is still the original behind its copy.
                return;
            }
            // it died after the original went to the Trash, or the person took it away
            set(l, "trashed", "", now);
            r.trashed++;
            return;
        }
        JoyFs.Entry e = jf.fs.stat(l.rel);
        if (e == null) {
            String now2 = find(l, null);
            if (now2 == null) {
                if (from.length() == l.size) {
                    // the folder's film is gone for everybody: whoever played it plays the one inside, the same film
                    phone.pointBack(from, l.rel, new HashSet<>());
                    set(l, "kept", "its copy is no longer in the folder", now);
                    r.kept++;
                } else r.waiting++;
                return;
            }
            phone.point(from, now2, l.rel);   // renamed or moved in the folder: everything follows it there
            l.rel = now2;
            set(l, "copied", "", l.at);
            e = jf.fs.stat(now2);
        }
        long waited = now - l.at;
        if (waited < WAIT_MS || (e != null && e.size < l.size)) {   // too soon, or only partly there (a cloud folder still fetching it)
            r.waiting++;
            return;
        }
        String copy;
        try {
            copy = sha(jf.fs.open(l.rel));
        } catch (IOException notNow) {
            r.waiting++;
            return;
        }
        if (!copy.equals(l.sha)) {
            set(l, "kept", "its copy in the folder was changed", now);
            r.kept++;
        } else if (!l.sha.equals(sha(new FileInputStream(from)))) {
            set(l, "kept", "it was changed inside the app after it was copied", now);
            r.kept++;
        } else if (phone.named(from)) {
            r.waiting++;
        } else {
            keepOlderDate(l, e, l.rel);     // the original is the last to know it
            if (!phone.toTrash(from)) {
                r.waiting++;
                return;
            }
            set(l, "trashed", "", now);
            r.trashed++;
        }
    }

    /** Copy, check, name, put to use. False when it was stopped part way (nothing is left behind). */
    private boolean take(File from, long now, Result r, int done, int of) throws IOException {
        Line had = lines.get(from.getPath());
        Line l = new Line(from.getPath());
        l.size = from.length();
        l.modified = from.lastModified();
        l.at = now;
        try {
            l.sha = sha(new FileInputStream(from));
        } catch (IOException e) {
            keep(l, "it could not be read", r);
            return true;
        }
        boolean export = exported(from);
        String dir = jf.prepareDir(export ? Placement.What.EXPORT : Placement.What.RECORDING, null, null, null);
        boolean began = had != null && had.state.equals("copying");
        String part = partOf(l);
        String rel = find(l, dir);
        if (rel != null) {
            l.ours = began && had.ours;        // begun before: that is our own, named but not yet noted
            if (!l.ours) {
                // The folder's own film: who plays it already is written down before anybody else is sent to it, so that
                // putting back sends only the others home. Asked once: after the first pointing the two cannot be told apart.
                if (began) l.others = had.others;
                else {
                    try {
                        l.others = String.join("\n", phone.usersOf(rel));
                    } catch (IOException | RuntimeException cannotTell) {
                        r.waiting++;      // another start: nothing is written, nothing is pointed
                        return true;
                    }
                    l.state = "copying";
                    l.rel = rel;
                    lines.put(l.from, l);
                    save();
                }
            }
            keepOlderDate(l, jf.fs.stat(rel), rel);
        } else {
            l.state = "copying";
            lines.put(l.from, l);
            save();
            String why = null;
            boolean changed = false;
            try {
                jf.fs.mkdirs(JoyFolder.WRITING);
                if (!copy(from, part, done, of)) {
                    jf.dropWrite(part);
                    lines.remove(l.from);
                    save();
                    return false;
                }
                if (from.length() != l.size || from.lastModified() != l.modified) changed = true;
                else if (!l.sha.equals(sha(jf.fs.open(part)))) why = "the copy did not match";
                else rel = place(part, dir, from.getName(), export ? "export" : "recording");
            } catch (IOException | RuntimeException e) {
                why = "the copy could not be written";
            }
            if (rel == null) {
                clearQuietly(l);
                if (changed || phone.free() < SPARE) {     // still being written, or the phone filled up meanwhile: another time
                    lines.remove(l.from);
                    save();
                    if (changed) r.busy++;
                    else r.left++;
                } else keep(l, why, r);
                return true;
            }
            keepDate(l, rel);
        }
        l.rel = rel;
        try {
            phone.point(from, rel, null);
        } catch (IOException | RuntimeException e) {
            try {
                phone.pointBack(from, rel, leave(l));
                if (l.ours) jf.trash(rel, now);
            } catch (IOException | RuntimeException both) {
                // some still name the copy: it stays, so all of them play
            }
            keep(l, "something that uses it could not be told", r);
            return true;
        }
        lines.put(l.from, l);
        set(l, "copied", "", now);
        jf.saveIndex();
        r.copied++;
        return true;
    }

    /** Under its own name, as the person called it; under a tidied one only where the folder will not have that name. */
    private String place(String part, String dir, String name, String origin) throws IOException {
        try {
            return jf.finishWriteNamed(part, dir, name, origin);
        } catch (IOException | RuntimeException itsOwn) {
            if (jf.fs.stat(part) == null) throw itsOwn;      // it is not where it was: nothing to try again with
            return jf.finishWrite(part, dir, name, origin);
        }
    }

    /** A film the folder had already may have been put there long after it was made; the Library would show it on that day. */
    private void keepOlderDate(Line l, JoyFs.Entry e, String rel) {
        if (l.modified > 0 && e != null && e.modified > l.modified) keepDate(l, rel);
    }

    /**
     * The copy is dated as the take was. Where the phone will not have a file's date set (a folder on shared storage, most
     * phones since Android 11), the folder's index keeps the day instead: that is what the Library and the list of takes show.
     */
    private void keepDate(Line l, String rel) {
        if (l.modified <= 0) return;
        phone.keepDate(rel, l.modified);
        try {
            JoyFs.Entry e = jf.fs.stat(rel);
            if (e == null || jf.index.get(rel) == null) return;
            jf.index.made(rel, e.modified == l.modified ? 0 : l.modified);
        } catch (IOException | RuntimeException notNow) {
            // the take is safe in the folder; its day is asked for again when the original goes
        }
    }

    // ── the way back ──────────────────────────────────────────────────────────────────────────────

    /** Every take goes back to being the one inside the app; the copies go to the folder's Trash. */
    public Result putBack(long now) throws IOException {
        Result r = new Result();
        for (Line l : new ArrayList<>(lines.values())) {
            if (phone.stop()) {
                r.stopped = true;
                return r;
            }
            if (!l.state.equals("copied") && !l.state.equals("trashed") && !l.state.equals("undoing")) continue;
            try {
                undo(l, now, r);
            } catch (IOException notNow) {
                // This one is asked back and stays so in the log: the next start goes on with it. The others must not wait for it,
                // or they stay "copied" and their originals go to the Trash a day later, after the person asked for them back.
                r.waiting++;
            }
        }
        return r;
    }

    private void undo(Line l, long now, Result r) throws IOException {
        File from = new File(l.from);
        if (!l.state.equals("undoing")) {
            if (!from.isFile() && !phone.fromTrash(from)) return;    // gone from the Trash too: the one in the folder is the take
            set(l, "undoing", "", now);
        }
        if (!from.isFile() || !l.sha.equals(sha(new FileInputStream(from)))) {
            if (jf.fs.stat(l.rel) != null) phone.point(from, l.rel, null);   // it went, or changed, meanwhile: the copy is the take
            set(l, "copied", "", now);
            r.waiting++;
            return;
        }
        phone.pointBack(from, l.rel, leave(l));
        JoyFs.Entry e = jf.fs.stat(l.rel);
        String note = "";
        if (e != null && l.ours) {
            if (e.size == l.size && l.sha.equals(sha(jf.fs.open(l.rel)))) jf.trash(l.rel, now);
            else note = "the one in the folder was changed, so it stays there too";
        }
        set(l, "back", note, now);
        r.back++;
    }

    private static Set<String> leave(Line l) {
        Set<String> out = new HashSet<>();
        if (!l.ours) for (String p : l.others.split("\n")) if (!p.isEmpty()) out.add(p);
        return out;
    }

    // ── the log ───────────────────────────────────────────────────────────────────────────────────

    private void keep(Line l, String why, Result r) throws IOException {
        lines.put(l.from, l);
        set(l, "kept", why, l.at);
        r.kept++;
    }

    private void set(Line l, String state, String note, long at) throws IOException {
        l.state = state;
        l.note = note;
        l.at = at;
        save();
    }

    private void save() throws IOException {
        List<String> out = new ArrayList<>();
        out.add("# Recordings on their way from inside the app to the Joy Creator folder (RecordingsMove.java)");
        for (Line l : lines.values()) out.add(l.format());
        out.addAll(strange);
        store.write(out);
    }

    // ── files ─────────────────────────────────────────────────────────────────────────────────────

    /** Studio's own exports go where exports go. */
    static boolean exported(File take) {
        String p = take.getPath().replace('\\', '/');
        return p.contains("/FadCam/Faditor/") || p.contains("/Joy Creator/Faditor/");
    }

    private static List<File> oldestFirst(List<File> takes) {
        List<File> out = new ArrayList<>(takes);
        Map<File, Long> at = new LinkedHashMap<>();
        for (File f : out) at.put(f, f.lastModified());
        out.sort((a, b) -> {
            int c = Long.compare(at.get(a), at.get(b));
            return c != 0 ? c : a.getPath().compareTo(b.getPath());
        });
        return out;
    }

    /**
     * A file in the folder with exactly this take's bytes, wherever it is now; {@code first} is looked in first. Never one that
     * is another take's copy: two takes stay two. Null when there is none.
     */
    private String find(Line of, String first) throws IOException {
        Set<String> seen = new HashSet<>();
        for (Line l : lines.values()) if (!l.from.equals(of.from) && l.state.equals("copied")) seen.add(l.rel);
        if (first != null) {
            for (JoyFs.Entry e : jf.fs.list(first)) {
                String rel = Placement.join(first, e.name);
                if (!e.dir && e.size == of.size && !e.name.endsWith(JoyFolder.TMP_SUFFIX) && seen.add(rel) && same(rel, of.sha)) return rel;
            }
        }
        if (!walked) jf.index.scan(jf.fs);
        walked = true;
        for (FolderIndex.Item it : jf.index.items()) {
            if (it.size == of.size && seen.add(it.path) && same(it.path, of.sha)) return it.path;
        }
        return null;
    }

    private boolean same(String rel, String sha) {
        try {
            return sha.equals(sha(jf.fs.open(rel)));
        } catch (IOException e) {
            return false;
        }
    }

    private boolean copy(File from, String to, int done, int of) throws IOException {
        long size = from.length(), at = 0, told = 0;
        try (InputStream in = new FileInputStream(from); OutputStream out = jf.fs.create(to)) {
            byte[] buf = new byte[256 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                at += n;
                if (at - told >= 8L * 1024 * 1024) {
                    told = at;
                    if (phone.stop()) return false;
                    phone.progress(done, of, from.getName(), at, size);
                }
            }
        }
        return true;
    }

    private static String partOf(Line l) {
        return Placement.join(JoyFolder.WRITING, "move-" + l.sha.substring(0, 16) + ".part");
    }

    /** What a start that died left in the folder's workroom: half a copy, or a whole one that had its name but not its place. */
    private void clearHalfDone(Line l) throws IOException {
        jf.dropWrite(partOf(l));
        for (JoyFs.Entry e : jf.fs.list(JoyFolder.WRITING)) {
            String rel = Placement.join(JoyFolder.WRITING, e.name);
            if (!e.dir && e.size == l.size && same(rel, l.sha)) jf.dropWrite(rel);
        }
    }

    private void clearQuietly(Line l) {
        try {
            clearHalfDone(l);
        } catch (IOException | RuntimeException e) {
            // the folder clears what is left there after a day
        }
    }

    static String sha(InputStream from) throws IOException {
        try (InputStream in = from) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[256 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) sb.append(String.format(Locale.US, "%02x", b));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }
}
