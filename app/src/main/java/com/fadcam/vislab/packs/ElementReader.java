package com.fadcam.vislab.packs;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.joyfolder.PackFolders;
import com.fadcam.vislab.model.VisKnob;
import com.fadcam.vislab.model.VisType;
import com.fadcam.vislab.model.VisTypes;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Reads one {@code vis-element} entry of a Joy pack (W1-P038). The entry's file (for example
 * {@code elements/glowgrid.viselement.json}) is one layer type in {@code assets/vislab/types.json} format plus its
 * {@code id}, with {@code frag} naming the shader file from the pack's top:
 *
 * <pre>{"id": "glowgrid", "label": "Glow grid", "about": "...", "draw": "fullscreen", "frag": "elements/glowgrid.frag",
 *  "res": 1, "params": [{"id": "speed", "label": "Speed", "slot": "0x", "min": 0, "max": 3, "def": 1, "rate": true}]}</pre>
 *
 * Only {@code fullscreen} elements come in packs: the other kinds are engines with Java behind them. Every knob reads
 * a slot of the 48-float knob block, once. Anything else is refused with a reason for the log; nothing here is shown
 * to the person. Pure Java (Gson, the VisLab model and the pack folder rules): tested on a plain JVM.
 */
public final class ElementReader {

    /** The type entry file is small; anything bigger is not one. */
    public static final int MAX_ENTRY_BYTES = 16 * 1024;
    /** Knobs one element may have (the editor stays usable; the block holds 48). */
    public static final int MAX_KNOBS = 24;
    /** Choices one knob may offer. */
    public static final int MAX_OPTIONS = 16;
    /** Fields that ask for an engine a pack cannot bring. */
    private static final String[] ENGINE_FIELDS = {"vert", "sim", "step", "depositVert", "depositFrag", "diffuse", "instances", "verts"};

    /** Reads a file of the pack, by its path from the pack's top. */
    public interface Files {
        @NonNull String read(@NonNull String packPath) throws IOException;
    }

    /** An element, or why there is none. */
    public static final class Result {
        @Nullable public final PackElement element;
        @Nullable public final String reason;

        private Result(@Nullable PackElement element, @Nullable String reason) {
            this.element = element;
            this.reason = reason;
        }

        static Result no(@NonNull String why) {
            return new Result(null, why);
        }
    }

    private ElementReader() {}

    /**
     * @param fileLabel the entry file's name without its ending: the element's id when the entry has none
     */
    @NonNull
    public static Result read(@NonNull String packId, @NonNull String packName, @NonNull String fileLabel,
                              @NonNull String entryText, @NonNull Files files) {
        if (entryText.getBytes(StandardCharsets.UTF_8).length > MAX_ENTRY_BYTES) return Result.no("the element file is too large");
        JsonObject o;
        try {
            JsonElement root = JsonParser.parseString(entryText);
            if (!root.isJsonObject()) return Result.no("the element file is not a layer type");
            o = root.getAsJsonObject();
        } catch (RuntimeException e) {
            return Result.no("the element file could not be read");
        }
        String original = o.toString();
        String draw = str(o, "draw");
        String kind = str(o, "kind");
        for (String k : new String[]{draw, kind}) {
            if (k != null && !VisType.DRAW_FULLSCREEN.equals(k.trim().toLowerCase(Locale.ROOT))) {
                return Result.no("only fullscreen elements can come in packs; this one is \"" + k + "\"");
            }
        }
        for (String f : ENGINE_FIELDS) if (o.has(f)) return Result.no("it asks for an engine part (\"" + f + "\") packs cannot bring");
        String frag = str(o, "frag");
        if (frag == null || frag.trim().isEmpty()) return Result.no("it names no shader file (\"frag\")");
        if (PackFolders.entryPath("pack", frag) == null) return Result.no("its shader file points outside the pack");
        String source;
        try {
            source = files.read(frag.trim());
        } catch (IOException | RuntimeException e) {
            return Result.no("its shader file could not be read");
        }
        String bad = ShaderRules.problem(source);
        if (bad != null) return Result.no(bad);

        String localId = ElementIds.slug(str(o, "id") != null ? str(o, "id") : fileLabel);
        String typeId = ElementIds.typeId(packId, localId);
        String hash = ElementHash.of(source, original);
        String fragName = ElementIds.shaderName(typeId, hash);
        JsonObject entry = o.deepCopy();
        entry.remove("id");
        entry.remove("kind");
        entry.remove("maps");   // built-in types only: a pack brings one shader
        entry.addProperty("draw", VisType.DRAW_FULLSCREEN);
        entry.addProperty("frag", fragName);
        entry.addProperty("family", "pack");
        if (str(o, "label") == null) entry.addProperty("label", fileLabel);
        if (o.has("res")) {
            JsonElement r = o.get("res");
            float res = r.isJsonPrimitive() && r.getAsJsonPrimitive().isNumber() ? r.getAsFloat() : 1f;
            entry.addProperty("res", Math.max(0.25f, Math.min(1f, Float.isNaN(res) ? 1f : res)));
        }
        if (o.has("params") && !o.get("params").isJsonArray()) return Result.no("its knobs (\"params\") are not a list");
        int listed = o.has("params") ? o.getAsJsonArray("params").size() : 0;
        VisType t = VisTypes.typeFromEntry(typeId, entry);
        if (t == null) return Result.no("its layer type could not be read");
        String knobs = knobProblem(t, listed);
        if (knobs != null) return Result.no(knobs);
        return new Result(new PackElement(packId, packName, localId, typeId, fragName, source, hash, t), null);
    }

    /** Null when every knob reads its own valid slot. */
    @Nullable
    static String knobProblem(@NonNull VisType t, int listed) {
        if (t.knobs.size() != listed) return "one of its knobs could not be read";
        if (t.knobs.size() > MAX_KNOBS) return "it has more than " + MAX_KNOBS + " knobs";
        Set<String> ids = new HashSet<>();
        Set<Integer> slots = new HashSet<>();
        for (VisKnob k : t.knobs) {
            if (!ids.add(k.id)) return "two knobs are called \"" + k.id + "\"";
            if (k.slot < 0) return "knob \"" + k.id + "\" has no slot the shader can read (\"0x\" .. \"11w\")";
            if (!slots.add(k.slot)) return "two knobs read the same slot";
            if (!(k.min <= k.max) || Float.isInfinite(k.min) || Float.isInfinite(k.max)) return "knob \"" + k.id + "\" has no usable range";
            if (k.options != null && (k.options.length == 0 || k.options.length > MAX_OPTIONS)) return "knob \"" + k.id + "\" offers too many or no choices";
        }
        return null;
    }

    @Nullable
    private static String str(@NonNull JsonObject o, @NonNull String k) {
        JsonElement e = o.get(k);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : null;
    }
}
