package cc.joycreator.avatar.intake;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * AVA-k: paintings back from JoyBrush, waiting for the Avatar room to put them in. A folder, not memory: each painting is a
 * {@code <id>.png} with a {@code <id>.json} beside it (the character file it goes into, the part it replaces, its name), so a
 * painting survives the app being closed before the room takes it. It is forgotten only once the character holding it has
 * been saved. Pure Java (no Android): proved on the PC (tools/jvm-harness/PartPaintTest).
 */
public final class PartPaintQueue {
    /** The stage JoyBrush writes the picture into (the same kind Send to Studio uses): {@code <cache>/jb-board-export-<uuid>/}. */
    public static final String STAGE_PREFIX = "jb-board-export-";

    private PartPaintQueue() {}

    /** One painting waiting. */
    public static final class Entry {
        public final String id, character, item, name;
        public final File picture, card;
        public final long at;

        Entry(String id, String character, String item, String name, File picture, File card, long at) {
            this.id = id;
            this.character = character;
            this.item = item;
            this.name = name;
            this.picture = picture;
            this.card = card;
            this.at = at;
        }
    }

    /** Taken by a room and not yet put in or given back: never handed out twice (onResume and a door opening can race). */
    private static final Set<String> BUSY = new HashSet<>();

    /**
     * The one PNG in a stage that is this app's to read and delete: a {@code jb-board-export-} folder directly in
     * {@code cacheDir} holding exactly one {@code .png}. Null for anything else (the caller deletes nothing it does not own).
     */
    public static File stagedPicture(File cacheDir, String path) {
        if (cacheDir == null || path == null) return null;
        try {
            File stage = new File(path).getCanonicalFile();
            File parent = stage.getParentFile();
            if (parent == null || !parent.equals(cacheDir.getCanonicalFile()) || !stage.getName().startsWith(STAGE_PREFIX)) return null;
            File[] files = stage.listFiles();
            if (files == null || files.length != 1 || !files[0].isFile() || !files[0].getName().endsWith(".png")) return null;
            return files[0];
        } catch (IOException e) {
            return null;
        }
    }

    /** The stage folder is ours ({@link #stagedPicture}'s rule without the one-PNG check): safe to delete. */
    public static boolean ownsStage(File cacheDir, String path) {
        if (cacheDir == null || path == null) return false;
        try {
            File stage = new File(path).getCanonicalFile();
            File parent = stage.getParentFile();
            return parent != null && parent.equals(cacheDir.getCanonicalFile()) && stage.getName().startsWith(STAGE_PREFIX);
        } catch (IOException e) {
            return false;
        }
    }

    /** Copies the painting into {@code dir} (synced to the disk) with its card. Returns the waiting entry. */
    public static Entry put(File dir, String character, String item, String name, File png, long now) throws IOException {
        if (character == null || character.isEmpty()) throw new IOException("no character");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("no room for the painting");
        String id = now + "-" + UUID.randomUUID().toString().substring(0, 8);
        File pic = new File(dir, id + ".png"), card = new File(dir, id + ".json");
        try {
            copy(png, pic);
            JSONObject j = new JSONObject().put("character", character).put("item", item == null ? "" : item)
                    .put("name", name == null ? "" : name).put("at", now);
            try (FileOutputStream out = new FileOutputStream(card)) {
                out.write(j.toString().getBytes(StandardCharsets.UTF_8));
                out.getFD().sync();
            }
        } catch (IOException | JSONException e) {
            //noinspection ResultOfMethodCallIgnored
            pic.delete();
            //noinspection ResultOfMethodCallIgnored
            card.delete();
            throw new IOException("the painting could not be kept", e);
        }
        return new Entry(id, character, item, name, pic, card, now);
    }

    /**
     * The paintings waiting for {@code character}, oldest first, now marked taken: each must end in {@link #forget} (put in and
     * saved) or {@link #giveBack} (not put in: it waits for the next time).
     */
    public static synchronized List<Entry> take(File dir, String character) {
        List<Entry> out = new ArrayList<>();
        File[] cards = dir == null || character == null ? null : dir.listFiles((d, n) -> n.endsWith(".json"));
        if (cards == null) return out;
        for (File card : cards) {
            String id = card.getName().substring(0, card.getName().length() - 5);
            if (BUSY.contains(id)) continue;
            File pic = new File(dir, id + ".png");
            if (!pic.isFile()) continue;
            try {
                JSONObject j = new JSONObject(read(card));
                if (!character.equals(j.optString("character"))) continue;
                String item = j.optString("item", "");
                out.add(new Entry(id, character, item.isEmpty() ? null : item, j.optString("name", ""), pic, card, j.optLong("at", card.lastModified())));
            } catch (IOException | JSONException e) {
                // an unreadable card is left where it is (the picture with it is never deleted by a guess)
            }
        }
        Collections.sort(out, (a, b) -> a.at != b.at ? Long.compare(a.at, b.at) : a.id.compareTo(b.id));
        for (Entry e : out) BUSY.add(e.id);
        return out;
    }

    /** Put in and saved: the painting lives in the character file now. */
    public static synchronized void forget(Entry e) {
        //noinspection ResultOfMethodCallIgnored
        e.card.delete();
        //noinspection ResultOfMethodCallIgnored
        e.picture.delete();
        BUSY.remove(e.id);
    }

    /** Not put in (or not saved): it waits, and the next take hands it out again. */
    public static synchronized void giveBack(Entry e) {
        BUSY.remove(e.id);
    }

    private static String read(File f) throws IOException {
        try (FileInputStream in = new FileInputStream(f)) {
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) b.write(buf, 0, n);
            return new String(b.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static void copy(File from, File to) throws IOException {
        try (FileInputStream in = new FileInputStream(from); FileOutputStream out = new FileOutputStream(to)) {
            byte[] buffer = new byte[65536];
            int n;
            while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
            out.getFD().sync();
        }
    }
}
