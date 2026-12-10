package com.fadcam.ui.studio.templates;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * A project template (post-ship idea P095), read from its {@code .template.json}: what a new project starts with, and
 * the placeholders ("slots") the person fills with their own video, pictures or song. Pure Java (gson only), so the
 * host test reads the real built-in files.
 *
 * <p>A template is data, never code. It only names things Studio already does: a canvas shape, clips on the main
 * track (each from a slot), a blend between them, fades at the ends, text boxes, a song with fades, and a visualiser
 * (a VisLab look or the classic one) over the song. Each slot carries a stand-in file shipped with the template; a
 * slot the person leaves empty keeps its stand-in, copied into the new project. The template itself is never
 * changed: {@link TemplatePlan} reads it and makes a fresh plan every time.</p>
 *
 * <p>Words may be {@code "@string/<name>"} references (built-ins keep their words in {@code strings_templates.xml});
 * the screen resolves them. File paths are relative to the template's home: the app's {@code assets/} folder for a
 * built-in, the pack's folder for a pack's. A path that could leave that home is refused.</p>
 */
public final class TemplateSpec {

    public static final String FORMAT = "joy.template/1";
    /** The pack socket templates plug into (job PACK-1). */
    public static final String SOCKET = "template";

    /** What a slot holds. */
    public enum Kind {
        VIDEO, PICTURE, SONG;

        static Kind of(String s) {
            if (s == null) return null;
            switch (s.toLowerCase(Locale.ROOT)) {
                case "video": return VIDEO;
                case "picture": return PICTURE;
                case "song": return SONG;
                default: return null;
            }
        }
    }

    /** A placeholder the person replaces. */
    public static final class Slot {
        public final String id;
        public final Kind kind;
        /** Shown on the slot's row and as the clip's name ("Your video"). */
        public final String label;
        /** The stand-in file, relative to the template's home. */
        public final String standIn;
        /** How long a still (a picture, or a video slot's stand-in) stays on screen. */
        public final long stillMs;

        Slot(String id, Kind kind, String label, String standIn, long stillMs) {
            this.id = id;
            this.kind = kind;
            this.label = label;
            this.standIn = standIn;
            this.stillMs = stillMs;
        }
    }

    /** A text box. Positions are fractions of the frame; {@code toMs < 0} means "to the end". */
    public static final class Text {
        public final String text;
        /** The field's label when the person may type their own words before making the project; null = fixed. */
        public final String field;
        public final float x, y, size;
        public final int color;
        public final boolean bold;
        /** A box behind the words (0 = none). */
        public final int box;
        public final String align;
        public final long fromMs, toMs;

        Text(String text, String field, float x, float y, float size, int color, boolean bold, int box,
             String align, long fromMs, long toMs) {
            this.text = text;
            this.field = field;
            this.x = x;
            this.y = y;
            this.size = size;
            this.color = color;
            this.bold = bold;
            this.box = box;
            this.align = align;
            this.fromMs = fromMs;
            this.toMs = toMs;
        }
    }

    /** A blend at every join of the main track. */
    public static final class Blend {
        public final String type;
        public final long ms;

        Blend(String type, long ms) {
            this.type = type;
            this.ms = ms;
        }
    }

    /** The song under the film. */
    public static final class Music {
        public final String slot;
        public final long fadeInMs, fadeOutMs;
        /** The last still on the track lasts as long as the song (a cover picture under a visualiser). */
        public final boolean stretch;

        Music(String slot, long fadeInMs, long fadeOutMs, boolean stretch) {
            this.slot = slot;
            this.fadeInMs = fadeInMs;
            this.fadeOutMs = fadeOutMs;
            this.stretch = stretch;
        }
    }

    /** A visualiser over the song: a VisLab look by id, or the classic style when {@code look} is null. */
    public static final class Visualizer {
        public final String look;
        public final float x, y, w, h;

        Visualizer(String look, float x, float y, float w, float h) {
            this.look = look;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
        }
    }

    /** A template file that cannot be used, and why (in plain words, for the log and the test). */
    public static final class Bad extends Exception {
        public Bad(String why) {
            super(why);
        }
    }

