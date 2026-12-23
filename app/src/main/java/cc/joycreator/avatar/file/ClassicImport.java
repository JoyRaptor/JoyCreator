package cc.joycreator.avatar.file;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.util.Base64;
import android.util.Log;

import cc.joycreator.avatar.RoomDoor;

import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.faditor.avatar.AvatarLibrary;
import com.fadcam.ui.faditor.avatar.AvatarRig;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.sprite.SpriteSheet;
import com.fadcam.ui.faditor.sprite.SpriteSheetRenderer;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * The classic Avatar Studio's characters in the new room (cloud job 23). A classic character is copied once into the
 * Joy Creator folder as a character file ({@link ClassicCharacter}); the copy is remembered, so opening it again opens
 * the copy with the person's edits. The classic files are only read: never changed, never removed.
 * Every call is on the folder thread ({@link JoyFolderHome#io()}).
 */
public final class ClassicImport {
    private static final String TAG = "AvatarRoom";
    private static final String PREFS = "avatar_classic_copies";

    /**
     * A classic character not copied yet: a library one (its folder name under files/avatar_library) or one inside a
     * Studio project (P056: its project id and rig id; {@code dir} is null), and its name.
     */
    public static final class Item {
        public final String dir, name, project, rig;

        Item(String dir, String name) {
            this(dir, name, null, null);
        }

        Item(String dir, String name, String project, String rig) {
            this.dir = dir;
            this.name = name;
            this.project = project;
            this.rig = rig;
        }
    }

    private ClassicImport() {}

    /**
     * The classic characters that have no copy in the folder yet (a copied one is listed with the folder's own): the
     * classic library's, then those inside Studio projects (P056). Projects are only read.
     */
    public static List<Item> notCopied(Context c) {
        List<Item> out = new ArrayList<>();
        try {
            for (AvatarLibrary.Entry e : AvatarLibrary.list(c)) {
                String key = "library:" + e.dir.getName();
                if (copyOf(c, key) == null) out.add(new Item(e.dir.getName(), e.rig.getName()));
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "classic library not read", e);
        }
        try {
            for (String[] r : projectRigs(c)) {
                if (copyOf(c, "project:" + r[0] + "/" + r[1]) == null) out.add(new Item(null, r[2], r[0], r[1]));
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "project characters not read", e);
        }
        return out;
    }

    /** The characters each project's file held when it was last read ({project, rig, name} each), and the file's size and time then. */
    private static final java.util.Map<String, Known> KNOWN = new java.util.concurrent.ConcurrentHashMap<>();

    private static final class Known {
        final long size, time;
        final List<String[]> rigs = new ArrayList<>();

        Known(File f) {
            size = f.length();
            time = f.lastModified();
        }
    }

    /**
     * The characters inside every Studio project, the project touched last first. Only their names are read, and a project
     * not written since is not read again: opening every project whole held the Menu back 7 s on a Note 9 (12-23).
     */
    private static List<String[]> projectRigs(Context c) {
        List<File> files = new ArrayList<>();
        File[] dirs = new File(c.getFilesDir(), ProjectStorage.PROJECTS_DIR).listFiles(File::isDirectory);
        if (dirs != null) for (File d : dirs) {
            File f = new File(d, ProjectStorage.PROJECT_FILE);
            if (f.exists()) files.add(f);
        }
        final java.util.Map<File, Long> times = new java.util.HashMap<>();
        for (File f : files) times.put(f, f.lastModified());
        files.sort((x, y) -> Long.compare(times.get(y), times.get(x)));
        List<String[]> out = new ArrayList<>();
        for (File f : files) {
            Known k = KNOWN.get(f.getPath());
            if (k == null || k.size != f.length() || k.time != f.lastModified()) {
                k = new Known(f);
                try {
                    readRigs(f, k.rigs);
                } catch (java.io.IOException | RuntimeException e) {
                    Log.w(TAG, "project not read for its characters: " + f.getParentFile().getName(), e);
                    k.rigs.clear();
                }
                KNOWN.put(f.getPath(), k);
            }
            out.addAll(k.rigs);
        }
        return out;
    }

    /** The rigs of one project file, the rest of it stepped over. */
    private static void readRigs(File f, List<String[]> out) throws java.io.IOException {
        String project = f.getParentFile().getName();             // (a project is the folder it lives in)
        try (android.util.JsonReader r = new android.util.JsonReader(new java.io.InputStreamReader(new java.io.BufferedInputStream(
                new java.io.FileInputStream(f), 64 * 1024), java.nio.charset.StandardCharsets.UTF_8))) {
            r.beginObject();
            while (r.hasNext()) {
                if (!"avatarRigs".equals(r.nextName()) || r.peek() != android.util.JsonToken.BEGIN_ARRAY) {
                    r.skipValue();
                    continue;
                }
                r.beginArray();
                while (r.hasNext()) {
                    if (r.peek() != android.util.JsonToken.BEGIN_OBJECT) {
                        r.skipValue();
                        continue;
                    }
                    String id = null, name = "";
                    r.beginObject();
                    while (r.hasNext()) {
                        String key = r.nextName();
                        boolean text = r.peek() == android.util.JsonToken.STRING;
                        if (text && "id".equals(key)) id = r.nextString();
                        else if (text && "name".equals(key)) name = r.nextString();
                        else r.skipValue();
                    }
                    r.endObject();
                    if (id != null) out.add(new String[]{project, id, name});
                }
                r.endArray();
            }
            r.endObject();
        }
    }

    /** The classic sounds and the room's mouth shapes they draw (the classic REST is the resting picture, Neutral). */
    static final String[][] SOUNDS = {{"AA", "Aa"}, {"EE", "Ee"}, {"OO", "Oh"}, {"CLOSURE", "M"}, {"FRIC", "S"}};

    /**
     * The classic mouth's cell for each of the room's shapes: the rig's viseme map, or (with none) the classic room's own
     * order, where cell i is sound i (REST, AA, EE, OO, CLOSURE, FRIC), as the classic player reads an empty map.
     */
    static java.util.Map<String, Integer> mouthCells(java.util.Map<String, Integer> visemeMap) {
        java.util.Map<String, Integer> out = new java.util.LinkedHashMap<>();
        for (int i = 0; i < SOUNDS.length; i++) {
            Integer cell = visemeMap == null || visemeMap.isEmpty() ? Integer.valueOf(i + 1) : visemeMap.get(SOUNDS[i][0]);
            if (cell != null && cell >= 0) out.put(SOUNDS[i][1], cell);
        }
        return out;
    }

    /** The classic pose cells as stances: every cell of every pose grid but each grid's resting middle. */
    static List<ClassicCharacter.Pose> posesOf(AvatarRig rig) {
        List<ClassicCharacter.Pose> out = new ArrayList<>();
        for (AvatarRig.PoseDomain d : rig.getDomains()) {
            for (AvatarRig.Cell cell : d.cells) {
                if (cell.col == d.cols / 2 && cell.row == d.rows / 2) continue;     // the rest: the character as drawn
                String name = ClassicCharacter.readable(d.id) + " " + (cell.col + 1) + (d.rows > 1 ? "," + (cell.row + 1) : "");
                ClassicCharacter.Pose pose = new ClassicCharacter.Pose(name);
                for (AvatarRig.PartPose pp : cell.poses) pose.parts.put(pp.partId, new float[] {pp.x, pp.y, pp.scale, pp.rotationDeg});
                out.add(pose);
            }
        }
        return out;
    }

    /** The folder path of the character this door asks for (copied now if it never was), or null when it cannot be. */
    public static String open(Context c, RoomDoor door) {
        String key = door.classicKey();
        if (key == null) return null;
        String had = copyOf(c, key);
        if (had != null) return had;
        AvatarRig rig;
        List<SpriteSheet> sheets = new ArrayList<>();
        FaditorProject project = null;
        if (door.kind == RoomDoor.Kind.CLASSIC_LIBRARY) {
            AvatarLibrary.Entry e = AvatarLibrary.load(new File(AvatarLibrary.libraryDir(c), door.where));
            if (e == null) return null;
            rig = e.rig;
            sheets.addAll(e.sheets);
        } else {
            project = new ProjectStorage(c).load(door.where);
            rig = project == null ? null : project.avatarRigById(door.rig);
            if (rig == null) return null;
        }
        List<ClassicCharacter.Part> parts = new ArrayList<>();
        for (AvatarRig.Part p : rig.getParts()) {
            SpriteSheet s = null;
            if (project != null) s = project.spriteSheetById(p.sheetId);
            else for (SpriteSheet t : sheets) if (t.getId().equals(p.sheetId)) s = t;
            ClassicCharacter.Part part = new ClassicCharacter.Part(p.id, p.z, s == null ? null : restPicture(c, s, restCell(rig, p.id)), p.restPins);
            if (s != null && "mouth".equals(p.id) && s.cellCount() > 1) {
                for (java.util.Map.Entry<String, Integer> v : mouthCells(rig.getVisemeMap()).entrySet())
                    part.shapes.put(v.getKey(), restPicture(c, s, v.getValue()));
            }
            parts.add(part);
        }
        try {
            org.json.JSONObject doc = ClassicCharacter.build(rig.getName(), key, parts, posesOf(rig));
            CharacterDoc made = doc == null ? null : CharacterOpen.read(doc.toString());
            if (made == null) return null;
            String rel = CharacterStore.save(c, made, null);
            if (rel != null) c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(key, rel).apply();
            return rel;
        } catch (Exception e) {
            Log.w(TAG, "classic character not copied: " + key, e);
            return null;
        }
    }

    /** The copy made before, while it is still in the folder; else null. */
    private static String copyOf(Context c, String key) {
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String rel = RenamedFiles.now(c, sp.getString(key, null));       // (its name, and so its file's, may have been changed in the room)
        if (rel == null) return null;
        try {
            JoyFolder jf = JoyFolderHome.open(c);
            if (jf == null || jf.fs.stat(rel) != null) return rel;   // an unreachable folder is not a removed copy
        } catch (java.io.IOException | RuntimeException e) {
            return rel;                                              // nor is one that could not be read just now
        }
        sp.edit().remove(key).apply();                             // removed (or renamed outside the room): copy again next time
        return null;
    }

    /** The cell a part shows at rest: the middle of its first pose grid, else its first cell. */
    private static int restCell(AvatarRig rig, String partId) {
        if (rig.getDomains().isEmpty()) return 0;
        AvatarRig.PoseDomain d = rig.getDomains().get(0);
        AvatarRig.Cell cell = d.cellAt(d.cols / 2, d.rows / 2);
        AvatarRig.PartPose pose = cell == null ? null : cell.poseFor(partId);
        return pose == null ? 0 : Math.max(0, pose.cellIndex);
    }

    /** One cell of a sheet as a picture (at most 512 px on a side), or null when the sheet cannot be read. */
    private static LooseCharacter.Pic restPicture(Context c, SpriteSheet s, int cell) {
        SpriteSheetRenderer r = null;
        try {
            r = SpriteSheetRenderer.load(c, s);
            if (r == null) return null;
            Bitmap sheet = r.getBitmap();
            Rect box = r.cellRectBitmap(Math.min(cell, Math.max(0, s.cellCount() - 1)));
            if (!box.intersect(0, 0, sheet.getWidth(), sheet.getHeight()) || box.isEmpty()) return null;
            Bitmap b = Bitmap.createBitmap(sheet, box.left, box.top, box.width(), box.height());
            float k = Math.min(1f, 512f / Math.max(b.getWidth(), b.getHeight()));
            if (k < 1f) b = Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * k)), Math.max(1, Math.round(b.getHeight() * k)), true);
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            b.compress(Bitmap.CompressFormat.PNG, 100, png);
            return new LooseCharacter.Pic("", b.getWidth(), b.getHeight(), "data:image/png;base64," + Base64.encodeToString(png.toByteArray(), Base64.NO_WRAP));
        } catch (Exception | OutOfMemoryError e) {
            Log.w(TAG, "classic part picture not read", e);
            return null;
        } finally {
            if (r != null) r.recycle();
        }
    }
}
