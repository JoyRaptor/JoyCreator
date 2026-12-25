package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.Keyframe;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.keyframe.KeyframeTrack;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.HashMap;
import java.util.Map;

/**
 * DOC-1j/k/s: what makes an overlay a Markdown document on the video (owner 12-10). The words live in one {@code .md} or
 * {@code .txt} file in the Joy Creator folder, and that file is the truth: this only names it ({@link #rel}) and says how to
 * show it. Its look (one of the five, or an imported theme file), whether the page's background shows, the text size, and
 * three values that key with the house ‹◆› control:
 * <ul>
 *   <li>{@link #PROGRESS}: how far down the document the window is, 0 (top) to 1 (end). Two keys = two scroll positions,
 *       eased between (the owner's addition);</li>
 *   <li>{@link #ZOOM}: magnifies the page inside the window, about its top centre (1 = the whole width shows);</li>
 *   <li>{@link #ASPECT}: the window's width over its height.</li>
 * </ul>
 * Key times are the item's local ms, like its pose keys; a value at its default is not stored. Android-free so the PC
 * harness reaches it.
 */
public final class DocObject {

    public static final String PROGRESS = "doc_progress";
    public static final String ZOOM = "doc_zoom";
    public static final String ASPECT = "doc_aspect";
    /** A saved web page's marker: a key's value is the sentence it marks from there on ({@code WebPageFile#sentence}). */
    public static final String MARK = "doc_mark";
    /** Every keyable value, in drawer order. */
    public static final String[] VALUES = {PROGRESS, ZOOM, ASPECT};

    /** The look a new document wears (owner 12-10: all five ship, Clean dark first). */
    public static final String DEFAULT_LOOK = "builtin:clean-dark";
    /** A portrait page, as a sheet of paper stands. */
    public static final float DEFAULT_ASPECT = 0.75f;
    public static final float MIN_TEXT = 0.5f, MAX_TEXT = 3f;

    /** The document's path inside the Joy Creator folder. */
    @NonNull public String rel;
    /** A {@code DocLookShelf} key: {@code builtin:<id>} or {@code folder:<path>}. */
    @NonNull public String lookKey = DEFAULT_LOOK;
    /** False: only the words show, over the video (the page's own colour is left out). */
    public boolean background = true;
    /** Text size: 1 = the look as made; 2 = letters twice as big, so half as many words fit on a line. */
    public float textSize = 1f;
    /**
     * DOC-1m: the TextLab look its big headings (# and ##) wear, each drawn once as a still picture; null = plain
     * headings in the page's own look.
     */
    @Nullable public cc.joycreator.textlab.TitleLook headingLook;
    /**
     * DOC-1m: a VisLab look's id drawn behind the words, moving with the sound under the moment ({@code DocVisSound});
     * null = none. VisLab looks are partly see-through: with {@link #background} on they sit on the page's own colour,
     * with it off on the video.
     */
    @Nullable public String visLook;

    /** P120: a web page saved into the project; {@link #rel} is then its file there ("project://assets/web-1.joypage"). */
    public boolean web;
    /** That file on this phone; null when {@link #rel} names none. Not saved: {@link #in} finds it. */
    @Nullable private java.io.File webFile;

    /** A saved web page named {@code name} in {@code projectDir}'s assets. */
    @NonNull
    public static DocObject webPage(@NonNull java.io.File projectDir, @NonNull String name) {
        DocObject d = new DocObject("project://assets/" + name);
        d.web = true;
        d.in(projectDir);
        return d;
    }

    /** The project it is in was read from {@code projectDir}. Only a plain name in its assets is taken. */
    public void in(@NonNull java.io.File projectDir) {
        webFile = web && rel.matches("project://assets/[A-Za-z0-9_-]+\\.joypage") ? new java.io.File(projectDir, rel.substring("project://".length())) : null;
    }

    @Nullable
    public java.io.File webFile() { return webFile; }

