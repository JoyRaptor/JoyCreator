package com.fadcam.ui.player.edit;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * The player toolkit's edits as a recipe on the original (PTK-r, owner 12-18, the Photos / Lightroom model): each
 * quick edit is a step appended to its source's recipe; the original file is never touched and no copy is made per
 * tweak. Undo and redo walk the recipe; "Revert to original" turns every step off (and is undone like any edit).
 *
 * <p>One readable JSON file for the whole app ({@link EditStackStore} keeps it in the Joy Creator folder's hidden
 * folder, so an uninstall never loses the edits). Pure Java, tested on the JVM ({@code run-recipeedit.sh}).</p>
 */
public final class EditStack {

    /** One edit: the tool, its slider values and where the playhead was. */
    public static final class Step {
        public final String id;
        public final Map<String, Double> values;
        /** A chosen file ("file" its uri, "name" its name) or typed words ("words"); usually empty. */
        public final Map<String, String> texts;
        public final double playheadS;

        public Step(String id, Map<String, Double> values, double playheadS) { this(id, values, null, playheadS); }

        public Step(String id, Map<String, Double> values, Map<String, String> texts, double playheadS) {
            this.texts = Collections.unmodifiableMap(new TreeMap<>(texts == null ? Collections.emptyMap() : texts));
            this.id = id;
            this.values = Collections.unmodifiableMap(new TreeMap<>(values == null ? Collections.emptyMap() : values));
            this.playheadS = playheadS;
        }

        /** A stable text of the step (sorted values, fixed decimals): what a fingerprint is made of. */
        String key() {
            StringBuilder b = new StringBuilder(id).append('@').append(String.format(Locale.ROOT, "%.3f", playheadS));
            for (Map.Entry<String, Double> e : values.entrySet())
                b.append(';').append(e.getKey()).append('=').append(String.format(Locale.ROOT, "%.4f", e.getValue()));
            // the length goes first, so no words can pass for another step's
            for (Map.Entry<String, String> e : texts.entrySet())
                b.append(";#").append(e.getKey()).append('=').append(e.getValue().length()).append(':').append(e.getValue());
            return b.toString();
        }
    }

    private static final class Entry {
        final List<Step> steps = new ArrayList<>();
        /** How many of {@link #steps} are on; the rest are undone, waiting for a redo. */
        int on;
        long changed;
    }

    private final Map<String, Entry> bySource = new LinkedHashMap<>();

    /** True when this file plays with at least one edit on. */
    public boolean edited(String key) {
        Entry e = bySource.get(key);
        return e != null && e.on > 0;
    }

    /** The steps that are on, oldest first. */
    public List<Step> steps(String key) {
        Entry e = bySource.get(key);
        return e == null ? new ArrayList<>() : new ArrayList<>(e.steps.subList(0, e.on));
    }

    /** Every file with a recipe (on or undone). */
    public List<String> sources() { return new ArrayList<>(bySource.keySet()); }

    /** A new edit: it goes on top, and any undone steps above it are dropped. */
    public void add(String key, Step s, long now) {
        Entry e = bySource.computeIfAbsent(key, k -> new Entry());
        while (e.steps.size() > e.on) e.steps.remove(e.steps.size() - 1);
        e.steps.add(s);
        e.on = e.steps.size();
        e.changed = now;
    }

    public boolean undo(String key) {
        Entry e = bySource.get(key);
        if (e == null || e.on == 0) return false;
        e.on--;
        return true;
    }

    public boolean canRedo(String key) {
        Entry e = bySource.get(key);
        return e != null && e.on < e.steps.size();
    }

    public boolean redo(String key) {
        if (!canRedo(key)) return false;
        bySource.get(key).on++;
        return true;
    }

    /** Back to the original: every step off. Redo turns them back on one at a time. */
    public void revert(String key) {
        Entry e = bySource.get(key);
        if (e != null) e.on = 0;
    }

    /** How many steps "revert" turned off, so its Undo can turn them all back on in one press. */
    public int onCount(String key) {
        Entry e = bySource.get(key);
        return e == null ? 0 : e.on;
    }

    /** Turns the first {@code n} steps on (the undo of a revert). */
    public void setOn(String key, int n) {
        Entry e = bySource.get(key);
        if (e != null) e.on = Math.max(0, Math.min(n, e.steps.size()));
    }

    /** The fingerprint of the whole recipe that is on: the render cache only serves a render made from it. */
    public String fingerprint(String key) {
        Entry e = bySource.get(key);
        return fingerprint(key, e == null ? 0 : e.on);
    }

    /** The fingerprint of the first {@code n} steps that are on. */
    public String fingerprint(String key, int n) {
        Entry e = bySource.get(key);
        return e == null ? fingerprintOf(new ArrayList<>()) : fingerprintOf(e.steps.subList(0, Math.min(n, e.on)));
    }

