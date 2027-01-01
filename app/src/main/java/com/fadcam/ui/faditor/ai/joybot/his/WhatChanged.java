package com.fadcam.ui.faditor.ai.joybot.his;

import com.fadcam.ui.faditor.ai.joybot.his.ProjectDelta.Op;
import com.fadcam.ui.faditor.ai.joybot.his.UndoWords.Part;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** One save of his in the person's words: cuts, a transcript, a title by its name ({@link UndoWords}). */
final class WhatChanged {

    private final JSONObject before, after;
    private final List<Op> ops;
    private final Map<String, Part> found = new LinkedHashMap<>();

    WhatChanged(JSONObject before, JSONObject after, List<Op> ops) {
        this.before = before.optJSONObject("timeline") == null ? new JSONObject() : before.optJSONObject("timeline");
        this.after = after.optJSONObject("timeline") == null ? new JSONObject() : after.optJSONObject("timeline");
        this.ops = ops;
    }

    /** Empty when he changed something that has no plain name. */
    List<Part> parts() {
        Set<String> pieces = cuts();
        boolean length = !found.isEmpty();   // the rest of the film moves along with a cut, a clip or a speed
        for (Op op : ops) if (op.list().equals("clips") && (op.path.size() == 3 && op.kind != Op.SET || op.last().equals("speedMultiplier"))) length = true;
        boolean along = length;              // so do the bookmarks and regions, and a region whose film is gone goes with it
        for (Op op : ops) if (op.list().equals("clips") && op.path.size() == 2 && op.kind == Op.ORDER) along = true;
        if (along) for (Op op : ops) if (op.kind != Op.ADD && marks(op)) op.rides = true;
        for (Op op : ops) if (op.kind == Op.ADD && !op.derived()) added(op, pieces);
        for (Op op : ops) if (op.kind == Op.IN && op.last().equals(ProjectDelta.REFS) && !pieces.contains(op.thing())) count("transcript", 1, "", op.thing());
        for (Op op : ops) if (op.kind == Op.DEL && !op.derived()) deleted(op, pieces);
        for (Op op : ops) if (op.kind == Op.IN && op.last().equals(ProjectDelta.MARKS)) count("marker", 1, "", null);
        for (Op op : ops) if (op.kind == Op.OUT && op.last().equals(ProjectDelta.MARKS)) count("marker delete", 1, "", null);
        for (Op op : ops) {
            String what = op.path.get(0).equals(ProjectDelta.PINS) ? "marker" : op.path.get(0).equals(ProjectDelta.REGIONS) ? "region" : null;
            if (what != null && op.path.size() == 2 && op.kind == Op.ADD) count(what, 1, "", op.thing());
            if (what != null && op.path.size() == 2 && op.kind == Op.DEL && !op.rides) count(what + " delete", 1, "", op.thing());
        }
        for (Op op : ops) if (captionsOn(op) && !found.containsKey("captions")) count("captions", 1, "", null);
        for (Op op : ops) {
            if (op.derived()) continue;
            if (ProjectDelta.TIMES.contains(op.last()) && length) op.rides = true;
            if (op.kind == Op.IN || op.kind == Op.OUT || op.path.size() == 3 && (op.kind == Op.ADD || op.kind == Op.DEL)) continue;
            if (op.rides || length && (op.kind == Op.ORDER || op.last().equals("inPointMs") || op.last().equals("outPointMs"))) continue;
            String noun = changed(op);
            if (noun != null) count(noun, 1, nameOf(op), op.thing());
        }
        return new ArrayList<>(found.values());
    }

    private static boolean marks(Op op) {
        String in = op.path.get(0);
        return in.equals(ProjectDelta.PINS) || in.equals(ProjectDelta.REGIONS) || in.equals(ProjectDelta.LOOP);
    }

    private void count(String noun, int n, String name, String id) {
        Part p = found.get(noun);
        if (p != null && id != null && p.ids.contains(id)) return;
        if (p == null) found.put(noun, p = new Part(noun, n, UndoWords.shortName(name)));
        else {
            Part q = new Part(noun, p.count + n, "");
            q.ids.addAll(p.ids);
            found.put(noun, p = q);
        }
        if (id != null && !id.isEmpty()) p.ids.add(id);
    }