    /** The page its Scroll was set on (null: never set, or set before this was kept): Scroll follows its headings. */
    @Nullable private DocPlaces places;

    @NonNull private final KeyframeSet keys = new KeyframeSet();
    /** Static values that differ from their default (used where the value has no keys). */
    @NonNull private final Map<String, Float> statics = new HashMap<>();

    public DocObject(@NonNull String rel) {
        this.rel = rel;
    }

    public static float defaultOf(@NonNull String key) {
        switch (key) {
            case PROGRESS: return 0f;
            case ASPECT: return DEFAULT_ASPECT;
            default: return 1f;
        }
    }

    public static float minOf(@NonNull String key) {
        switch (key) {
            case PROGRESS: case MARK: return 0f;
            case ASPECT: return 0.25f;
            default: return 1f;
        }
    }

    public static float maxOf(@NonNull String key) {
        switch (key) {
            case PROGRESS: return 1f;
            case MARK: return 1e7f;
            case ASPECT: return 4f;
            default: return 4f;
        }
    }

    public static float clamp(@NonNull String key, float v) {
        if (Float.isNaN(v)) return defaultOf(key);
        return Math.max(minOf(key), Math.min(maxOf(key), v));
    }

    /** {@code key}'s value at item-local {@code localMs}: its keys, else its static value; always in range. */
    public float at(@NonNull String key, long localMs) {
        return clamp(key, keys.valueAt(key, localMs, get(key)));
    }

    /** {@code key}'s static value (used where it has no keys). */
    public float get(@NonNull String key) {
        Float v = statics.get(key);
        return v != null ? v : defaultOf(key);
    }

    /** Set {@code key}'s static value, kept in range; its default is not stored. */
    public void set(@NonNull String key, float v) {
        float c = clamp(key, v);
        if (c == defaultOf(key)) statics.remove(key);
        else statics.put(key, c);
    }

    /**
     * Set {@code key} at item-local {@code localMs} the way a drawer row does: a key there once the value has keys (eased),
     * else its static value.
     */
    public void setAt(@NonNull String key, long localMs, float v) {
        KeyframeTrack tr = keys.get(key);
        if (tr != null && !tr.isEmpty()) tr.put(Math.max(0L, localMs), clamp(key, v), Easing.EASE_IN_OUT);
        else set(key, v);
    }

    /** A key on {@code key} at item-local {@code localMs} with value {@code v} (the Outline tab's jump; the ‹◆›'s add). */
    public void keyAt(@NonNull String key, long localMs, float v) {
        keys.getOrCreate(key).put(Math.max(0L, localMs), clamp(key, v), Easing.EASE_IN_OUT);
    }

    /** How long a glide to a heading takes when nothing else says. */
    public static final long GLIDE_MS = 1000L;

    /**
     * The page glides to {@code progress}, arriving at {@code localMs}: it stays where it was until a second before. With
     * a Scroll key later on (a glide already under way), or at the very start, only the place there is set.
     */
    public void glideTo(long localMs, float progress) {
        long from = Math.max(0L, localMs - GLIDE_MS);
        KeyframeTrack tr = keys.get(PROGRESS);
        boolean hold = localMs >= GLIDE_MS / 4;
        if (tr != null) for (Keyframe k : tr.keyframes) if (k.timeMs >= from) hold = false;
        float was = at(PROGRESS, from);
        if (hold) keyAt(PROGRESS, from, was);
        keyAt(PROGRESS, localMs, progress);
    }

    /**
     * How far down {@code l} the window's top is at {@code localMs}, in document px, for a window {@code viewH} tall. The
     * file edited since, or its text made bigger, a key still stands at the words it was put on.
     */
    public float scrollOn(@NonNull com.fadcam.markdoc.DocLayout l, float viewH, long localMs) {
        return scrollOf(at(PROGRESS, localMs), l, viewH);
    }

