package com.fadcam.joyfolder.studio;

import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.ReadableNames;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The Joy Creator folder's copy of the caption styles the person saved in Studio (FILE-b, 2026-12-09: they lived
 * only in the app's preferences, so an uninstall lost every one of them and a project that used one fell back to
 * the first preset). Each is a readable, hand-editable {@code <Style name>.caption.json} in {@code Supplies/Looks},
 * like every other supply; the file holds the style's own id, so a project still finds it after a reinstall.
 *
 * <p>The app is the source of truth while it has the style: {@link #save} writes a change through, but a sync
 * ({@link #copyMissing}) never overwrites a file, so a hand edit survives. A style the folder holds and the app does
 * not comes back through {@link #restorable}. A deleted style goes to the one Trash ({@link #removed}) so it is not
 * brought back. Folder I/O: run on the folder thread. No Android classes, so the JVM harness tests it.</p>
 */
public final class CaptionStyleFolderCopy {

    private static final String ENDING = ".caption.json";

    private CaptionStyleFolderCopy() {}

    /** A saved style as the store keeps it: its id, its name, and its JSON text (which holds both again). */
    public static final class Style {
        public final String id;
        public final String label;
        public final String json;

        public Style(String id, String label, String json) {
            this.id = id;
            this.label = label;
            this.json = json;
        }
    }

    /** Only the named styles are the person's work; the per-clip working drafts are not. */
    public static boolean isSaved(String id) {
        return id != null && id.startsWith("custom_");
    }

    private static String dir(JoyFolder jf) {
        return Placement.dirFor(Placement.What.SUPPLY, null, null, FileKind.LOOK, jf.roles).dir;
    }

    /** A caption-style file in the folder: where it is and what it says. */
    private static final class Held {
        final String rel;
        final String id;
        final String text;

        Held(String rel, String id, String text) {
            this.rel = rel;
            this.id = id;
            this.text = text;
        }
    }

    private static List<Held> held(JoyFolder jf, String dir) throws IOException {
        List<Held> out = new ArrayList<>();
        if (jf.fs.stat(dir) == null) return out;
        for (JoyFs.Entry e : jf.fs.list(dir)) {
            if (e.dir || !e.name.toLowerCase(Locale.ROOT).endsWith(ENDING)) continue;
            String rel = Placement.join(dir, e.name);
            try {
                String text = new String(jf.readAll(rel), StandardCharsets.UTF_8);
                JsonElement root = JsonParser.parseString(text);
                if (!root.isJsonObject()) continue;
                JsonObject o = root.getAsJsonObject();
                String id = o.has("id") && o.get("id").isJsonPrimitive() ? o.get("id").getAsString() : "";
                if (isSaved(id)) out.add(new Held(rel, id, text));
            } catch (IOException | RuntimeException ex) {
                // not a style of ours (or not readable): left alone
            }
        }
        return out;
    }

    private static byte[] pretty(Style s) {
        JsonElement root = JsonParser.parseString(s.json);
        return (new GsonBuilder().setPrettyPrinting().create().toJson(root) + "\n").getBytes(StandardCharsets.UTF_8);
    }

    private static String fileName(Style s) {
        String base = ReadableNames.sanitize(s.label == null || s.label.trim().isEmpty() ? "Caption style" : s.label);
        return base + ENDING;
    }

    private static void write(JoyFolder jf, String rel, Style s) throws IOException {
        jf.writeAtomic(rel, pretty(s));
        JoyFs.Entry e = jf.fs.stat(rel);
        if (e != null) jf.index.put(rel, e.size, e.modified, null, "mirror");
    }

    /**
     * Write {@code s} through: its file if the folder has one (updated), else a new one under its name. The person
     * changed or saved this style just now, so the app's version is the one to keep.
     */
    public static void save(JoyFolder jf, Style s) throws IOException {
        if (!isSaved(s.id)) return;
        String dir = jf.prepareDir(Placement.What.SUPPLY, null, null, FileKind.LOOK);
        for (Held h : held(jf, dir)) {
            if (h.id.equals(s.id)) {
                write(jf, h.rel, s);
                jf.saveIndex();
                return;
            }
        }
        write(jf, Placement.join(dir, jf.freeName(dir, fileName(s))), s);
        jf.saveIndex();
    }

    /**
     * Give a file to every style the folder does not hold yet (a back-fill for styles saved before the copies
     * existed). A file already there is never touched.
     *
     * @return how many were copied
     */
    public static int copyMissing(JoyFolder jf, List<Style> mine) throws IOException {
        List<Style> saved = new ArrayList<>();
        for (Style s : mine) if (isSaved(s.id)) saved.add(s);
        if (saved.isEmpty()) return 0;
        String dir = jf.prepareDir(Placement.What.SUPPLY, null, null, FileKind.LOOK);
        java.util.Set<String> have = new java.util.HashSet<>();
        for (Held h : held(jf, dir)) have.add(h.id);
        int copied = 0;
        for (Style s : saved) {
            if (have.contains(s.id)) continue;
            try {
                write(jf, Placement.join(dir, jf.freeName(dir, fileName(s))), s);
                have.add(s.id);
                copied++;
            } catch (IOException | RuntimeException e) {
                // left for the next sync
            }
        }
        if (copied > 0) jf.saveIndex();
        return copied;
    }

    /** The styles in the folder whose id the app does not have: what comes back after a reinstall. */
    public static List<Style> restorable(JoyFolder jf, Set<String> appHasIds) throws IOException {
        List<Style> out = new ArrayList<>();
        for (Held h : held(jf, dir(jf))) {
            if (appHasIds.contains(h.id)) continue;
            String label = "Custom";
            try {
                JsonObject o = JsonParser.parseString(h.text).getAsJsonObject();
                if (o.has("label") && o.get("label").isJsonPrimitive()) label = o.get("label").getAsString();
            } catch (RuntimeException ignored) {
                // the id is enough
            }
            out.add(new Style(h.id, label, h.text));
        }
        return out;
    }

    /** The person deleted this style: its file goes to the folder's one Trash, so a sync does not bring it back. */
    public static boolean removed(JoyFolder jf, String id, long now) throws IOException {
        boolean any = false;
        for (Held h : held(jf, dir(jf))) {
            if (h.id.equals(id)) {
                jf.trash(h.rel, now);
                any = true;
            }
        }
        if (any) jf.saveIndex();
        return any;
    }
}
