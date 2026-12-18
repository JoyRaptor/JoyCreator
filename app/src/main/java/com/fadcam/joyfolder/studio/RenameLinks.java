package com.fadcam.joyfolder.studio;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.util.ArrayList;
import java.util.Map;

/**
 * LIB-m3 (owner, 12-17): when a Library file is renamed or moved, everything saved that names it follows in the same
 * step, so a project or look that used it still opens. Pure (Gson only; {@code tools/jvm-harness/run-renamelinks.sh}).
 *
 * <p>A saved thing names a folder file in one of three ways, all handled here:</p>
 * <ul>
 *   <li>a link ({@code content://…/document/primary%3AJoy%20Creator%2FClips%2Fx.mp4}, {@code file://…}, a path): Studio
 *       projects' clips and pictures, VisLab looks' {@code "image"}. Matched by the file, not the spelling
 *       ({@link Key}: {@link StudioMirror#usageKey}), replaced by the new link;</li>
 *   <li>the bare folder path ({@code "Imports/pic.jpg"}): TextLab looks' {@code "photo"};</li>
 *   <li>{@code "joy:Imports/pic.jpg"}: a project's folder copy.</li>
 * </ul>
 * Nothing else is touched: a string that only contains the name stays as it is.
 */
public final class RenameLinks {

    /** A project folder copy's link to a folder file (as {@code StudioMirror.JOY}). */
    static final String JOY = "joy:";

    private RenameLinks() {}

    /** One spelling for one file, whichever way it was linked. */
    public interface Key {
        String of(String ref);
    }

    private static final Gson OUT = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /**
     * The JSON with every mention of the renamed file pointed at its new place, or null when nothing in it named the
     * file (the caller then leaves the file alone).
     *
     * @param oldRef the file's link before the rename (null when there is none, e.g. no folder link form)
     * @param newRef its link now
     */
    public static String rewrite(String json, String fromRel, String toRel, String oldRef, String newRef, Key key) {
        JsonElement root;
        try {
            root = JsonParser.parseString(json);
        } catch (RuntimeException notJson) {
            return null;
        }
        final String oldKey = oldRef == null || newRef == null ? null : key.of(oldRef);
        final boolean[] hit = {false};
        walk(root, s -> {
            String to = null;
            if (s.equals(fromRel)) to = toRel;
            else if (s.equals(JOY + fromRel)) to = JOY + toRel;
            else if (oldKey != null && looksLikeLink(s) && oldKey.equals(key.of(s))) to = newRef;
            if (to == null || to.equals(s)) return s;
            hit[0] = true;
            return to;
        });
        return hit[0] ? OUT.toJson(root) : null;
    }

    /**
     * The remembered moves (original's key to its link now) after {@code oldRef} became {@code newRef}: anything that
     * was remembered as living at {@code oldRef} now lives at {@code newRef} (a rename after a rename); {@code oldRef}
     * itself is written down; and an entry for {@code newRef} is dropped, so renaming back (Undo) can never send a
     * link round in a circle.
     */
    public static void follow(Map<String, String> moved, String oldRef, String newRef, Key key) {
        String oldKey = key.of(oldRef), newKey = key.of(newRef);
        for (Map.Entry<String, String> e : moved.entrySet()) {
            if (oldKey.equals(key.of(e.getValue()))) e.setValue(newRef);
        }
        moved.remove(newKey);
        if (!oldKey.equals(newKey)) moved.put(oldKey, newRef);
    }

    static boolean looksLikeLink(String s) {
        return s.startsWith("content://") || s.startsWith("file://") || (s.startsWith("/") && s.indexOf('/', 1) > 0);
    }

    private interface Fn {
        String apply(String s);
    }

    private static void walk(JsonElement el, Fn fn) {
        if (el == null || el.isJsonNull()) return;
        if (el.isJsonObject()) {
            JsonObject o = el.getAsJsonObject();
            for (Map.Entry<String, JsonElement> e : new ArrayList<>(o.entrySet())) {
                JsonElement v = e.getValue();
                if (v.isJsonPrimitive() && v.getAsJsonPrimitive().isString()) {
                    String s = v.getAsString(), r = fn.apply(s);
                    if (!r.equals(s)) o.add(e.getKey(), new JsonPrimitive(r));
                } else {
                    walk(v, fn);
                }
            }
        } else if (el.isJsonArray()) {
            JsonArray a = el.getAsJsonArray();
            for (int i = 0; i < a.size(); i++) {
                JsonElement v = a.get(i);
                if (v.isJsonPrimitive() && v.getAsJsonPrimitive().isString()) {
                    String s = v.getAsString(), r = fn.apply(s);
                    if (!r.equals(s)) a.set(i, new JsonPrimitive(r));
                } else {
                    walk(v, fn);
                }
            }
        }
    }
}