    private float scrollOf(float p, @NonNull com.fadcam.markdoc.DocLayout l, float viewH) {
        if (places == null || p <= 0f || p >= 1f || places.fits(l)) return com.fadcam.markdoc.DocScroll.atProgress(l, viewH, p);
        float was = Math.max(0f, places.height - viewH * places.width / Math.max(1f, l.width)) * p;
        return com.fadcam.markdoc.DocScroll.clamp(l, viewH, places.on(l, was));
    }

    /**
     * Before Scroll is set on page {@code l}: from here on its places are {@code l}'s. Keys already there are put into the
     * same terms first, each staying at its words.
     */
    public void placeOn(@NonNull com.fadcam.markdoc.DocLayout l) {
        if (places != null && places.fits(l)) return;
        KeyframeTrack tr = keys.get(PROGRESS);
        if (places != null) {
            if (tr != null) for (Keyframe k : tr.keyframes) k.value = shareOn(l, k.value, k.timeMs);
            if (statics.containsKey(PROGRESS)) set(PROGRESS, shareOn(l, get(PROGRESS), 0L));
        }
        places = DocPlaces.of(l);
    }

    private float shareOn(@NonNull com.fadcam.markdoc.DocLayout l, float p, long t) {
        float viewH = l.width / at(ZOOM, t) / at(ASPECT, t);
        return p <= 0f || p >= 1f ? p : com.fadcam.markdoc.DocScroll.progress(l, viewH, scrollOf(p, l, viewH));
    }

    public boolean hasKeys(@NonNull String key) {
        KeyframeTrack tr = keys.get(key);
        return tr != null && !tr.isEmpty();
    }

    /** True when any value moves with time (the export redraws the page each frame then). */
    public boolean isAnimated() {
        for (String k : VALUES) {
            KeyframeTrack tr = keys.get(k);
            if (tr != null && tr.isAnimated()) return true;
        }
        return hasKeys(MARK);
    }

    @NonNull
    public KeyframeSet keys() {
        return keys;
    }

    public void setTextSize(float v) {
        textSize = Float.isNaN(v) ? 1f : Math.max(MIN_TEXT, Math.min(MAX_TEXT, v));
    }

    /**
     * True when the page is laid out with its own colour in it. With a VisLab look the page is laid out clear and the host
     * paints the colour ({@link #underColour}) under the look's picture instead, so the look sits between colour and words.
     */
    public boolean pageColour() {
        return background && visLook == null;
    }

    /** True when the host paints the page's colour under a VisLab look's picture. */
    public boolean underColour() {
        return background && visLook != null;
    }

    @NonNull
    public DocObject copy() {
        DocObject c = new DocObject(rel);
        c.copyFrom(this);
        return c;
    }

    public void copyFrom(@NonNull DocObject o) {
        rel = o.rel;
        web = o.web;
        webFile = o.webFile;
        lookKey = o.lookKey;
        background = o.background;
        textSize = o.textSize;
        headingLook = o.headingLook == null ? null : o.headingLook.copy();
        visLook = o.visLook;
        places = o.places;
        keys.copyFrom(o.keys);
        statics.clear();
        statics.putAll(o.statics);
    }

    @Override
    public boolean equals(@Nullable Object other) {
        if (!(other instanceof DocObject)) return false;
        return toJson().equals(((DocObject) other).toJson());
    }

    @Override
    public int hashCode() {
        return toJson().hashCode();
    }

    @NonNull
    private static String jsonName(@NonNull String key) {
        return key.substring("doc_".length());
    }

