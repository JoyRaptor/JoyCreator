package cc.joycreator.avatar.scene;

import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.CharacterFile;
import cc.joycreator.avatar.file.FormatCheck;
import cc.joycreator.avatar.perform.Take;
import cc.joycreator.avatar.perform.TakeVoiceFile;
import cc.joycreator.avatar.perform.TakeVoiceFile;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reading and writing a scene file, {@code <Name>.scene.json} ({@code joycreator.scene/1}, AVA_FORMAT.md B3): the scene itself, the
 * takes of its characters, the pictures it carries, and (when it travels) every character inside it. Reading upgrades the carried
 * characters to the newest version and runs every rule of the format; a damaged file is reported in plain sentences and not opened.
 * The pilot reads and writes the very same file (tools/avatarlab, {@code scene.toJson} / {@code scene.open}).
 */
public final class SceneFile {
    private SceneFile() {
    }

    /** What a scene file holds, apart from the scene itself. */
    public static final class Parsed {
        public Scene scene;
        /** A take per cast item id. */
        public final Map<String, Take> takes = new LinkedHashMap<>();
        /** The voice a cast item's take carries in the file ({rate, n, wav}), by cast item id: read-only here (the pilot writes it; a Take object does not hold it). */
        public final Map<String, JSONObject> voices = new LinkedHashMap<>();
        /** The characters that travel with it, by cast item id: whole character files. */
        public final Map<String, JSONObject> characters = new LinkedHashMap<>();
        /** Picture id to its data URL or path, as in a character file. */
        public final Map<String, String> pictures = new LinkedHashMap<>();
        /** What is wrong, in plain sentences (empty = it follows every rule). */
        public final List<String> problems = new ArrayList<>();
        /** Why it does not open, when it does not (null while it does). */
        public CharacterFile.Why why;
        public final List<String> upgraded = new ArrayList<>();
        /** Carried characters that do not follow the format: they stay in the file untouched and are not drawn. */
        public final List<String> unreadable = new ArrayList<>();

        public boolean ok() {
            return scene != null && problems.isEmpty();
        }
    }

    /** Read a scene file's text. Never throws for a damaged file: {@code problems} says what is wrong and {@code scene} is null. */
    public static Parsed read(String text) {
        Parsed p = parse(text);
        if (!p.ok()) p.why = CharacterFile.whyNot(text, CharacterFile.SCENE);
        return p;
    }

    private static Parsed parse(String text) {
        Parsed p = new Parsed();
        try {
            JSONObject doc = new JSONObject(text);
            if (!CharacterFile.SCENE.equals(doc.optString("format", null))) {
                for (FormatCheck.Problem q : FormatCheck.check(doc)) p.problems.add(q.say);
                return p;
            }
            CharacterFile.Upgraded up = CharacterFile.upgradeScene(doc);
            p.upgraded.addAll(up.report);
            fitVoices(up.doc);                                   // a voice that is not as long as its take is padded with silence or trimmed, never a reason for a scene not to open
            JSONObject carriedNow = up.doc.optJSONObject("characters");
            for (FormatCheck.Problem q : FormatCheck.check(up.doc)) {
                String id = q.where == null || !q.where.contains(" › ") ? null : q.where.substring(0, q.where.indexOf(" › "));
                if (id != null && carriedNow != null && carriedNow.has(id)) continue;        // a carried character that cannot be read must not stop the scene from opening
                p.problems.add(q.say);
            }
            if (!p.problems.isEmpty()) return p;
            JSONObject d = up.doc;
            JSONObject takes = d.optJSONObject("takes"), chars = d.optJSONObject("characters"), pics = d.optJSONObject("pictures");
            d.remove("takes");
            d.remove("characters");
            d.remove("pictures");
            for (Iterator<String> it = keys(takes); it.hasNext(); ) {
                String k = it.next();
                JSONObject t = takes.optJSONObject(k);
                if (t != null) {
                    p.takes.put(k, Take.fromJson(t));
                    JSONObject v = t.optJSONObject("voice");
                    if (v != null) p.voices.put(k, v);
                }
            }
            for (Iterator<String> it = keys(chars); it.hasNext(); ) {
                String k = it.next();
                JSONObject c = chars.optJSONObject(k);
                if (c != null) {
                    p.characters.put(k, c);
                    CharacterDoc.letGo(c);
                    if (!FormatCheck.check(c).isEmpty()) p.unreadable.add(k);      // kept as it is; the room leaves it out of the picture
                }
            }
            for (Iterator<String> it = keys(pics); it.hasNext(); ) {
                String k = it.next();
                p.pictures.put(k, pics.optString(k));
            }
            p.scene = new Scene(d);
        } catch (JSONException e) {
            p.problems.add("This is not a scene file: " + e.getMessage());
        }
        return p;
    }

    /**
     * Every take's voice made as long as its take (the format's voice-len rule), in the scene's takes and in the characters it carries: a pass
     * over part of a take, a take cut short or a file from another tool can leave them apart. The writer fits as it saves; this is for what
     * it reads.
     */
    static void fitVoices(JSONObject doc) {
        JSONObject takes = doc.optJSONObject("takes"), chars = doc.optJSONObject("characters");
        for (Iterator<String> it = keys(takes); it.hasNext(); ) fit(takes.optJSONObject(it.next()));
        for (Iterator<String> it = keys(chars); it.hasNext(); ) {
            JSONObject c = chars.optJSONObject(it.next());
            if (c != null) fit(c.optJSONObject("take"));
        }
    }