    // ── Cuts: what is left of each film, before and after ────────────────────────────────────────────────────

    /** Counts the cuts, and tells which clips are only pieces of one that was there. */
    private Set<String> cuts() {
        Set<String> pieces = new HashSet<>();
        int cuts = 0, splits = 0, trims = 0;
        for (String list : new String[]{"clips", "audioClips"}) {
            Map<String, JSONObject> was = ProjectDelta.byId(before.optJSONArray(list)), now = ProjectDelta.byId(after.optJSONArray(list));
            Map<String, List<long[]>> a = kept(was, null), b = kept(now, a.keySet());
            for (Map.Entry<String, List<long[]>> e : b.entrySet()) {
                List<long[]> old = a.get(e.getKey()), left = e.getValue();
                int fresh = 0;
                for (Map.Entry<String, JSONObject> c : now.entrySet()) {
                    if (was.containsKey(c.getKey()) || !e.getKey().equals(c.getValue().optString("sourceUri")) || c.getValue().has("generatedSource")) continue;
                    if (length(left) > length(old) + 1) continue;   // more of it than before: a copy, not a piece
                    pieces.add(c.getKey());
                    fresh++;
                }
                int gone = 0, ends = 0;
                for (long[] g : minus(old, left)) {
                    boolean end = false;
                    for (long[] o : old) end |= Math.abs(g[0] - o[0]) < 2 || Math.abs(g[1] - o[1]) < 2;
                    if (end) ends++;
                    gone++;
                }
                if (gone > 0 && gone == ends && fresh == 0) trims += gone;
                else if (gone > 0) cuts += gone;
                else if (fresh > 0) splits += Math.max(1, of(now, e.getKey()) - of(was, e.getKey()));
                for (String id : was.keySet()) {
                    if (!now.containsKey(id) && e.getKey().equals(was.get(id).optString("sourceUri"))) pieces.add(id);
                }
            }
        }
        if (cuts > 0) alongWith(pieces);
        if (cuts + trims > 0 && (cuts > 0 || trims > 1)) count("cut", cuts + trims, "", null);
        else if (trims == 1) count("trim", 1, "", null);
        if (splits > 0) count("split", splits, "", null);
        return pieces;
    }

    /** A picture-in-picture that talks is cut with the sound: its pieces are the same cut, not a picture added and one deleted. */
    private void alongWith(Set<String> pieces) {
        Map<String, JSONObject> was = ProjectDelta.byId(before.optJSONArray("overlayClips")), now = ProjectDelta.byId(after.optJSONArray("overlayClips"));
        Map<String, List<long[]>> a = kept(was, null), b = kept(now, a.keySet());
        for (Map.Entry<String, List<long[]>> e : b.entrySet()) {
            if (minus(a.get(e.getKey()), e.getValue()).isEmpty() || !minus(e.getValue(), a.get(e.getKey())).isEmpty()) continue;   // nothing gone, or more of it
            for (Map<String, JSONObject> side : java.util.Arrays.asList(was, now)) {
                for (Map.Entry<String, JSONObject> c : side.entrySet()) {
                    if (was.containsKey(c.getKey()) != now.containsKey(c.getKey()) && e.getKey().equals(c.getValue().optString("sourceUri"))) pieces.add(c.getKey());
                }
            }
        }
    }

    /** How many clips of this film. */
    private static int of(Map<String, JSONObject> clips, String src) {
        int n = 0;
        for (JSONObject c : clips.values()) if (src.equals(c.optString("sourceUri")) && !c.has("generatedSource")) n++;
        return n;
    }

