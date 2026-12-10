package com.fadcam.ui.theme;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.Locale;

/**
 * One theme as a file (P094 theme packs, socket {@code theme}): an id, a name and the eight colours of
 * {@link ThemeColors}.
 *
 * <pre>
 * { "format": "joy.theme/1", "id": "ember", "name": "Ember",
 *   "colors": { "ground": "#0E0A08", "surface": "#17110D", "panel": "#1E1612", "ink": "#F2E6DC",
 *               "inkDim": "#A8968A", "heading": "#FFD9B8", "accent": "#FF8A3D", "onAccent": "#1A0E05" } }
 * </pre>
 *
 * A file that is not complete and readable is refused with a {@link Bad} that says which colour and why, so the
 * picker can show a plain reason (never a technical error): every key present, each a solid "#RRGGBB" (or
 * "#FFRRGGBB"), and text that reads on its background ({@link ThemeColors#firstUnreadable}). "colours" is read as
 * well as "colors". Pure Java (Gson only).
 */
public final class ThemeSpec {

    public static final String SOCKET = "theme";
    public static final String FORMAT = "joy.theme/1";

    /** Why a theme file was refused. The picker turns each into plain words. */
    public enum Why { UNREADABLE, NO_ID, MISSING_COLOUR, BAD_COLOUR, SEE_THROUGH, LOW_CONTRAST }

    /** A refused theme file: what is wrong, and the colour key(s) it is about. */
    public static final class Bad extends Exception {
        public final Why why;
        /** The colour key at fault (null for UNREADABLE / NO_ID). */
        public final String key;
        /** For LOW_CONTRAST: the background key the colour does not read on. */
        public final String on;

        Bad(Why why, String key, String on) {
            super(why + (key != null ? " " + key : "") + (on != null ? " on " + on : ""));
            this.why = why;
            this.key = key;
            this.on = on;
        }
    }

    public final String id;
    public final String name;
    public final ThemeColors colors;

    public ThemeSpec(String id, String name, ThemeColors colors) {
        this.id = id;
        this.name = name;
        this.colors = colors;
    }

    /** The same theme under another id (an id clash on the shelf). */
    public ThemeSpec withId(String newId) {
        return new ThemeSpec(newId, name, colors);
    }

    /** A theme from its file's text, or a {@link Bad} saying plainly what is wrong. */
    public static ThemeSpec parse(String text) throws Bad {
        JsonObject o;
        try {
            JsonElement root = JsonParser.parseString(text == null ? "" : text);
            if (!root.isJsonObject()) throw new Bad(Why.UNREADABLE, null, null);
            o = root.getAsJsonObject();
        } catch (RuntimeException e) {
            throw new Bad(Why.UNREADABLE, null, null);
        }
        String id = slug(str(o, "id"));
        if (id.isEmpty()) throw new Bad(Why.NO_ID, null, null);
        String name = str(o, "name");
        if (name == null || name.trim().isEmpty()) name = id;
        JsonElement ce = o.has("colors") ? o.get("colors") : o.get("colours");
        JsonObject co = ce != null && ce.isJsonObject() ? ce.getAsJsonObject() : new JsonObject();
        int[] c = new int[ThemeColors.KEYS.size()];
        for (int i = 0; i < c.length; i++) {
            String key = ThemeColors.KEYS.get(i);
            String v = str(co, key);
            if (v == null || v.trim().isEmpty()) throw new Bad(Why.MISSING_COLOUR, key, null);
            Long argb = colour(v.trim());
            if (argb == null) throw new Bad(Why.BAD_COLOUR, key, null);
            if ((argb >>> 24) != 0xFF) throw new Bad(Why.SEE_THROUGH, key, null);
            c[i] = (int) (long) argb;
        }
        ThemeColors colors = new ThemeColors(c);
        String[] bad = colors.firstUnreadable();
        if (bad != null) throw new Bad(Why.LOW_CONTRAST, bad[0], bad[1]);
        return new ThemeSpec(id, name.trim(), colors);
    }

    /** The file text for this theme (what the app keeps for the chosen pack theme, and what a pack can ship). */
    public String toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("format", FORMAT);
        o.addProperty("id", id);
        o.addProperty("name", name);
        JsonObject co = new JsonObject();
        for (String k : ThemeColors.KEYS) co.addProperty(k, ThemeColors.hex(colors.get(k)));
        o.add("colors", co);
        return o.toString();
    }

    /** "#RRGGBB" or "#AARRGGBB" as an ARGB value (alpha FF for six digits), or null when it is not one. */
    static Long colour(String s) {
        if (!s.startsWith("#")) return null;
        String h = s.substring(1);
        if (h.length() != 6 && h.length() != 8) return null;
        for (int i = 0; i < h.length(); i++) if (Character.digit(h.charAt(i), 16) < 0) return null;
        long v = Long.parseLong(h, 16);
        return h.length() == 6 ? (0xFF000000L | v) : v;
    }

    /** An id as the shelf keeps it: lower case letters, digits and dashes. */
    static String slug(String s) {
        if (s == null) return "";
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
    }

    private static String str(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : null;
    }
}