    private static void fit(JSONObject take) {
        if (take == null || take.optJSONObject("voice") == null || take.optInt("n", 0) <= 0) return;
        try {
            TakeVoiceFile.fit(take, take.optInt("n") / (double) Math.max(1, take.optInt("fps", Take.FPS)));
        } catch (JSONException | RuntimeException ignored) {
            // a voice that cannot be read stays as it is: the format check names it
        }
    }

    private static Iterator<String> keys(JSONObject o) {
        return o == null ? new ArrayList<String>().iterator() : o.keys();
    }

    /**
     * The scene as one document. {@code characters} null = the shelf's characters are named, not copied; otherwise each rides inside
     * (a file that can travel). Pictures are the ones the scene's things name that are not a set that comes with the room.
     */
    public static JSONObject write(Scene s, Map<String, Take> takes, Map<String, JSONObject> characters, Map<String, String> pictures) throws JSONException {
        return write(s, takes, null, characters, pictures);
    }

    /** As above, and {@code voices} (cast item id to the {rate, n, wav} its take carries) are written with their takes, each made as long as its take. */
    public static JSONObject write(Scene s, Map<String, Take> takes, Map<String, JSONObject> voices, Map<String, JSONObject> characters, Map<String, String> pictures) throws JSONException {
        JSONObject o = new JSONObject(s.text());
        if (takes != null) {
            JSONObject t = new JSONObject();
            for (Map.Entry<String, Take> e : takes.entrySet()) {
                if (e.getValue() == null || e.getValue().n <= 0 || s.item(e.getKey()) == null) continue;
                JSONObject tj = e.getValue().toJson();
                JSONObject v = voices == null ? null : voices.get(e.getKey());
                if (v != null) {
                    tj.put("voice", v);
                    TakeVoiceFile.fit(tj, e.getValue().seconds());
                }
                t.put(e.getKey(), tj);
            }
            o.put("takes", t);
        }
        if (characters != null) {
            JSONObject c = new JSONObject();
            for (Map.Entry<String, JSONObject> e : characters.entrySet()) if (s.item(e.getKey()) != null) c.put(e.getKey(), e.getValue());
            o.put("characters", c);
        }
        if (pictures != null) {
            JSONObject pi = new JSONObject();
            java.util.Set<String> named = picturesNamed(s);              // (one that Undo can bring back is the open scene's to remember, not the file's)
            for (Map.Entry<String, String> e : pictures.entrySet()) if (named.contains(e.getKey())) pi.put(e.getKey(), e.getValue());
            o.put("pictures", pi);
        }
        return o;
    }

    /** The pictures the scene's things name: each thing's own and every picture of its loop. A set that comes with the room carries none. */
    static java.util.Set<String> picturesNamed(Scene s) {
        java.util.Set<String> out = new java.util.HashSet<>();
        for (int i = 0; i < s.items().length(); i++) {
            JSONObject it = s.items().optJSONObject(i);
            if (it == null) continue;
            if (!it.has("made")) out.add(it.optString("img", ""));
            org.json.JSONArray frames = it.optJSONArray("frames");
            for (int k = 0; frames != null && k < frames.length(); k++) out.add(frames.optString(k, ""));
        }
        return out;
    }

    /**
     * The characters a scene writes: what the room could read (its current files) laid over what the scene file carried, so a
     * carried character the room could not read is kept exactly as it was instead of being erased by the next save.
     */
    public static Map<String, JSONObject> mergeCharacters(Map<String, JSONObject> read, Map<String, JSONObject> carried) {
        Map<String, JSONObject> out = new LinkedHashMap<>();
        if (carried != null) out.putAll(carried);
        if (read != null) out.putAll(read);
        return out;
    }

    /**
     * The scene with some of it left out (the export sheet's What goes ticks, lane I, checklist item 40): the characters named in
     * {@code leaveOut}, and with {@code noSet} the set (the backdrop, the objects and the foreground). A copy; {@code s} is not touched.
     * A character's close-up shot goes with it. Returns {@code s} itself when nothing is left out.
     */
    public static Scene leaving(Scene s, java.util.Set<String> leaveOut, boolean noSet) throws JSONException {
        if ((leaveOut == null || leaveOut.isEmpty()) && !noSet) return s;
        JSONObject d = new JSONObject(s.text());
        org.json.JSONArray items = d.getJSONArray("items"), keep = new org.json.JSONArray(), cams = d.getJSONArray("cam"), kc = new org.json.JSONArray();
        for (int i = 0; i < items.length(); i++) {
            JSONObject it = items.getJSONObject(i);
            String kind = it.optString("kind");
            boolean cast = "cast".equals(kind);
            boolean out = cast ? leaveOut != null && leaveOut.contains(it.optString("id")) : noSet;
            if (!out) keep.put(it);
        }
        for (int i = 0; i < cams.length(); i++) {
            String shot = cams.getJSONObject(i).optString("shot");
            boolean gone = shot.startsWith("close:") && leaveOut != null && leaveOut.contains(shot.substring(6));
            if (!gone) kc.put(cams.get(i));
        }
        d.put("items", keep).put("cam", kc);
        return new Scene(d);
    }

    /** The readable file name: {@code <Name>.scene.json}, characters the file system dislikes taken out. */
    public static String fileName(String sceneName) {
        String n = sceneName == null ? "" : sceneName.replaceAll("[^\\w\\- ]+", "").trim();
        return (n.isEmpty() ? "scene" : n) + ".scene.json";
    }
}