    /** The fingerprint of these steps ("original" for none). */
    public static String fingerprintOf(List<Step> steps) {
        StringBuilder b = new StringBuilder();
        for (Step s : steps) b.append(s.key()).append('|');
        return steps.isEmpty() ? "original" : Long.toHexString(fnv(b.toString())) + "-" + steps.size();
    }

    /** A Library rename or move: the recipe follows the file. */
    public void renamed(String from, String to) {
        Entry e = bySource.remove(from);
        if (e != null) bySource.put(to, e);
    }

    public void forget(String key) { bySource.remove(key); }

    /** Two sets of recipes become one: a file in both keeps the recipe that was edited last. */
    public void takeNewer(EditStack o) {
        for (Map.Entry<String, Entry> me : o.bySource.entrySet()) {
            Entry mine = bySource.get(me.getKey());
            if (mine == null || mine.changed < me.getValue().changed) bySource.put(me.getKey(), me.getValue());
        }
    }

    /** Recent work only: the files least recently edited go past this many. */
    public void trim(int max) {
        while (bySource.size() > max) {
            String oldest = null;
            long t = Long.MAX_VALUE;
            for (Map.Entry<String, Entry> me : bySource.entrySet())
                if (me.getValue().changed < t) { t = me.getValue().changed; oldest = me.getKey(); }
            bySource.remove(oldest);
        }
    }

    // ── the file ────────────────────────────────────────────────────────────

    /** Readable: one file to a block, one step to a line. */
    public String toJson() {
        StringBuilder b = new StringBuilder("{\n  \"version\": 1,\n  \"edits\": {");
        boolean first = true;
        for (Map.Entry<String, Entry> me : bySource.entrySet()) {
            Entry e = me.getValue();
            b.append(first ? "\n" : ",\n").append("    ").append(JSONObject.quote(me.getKey()))
                    .append(": {\"on\": ").append(e.on).append(", \"changed\": ").append(e.changed).append(", \"steps\": [");
            for (int i = 0; i < e.steps.size(); i++) {
                Step s = e.steps.get(i);
                JSONObject o = new JSONObject();
                try {
                    o.put("tool", s.id);
                    o.put("at", s.playheadS);
                    JSONObject v = new JSONObject();
                    for (Map.Entry<String, Double> ve : s.values.entrySet()) v.put(ve.getKey(), ve.getValue());
                    o.put("values", v);
                    if (!s.texts.isEmpty()) o.put("texts", new JSONObject(s.texts));
                } catch (JSONException ignored) { }
                b.append(i == 0 ? "\n" : ",\n").append("      ").append(o.toString());
            }
            b.append(e.steps.isEmpty() ? "]}" : "\n    ]}");
            first = false;
        }
        return b.append(first ? "}\n}\n" : "\n  }\n}\n").toString();
    }

    /** Never throws: a missing or damaged file is no recipes. */
    public static EditStack parse(String text) {
        EditStack s = new EditStack();
        if (text == null || text.trim().isEmpty()) return s;
        try {
            JSONObject edits = new JSONObject(text).optJSONObject("edits");
            if (edits == null) return s;
            for (Iterator<String> it = edits.keys(); it.hasNext(); ) {
                String key = it.next();
                JSONObject o = edits.optJSONObject(key);
                if (o == null) continue;
                Entry e = new Entry();
                JSONArray steps = o.optJSONArray("steps");
                for (int i = 0; steps != null && i < steps.length(); i++) {
                    JSONObject st = steps.optJSONObject(i);
                    if (st == null || st.optString("tool", "").isEmpty()) continue;
                    Map<String, Double> v = new TreeMap<>();
                    JSONObject vo = st.optJSONObject("values");
                    if (vo != null) for (Iterator<String> vk = vo.keys(); vk.hasNext(); ) {
                        String n = vk.next();
                        v.put(n, vo.optDouble(n, 0));
                    }
                    Map<String, String> tx = new TreeMap<>();
                    JSONObject to = st.optJSONObject("texts");
                    if (to != null) for (Iterator<String> tk = to.keys(); tk.hasNext(); ) {
                        String n = tk.next();
                        tx.put(n, to.optString(n, ""));
                    }
                    e.steps.add(new Step(st.optString("tool"), v, tx, st.optDouble("at", 0)));
                }
                e.on = Math.max(0, Math.min(o.optInt("on", e.steps.size()), e.steps.size()));
                e.changed = o.optLong("changed", 0);
                s.bySource.put(key, e);
            }
        } catch (JSONException | RuntimeException ex) {
            return new EditStack();
        }
        return s;
    }

    private static long fnv(String s) {
        long h = 0xcbf29ce484222325L;
        for (int i = 0; i < s.length(); i++) { h ^= s.charAt(i); h *= 0x100000001b3L; }
        return h;
    }
}
