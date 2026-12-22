package com.fadcam.joyfolder;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/** The file references inside a project's JSON, and changing them. No Android types. */
public final class ProjectRefs {
    public interface Rewriter {
        String apply(String value) throws IOException;
    }

    private ProjectRefs() {}

    /**
     * The same rewriter, asked once per file. A project names its recording once for every piece it was cut into, and each
     * answer costs a listing of that recording's whole folder through Android's document provider: on the owner's Note 20
     * (12-21) one save's folder copy took 5 to 73 seconds. The answer cannot change within one pass.
     */
    public static Rewriter once(Rewriter fn) {
        Map<String, String> known = new HashMap<>();
        return value -> {
            String r = known.get(value);
            if (r == null) {
                r = fn.apply(value);
                known.put(value, r);
            }
            return r;
        };
    }

    /** Visit every string in the JSON that looks like a file reference, replacing it in place. */
    public static void rewrite(JsonElement el, Rewriter fn) throws IOException {
        if (el == null || el.isJsonNull()) return;
        if (el.isJsonObject()) {
            JsonObject o = el.getAsJsonObject();
            for (Map.Entry<String, JsonElement> e : new ArrayList<>(o.entrySet())) {
                JsonElement v = e.getValue();
                if (v.isJsonPrimitive() && v.getAsJsonPrimitive().isString()) {
                    String s = v.getAsString();
                    if (looksLikeReference(s)) {
                        String r = fn.apply(s);
                        if (!r.equals(s)) o.add(e.getKey(), new JsonPrimitive(r));
                    }
                } else {
                    rewrite(v, fn);
                }
            }
        } else if (el.isJsonArray()) {
            JsonArray a = el.getAsJsonArray();
            for (int i = 0; i < a.size(); i++) {
                JsonElement v = a.get(i);
                if (v.isJsonPrimitive() && v.getAsJsonPrimitive().isString()) {
                    String s = v.getAsString();
                    if (looksLikeReference(s)) {
                        String r = fn.apply(s);
                        if (!r.equals(s)) a.set(i, new JsonPrimitive(r));
                    }
                } else {
                    rewrite(v, fn);
                }
            }
        }
    }

    public static boolean looksLikeReference(String s) {
        return s.startsWith("project://") || s.startsWith("file://") || s.startsWith("content://")
                || s.startsWith("joy:") || (s.startsWith("/") && s.length() > 1 && s.indexOf('/', 1) > 0 && !s.contains("\n"));
    }
}
