package com.fadcam.ui.faditor.ai.joybot.his;

import com.fadcam.ui.faditor.markers.MarkerWorkspace;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * What one save changed in a project, piece by piece, so that change alone can be taken back later while everything done
 * since stays (the owner, 12-23: his changes and Joybot's are two different things).
 *
 * <p>A project is its saved JSON. Things with an id (clips, titles, sounds, transcripts, effects) are followed by that id,
 * wherever they have moved to; cuts inside a clip and markers are followed one by one; everything else value by value. Each
 * {@link Op} keeps what was there before, and only a fingerprint of what he left: enough to tell "still as he left it",
 * "already back" and "changed since".</p>
 *
 * <p>Plain org.json, no Android: {@code run-joybot-bench.sh --history} proves it on real projects and real tools.</p>
 */
public final class ProjectDelta {

    /** Where a snapshot carries the project's markers while it is compared (they live beside the project file). */
    public static final String MARKS = "~marks";
    /** The same with their names and colours, the regions, and the one that loops: only while those are what changed (R-ST9). */
    static final String PINS = "~pins", REGIONS = "~regions", LOOP = "~loop";

    /** Written by the app on its own (a slide drawn, a save stamped): never a change of anybody's. */
    private static final Set<String> OWN = new HashSet<>(Arrays.asList("lastModified", "schemaVersion", "createdAt",
            "renderCacheUri", "renderSequenceDir", "renderStateHash", "timelineStartMs", "waveform", "nextSlot"));
    /** Where something stands in time: moved along by a cut or a new clip, not a change in itself. */
    static final Set<String> TIMES = new HashSet<>(Arrays.asList("startMs", "endMs", "offsetMs", "overlayStartMs"));

    private static final String ID = "id";
    /** The transcripts themselves, and each clip's list of the ones it uses (TranscriptPoolCodec). */
    static final String POOL = com.fadcam.ui.faditor.transcript.TranscriptPoolCodec.POOL_KEY,
            REFS = com.fadcam.ui.faditor.transcript.TranscriptPoolCodec.REFS_KEY,
            INLINE = com.fadcam.ui.faditor.transcript.TranscriptPoolCodec.INLINE_KEY;

    private ProjectDelta() { }

    /** One place in the project and what he did there. */
    public static final class Op {
        static final int SET = 0, ADD = 1, DEL = 2, ORDER = 3, IN = 4, OUT = 5;

        final int kind;
        /** Keys, {@code #id} for a thing in a list, {@code @3} for a place in a list. */
        final List<String> path;
        /** SET: the value before (null = there was none). DEL: the thing itself. ORDER: the ids before. IN/OUT: the entry. */
        final Object was;
        /** SET, ADD: the fingerprint of what he left. ORDER: the ids he left, as one text. */
        final String now;
        /** DEL: the id it stood behind, "" for the first. */
        final String behind;
        /** Follows from the rest of the change (a layer moved along by a cut): newer work there wins, and stops nothing. */
        boolean rides;

        Op(int kind, List<String> path, Object was, String now, String behind) {
            this.kind = kind;
            this.path = path;
            this.was = was;
            this.now = now;
            this.behind = behind;
        }

        JSONObject json() throws JSONException {
            JSONObject o = new JSONObject().put("k", kind).put("p", new JSONArray(path));
            if (was != null) o.put("was", was);
            if (now != null) o.put("now", now);
            if (behind != null) o.put("behind", behind);
            if (rides) o.put("rides", true);
            return o;
        }

        static Op of(JSONObject o) {
            List<String> p = new ArrayList<>();
            JSONArray a = o.optJSONArray("p");
            for (int i = 0; a != null && i < a.length(); i++) p.add(a.optString(i));
            Op op = new Op(o.optInt("k"), p, o.opt("was"), o.has("now") ? o.optString("now") : null,
                    o.has("behind") ? o.optString("behind") : null);
            op.rides = o.optBoolean("rides");
            return op;
        }

        /** Lists the app builds itself from the clips and layers: put back where possible, never a reason to stop. */
        boolean derived() {
            if (path.size() < 2) return false;
            // The app keeps the words of a transcript once, for as long as any clip uses them.
            return "timeline".equals(path.get(0)) && "layers".equals(path.get(1)) || wordsKept();
        }

        private boolean wordsKept() { return path.size() == 2 && POOL.equals(path.get(0)) && was == null; }

        String last() { return path.get(path.size() - 1); }

        /** The id of the thing on the timeline this is about ("" for the project itself). */
        String thing() {
            for (String s : path) if (s.startsWith("#")) return s.substring(1);
            return "";
        }

        /** Which of the timeline's lists it is in ("clips", "textOverlays"…), or the project's own key. */
        String list() { return path.get("timeline".equals(path.get(0)) && path.size() > 1 ? 1 : 0); }
    }

    // ── A project ready to compare ───────────────────────────────────────────────────────────────────────────

    /** The project with its blends tied to their clip, not to a number that every cut shifts; {@code marks} may be null. */
    public static JSONObject read(String json, List<Long> marks) throws JSONException {
        JSONObject o = new JSONObject(json);
        JSONObject t = o.optJSONObject("timeline");
        JSONArray blends = t == null ? null : t.optJSONArray("transitions"), clips = t == null ? null : t.optJSONArray("clips");
        for (int i = 0; blends != null && i < blends.length(); i++) {
            JSONObject b = blends.getJSONObject(i);
            int at = b.optInt("clipIndex", -1);
            JSONObject c = clips == null ? null : clips.optJSONObject(at);
            b.remove("clipIndex");
            b.put(ID, "blend:" + (c == null ? "?" + i : c.optString(ID)));
        }
        pool(o, t);
        if (marks != null) o.put(MARKS, new JSONArray(marks));
        return o;
    }

    /** Transcripts once, by name, as a big project is saved: a small one turns into that shape by itself at some cut. */
    private static void pool(JSONObject o, JSONObject t) throws JSONException {
        JSONObject pool = o.optJSONObject(POOL);
        if (pool == null) pool = new JSONObject();
        for (String list : new String[]{"clips", "overlayClips", "audioClips"}) {
            JSONArray a = t == null ? null : t.optJSONArray(list);
            for (int i = 0; a != null && i < a.length(); i++) {
                JSONObject c = a.optJSONObject(i);
                JSONArray words = c == null ? null : c.optJSONArray(INLINE);
                if (words == null) continue;
                JSONArray refs = new JSONArray();
                for (int k = 0; k < words.length(); k++) {
                    JSONObject w = words.getJSONObject(k);
                    String key = w.optString(ID);
                    for (int n = 1; pool.has(key) && !print(pool.opt(key)).equals(print(w)); n++) key = w.optString(ID) + "#" + n;
                    pool.put(key, w);
                    refs.put(key);
                }
                c.remove(INLINE);
                if (!c.has(REFS)) c.put(REFS, refs);
            }
        }
        if (pool.length() > 0) o.put(POOL, pool);
    }

    /** {@link #read} back to the saved shape. A blend whose clip is gone goes with it. */
    public static String write(JSONObject read) throws JSONException {
        JSONObject o = new JSONObject(read.toString());
        for (String k : new String[]{MARKS, PINS, REGIONS, LOOP}) o.remove(k);
        if (o.has(POOL)) {
            o.put("schemaVersion", Math.max(o.optInt("schemaVersion"), com.fadcam.ui.faditor.transcript.TranscriptPoolCodec.MIN_SCHEMA_VERSION));
        }
        JSONObject t = o.optJSONObject("timeline");
        JSONArray blends = t == null ? null : t.optJSONArray("transitions"), clips = t == null ? null : t.optJSONArray("clips");
        if (blends != null) {
            JSONArray kept = new JSONArray();
            for (int c = 0; clips != null && c < clips.length(); c++) {
                String id = "blend:" + clips.getJSONObject(c).optString(ID);
                for (int i = 0; i < blends.length(); i++) {
                    JSONObject b = blends.getJSONObject(i);
                    if (!id.equals(b.optString(ID))) continue;
                    b.remove(ID);
                    kept.put(b.put("clipIndex", c));
                }
            }
            t.put("transitions", kept);
        }
        return o.toString();
    }

    /** Puts the markers and regions into a project that was {@link #read}; by id, so that moving one is one change. */
    static JSONObject with(JSONObject read, MarkerWorkspace.State s) throws JSONException {
        java.util.TreeMap<String, JSONObject> pins = new java.util.TreeMap<>(), regions = new java.util.TreeMap<>();
        for (MarkerWorkspace.Point p : s.points) pins.put(p.id, new JSONObject().put(ID, p.id).put("name", p.name).put("timeMs", p.timeMs).put("color", p.color));
        for (MarkerWorkspace.Region r : s.regions) {
            regions.put(r.id, new JSONObject().put(ID, r.id).put("name", r.name).put("inMs", r.inMs).put("outMs", r.outMs).put("color", r.color).put("export", r.exportEnabled));
        }
        return read.put(PINS, new JSONArray(pins.values())).put(REGIONS, new JSONArray(regions.values()))
                .put(LOOP, s.loopEnabled && s.activeRegionId != null ? s.activeRegionId : "");
    }

    /** What {@link #with} put in, as it stands in {@code read} now; {@code now} is the project's own. Null: none in there. */
    static MarkerWorkspace.State state(JSONObject read, MarkerWorkspace.State now) {
        JSONArray pins = read.optJSONArray(PINS), regions = read.optJSONArray(REGIONS);
        if (pins == null || regions == null) return null;
        MarkerWorkspace.State s = now.copy();
        s.points.clear();
        s.regions.clear();
        for (JSONObject o : byId(pins).values()) {
            MarkerWorkspace.Point p = new MarkerWorkspace.Point(o.optString("name"), o.optLong("timeMs"), o.optInt("color"));
            p.id = o.optString(ID);
            s.points.add(p);
        }
        for (JSONObject o : byId(regions).values()) {
            MarkerWorkspace.Region r = new MarkerWorkspace.Region(o.optString("name"), o.optLong("inMs"), o.optLong("outMs"), o.optInt("color"));
            r.id = o.optString(ID);
            r.exportEnabled = o.optBoolean("export");
            s.regions.add(r);
        }
        String loop = read.optString(LOOP);
        s.loopEnabled = !loop.isEmpty();
        if (s.loopEnabled) s.activeRegionId = loop;
        return s;
    }

    public static List<Long> marks(JSONObject read) {
        JSONArray a = read.optJSONArray(MARKS);
        if (a == null) return null;
        List<Long> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) out.add(a.optLong(i));
        java.util.Collections.sort(out);
        return out;
    }

    // ── What changed ─────────────────────────────────────────────────────────────────────────────────────────

    public static List<Op> between(JSONObject before, JSONObject after) throws JSONException {
        List<Op> out = new ArrayList<>();
        objects(before, after, new ArrayList<>(), out);
        return out;
    }

    private static List<String> at(List<String> path, String more) {
        List<String> p = new ArrayList<>(path);
        p.add(more);
        return p;
    }

    private static void objects(JSONObject a, JSONObject b, List<String> path, List<Op> out) throws JSONException {
        Set<String> keys = new TreeSet<>();
        for (Iterator<String> i = a.keys(); i.hasNext(); ) keys.add(i.next());
        for (Iterator<String> i = b.keys(); i.hasNext(); ) keys.add(i.next());
        boolean drawn = b.has("generatedSource");   // a slide: its film and length follow from drawing it
        for (String k : keys) {
            if (OWN.contains(k) || drawn && ("sourceUri".equals(k) || "sourceDurationMs".equals(k))) continue;
            Object x = a.opt(k), y = b.opt(k);
            List<String> p = at(path, k);
            if (x instanceof JSONObject && y instanceof JSONObject) objects((JSONObject) x, (JSONObject) y, p, out);
            else if ((x == null || x instanceof JSONArray) && (y == null || y instanceof JSONArray) && lists((JSONArray) x, (JSONArray) y, k, p, out)) continue;
            else if (!print(x).equals(print(y))) out.add(new Op(Op.SET, p, x, print(y), null));
        }
    }

    /** False: not a list whose entries can be followed; it is one value. */
    private static boolean lists(JSONArray a, JSONArray b, String key, List<String> path, List<Op> out) throws JSONException {
        if (a == null) a = new JSONArray();
        if (b == null) b = new JSONArray();
        if ("removedSpans".equals(key) || REFS.equals(key) || MARKS.equals(key)) {
            Map<String, Object> x = entries(a), y = entries(b);
            for (String s : y.keySet()) if (!x.containsKey(s)) out.add(new Op(Op.IN, path, y.get(s), null, null));
            for (String s : x.keySet()) if (!y.containsKey(s)) out.add(new Op(Op.OUT, path, x.get(s), null, null));
            return true;
        }
        if (named(a) && named(b)) {
            Map<String, JSONObject> x = byId(a), y = byId(b);
            for (Map.Entry<String, JSONObject> e : y.entrySet()) {
                if (!x.containsKey(e.getKey())) out.add(new Op(Op.ADD, at(path, "#" + e.getKey()), null, print(e.getValue()), null));
            }
            String behind = "";
            for (Map.Entry<String, JSONObject> e : x.entrySet()) {
                if (!y.containsKey(e.getKey())) out.add(new Op(Op.DEL, at(path, "#" + e.getKey()), e.getValue(), null, behind));
                behind = e.getKey();
            }
            List<String> was = new ArrayList<>(x.keySet()), now = new ArrayList<>(y.keySet());
            was.retainAll(y.keySet());
            now.retainAll(x.keySet());
            for (String id : was) objects(x.get(id), y.get(id), at(path, "#" + id), out);
            if (!was.equals(now)) out.add(new Op(Op.ORDER, path, new JSONArray(was), UndoWords.join("\n", now), null));
            return true;
        }
        if (a.length() != b.length()) return false;
        List<Op> each = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            if (!(a.opt(i) instanceof JSONObject) || !(b.opt(i) instanceof JSONObject)) return false;
            objects(a.getJSONObject(i), b.getJSONObject(i), at(path, "@" + i), each);
            if (each.size() > 200) return false;
        }
        out.addAll(each);
        return true;
    }

    private static boolean named(JSONArray a) {
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null || o.optString(ID).isEmpty() || !ids.add(o.optString(ID))) return false;
        }
        return true;
    }

    static Map<String, JSONObject> byId(JSONArray a) {
        Map<String, JSONObject> m = new LinkedHashMap<>();
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null) m.put(o.optString(ID), o);
        }
        return m;
    }

    private static Map<String, Object> entries(JSONArray a) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < a.length(); i++) m.put(String.valueOf(a.opt(i)), a.opt(i));
        return m;
    }

    /** The same text for the same value, whatever order its keys were written in; long ones as a short fingerprint. */
    static String print(Object v) {
        StringBuilder b = new StringBuilder();
        print(v, b);
        if (b.length() <= 64) return b.toString();
        long h = 1125899906842597L;
        for (int i = 0; i < b.length(); i++) h = 31 * h + b.charAt(i);
        return b.length() + ":" + Long.toHexString(h) + ":" + b.toString().hashCode();
    }

    private static void print(Object v, StringBuilder b) {
        if (v == null || v == JSONObject.NULL) {
            b.append('-');
        } else if (v instanceof JSONObject) {
            JSONObject o = (JSONObject) v;
            boolean drawn = o.has("generatedSource");
            Set<String> keys = new TreeSet<>();
            for (Iterator<String> i = o.keys(); i.hasNext(); ) keys.add(i.next());
            b.append('{');
            for (String k : keys) {
                if (OWN.contains(k) || drawn && ("sourceUri".equals(k) || "sourceDurationMs".equals(k))) continue;
                b.append(k).append('=');
                print(o.opt(k), b);
                b.append(';');
            }
            b.append('}');
        } else if (v instanceof JSONArray) {
            JSONArray a = (JSONArray) v;
            b.append('[');
            for (int i = 0; i < a.length(); i++) {
                print(a.opt(i), b);
                b.append(',');
            }
            b.append(']');
        } else if (v instanceof Number) {
            double d = ((Number) v).doubleValue();   // 1 and 1.0 are the same number, and 0.1 read twice is one 0.1
            if (d == Math.rint(d) && Math.abs(d) < 1e15) b.append((long) d);
            else b.append(((Number) v).floatValue());
        } else {
            b.append(v);
        }
    }

    // ── Taking it back ───────────────────────────────────────────────────────────────────────────────────────

    /** What taking a change back did, or would do. */
    public static final class Back {
        /** Places put back. */
        public int done;
        /** Places that are already as they were before him. */
        public int already;
        /** Places somebody has changed since: with any of these the change is not taken back. */
        public final List<Op> since = new ArrayList<>();
        /** Layers moved along by his change and moved again since: they stay where they are now. */
        public final List<Op> kept = new ArrayList<>();
    }

    /** Takes {@code ops} back out of {@code p}, newest first, leaving everything else. Throw {@code p} away when something is in {@link Back#since}. */
    public static Back takeBack(JSONObject p, List<Op> ops) throws JSONException {
        Back out = new Back();
        for (int i = ops.size() - 1; i >= 0; i--) {
            Op op = ops.get(i);
            int did = undo(p, op);
            if (op.derived()) continue;
            if (did > 0) out.done++;
            else if (did == 0) out.already++;
            else if (op.rides) out.kept.add(op);
            else out.since.add(op);
        }
        return out;
    }

    /** 1 put back, 0 already so, -1 something else is there now. */
    private static int undo(JSONObject p, Op op) throws JSONException {
        if (op.wordsKept()) return 0;
        String last = op.last();
        Object in = find(p, op.path.subList(0, op.path.size() - 1));
        if (op.kind == Op.SET) {
            if (!(in instanceof JSONObject)) return 0;   // the thing itself is gone: nothing of his left there
            JSONObject o = (JSONObject) in;
            String now = print(o.opt(last));
            if (now.equals(op.now)) {
                if (op.was == null) o.remove(last);
                else o.put(last, copy(op.was));
                return 1;
            }
            return now.equals(print(op.was)) ? 0 : -1;
        }
        if (op.kind == Op.ADD) {
            int at = in instanceof JSONArray ? indexOf((JSONArray) in, last.substring(1)) : -1;
            if (at < 0) return 0;
            if (!print(((JSONArray) in).opt(at)).equals(op.now)) return -1;
            ((JSONArray) in).remove(at);
            return 1;
        }
        if (op.kind == Op.DEL) {
            Object holds = in != null ? in : find(p, op.path.subList(0, op.path.size() - 2));
            if (in == null && holds instanceof JSONObject) {
                in = new JSONArray();
                ((JSONObject) holds).put(op.path.get(op.path.size() - 2), in);
            }
            if (!(in instanceof JSONArray)) return -1;
            JSONArray a = (JSONArray) in;
            if (indexOf(a, last.substring(1)) >= 0) return 0;
            int at = op.behind.isEmpty() ? 0 : indexOf(a, op.behind) + 1;
            if (at == 0 && !op.behind.isEmpty()) at = a.length();   // the one it stood behind is gone too
            for (int i = a.length(); i > at; i--) a.put(i, a.get(i - 1));
            a.put(at, copy(op.was));
            return 1;
        }
        Object here = find(p, op.path);
        if (op.kind == Op.ORDER) {
            if (!(here instanceof JSONArray)) return 0;
            JSONArray a = (JSONArray) here;
            Map<String, JSONObject> all = byId(a);
            List<String> was = new ArrayList<>(), left = new ArrayList<>(Arrays.asList(op.now.split("\n")));
            for (int i = 0; i < ((JSONArray) op.was).length(); i++) was.add(((JSONArray) op.was).optString(i));
            was.retainAll(all.keySet());
            left.retainAll(all.keySet());
            List<String> now = new ArrayList<>(all.keySet());
            now.retainAll(was);
            if (now.equals(was)) return 0;
            if (!now.equals(left)) return -1;
            int n = 0;
            for (int i = 0; i < a.length(); i++) {
                if (was.contains(a.getJSONObject(i).optString(ID))) a.put(i, all.get(was.get(n++)));
            }
            return 1;
        }
        // One cut in a clip, one marker.
        if (here == null && !(in instanceof JSONObject)) return 0;
        JSONArray a = here instanceof JSONArray ? (JSONArray) here : new JSONArray();
        int at = -1;
        for (int i = 0; i < a.length(); i++) if (String.valueOf(a.opt(i)).equals(String.valueOf(op.was))) at = i;
        if (op.kind == Op.IN) {
            if (at < 0) return 0;
            a.remove(at);
            if (a.length() == 0 && !MARKS.equals(last)) ((JSONObject) in).remove(last);
        } else {
            if (at >= 0) return 0;
            a.put(copy(op.was));
            ((JSONObject) in).put(last, a);
        }
        return 1;
    }

    static Object find(JSONObject p, List<String> path) {
        Object o = p;
        for (String s : path) {
            if (o instanceof JSONArray) {
                JSONArray a = (JSONArray) o;
                o = s.startsWith("#") ? a.opt(indexOf(a, s.substring(1))) : a.opt(Integer.parseInt(s.substring(1)));
            } else if (o instanceof JSONObject) {
                o = ((JSONObject) o).opt(s);
            } else {
                return null;
            }
        }
        return o;
    }

    private static int indexOf(JSONArray a, String id) {
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && id.equals(o.optString(ID))) return i;
        }
        return -1;
    }

    private static Object copy(Object v) throws JSONException {
        return v instanceof JSONObject ? new JSONObject(v.toString()) : v instanceof JSONArray ? new JSONArray(v.toString()) : v;
    }
}