    /** The blend kinds Studio has (Transition.Type); anything else is refused. */
    static final Set<String> BLENDS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "CROSS_DISSOLVE", "WIPE_LEFT", "WIPE_RIGHT", "WIPE_UP", "WIPE_DOWN",
            "PUSH_LEFT", "PUSH_RIGHT", "PUSH_UP", "PUSH_DOWN")));
    /** Canvas shapes Studio names itself ({@code Shape.studioCanvas}). */
    static final Set<String> CANVASES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "16:9", "9:16", "1:1", "4:3", "3:4", "4:5", "21:9")));

    public final String id, name, about, canvas;
    public final List<Slot> slots;
    /** Slot ids on the main track, in order. */
    public final List<String> track;
    public final Blend between;
    public final long fadeInMs, fadeOutMs;
    public final List<Text> texts;
    public final Music music;
    public final Visualizer visualizer;
    /** The file's own text, kept so a test can prove nothing ever changes it. */
    public final String source;

    private TemplateSpec(String id, String name, String about, String canvas, List<Slot> slots, List<String> track,
                         Blend between, long fadeInMs, long fadeOutMs, List<Text> texts, Music music,
                         Visualizer visualizer, String source) {
        this.id = id;
        this.name = name;
        this.about = about;
        this.canvas = canvas;
        this.slots = Collections.unmodifiableList(slots);
        this.track = Collections.unmodifiableList(track);
        this.between = between;
        this.fadeInMs = fadeInMs;
        this.fadeOutMs = fadeOutMs;
        this.texts = Collections.unmodifiableList(texts);
        this.music = music;
        this.visualizer = visualizer;
        this.source = source;
    }

    /** The same template under another id (a pack's template whose id a built-in already has). */
    public TemplateSpec withId(String newId) {
        return new TemplateSpec(newId, name, about, canvas, new ArrayList<>(slots), new ArrayList<>(track), between,
                fadeInMs, fadeOutMs, new ArrayList<>(texts), music, visualizer, source);
    }

    /** The slot with this id, or null. */
    public Slot slot(String slotId) {
        for (Slot s : slots) if (s.id.equals(slotId)) return s;
        return null;
    }

    /** Studio's canvas key for {@link #canvas} ("9:16" -> "9_16"). */
    public String canvasKey() {
        return canvas.replace(':', '_');
    }

    /** The frame's width over its height. */
    public float aspect() {
        String[] p = canvas.split(":");
        return Float.parseFloat(p[0]) / Float.parseFloat(p[1]);
    }

    /** Reads and checks a template file. */
    public static TemplateSpec parse(String json) throws Bad {
        JsonObject o;
        try {
            JsonElement e = JsonParser.parseString(json);
            if (!e.isJsonObject()) throw new Bad("not a JSON object");
            o = e.getAsJsonObject();
        } catch (RuntimeException e) {
            throw new Bad("not readable JSON");
        }
        if (!FORMAT.equals(str(o, "format"))) throw new Bad("format is not " + FORMAT);
        String id = str(o, "id");
        if (id == null || !id.matches("[a-z0-9][a-z0-9._-]{0,63}")) throw new Bad("missing or odd id");
        String name = str(o, "name");
        if (name == null || name.trim().isEmpty()) throw new Bad("no name");
        String canvas = str(o, "canvas");
        if (canvas == null || !CANVASES.contains(canvas)) throw new Bad("unknown canvas " + canvas);

        Map<String, Slot> slots = new LinkedHashMap<>();
        JsonArray sa = arr(o, "slots");
        if (sa == null || sa.size() == 0) throw new Bad("no slots");
        for (JsonElement se : sa) {
            if (!se.isJsonObject()) throw new Bad("a slot is not an object");
            JsonObject s = se.getAsJsonObject();
            String sid = str(s, "id");
            if (sid == null || !sid.matches("[a-z0-9_-]{1,32}")) throw new Bad("odd slot id " + sid);
            if (slots.containsKey(sid)) throw new Bad("two slots called " + sid);
            Kind kind = Kind.of(str(s, "kind"));
            if (kind == null) throw new Bad("slot " + sid + " has an unknown kind");
            String label = str(s, "label");
            if (label == null) throw new Bad("slot " + sid + " has no label");
            String standIn = safePath(str(s, "standIn"), "slot " + sid);
            long stillMs = Math.round(num(s, "seconds", 4.0) * 1000.0);
            if (kind != Kind.SONG && (stillMs < 500 || stillMs > 600_000)) throw new Bad("slot " + sid + " length out of range");
            slots.put(sid, new Slot(sid, kind, label, standIn, stillMs));
        }

        List<String> track = new ArrayList<>();
        JsonArray ta = arr(o, "track");
        if (ta == null || ta.size() == 0) throw new Bad("nothing on the track");
        for (JsonElement te : ta) {
            String sid = te.isJsonPrimitive() ? te.getAsString() : null;
            Slot s = sid == null ? null : slots.get(sid);
            if (s == null) throw new Bad("track names an unknown slot " + sid);
            if (s.kind == Kind.SONG) throw new Bad("a song cannot go on the picture track: " + sid);
            if (track.contains(sid)) throw new Bad("slot " + sid + " is on the track twice");
            track.add(sid);
        }

        Blend between = null;
        JsonObject b = obj(o, "between");
        if (b != null) {
            String type = str(b, "type");
            if (type == null || !BLENDS.contains(type)) throw new Bad("unknown blend " + type);
            long ms = Math.round(num(b, "ms", 600));
            if (ms < 100 || ms > 5000) throw new Bad("blend length out of range");
            between = new Blend(type, ms);
        }

        List<Text> texts = new ArrayList<>();
        JsonArray xa = arr(o, "texts");
        if (xa != null) {
            for (JsonElement xe : xa) {
                if (!xe.isJsonObject()) throw new Bad("a text is not an object");
                JsonObject t = xe.getAsJsonObject();
                String words = str(t, "text");
                if (words == null || words.isEmpty()) throw new Bad("a text has no words");
                String align = str(t, "align");
                if (align == null) align = "CENTER";
                if (!Arrays.asList("CENTER", "LEFT", "RIGHT").contains(align)) throw new Bad("odd align " + align);
                long from = Math.round(num(t, "fromMs", 0));
                long to = Math.round(num(t, "toMs", -1));
                if (from < 0 || (to >= 0 && to <= from)) throw new Bad("text times out of order");
                texts.add(new Text(words, str(t, "field"), frac(t, "x", 0.5f), frac(t, "y", 0.5f),
                        clamp((float) num(t, "size", 0.08), 0.01f, 0.5f), colour(str(t, "color"), 0xFFFFFFFF),
                        t.has("bold") && t.get("bold").getAsBoolean(), colour(str(t, "box"), 0), align, from, to));
            }
        }

        Music music = null;
        JsonObject m = obj(o, "music");
        if (m != null) {
            String sid = str(m, "slot");
            Slot s = sid == null ? null : slots.get(sid);
            if (s == null || s.kind != Kind.SONG) throw new Bad("music must name a song slot");
            music = new Music(sid, Math.max(0, Math.round(num(m, "fadeInMs", 0))),
                    Math.max(0, Math.round(num(m, "fadeOutMs", 0))), m.has("stretch") && m.get("stretch").getAsBoolean());
        }
        for (Slot s : slots.values()) {
            boolean used = track.contains(s.id) || (music != null && music.slot.equals(s.id));
            if (!used) throw new Bad("slot " + s.id + " is never used");
        }

        Visualizer viz = null;
        JsonObject v = obj(o, "visualizer");
        if (v != null) {
            if (music == null) throw new Bad("a visualiser needs a song");
            String look = str(v, "look");
            if (look != null && !look.matches("[a-z0-9][a-z0-9._-]{0,63}")) throw new Bad("odd look id");
            viz = new Visualizer(look, frac(v, "x", 0.5f), frac(v, "y", 0.78f),
                    clamp((float) num(v, "w", 0.85), 0.05f, 1f), clamp((float) num(v, "h", 0.22), 0.05f, 1f));
        }

        return new TemplateSpec(id, name, str(o, "about") == null ? "" : str(o, "about"), canvas,
                new ArrayList<>(slots.values()), track, between, Math.max(0, Math.round(num(o, "fadeInMs", 0))),
                Math.max(0, Math.round(num(o, "fadeOutMs", 0))), texts, music, viz, json);
    }

    /** A path inside the template's home, or Bad: no leading slash, no "..", no drive or scheme, no backslash. */
    static String safePath(String p, String who) throws Bad {
        if (p == null || p.isEmpty()) throw new Bad(who + " has no stand-in file");
        if (p.startsWith("/") || p.contains("\\") || p.contains(":") || p.contains("//")) throw new Bad(who + ": unsafe path " + p);
        for (String part : p.split("/")) {
            if (part.equals("..") || part.equals(".") || part.isEmpty()) throw new Bad(who + ": unsafe path " + p);
        }
        return p;
    }

    private static String str(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : null;
    }

    private static double num(JsonObject o, String k, double dflt) {
        JsonElement e = o.get(k);
        try {
            return e != null && e.isJsonPrimitive() ? e.getAsDouble() : dflt;
        } catch (RuntimeException ex) {
            return dflt;
        }
    }

    private static float frac(JsonObject o, String k, float dflt) {
        return clamp((float) num(o, k, dflt), 0f, 1f);
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static JsonArray arr(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e != null && e.isJsonArray() ? e.getAsJsonArray() : null;
    }

    private static JsonObject obj(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e != null && e.isJsonObject() ? e.getAsJsonObject() : null;
    }

    /** "#RRGGBB" or "#AARRGGBB"; anything else is the fallback. */
    static int colour(String hex, int dflt) {
        if (hex == null || !hex.matches("#([0-9a-fA-F]{6}|[0-9a-fA-F]{8})")) return dflt;
        long v = Long.parseLong(hex.substring(1), 16);
        if (hex.length() == 7) v |= 0xFF000000L;
        return (int) v;
    }
}