    /** {"rel":"Notes/Talk.md","look":"builtin:paper","bg":false,"text":1.5,"head":{TitleLook},"vis":"<VisLab look id>","aspect":1.0,"keys":{prop:[{t,v,e}]}}; defaults left out. */
    @NonNull
    public JsonObject toJson() {
        JsonObject j = new JsonObject();
        j.addProperty("rel", rel);
        if (web) j.addProperty("web", true);
        if (!DEFAULT_LOOK.equals(lookKey)) j.addProperty("look", lookKey);
        if (!background) j.addProperty("bg", false);
        if (textSize != 1f) j.addProperty("text", textSize);
        if (headingLook != null) j.add("head", headingLook.toJson());
        if (visLook != null) j.addProperty("vis", visLook);
        for (String key : VALUES) {
            Float v = statics.get(key);
            if (v != null) j.addProperty(jsonName(key), v);
        }
        if (!keys.isEmpty()) {
            JsonObject k = new JsonObject();
            for (KeyframeTrack tr : keys.tracks()) {
                if (tr.isEmpty()) continue;
                JsonArray arr = new JsonArray();
                for (Keyframe f : tr.keyframes) {
                    JsonObject kj = new JsonObject();
                    kj.addProperty("t", f.timeMs);
                    kj.addProperty("v", f.value);
                    kj.addProperty("e", f.easing.name());
                    arr.add(kj);
                }
                k.add(jsonName(tr.property), arr);
            }
            if (k.size() > 0) j.add("keys", k);
        }
        if (places != null && (hasKeys(PROGRESS) || statics.containsKey(PROGRESS))) j.add("places", places.toJson());
        return j;
    }

    /** Tolerant read of {@link #toJson}: null without a path; anything else unreadable is left at its default. */
    @Nullable
    public static DocObject fromJson(@Nullable JsonObject j) {
        if (j == null || !j.has("rel") || !j.get("rel").isJsonPrimitive()) return null;
        DocObject d = new DocObject(j.get("rel").getAsString());
        // each part on its own: one unreadable value never loses the ones after it
        try { if (j.has("look") && j.get("look").isJsonPrimitive()) d.lookKey = j.get("look").getAsString(); } catch (RuntimeException ignored) { }
        try { if (j.has("bg") && j.get("bg").isJsonPrimitive()) d.background = j.get("bg").getAsBoolean(); } catch (RuntimeException ignored) { }
        try { if (j.has("web") && j.get("web").isJsonPrimitive()) d.web = j.get("web").getAsBoolean(); } catch (RuntimeException ignored) { }
        try { if (j.has("text") && j.get("text").isJsonPrimitive()) d.setTextSize(j.get("text").getAsFloat()); } catch (RuntimeException ignored) { }
        try { if (j.has("vis") && j.get("vis").isJsonPrimitive()) d.visLook = j.get("vis").getAsString(); } catch (RuntimeException ignored) { }
        try { if (j.has("head")) d.headingLook = cc.joycreator.textlab.TitleLook.fromJson(j.get("head")); } catch (RuntimeException ignored) { }
        try { d.places = DocPlaces.fromJson(j.get("places")); } catch (RuntimeException ignored) { }
        for (String key : VALUES) {
            String n = jsonName(key);
            try { if (j.has(n) && j.get(n).isJsonPrimitive()) d.set(key, j.get(n).getAsFloat()); } catch (RuntimeException ignored) { }
        }
        if (j.has("keys") && j.get("keys").isJsonObject()) {
            for (Map.Entry<String, JsonElement> e : j.getAsJsonObject("keys").entrySet()) {
                String prop = "doc_" + e.getKey();
                if (!isValue(prop) || !e.getValue().isJsonArray()) continue;
                for (JsonElement el : e.getValue().getAsJsonArray()) {
                    try {
                        JsonObject kj = el.getAsJsonObject();
                        Easing ease = kj.has("e") ? Easing.fromName(kj.get("e").getAsString()) : Easing.EASE_IN_OUT;
                        d.keys.getOrCreate(prop).put(kj.get("t").getAsLong(), clamp(prop, kj.get("v").getAsFloat()), ease);
                    } catch (RuntimeException ignored) {
                        // one bad key does not lose the others
                    }
                }
            }
        }
        return d;
    }

    private static boolean isValue(@NonNull String prop) {
        for (String v : VALUES) if (v.equals(prop)) return true;
        return MARK.equals(prop);
    }
}