    /** The stretches of each film that are on the timeline. */
    private static Map<String, List<long[]>> kept(Map<String, JSONObject> clips, Set<String> only) {
        Map<String, List<long[]>> out = new HashMap<>();
        for (JSONObject c : clips.values()) {
            String src = c.optString("sourceUri");
            if (src.isEmpty() || c.has("generatedSource") || c.optBoolean("imageClip") || only != null && !only.contains(src)) continue;
            List<long[]> l = new ArrayList<>();
            l.add(new long[]{c.optLong("inPointMs"), c.optLong("outPointMs")});
            JSONArray r = c.optJSONArray("removedSpans");
            List<long[]> holes = new ArrayList<>();
            for (int i = 0; r != null && i < r.length(); i++) {
                JSONArray s = r.optJSONArray(i);
                if (s != null) holes.add(new long[]{s.optLong(0), s.optLong(1)});
            }
            l = minus(l, holes);
            if (out.containsKey(src)) out.get(src).addAll(l); else out.put(src, l);
        }
        return out;
    }

    private static long length(List<long[]> l) {
        long n = 0;
        for (long[] s : l) n += s[1] - s[0];
        return n;
    }

    private static List<long[]> minus(List<long[]> from, List<long[]> less) {
        List<long[]> out = new ArrayList<>(from);
        for (long[] x : less) {
            List<long[]> next = new ArrayList<>();
            for (long[] s : out) {
                if (x[1] <= s[0] || x[0] >= s[1]) {
                    next.add(s);
                    continue;
                }
                if (x[0] - s[0] > 1) next.add(new long[]{s[0], x[0]});
                if (s[1] - x[1] > 1) next.add(new long[]{x[1], s[1]});
            }
            out = next;
        }
        return out;
    }

    // ── New things, things deleted, things changed ───────────────────────────────────────────────────────────

    private void added(Op op, Set<String> pieces) {
        String id = op.last().substring(1), in = op.path.get(op.path.size() - 2);
        JSONObject o = ProjectDelta.byId(listOf(after, op)).get(id);
        if (in.equals("cards")) {
            count(op.path.contains("audioFx") ? "sound effect" : "effect", 1, "", id);
        } else if (op.path.size() == 3 && op.list().equals("transitions")) {
            count("transition", 1, "", id);
        } else if (op.path.size() == 3 && !pieces.contains(id)) {
            count(kind(op.list(), o), 1, name(o), id);
        }
    }

    private void deleted(Op op, Set<String> pieces) {
        String id = op.last().substring(1);
        if (op.path.size() == 3 && op.list().equals("transitions")) {
            if (!found.containsKey("cut")) count("transition delete", 1, "", id);   // it went with the clip it was on
        } else if (op.path.size() == 3 && !pieces.contains(id)) {
            count("delete", 1, name((JSONObject) op.was), id);
        }
    }

    private static JSONArray listOf(JSONObject timeline, Op op) {
        Object o = op.path.size() > 2 && op.path.get(0).equals("timeline") ? ProjectDelta.find(timeline, op.path.subList(1, op.path.size() - 1)) : null;
        return o instanceof JSONArray ? (JSONArray) o : null;
    }

    private static String kind(String list, JSONObject o) {
        if (o == null) return "layer";
        if (o.has("generatedSource")) return "slide";
        switch (list) {
            case "clips": return o.optBoolean("imageClip") ? "picture" : "clip";
            case "overlayClips": return o.optBoolean("imageClip") ? "picture" : "clip";
            case "audioClips": return "sound";
            case "textOverlays": return !o.optString("imageUri").isEmpty() ? "picture" : o.has("timer") ? "timer" : "title";
            case "waveformOverlays": return "visualizer";
            case "spriteOverlays": return "sprite";
            case "adjustmentLayers": return "adjustment layer";
            case "pathItems": return "path";
            case "linkGroups": return "link";
            default: return "layer";
        }
    }

    /** What the person calls it: a title's words, a clip's name; "" without one. */
    static String name(JSONObject o) {
        if (o == null) return "";
        for (String k : new String[]{"text", "name", "label", "displayName"}) if (!o.isNull(k) && !o.optString(k).trim().isEmpty()) return o.optString(k).trim();
        return "";
    }

