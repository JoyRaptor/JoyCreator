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
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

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

    @Override public Collection<String> uses(JoyFolder jf, String path) {
        try {
            return new ArrayList<>(read(jf, path).getAsJsonObject("joyFolder").getAsJsonObject("files").keySet());
        } catch (RuntimeException none) {
            return Collections.emptyList();
        }
    }

    @Override public boolean busy(Thing t) {
        return studio.busy(t.key);
    }

    @Override public String moved(JoyFolder jf, Thing t, String path) throws IOException {
        studio.moved(jf, t.key, path);
        return t.key;
    }

    @Override public void trash(JoyFolder jf, Thing t, String from, long now) throws IOException {
        jf.trashCopyFrom(from, new ByteArrayInputStream(studio.folderForm(jf, t.key)), null, now);
    }

    @Override public void takeOut(JoyFolder jf, Thing t, String says) throws IOException {
        if (!says.equals(says(t)) || busy(t)) throw new IOException("a project has changed");
        File dir = new File(projects, t.key), to = new File(putAway, t.key);
        if (!putAway.isDirectory() && !putAway.mkdirs()) throw new IOException("no room to put a project away");
        if (to.exists()) {   // one of the same id from an earlier time: kept as well
            File older;
            int n = 2;
            do older = new File(putAway, t.key + "." + n++); while (older.exists());
            if (!to.renameTo(older)) throw new IOException("a project could not be put away");
        }
        if (!dir.renameTo(to)) throw new IOException("a project could not be put away");
        studio.gone(jf, t.key);
    }

    @Override public void putBack(JoyFolder jf, Thing t) throws IOException {
        studio.write(jf, t.key);
    }

    /**
     * The project {@code id} is in the folder again and the app has no save of it: what was put away is in its old place again.
     * False when nothing was, or it could not be moved; the project then comes in from the folder alone, as on a new phone.
     */
    public static boolean bringBack(File projects, File putAway, String id) {
        File from = new File(putAway, id), to = new File(projects, id);
        if (id.isEmpty() || id.contains("/") || id.contains("\\") || id.contains("..") || !hasSave(from) || hasSave(to)) return false;
        if (to.exists()) {
            String[] in = to.list();
            if (in == null || in.length > 0 || !to.delete()) return false;
        }
        if (!projects.isDirectory() && !projects.mkdirs()) return false;
        return from.renameTo(to);
    }
}
