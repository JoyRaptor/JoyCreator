package cc.joycreator.avatar.ui;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import cc.joycreator.avatar.perform.JoybotReach;
import cc.joycreator.avatar.scene.Scene;
import cc.joycreator.avatar.scene.SceneClock;
import cc.joycreator.avatar.scene.SceneGeometry;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Joybot's hands in the open scene (R-AV2), on the room's thread: who and what is in it, someone brought in, a thing moved or sized, the
 * set, the wind and the haze, the shots, everyone's takes played. Each change is one step of the scene's own Undo.
 */
public final class SceneHands {
    /** What a call refuses with: words for the person. */
    public static final class Not extends RuntimeException {
        Not(String why) {
            super(why);
        }
    }

    private final SceneRoom room;

    public SceneHands(@NonNull SceneRoom room) {
        this.room = room;
    }

    private Scene scene() {
        Scene s = room.scene();
        if (s == null || !room.isOpen()) throw new Not("No scene is open (avatar_scenes lists them; avatar_scene_open opens one, avatar_scene_make makes one).");
        return s;
    }

    private static String quoted(String s) {
        return "“" + s + "”";
    }

    // ── what is there ──

    @NonNull
    public String describe() {
        Scene s = scene();
        StringBuilder b = new StringBuilder("Open: the scene ").append(quoted(s.name())).append(". Set: ").append(setName(s)).append(". Wind ")
                .append(percent(s.doc, "wind", 0.5)).append("%, haze ").append(percent(s.doc, "haze", 0.5)).append("%.");
        List<JSONObject> all = things(s);
        if (all.isEmpty()) b.append(" Nobody is in it yet.");
        for (JSONObject it : all) {
            b.append("\n- ").append(it.optString("name")).append(" (").append(Scene.kindName(it.optString("kind")).toLowerCase(Locale.ROOT)).append("): size ")
                    .append(Math.round(it.optDouble("s", 1) * 100)).append("%");
            if (stands(it)) b.append(", across ").append(across(s, it)).append("%, back ").append(back(s, it)).append("%");
            if (it.optBoolean("flip")) b.append(", flipped");
            if ("obj".equals(it.optString("kind"))) b.append(", sway ").append(percent(it, "sway", 0)).append("%");
            if (it.optString("id").equals(room.selected())) b.append(" [in hand]");
        }
        List<String> shots = new ArrayList<>();
        for (SceneClock.ShotInfo i : room.shots()) shots.add(shotName(i) + (i.key.equals(room.shotKey()) ? " [now]" : ""));
        if (!shots.isEmpty()) b.append("\nShots: ").append(String.join(", ", shots)).append('.');
        return b.append(room.anyTake() ? " Someone here has a take to play." : "").toString();
    }

    private static int percent(JSONObject o, String key, double none) {
        return (int) Math.round((o.has(key) ? o.optDouble(key) : none) * 100);
    }

    private static boolean stands(JSONObject it) {
        return !"back".equals(it.optString("kind")) && !"front".equals(it.optString("kind"));
    }

    private static int across(Scene s, JSONObject it) {
        double[] f = s.frame();
        return (int) Math.round((it.optDouble("x", 0) - f[0]) / f[2] * 100);
    }

    private static int back(Scene s, JSONObject it) {
        return (int) Math.round(SceneGeometry.clamp(s.backOf(it.optDouble("y")), 0, 100));
    }

    private static String setName(Scene s) {
        JSONObject m = s.made();
        return m == null ? "none" : m.optString("name");
    }

