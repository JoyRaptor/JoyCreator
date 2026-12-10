package com.fadcam.joyfolder;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * P084: the person's saved presets as readable files in the Joy Creator folder, one per preset, in
 * {@code Supplies/Looks/} ("Warm evening.grade.json"). Uninstalling the app loses none of them, a second phone on the
 * same folder gets them, they are kept as earlier versions like any supply ({@link Versions}), and the copy in the
 * folder wins: edit or delete one there and the app follows.
 *
 * <p>Every preset store in the app keeps the same shape: a JSON object of name → settings (P017's PresetBlob, the
 * grade and FX stores). This works on that text, so it is Android-free and tested on a real folder.</p>
 */
public final class PresetFiles {

    private PresetFiles() {}

    public static final String DIR = "Supplies/" + FileKind.LOOK.suppliesFolder;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /** The kinds of preset kept, each with its own file ending (all listed under {@link FileKind#LOOK}). */
    public enum Kind {
        /** Studio colour grades ({@code GradePresetStore}). */
        GRADE("grade", ".grade.json"),
        /** Studio effect stacks ({@code FxPresetStore}). */
        FX("fx", ".fx.json"),
        /** Studio saved text looks (P017, {@code UserPresets} "textlook"). */
        TEXT_LOOK("textlook", ".textlook.json");

        public final String id;
        public final String ending;

        Kind(String id, String ending) {
            this.id = id;
            this.ending = ending;
        }
    }

    /** One preset file found in the folder. */
    static final class Held {
        final String rel;
        final String name;
        final JsonObject settings;

        Held(String rel, String name, JsonObject settings) {
            this.rel = rel;
            this.name = name;
            this.settings = settings;
        }
    }

    /** The presets of {@code kind} in the folder, by name. A file that can't be read is skipped, never fatal. */
    static Map<String, Held> held(JoyFolder jf, Kind kind) throws IOException {
        Map<String, Held> out = new LinkedHashMap<>();
        for (JoyFs.Entry e : jf.fs.list(DIR)) {
            if (e.dir || !e.name.toLowerCase(java.util.Locale.ROOT).endsWith(kind.ending)) continue;
            String rel = Placement.join(DIR, e.name);
            try (InputStream in = jf.fs.open(rel)) {
                JsonElement el = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8));
                if (!el.isJsonObject()) continue;
                JsonObject o = el.getAsJsonObject();
                if (o.has("joyPreset") && !kind.id.equals(o.get("joyPreset").getAsString())) continue;
                JsonObject settings = o.has("settings") && o.get("settings").isJsonObject()
                        ? o.getAsJsonObject("settings") : null;
                if (settings == null) continue;
                String name = o.has("name") && o.get("name").isJsonPrimitive() ? o.get("name").getAsString().trim() : "";
                if (name.isEmpty()) name = e.name.substring(0, e.name.length() - kind.ending.length());
                if (!out.containsKey(name)) out.put(name, new Held(rel, name, settings));
            } catch (IOException | RuntimeException skip) {
                // a damaged or half-synced file costs that one preset, never the rest
            }
        }
        return out;
    }

    private static byte[] body(Kind kind, String name, JsonObject settings) {
        JsonObject o = new JsonObject();
        o.addProperty("joyPreset", kind.id);
        o.addProperty("version", 1);
        o.addProperty("name", name);
        o.add("settings", settings);
        return GSON.toJson(o).getBytes(StandardCharsets.UTF_8);
    }

    /** Write (or rewrite) one preset's file. Returns its path. */
    public static String save(JoyFolder jf, Kind kind, String name, JsonObject settings) throws IOException {
        Held had = held(jf, kind).get(name);
        String rel;
        if (had != null) {
            rel = had.rel;
        } else {
            jf.fs.mkdirs(DIR);
            rel = Placement.join(DIR, jf.freeName(DIR, ReadableNames.sanitize(name) + kind.ending));
        }
        jf.writeAtomic(rel, body(kind, name, settings));
        JoyFs.Entry e = jf.fs.stat(rel);
        if (e != null) jf.index.put(rel, e.size, e.modified, null, "mirror");
        return rel;
    }

    /** The preset was deleted in the app: its file goes to Trash (never deleted outright). */
    public static boolean remove(JoyFolder jf, Kind kind, String name, long now) throws IOException {
        Held had = held(jf, kind).get(name);
        if (had == null) return false;
        jf.trash(had.rel, now);
        return true;
    }

    /** What the app should hold after {@link #sync}. */
    public static final class Sync {
        /** The store's new text (name → settings). */
        public final String blob;
        /** Every name now in both places: remembered so a later deletion in the folder is noticed. */
        public final Set<String> mirrored;
        /** Whether {@link #blob} differs from what the app had. */
        public final boolean changed;
        /** Files written for presets the folder did not have yet. */
        public final int written;

        Sync(String blob, Set<String> mirrored, boolean changed, int written) {
            this.blob = blob;
            this.mirrored = mirrored;
            this.changed = changed;
            this.written = written;
        }
    }

    /**
     * Bring the app's store and the folder together; the folder's copy wins.
     * <ul>
     *   <li>in both: the folder's settings (an edit made in the folder comes in);</li>
     *   <li>only in the folder: comes in (another phone's, or a fresh install's);</li>
     *   <li>only in the app, never mirrored: written to the folder (the first time this runs);</li>
     *   <li>only in the app, mirrored before: it was deleted in the folder, so it goes from the app too.</li>
     * </ul>
     */
    public static Sync sync(JoyFolder jf, Kind kind, String appBlob, Collection<String> mirroredBefore) throws IOException {
        JsonObject app = parse(appBlob);
        Map<String, Held> folder = held(jf, kind);
        JsonObject out = new JsonObject();
        int written = 0;
        for (Map.Entry<String, JsonElement> e : app.entrySet()) {
            String name = e.getKey();
            Held h = folder.get(name);
            if (h != null) {
                out.add(name, h.settings);
            } else if (mirroredBefore != null && mirroredBefore.contains(name)) {
                // deleted in the folder: follow it
            } else if (e.getValue().isJsonObject()) {
                save(jf, kind, name, e.getValue().getAsJsonObject());
                out.add(name, e.getValue());
                written++;
            }
        }
        for (Held h : folder.values()) if (!out.has(h.name)) out.add(h.name, h.settings);
        return new Sync(out.toString(), new LinkedHashSet<>(out.keySet()), !out.equals(app), written);
    }

    static JsonObject parse(String blob) {
        if (blob == null || blob.trim().isEmpty()) return new JsonObject();
        try {
            JsonElement e = JsonParser.parseString(blob);
            return e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
        } catch (RuntimeException bad) {
            return new JsonObject();
        }
    }
}