    private String nameOf(Op op) {
        JSONObject o = ProjectDelta.byId(after.optJSONArray(op.list())).get(op.thing());
        if (op.last().equals("text") || op.last().equals("name")) o = ProjectDelta.byId(before.optJSONArray(op.list())).get(op.thing());
        return name(o);
    }

    private static boolean captionsOn(Op op) {
        return op.kind == Op.SET && (op.last().equals("captionsEnabled") || op.last().equals("enabled") && op.path.contains("captionBindings"))
                && op.now.equals("true");
    }

    /** The plain name of a change to something that was there already; null without one. */
    private String changed(Op op) {
        if (captionsOn(op)) return null;
        String k = op.last(), at = UndoWords.join("/", op.path);
        if (at.contains("captionBindings") || at.contains("/caption")) return found.containsKey("captions") || found.containsKey("transcript") ? null : "caption change";
        if (op.path.get(0).equals(ProjectDelta.POOL)) return found.containsKey("cut") || found.containsKey("delete") ? null : "transcript change";
        if (k.equals("activeTranscript")) return null;
        if (at.contains("audioFx") || k.equals("voiceFx") || k.contains("leanSound")) return "sound change";
        if (at.contains("/fx/") || k.equals("fx") || at.contains("effectStack")) return found.containsKey("effect") ? null : "effect change";
        if (op.path.get(0).equals(ProjectDelta.PINS)) return op.kind == Op.SET ? "marker change" : null;
        if (op.path.get(0).equals(ProjectDelta.REGIONS)) return op.kind == Op.SET ? "region change" : null;
        if (op.path.get(0).equals(ProjectDelta.LOOP)) return found.containsKey("region delete") ? null : "loop change";
        if (op.path.get(0).equals("exportSettings")) return "export change";
        if (op.path.get(0).equals("canvasPreset")) return "shape change";
        if (op.path.get(0).equals("name")) return "project name";
        if (op.path.get(0).equals("spriteSheets")) return "sprite change";
        if (op.list().equals("transitions") || op.list().equals("clipsOverlapAtTransitions")) return "transition change";
        if (op.kind == Op.ORDER) return "new order";
        if (k.equals("text")) return "wording change";
        if (k.equals("timer") || op.path.contains("timer")) return "timer change";
        if (k.equals("wrapEm") || k.equals("fitWidth")) return "line change";
        if (k.equals("rippleMode")) return "gap change";
        if (k.equals("layerOrder")) return "layer order change";
        if (k.equals("name") || k.equals("label")) return "new name";
        if (k.startsWith("volume") || k.equals("audioMuted") || k.equals("muted") || k.equals("overlayAudioEnabled")) return "volume change";
        if (k.startsWith("masterFade") || k.contains("FadeIn") || k.contains("FadeOut") || k.startsWith("fade")) return "fade change";
        if (k.startsWith("speed") || k.equals("pitchCompensation")) return "speed change";
        if (k.startsWith("crop")) return "crop change";
        if (k.startsWith("color") || k.contains("Color") || k.contains("gradient")) return "colour change";
        if (k.contains("font") || k.equals("bold") || k.equals("italic")) return "font change";
        if (k.contains("opacity") || k.contains("Opacity") || k.contains("alpha")) return "see-through change";
        if (k.startsWith("rotation") || k.startsWith("flip")) return "turn change";
        if (k.startsWith("size") || k.startsWith("scale") || k.equals("zoomLevel")) return "size change";
        if (k.startsWith("center") || k.startsWith("zoomCenter") || k.equals("anchor") || k.equals("layerId")) return "place change";
        if (ProjectDelta.TIMES.contains(k) || k.equals("inPointMs") || k.equals("outPointMs") || k.startsWith("loop")) return "timing change";
        if (k.startsWith("objHidden")) return "hidden layer";
        if (k.startsWith("objLocked")) return "locked layer";
        if (k.contains("lend")) return "blend change";
        if (at.contains("ransform") || at.contains("keys") || at.contains("Anim") || at.contains("puppet") || at.contains("mesh")) return "movement change";
        if (at.contains("compositing")) return "mask change";
        return null;
    }
}