    private static List<JSONObject> things(Scene s) {
        List<JSONObject> l = new ArrayList<>();
        JSONArray a = s.items();
        for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) != null && !a.optJSONObject(i).has("made")) l.add(a.optJSONObject(i));
        return l;
    }

    private JSONObject thing(String asked) {
        Scene s = scene();
        List<JSONObject> all = things(s);
        List<String> names = new ArrayList<>();
        for (JSONObject it : all) {
            if (it.optString("id").equals(asked)) return it;
            names.add(it.optString("name"));
        }
        if (asked == null || asked.trim().isEmpty()) {
            JSONObject held = room.selected() == null ? null : s.item(room.selected());
            if (held != null) return held;
            throw new Not("Which one? In the scene: " + (names.isEmpty() ? "nobody yet" : String.join(", ", names)) + ".");
        }
        JoybotReach.Pick p = JoybotReach.pick(asked, names);
        if (p.index >= 0) return all.get(p.index);
        throw new Not((p.several ? "More than one thing fits " + quoted(asked) + ": " + JoybotReach.orList(p.close) + ". Which one?"
                : "There is no " + quoted(asked) + " in the scene.") + (p.several ? "" : " In it: " + (names.isEmpty() ? "nobody yet" : String.join(", ", names)) + "."));
    }

    // ── changes ──

    @NonNull
    public String add(@NonNull String name, @Nullable String uid, @Nullable String stock) {
        JSONObject it = scene().addCast(name, uid, stock);
        if (it == null) throw new Not(name + " could not come in.");
        room.select(it.optString("id"));
        room.castChanged();
        room.edited();
        return name + " is in the scene, in hand.";
    }

    /** What of a thing changes; null stays as it is. */
    public static final class Place {
        public Double size, back, across, sway;
        public Boolean flip;
        public String name;
    }

    @NonNull
    public String put(@Nullable String asked, @NonNull Place p) {
        Scene s = scene();
        JSONObject it = thing(asked);
        String id = it.optString("id"), was = it.optString("name");
        Map<String, Object> m = new HashMap<>();
        List<String> said = new ArrayList<>();
        if ((p.back != null || p.across != null) && !stands(it)) throw new Not(was + " is a " + Scene.kindName(it.optString("kind")).toLowerCase(Locale.ROOT) + ": it fills the picture, so it has a size and a flip but no place to stand.");
        if (p.sway != null && !"obj".equals(it.optString("kind"))) throw new Not("Only an object sways; " + was + " is a " + Scene.kindName(it.optString("kind")).toLowerCase(Locale.ROOT) + ".");
        if (p.size != null) {
            m.put("s", p.size / 100);
            said.add("size " + Math.round(p.size) + "%");
        }
        if (p.back != null) {
            m.put("y", (int) Math.round(s.yForBack(p.back)));
            said.add(Math.round(p.back) + "% back");
        }
        if (p.across != null) {
            double[] f = s.frame();
            m.put("x", (int) Math.round(f[0] + f[2] * p.across / 100));
            said.add(Math.round(p.across) + "% across");
        }
        if (p.sway != null) {
            m.put("sway", p.sway / 100);
            said.add("sway " + Math.round(p.sway) + "%");
        }
        if (p.flip != null) {
            m.put("flip", p.flip);
            said.add(p.flip ? "flipped" : "not flipped");
        }
        if (p.name != null && !p.name.trim().isEmpty()) {
            m.put("name", p.name.trim());
            said.add("called " + quoted(p.name.trim()));
        }
        if (m.isEmpty()) throw new Not("What should change? Its size, back, across, flip, sway or name.");
        s.set(id, m, "Change " + was);
        room.select(id);
        if (m.containsKey("name")) room.castChanged();
        room.edited();
        return was + ": " + String.join(", ", said) + ".";
    }

    @NonNull
    public String another(@Nullable String asked) {
        JSONObject it = thing(asked);
        if (!stands(it)) throw new Not("Another one works for a character or an object, not a " + Scene.kindName(it.optString("kind")).toLowerCase(Locale.ROOT) + ".");
        JSONObject n = scene().copy(it.optString("id"));
        room.select(n.optString("id"));
        room.castChanged();
        room.edited();
        return "Another " + it.optString("name") + " stands beside the first, in hand.";
    }

    @NonNull
    public String remove(@Nullable String asked) {
        JSONObject it = thing(asked);
        scene().remove(it.optString("id"));
        room.select(null);
        room.castChanged();
        room.edited();
        return it.optString("name") + " is out of the scene.";
    }

    @NonNull
    public String nameOf(@Nullable String asked) {
        return thing(asked).optString("name");
    }

    @NonNull
    public String choose(@NonNull String asked) {
        JSONObject it = thing(asked);
        room.select(it.optString("id"));
        return it.optString("name") + " is in hand.";
    }

    /** Set, wind, haze and name in one step; null stays. */
    @NonNull
    public String look(@Nullable String set, @Nullable Double wind, @Nullable Double haze, @Nullable String name) {
        Scene s = scene();
        List<String> said = new ArrayList<>();
        String key = null;
        if (set != null) {
            key = setKey(set);
            JSONObject now = s.made();
            if (key.equals(now == null ? "plain" : now.optString("made"))) {
                said.add("the set was " + setName(s) + " already");
                key = null;
            }
        }
        final String k = key;
        if (k == null && wind == null && haze == null && (name == null || name.trim().isEmpty())) {
            if (said.isEmpty()) throw new Not("What should change? The set, the wind, the haze or the name.");
            return "The scene stays as it is: " + said.get(0) + ".";
        }
        s.asOne("Change the scene", () -> {
            if (k != null) {
                if (k.equals("plain")) s.clearSet();
                else {
                    room.pictures().put("set:" + k, SetPaint.paint(k));
                    room.setPicture("set:" + k, room.pictures().get("set:" + k));
                    s.setSet(k, "set:" + k);
                }
                said.add("the set is " + setName(s));
            }
            if (wind != null) {
                s.edit("Change the wind", d -> d.put("wind", wind / 100));
                said.add("wind " + Math.round(wind) + "%");
            }
            if (haze != null) {
                s.edit("Change the haze", d -> d.put("haze", haze / 100));
                said.add("haze " + Math.round(haze) + "%");
            }
            if (name != null && !name.trim().isEmpty()) {
                s.rename(name);
                said.add("its name is " + quoted(s.name()));
            }
        });
        room.edited();
        return "The scene: " + String.join(", ", said) + ".";
    }

    /** "meadow", "room", "night", "studio" or "plain", from what a person calls it. */
    @NonNull
    public static String setKey(@Nullable String asked) {
        String w = JoybotReach.norm(asked);
        if (w.isEmpty() || w.matches("plain|none|noset|empty|dark")) return "plain";
        for (int i = 0; i < Scene.SET_KEYS.length; i++)
            if (w.equals(Scene.SET_KEYS[i]) || w.equals(JoybotReach.norm(Scene.SET_NAMES[i]))) return Scene.SET_KEYS[i];
        throw new Not("The sets are " + String.join(", ", Scene.SET_NAMES) + ", or none.");
    }

    // ── shots ──

    private static String shotName(SceneClock.ShotInfo i) {
        return "close".equals(i.kind) ? "Close on " + i.name : i.name;
    }

    private SceneClock.ShotInfo shot(String asked) {
        List<SceneClock.ShotInfo> all = room.shots();
        List<String> names = new ArrayList<>();
        for (SceneClock.ShotInfo i : all) names.add(shotName(i));
        JoybotReach.Pick p = JoybotReach.pick(asked == null ? "" : asked, names);
        if (p.index < 0) throw new Not("Which shot? " + String.join(", ", names) + ".");
        return all.get(p.index);
    }

    @NonNull
    public String goShot(@Nullable String asked, boolean glide) {
        scene();
        SceneClock.ShotInfo i = shot(asked);
        room.goShot(i.key, glide ? 0.8 : 0);
        return "The camera is on " + shotName(i) + ".";
    }

    @NonNull
    public String keepShot() {
        Scene s = scene();
        int had = s.shots().length();
        room.keepShot();
        if (s.shots().length() == had) throw new Not("The view could not be kept.");
        return "Kept the camera's view as " + quoted(s.shots().optJSONObject(had).optString("name")) + ".";
    }

    @NonNull
    public String dropShot(@Nullable String asked) {
        scene();
        SceneClock.ShotInfo i = shot(asked);
        if (!"own".equals(i.kind)) throw new Not(shotName(i) + " is always there; only shots you kept can go.");
        room.dropShot(i.key);
        return "The shot " + quoted(i.name) + " is gone.";
    }

    @NonNull
    public String play(boolean on) {
        scene();
        if (!on) {
            room.stopAll();
            return "Everyone has stopped.";
        }
        if (!room.anyTake()) throw new Not("Nobody in this scene has a take yet: take someone in hand on Perform and record one.");
        room.playAll();
        return "Playing everyone's takes from the start.";
    }
}
