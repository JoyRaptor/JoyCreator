package com.fadcam.vislab.room;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.ReadableNames;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * A look's sprite pictures travel with the look (W1-P086 / VL-i, 12-09).
 *
 * <p>{@link SheetCopies} keeps a look's sheet pictures in the app's own folder ({@code files/vislab/sheets}), so the
 * look file in the Joy Creator folder pointed at {@code file:///data/...}: a new phone or a reinstall brought the look
 * back without its pictures. Now, when a look is kept, each picture it plays is also copied into the folder beside
 * the look, in {@code Supplies/Looks/<Look name> pictures/} under readable names, and the sheet remembers where:
 * {@code "folderSheet"} and {@code "folderFrames"}, paths relative to the looks folder, beside the old links (which
 * stay, so an older app still reads the look). When a look is read and a picture's own file is gone, the picture is
 * copied back from the folder into the app's sheet store and the link points at it again, so nothing that draws a
 * sheet has to know about any of this. A picture that cannot be copied either way changes nothing.</p>
 *
 * <p>Plain Java on {@link JoyFs} and files, no Android, so the JVM harness tests it. Folder thread only.</p>
 */
public final class LookPictures {

    static final String SHEET_KEY = "folderSheet";
    static final String FRAMES_KEY = "folderFrames";
    static final String SHEET_URI = "sheetUri";
    static final String FRAME_URIS = "frameUris";

    private LookPictures() {}

    /**
     * Copy the pictures of every sprite sheet in {@code look} into the folder beside it and record where. Returns the
     * look's text to write (unchanged when there was nothing to copy).
     *
     * @param looksDir the looks folder, relative to {@code fs}'s top
     * @param lookName the look's name: its pictures go in {@code "<name> pictures"}
     */
    @NonNull
    public static String carry(@NonNull JoyFs fs, @NonNull String looksDir, @NonNull String lookName,
                               @NonNull String text) {
        JsonObject look;
        try {
            look = com.google.gson.JsonParser.parseString(text).getAsJsonObject();
        } catch (RuntimeException e) {
            return text;
        }
        String sub = ReadableNames.sanitize(lookName) + " pictures";
        String dir = Placement.join(looksDir, sub);
        boolean changed = false;
        int n = 0;
        for (JsonObject sheet : sheets(look)) {
            n++;
            String base = ReadableNames.sanitize(lookName) + (n > 1 ? " " + n : "");
            String u = str(sheet, SHEET_URI);
            if (u != null && !u.isEmpty()) {
                String rel = carryOne(fs, looksDir, dir, sub, base + " sheet", u, str(sheet, SHEET_KEY));
                if (rel != null && !rel.equals(str(sheet, SHEET_KEY))) { sheet.addProperty(SHEET_KEY, rel); changed = true; }
            }
            JsonArray frames = arr(sheet, FRAME_URIS);
            if (frames != null && frames.size() > 0) {
                JsonArray had = arr(sheet, FRAMES_KEY);
                JsonArray refs = new JsonArray();
                boolean any = false;
                for (int i = 0; i < frames.size(); i++) {
                    String f = frames.get(i).isJsonPrimitive() ? frames.get(i).getAsString() : null;
                    String prev = had != null && i < had.size() && had.get(i).isJsonPrimitive() ? had.get(i).getAsString() : null;
                    String rel = f == null ? null
                            : carryOne(fs, looksDir, dir, sub, String.format(Locale.ROOT, "%s frame %03d", base, i + 1), f, prev);
                    if (rel != null) any = true;
                    refs.add(rel == null ? com.google.gson.JsonNull.INSTANCE : new JsonPrimitive(rel));
                }
                if (any && !refs.equals(had)) { sheet.add(FRAMES_KEY, refs); changed = true; }
            }
        }
        return changed ? look.toString() : text;
    }

    /**
     * Point every sheet whose own picture file is gone at a copy of the folder's picture, made in {@code home} (the
     * app's sheet store). Returns true when any link changed; the look is changed in place.
     */
    public static boolean restore(@NonNull JoyFs fs, @NonNull String looksDir, @NonNull JsonObject look,
                                  @NonNull File home) {
        boolean changed = false;
        for (JsonObject sheet : sheets(look)) {
            String u = str(sheet, SHEET_URI);
            String ref = str(sheet, SHEET_KEY);
            if (u != null && ref != null && gone(u)) {
                String back = bringBack(fs, looksDir, ref, home);
                if (back != null) { sheet.addProperty(SHEET_URI, back); changed = true; }
            }
            JsonArray frames = arr(sheet, FRAME_URIS);
            JsonArray refs = arr(sheet, FRAMES_KEY);
            if (frames == null || refs == null) continue;
            for (int i = 0; i < frames.size() && i < refs.size(); i++) {
                if (!frames.get(i).isJsonPrimitive() || !refs.get(i).isJsonPrimitive()) continue;
                if (!gone(frames.get(i).getAsString())) continue;
                String back = bringBack(fs, looksDir, refs.get(i).getAsString(), home);
                if (back != null) { frames.set(i, new JsonPrimitive(back)); changed = true; }
            }
        }
        return changed;
    }

    // ── one picture ─────────────────────────────────────────────────────────────

    /** The picture's path relative to the looks folder, already there or copied now; null when it cannot be. */
    @Nullable
    private static String carryOne(@NonNull JoyFs fs, @NonNull String looksDir, @NonNull String dir,
                                   @NonNull String sub, @NonNull String name, @NonNull String link,
                                   @Nullable String had) {
        File src = SheetCopies.fileOf(link);
        if (src == null || !src.isFile()) return had;   // not a file we can read (or gone): keep what we had
        try {
            if (had != null) {   // already carried: the same picture is not written twice
                JoyFs.Entry e = fs.stat(Placement.join(looksDir, had));
                if (e != null && !e.dir && e.size == src.length()) return had;
            }
            fs.mkdirs(dir);
            Set<String> taken = new HashSet<>();
            for (JoyFs.Entry e : fs.list(dir)) {
                taken.add(e.name.toLowerCase(Locale.ROOT));
                // A sheet rebuilt by an edit forgets its folder keys (SpriteSheet.toJson): the same picture,
                // already in the folder, is found by its bytes rather than copied a second time.
                if (!e.dir && e.size == src.length() && sameBytes(fs, Placement.join(dir, e.name), src)) {
                    return Placement.join(sub, e.name);
                }
            }
            String file = ReadableNames.unique(taken, name + extension(src.getName(), ".png"));
            String rel = Placement.join(dir, file);
            String part = rel + ".part";
            boolean done = false;
            try {
                try (InputStream in = new FileInputStream(src); OutputStream out = fs.create(part)) {
                    copy(in, out);
                }
                done = fs.rename(part, file);
            } finally {
                if (!done && fs.stat(part) != null) fs.delete(part);   // a full phone: no half picture stays in the folder
            }
            return done ? Placement.join(sub, file) : had;
        } catch (IOException | RuntimeException e) {
            return had;   // never worse than before
        }
    }

    @Nullable
    private static String bringBack(@NonNull JoyFs fs, @NonNull String looksDir, @NonNull String ref,
                                    @NonNull File home) {
        if (ref.contains("..")) return null;   // a hand edit never reaches outside the looks folder
        String rel = Placement.join(looksDir, ref);
        try {
            JoyFs.Entry e = fs.stat(rel);
            if (e == null || e.dir) return null;
            File dest = new File(home, "folder-" + Integer.toHexString(ref.hashCode()) + "-" + e.size
                    + extension(Placement.nameOf(ref), ""));
            if (!dest.isFile() || dest.length() != e.size) {
                if (!home.isDirectory() && !home.mkdirs()) return null;
                File tmp = new File(home, dest.getName() + ".part");
                try (InputStream in = fs.open(rel); OutputStream out = new java.io.FileOutputStream(tmp)) {
                    copy(in, out);
                } catch (IOException | RuntimeException cut) {
                    tmp.delete();
                    throw cut;
                }
                if (dest.exists() && !dest.delete()) { tmp.delete(); return null; }
                if (!tmp.renameTo(dest)) { tmp.delete(); return null; }
            }
            return "file://" + dest.getAbsoluteFile().toURI().getRawPath();
        } catch (IOException | RuntimeException ex) {
            return null;
        }
    }

    private static boolean sameBytes(@NonNull JoyFs fs, @NonNull String rel, @NonNull File f) {
        try (InputStream a = fs.open(rel); InputStream b = new FileInputStream(f)) {
            byte[] x = new byte[64 * 1024], y = new byte[64 * 1024];
            while (true) {
                int n = fill(a, x), m = fill(b, y);
                if (n != m) return false;
                if (n == 0) return true;
                for (int i = 0; i < n; i++) if (x[i] != y[i]) return false;
            }
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /** As many bytes as fit, or as remain (InputStream.readNBytes is Android 13 and up). */
    private static int fill(@NonNull InputStream in, @NonNull byte[] buf) throws IOException {
        int got = 0;
        while (got < buf.length) {
            int r = in.read(buf, got, buf.length - got);
            if (r < 0) break;
            got += r;
        }
        return got;
    }

    private static boolean gone(@NonNull String link) {
        File f = SheetCopies.fileOf(link);
        return f != null && !f.isFile();
    }

    // ── JSON ────────────────────────────────────────────────────────────────────

    @NonNull
    private static java.util.List<JsonObject> sheets(@NonNull JsonObject look) {
        java.util.List<JsonObject> out = new java.util.ArrayList<>();
        JsonArray layers = arr(look, "layers");
        if (layers == null) return out;
        for (JsonElement l : layers) {
            if (!l.isJsonObject()) continue;
            JsonElement s = l.getAsJsonObject().get("sheet");
            if (s != null && s.isJsonObject()) out.add(s.getAsJsonObject());
        }
        return out;
    }

    @Nullable
    private static String str(@NonNull JsonObject o, @NonNull String k) {
        JsonElement e = o.get(k);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : null;
    }

    @Nullable
    private static JsonArray arr(@NonNull JsonObject o, @NonNull String k) {
        JsonElement e = o.get(k);
        return e != null && e.isJsonArray() ? e.getAsJsonArray() : null;
    }

    @NonNull
    private static String extension(@NonNull String name, @NonNull String fallback) {
        int dot = name.lastIndexOf('.');
        if (dot < 0 || name.length() - dot > 6) return fallback;
        String ext = name.substring(dot).toLowerCase(Locale.ROOT);
        for (int i = 1; i < ext.length(); i++) if (!Character.isLetterOrDigit(ext.charAt(i))) return fallback;
        return ext;
    }

    private static void copy(@NonNull InputStream in, @NonNull OutputStream out) throws IOException {
        byte[] buf = new byte[64 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
    }
}
