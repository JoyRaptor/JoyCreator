package com.fadcam.ui.library;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * The person's project tags: what {@code Tags.json} at the top of the Joy Creator folder holds. Pure Java
 * (Gson only), so every rule here is tested on a plain JVM ({@code tools/jvm-harness/run-librarytags.sh}).
 *
 * <p>The file is meant to be read and changed by hand:</p>
 * <pre>
 * {
 *   "about": "Your project tags. ...",
 *   "projects": [
 *     { "name": "Beach day", "tags": ["holiday", "kids"], "id": "..." }
 *   ]
 * }
 * </pre>
 * <p>A project is found by its {@code id} first, so a rename anywhere (the Studio's title, a file manager)
 * keeps its tags; an entry typed by hand with no id is found by the project's name. The name in an entry
 * with an id is only there to make the file readable, and is refreshed whenever the app writes that entry.
 * Also accepted by hand: {@code "projects": {"Beach day": ["holiday"]}} and a single tag written as a
 * string. Anything it cannot use is skipped, never fatal: a file that is not JSON at all reads as no
 * tags, and {@link #readable()} says so, so the caller can keep the broken copy before writing.</p>
 */
public final class ProjectTags {

    /** Longest tag kept; longer ones are cut, so a chip never runs off the screen. */
    public static final int MAX_TAG = 32;

    static final String ABOUT = "Your project tags. Change them here or in the Library (hold a project, then Tags)."
            + " Each project is listed by name with its tags. The id lets the app find a project after a rename;"
            + " leave it out when you add a project by hand and its name is used instead.";

    /** One project's line. */
    static final class Entry {
        String id;
        String name;
        private String nameRead, folded;
        final List<String> tags = new ArrayList<>();

        Entry(String id, String name) {
            this.id = id;
            this.name = name == null ? "" : name;
        }

        /** Its name as names are compared, folded once: a long hand-typed list is asked for every project. */
        String folded() {
            if (nameRead != name) {
                folded = LibraryFilter.fold(name);
                nameRead = name;
            }
            return folded;
        }
    }

    private final List<Entry> entries = new ArrayList<>();
    private boolean readable = true;

    // ── reading and writing the file ─────────────────────────────────────────

    /** Never throws. Empty or missing text is a fresh, readable store. */
    public static ProjectTags parse(String json) {
        ProjectTags t = new ProjectTags();
        if (json == null || json.trim().isEmpty()) return t;
        JsonElement root = lenient(json);
        // A trailing comma before } or ] is the commonest slip in a hand edit: forgiven too.
        if (root == null) root = lenient(json.replaceAll(",(\\s*[}\\]])", "$1"));
        if (root == null) {
            t.readable = false;
            return t;
        }
        JsonElement projects = root != null && root.isJsonObject() ? root.getAsJsonObject().get("projects") : null;
        if (root == null || !root.isJsonObject()) {
            t.readable = false;
            return t;
        }
        if (projects != null && projects.isJsonArray()) {
            for (JsonElement el : projects.getAsJsonArray()) {
                if (!el.isJsonObject()) continue;
                JsonObject o = el.getAsJsonObject();
                String id = string(o.get("id"));
                String name = string(o.get("name"));
                if ((id == null || id.isEmpty()) && (name == null || name.isEmpty())) continue;
                t.addEntry(id, name, tagsOf(o.get("tags")));
            }
        } else if (projects != null && projects.isJsonObject()) {
            for (Map.Entry<String, JsonElement> e : projects.getAsJsonObject().entrySet()) {
                t.addEntry(null, e.getKey(), tagsOf(e.getValue()));
            }
        }
        return t;
    }

    /** Gson's forgiving reader (comments, single quotes, unquoted names); null when even that fails. */
    @SuppressWarnings("deprecation")
    private static JsonElement lenient(String json) {
        try {
            JsonReader r = new JsonReader(new StringReader(json));
            r.setLenient(true);
            JsonElement el = JsonParser.parseReader(r);
            return el == null || el.isJsonNull() ? null : el;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void addEntry(String id, String name, List<String> tags) {
        Entry e = new Entry(id == null || id.isEmpty() ? null : id, name);
        for (String tag : tags) addTo(e.tags, tag);
        entries.add(e);
    }

    private static String string(JsonElement el) {
        return el != null && el.isJsonPrimitive() ? el.getAsString().trim() : null;
    }

    private static List<String> tagsOf(JsonElement el) {
        List<String> out = new ArrayList<>();
        if (el == null || el.isJsonNull()) return out;
        if (el.isJsonPrimitive()) {
            out.add(el.getAsString());
        } else if (el.isJsonArray()) {
            for (JsonElement t : el.getAsJsonArray()) if (t.isJsonPrimitive()) out.add(t.getAsString());
        }
        return out;
    }

    /** False when the file had text that is not JSON (or not an object): its contents could not be used. */
    public boolean readable() {
        return readable;
    }

    /** The whole file, pretty, entries with no tags left out. */
    public String toJson() {
        JsonObject root = new JsonObject();
        root.addProperty("about", ABOUT);
        JsonArray list = new JsonArray();
        for (Entry e : entries) {
            if (e.tags.isEmpty()) continue;
            JsonObject o = new JsonObject();
            o.addProperty("name", e.name);
            JsonArray tags = new JsonArray();
            for (String t : e.tags) tags.add(t);
            o.add("tags", tags);
            if (e.id != null) o.addProperty("id", e.id);
            list.add(o);
        }
        root.add("projects", list);
        return new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(root) + "\n";
    }

    // ── asking ───────────────────────────────────────────────────────────────

    /**
     * The tags of the project with this id and name, sorted as a person would read them. The entry with
     * the same id wins; failing that, an entry with no id and the same name (case and accents ignored).
     */
    public List<String> tagsOf(String id, String name) {
        Entry e = find(id, name);
        if (e == null) return Collections.emptyList();
        return sorted(e.tags);
    }

    private static List<String> sorted(List<String> tags) {
        List<String> out = new ArrayList<>(tags);
        out.sort(LibraryFilter::naturalCompare);
        return out;
    }

    /** The name a project's entry is matched by: its stored name (the card may show its video's file name). */
    public static String nameFor(LibraryItem it) {
        return it.searchAlias != null && !it.searchAlias.trim().isEmpty() ? it.searchAlias : it.name;
    }

    /** Put each project's tags on its Library card; everything else keeps none. */
    public void applyTo(List<LibraryItem> items) {
        // The same finding as tagsOf, from two lists made once: thousands of projects ask here in a row.
        Map<String, Entry> byId = new java.util.HashMap<>(), byName = new java.util.HashMap<>();
        for (Entry e : entries) {
            if (e.id != null) byId.putIfAbsent(e.id, e);
            else if (!e.folded().isEmpty()) byName.putIfAbsent(e.folded(), e);
        }
        for (LibraryItem it : items) {
            if (it.kind != LibraryKind.PROJECTS || it.projectId == null) continue;
            Entry e = byId.get(it.projectId);
            if (e == null && !byName.isEmpty()) e = byName.get(LibraryFilter.fold(nameFor(it).trim()));
            List<String> t = e == null ? Collections.<String>emptyList() : sorted(e.tags);
            it.tags = t.isEmpty() ? Collections.<String>emptyList() : Collections.unmodifiableList(t);
        }
    }

    /** Every tag used anywhere, each once, sorted. */
    public List<String> allTags() {
        Map<String, String> byFold = new TreeMap<>();
        for (Entry e : entries) for (String t : e.tags) byFold.putIfAbsent(LibraryFilter.fold(t), t);
        List<String> out = new ArrayList<>(byFold.values());
        out.sort(LibraryFilter::naturalCompare);
        return out;
    }

    // ── changing (each call is one press in the app) ────────────────────────

    /** Add one tag; returns false when it was empty or already there. */
    public boolean add(String id, String name, String tag) {
        String clean = clean(tag);
        if (clean.isEmpty()) return false;
        Entry e = findOrMake(id, name);
        e.name = name == null ? e.name : name;
        return addTo(e.tags, clean);
    }

    /** Remove one tag (case and accents ignored); returns false when the project did not have it. */
    public boolean remove(String id, String name, String tag) {
        Entry e = find(id, name);
        if (e == null) return false;
        String f = LibraryFilter.fold(clean(tag));
        for (int i = 0; i < e.tags.size(); i++) {
            if (LibraryFilter.fold(e.tags.get(i)).equals(f)) {
                e.tags.remove(i);
                if (id != null) e.id = id;
                if (e.tags.isEmpty()) entries.remove(e);
                return true;
            }
        }
        return false;
    }

    /** A project was renamed: its entry follows (by id, or by its old name when it had none). */
    public boolean renamed(String id, String oldName, String newName) {
        Entry e = find(id, oldName);
        if (e == null || newName == null || newName.trim().isEmpty()) return false;
        e.name = newName.trim();
        if (id != null) e.id = id;
        return true;
    }

    // ── rules ────────────────────────────────────────────────────────────────

    /** A tag as kept: spaces trimmed and run together, at most {@link #MAX_TAG} characters. */
    public static String clean(String tag) {
        if (tag == null) return "";
        String s = tag.trim().replaceAll("\\s+", " ");
        if (s.startsWith("#")) s = s.substring(1).trim();   // "#holiday" typed out of habit
        if (s.length() > MAX_TAG) s = s.substring(0, MAX_TAG).trim();
        return s;
    }

    private static boolean addTo(List<String> tags, String tag) {
        String clean = clean(tag);
        if (clean.isEmpty()) return false;
        String f = LibraryFilter.fold(clean);
        for (String t : tags) if (LibraryFilter.fold(t).equals(f)) return false;
        tags.add(clean);
        return true;
    }

    private Entry find(String id, String name) {
        if (id != null) {
            for (Entry e : entries) if (id.equals(e.id)) return e;
        }
        String f = LibraryFilter.fold(name == null ? "" : name.trim());
        if (f.isEmpty()) return null;
        for (Entry e : entries) {
            if (e.id == null && e.folded().equals(f)) return e;
        }
        return null;
    }

    private Entry findOrMake(String id, String name) {
        Entry e = find(id, name);
        if (e == null) {
            e = new Entry(id, name);
            entries.add(e);
        } else if (id != null) {
            e.id = id;   // an entry typed by hand gets the project's id the first time the app writes it
        }
        return e;
    }

    @Override
    public String toString() {
        return String.format(Locale.ROOT, "ProjectTags(%d entries)", entries.size());
    }
}
