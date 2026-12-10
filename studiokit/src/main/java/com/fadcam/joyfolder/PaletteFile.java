package com.fadcam.joyfolder;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * P036 / PACK-b: a palette, one {@code .palette.json} file (FileKind.PALETTE). It is a name and a row of colours, so
 * it can be written and changed by hand in any editor:
 * <pre>{"format": "joy-palette", "version": 1, "name": "Sunset", "colours": ["#FF7A00", "#C2185B", "#80FF4A6E"]}</pre>
 * A colour is {@code #RGB}, {@code #RRGGBB} or {@code #AARRGGBB}, or {@code {"hex": "#..."}} ({@code "colors"} is read
 * too): the same files JoyBrush's colour-wheel rows read ({@code SuppliesPalettes}, W1-P036). A colour that will not read is
 * skipped, never fatal; a file with no readable colour is not a palette. The name falls back to the file's own name.
 *
 * <p>{@link #load} lists the person's own palettes ({@code Supplies/Palettes/}) first, then the palettes of installed
 * Joy packs (socket {@code palette}), each marked with its pack's name. Nothing is copied out of a pack. Reading never
 * creates a folder. Folder thread only: SAF calls block.
 */
public final class PaletteFile {

    public static final String ENDING = ".palette.json";
    public static final String FORMAT = "joy-palette";
    /** More colours than this is not a palette anyone picks from; the rest are left out. */
    public static final int MAX_COLOURS = 64;

    public final String name;
    /** ARGB colours, in the file's order. Never empty. */
    public final int[] colours;
    /** The file, relative to the Joy Creator folder. */
    public final String rel;
    /** The pack's name when it came from a pack, else null (the person's own). */
    public final String pack;

    PaletteFile(String name, int[] colours, String rel, String pack) {
        this.name = name;
        this.colours = colours;
        this.rel = rel;
        this.pack = pack;
    }

    /** Reads one palette, or null when the text holds no colour that reads. */
    public static PaletteFile parse(String json, String rel, String pack) {
        JsonObject o;
        try {
            JsonElement e = JsonParser.parseString(json);
            if (!e.isJsonObject()) return null;
            o = e.getAsJsonObject();
        } catch (RuntimeException e) {
            return null;
        }
        JsonElement list = o.has("colours") ? o.get("colours") : o.get("colors");
        if (list == null || !list.isJsonArray()) return null;
        List<Integer> out = new ArrayList<>();
        for (JsonElement c : list.getAsJsonArray()) {
            if (out.size() >= MAX_COLOURS) break;
            String hex = null;
            if (c != null && c.isJsonPrimitive()) hex = c.getAsString();
            else if (c != null && c.isJsonObject() && c.getAsJsonObject().has("hex")
                    && c.getAsJsonObject().get("hex").isJsonPrimitive()) hex = c.getAsJsonObject().get("hex").getAsString();
            Integer argb = colour(hex);
            if (argb != null) out.add(argb);
        }
        if (out.isEmpty()) return null;
        String name = null;
        JsonElement n = o.get("name");
        if (n != null && n.isJsonPrimitive()) name = n.getAsString().trim();
        if (name == null || name.isEmpty()) name = nameOf(rel);
        int[] colours = new int[out.size()];
        for (int i = 0; i < colours.length; i++) colours[i] = out.get(i);
        return new PaletteFile(name, colours, rel, pack);
    }

    /** {@code #RGB} or {@code #RRGGBB} (opaque) or {@code #AARRGGBB}, with or without the {@code #}; null otherwise. */
    static Integer colour(String s) {
        if (s == null) return null;
        String h = s.trim();
        if (h.startsWith("#")) h = h.substring(1);
        if (h.length() == 3) h = "" + h.charAt(0) + h.charAt(0) + h.charAt(1) + h.charAt(1) + h.charAt(2) + h.charAt(2);
        if (h.length() != 6 && h.length() != 8) return null;
        long v = 0;
        for (int i = 0; i < h.length(); i++) {
            int d = Character.digit(h.charAt(i), 16);
            if (d < 0) return null;
            v = (v << 4) | d;
        }
        return h.length() == 6 ? (int) (0xFF000000L | v) : (int) v;
    }

    /** The file a palette is saved as: readable, hand-editable, opaque colours as {@code #RRGGBB}. */
    public static String write(String name, int[] colours) {
        JsonObject o = new JsonObject();
        o.addProperty("format", FORMAT);
        o.addProperty("version", 1);
        o.addProperty("name", name);
        JsonArray a = new JsonArray();
        for (int c : colours) {
            a.add((c >>> 24) == 0xFF ? String.format(Locale.ROOT, "#%06X", c & 0xFFFFFF)
                    : String.format(Locale.ROOT, "#%08X", c));
        }
        o.add("colours", a);
        return new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(o);
    }

    /** The person's palettes, then every installed pack's, in name and pack order. Never throws. */
    public static List<PaletteFile> load(JoyFs fs, FolderRoles roles) {
        List<PaletteFile> out = new ArrayList<>();
        try {
            String dir = Placement.dirFor(Placement.What.SUPPLY, null, null, FileKind.PALETTE, roles).dir;
            JoyFs.Entry st = dir.isEmpty() ? null : fs.stat(dir);
            if (st != null && st.dir) {
                List<JoyFs.Entry> files = new ArrayList<>(fs.list(dir));
                files.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
                for (JoyFs.Entry e : files) {
                    if (e.dir || !e.name.toLowerCase(Locale.ROOT).endsWith(ENDING)) continue;
                    PaletteFile p = read(fs, Placement.join(dir, e.name), null);
                    if (p != null) out.add(p);
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // an unreadable folder is no palettes, never a crash
        }
        for (PackShelf.Found f : PackShelf.installed(fs, "palette")) {
            if (!f.rel.toLowerCase(Locale.ROOT).endsWith(ENDING)) continue;
            PaletteFile p = read(fs, f.rel, f.pack.name != null && !f.pack.name.isEmpty() ? f.pack.name : nameOf(f.packDir));
            if (p != null) out.add(p);
        }
        return out;
    }

    private static PaletteFile read(JoyFs fs, String rel, String pack) {
        try {
            return parse(new String(PackShelf.readAll(fs, rel), StandardCharsets.UTF_8), rel, pack);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** "Supplies/Palettes/Sunset.palette.json" is "Sunset". */
    static String nameOf(String rel) {
        String n = rel == null ? "" : rel.substring(rel.lastIndexOf('/') + 1);
        if (n.toLowerCase(Locale.ROOT).endsWith(ENDING)) n = n.substring(0, n.length() - ENDING.length());
        return n.trim().isEmpty() ? "Palette" : n.trim();
    }
}
