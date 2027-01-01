package cc.joycreator.foldergone;

import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.FolderIndex;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.SharedCopy;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Studio projects. Only the project's own file in the folder counts: one with other files missing is never trashed for that.
 * A project that goes to the Trash leaves its folder inside the app whole, in {@code put_away}, and gets it back with
 * {@link #bringBack}: nothing of it is deleted here.
 */
public final class ProjectShelf implements Shelf {

    public static final String KIND = "project";

    /** What only Studio knows. */
    public interface Studio {
        /** Where the folder copy of a project was last, or null. */
        String placeOf(String id);

        /** What the folder's file {@code item} says when it is the copy this device last wrote or read, and no save waits; else null. */
        String inStep(String id, FolderIndex.Item item);

        /** The folder copy this device last wrote or read; null when there was none, or a save waits. */
        SharedCopy.Seen lastCopy(String id);

        /** Does a save of it still wait for its copy in the folder? */
        default boolean saveWaits(String id) {
            return false;
        }

        /** What a project's folder form says. */
        String says(JsonObject folderForm);

        /** The marks and regions kept beside the project, as text. */
        String sidecars(File projectDir);

        /** The project as its file in the folder would be, made without copying anything into the folder. */
        byte[] folderForm(JoyFolder jf, String id) throws IOException;

        boolean busy(String id);

        void moved(JoyFolder jf, String id, String path) throws IOException;

        /** It has left the app. */
        void gone(JoyFolder jf, String id) throws IOException;

        void write(JoyFolder jf, String id) throws IOException;
    }

    private final File projects, putAway;
    private final Studio studio;

    public ProjectShelf(File projects, File putAway, Studio studio) {
        this.projects = projects;
        this.putAway = putAway;
        this.studio = studio;
    }

    private static boolean hasSave(File dir) {
        return new File(dir, "project.json").isFile() || new File(dir, "project.json.bak").isFile();
    }

    @Override public String kind() {
        return KIND;
    }

    @Override public List<Thing> things(JoyFolder jf) {
        File[] dirs = projects.listFiles();
        if (dirs == null) return null;
        List<Thing> out = new ArrayList<>();
        for (File d : dirs) if (hasSave(d)) out.add(new Thing(d.getName(), d.getName(), studio.placeOf(d.getName())));
        return out;
    }

    @Override public boolean holds(String path) {
        return FileKind.of(Placement.nameOf(path)) == FileKind.PROJECT;
    }

    private static JsonObject read(JoyFolder jf, String path) {
        try {
            return JsonParser.parseString(new String(jf.readAll(path), StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    @Override public String idIn(JoyFolder jf, String path) {
        JsonObject o = read(jf, path);
        return o != null && o.has("id") && o.get("id").isJsonPrimitive() ? o.get("id").getAsString() : null;
    }

    @Override public String saysIn(JoyFolder jf, String path) {
        JsonObject o = read(jf, path);
        return o == null ? null : studio.says(o);
    }

    /** What a file says of where things are is no part of what the project says. */
    @Override public boolean sameSize() {
        return false;
    }

    @Override public Step inStep(JoyFolder jf, Thing t, FolderIndex.Item item) {
        String says = says(t), file = studio.inStep(t.key, item);   // read first: a save in between is owed, and then not in step
        return says == null || file == null ? null : new Step(says, file);
    }

    @Override public long copiedAt(Thing t) {
        SharedCopy.Seen seen = studio.lastCopy(t.key);
        return seen == null ? -1 : seen.modified;
    }

    /** A form that differs alone can come with a version of the app; a save since is work. */
    @Override public boolean changedSinceCopy(JoyFolder jf, Thing t) {
        if (studio.saveWaits(t.key)) return true;
        SharedCopy.Seen seen = studio.lastCopy(t.key);
        if (seen == null || seen.hash == null || new File(new File(projects, t.key), "project.json").lastModified() <= seen.modified) return false;
        try {
            return !seen.hash.equals(studio.says(JsonParser.parseString(new String(studio.folderForm(jf, t.key), StandardCharsets.UTF_8)).getAsJsonObject()));
        } catch (IOException | RuntimeException unread) {
            return true;   // not to be told: kept
        }
    }

    @Override public String says(Thing t) {
        File dir = new File(projects, t.key);
        String marks = studio.sidecars(dir);
        try (InputStream in = new FileInputStream(new File(dir, "project.json"))) {
            return SharedCopy.hashOf(in, null) + (marks == null ? "" : "|" + SharedCopy.hashOf(
                    new ByteArrayInputStream(marks.getBytes(StandardCharsets.UTF_8)), null));
        } catch (IOException e) {
            return null;
        }
    }

    /** Only a project that still says what its last copy said: whatever else it is, it is not proved. */
    @Override public Before before(JoyFolder jf, Thing t) throws IOException {
        SharedCopy.Seen seen = studio.lastCopy(t.key);
        String says = seen == null || seen.hash == null ? null : says(t);
        if (says == null) return null;
        JsonObject form = JsonParser.parseString(new String(studio.folderForm(jf, t.key), StandardCharsets.UTF_8)).getAsJsonObject();
        return seen.hash.equals(studio.says(form))
                ? new Before(t, seen.place, says, seen.hash, seen.size, seen.modified, filesOf(form)) : null;
    }

    private static Collection<String> filesOf(JsonObject form) {
        try {
            return new ArrayList<>(form.getAsJsonObject("joyFolder").getAsJsonObject("files").keySet());
        } catch (RuntimeException none) {
            return Collections.emptyList();
        }
    }

    @Override public Collection<String> uses(JoyFolder jf, String path) {
        JsonObject form = read(jf, path);
        return form == null ? Collections.emptyList() : filesOf(form);
    }

    @Override public boolean busy(Thing t) {
        return studio.busy(t.key);
    }

    @Override public String moved(JoyFolder jf, Thing t, String path) throws IOException {
        studio.moved(jf, t.key, path);
        return t.key;
    }

    @Override public String trash(JoyFolder jf, Thing t, String from, long now) throws IOException {
        return jf.trashCopyFrom(from, new ByteArrayInputStream(studio.folderForm(jf, t.key)), null, now);
    }

    @Override public void takeOut(JoyFolder jf, Thing t, String says, String trashName) throws IOException {
        if (!says.equals(says(t)) || busy(t)) throw new IOException("a project has changed");
        synchronized (ProjectShelf.class) {
            putAway(jf, t, trashName);
        }
        studio.gone(jf, t.key);
    }

    private void putAway(JoyFolder jf, Thing t, String trashName) throws IOException {
        File dir = new File(projects, t.key), to = new File(putAway, t.key);
        if (!putAway.isDirectory() && !putAway.mkdirs()) throw new IOException("no room to put a project away");
        if (to.exists()) {   // one of the same id from an earlier time: kept as well
            File older;
            int n = 2;
            do older = new File(putAway, t.key + "." + n++); while (older.exists());
            if (!to.renameTo(older)) throw new IOException("a project could not be put away");
            File its = entryOf(to);
            if (its.exists() && !its.renameTo(entryOf(older))) its.delete();   // without it, it is only kept for longer
        }
        entryOf(to).delete();
        if (!dir.renameTo(to)) throw new IOException("a project could not be put away");
        for (JoyFolder.TrashItem i : jf.trashItems()) {
            if (!i.name.equals(trashName)) continue;
            try (FileOutputStream out = new FileOutputStream(entryOf(to))) {
                out.write(line(i).getBytes(StandardCharsets.UTF_8));
            } catch (IOException noRoom) {
                entryOf(to).delete();   // it is put away all the same; emptying the Trash will leave it
            }
        }
    }

    /** Beside what is put away: which entry of the Trash it belongs to. */
    private static File entryOf(File put) {
        return new File(put.getPath() + ENTRY);
    }

    private static final String ENTRY = ".trash";

    private static String line(JoyFolder.TrashItem i) {
        return i.at + " " + i.name;
    }

    @Override public void putBack(JoyFolder jf, Thing t) throws IOException {
        studio.write(jf, t.key);
    }

    /**
     * The project {@code id} is in the folder again and the app has no save of it: what was put away is in its old place again.
     * False when nothing was, or it could not be moved; the project then comes in from the folder alone, as on a new phone.
     */
    public static synchronized boolean bringBack(File projects, File putAway, String id) {
        File from = new File(putAway, id), to = new File(projects, id);
        if (id.isEmpty() || id.contains("/") || id.contains("\\") || id.contains("..") || !hasSave(from) || hasSave(to)) return false;
        if (to.exists()) {
            String[] in = to.list();
            if (in == null || in.length > 0 || !to.delete()) return false;
        }
        if (!projects.isDirectory() && !projects.mkdirs()) return false;
        if (!from.renameTo(to)) return false;
        entryOf(from).delete();
        return true;
    }

    /**
     * The person has emptied these out of the Trash for good: what was put away with them goes too, and nothing else does. A folder
     * that another project still has files in stays. How many went.
     */
    public static synchronized int emptied(File projects, File putAway, Collection<JoyFolder.TrashItem> gone) {
        Set<String> lines = new HashSet<>();
        for (JoyFolder.TrashItem i : gone) lines.add(line(i));
        List<File> going = new ArrayList<>();
        File[] all = putAway.listFiles();
        if (all == null) return 0;
        for (File put : all) {
            if (!put.isDirectory() || !entryOf(put).isFile()) continue;
            try {
                if (lines.contains(text(entryOf(put)))) going.add(put);
            } catch (IOException unread) {
                // not known whose it is: it stays
            }
        }
        int n = 0;
        for (File put : going) {
            if (isUsed(put, projects.listFiles(), going) || isUsed(put, all, going)) continue;
            if (!delete(put)) continue;
            entryOf(put).delete();
            n++;
        }
        return n;
    }

    /** Does a project that stays name a file in the folder {@code put} was? One that can't be read may. */
    private static boolean isUsed(File put, File[] others, List<File> going) {
        if (others == null) return true;
        String id = put.getName().replaceFirst("\\.\\d+$", ""), inside = "projects/" + id + "/";
        for (File d : others) {
            if (!d.isDirectory() || going.contains(d) || d.getName().equals(id)) continue;
            for (String save : new String[]{"project.json", "project.json.bak"}) {
                File f = new File(d, save);
                try {
                    if (f.exists() && text(f).contains(inside)) return true;
                } catch (IOException unread) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String text(File f) throws IOException {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    /** A link is taken away itself, never what it leads to. */
    private static boolean delete(File f) {
        if (!Files.isSymbolicLink(f.toPath())) {
            File[] in = f.listFiles();
            if (in != null) for (File k : in) if (!delete(k)) return false;
        }
        return f.delete();
    }
}