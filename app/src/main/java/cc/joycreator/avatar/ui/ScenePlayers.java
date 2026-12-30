package cc.joycreator.avatar.ui;

import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.perform.Take;
import cc.joycreator.avatar.perform.TakeRecorder;
import cc.joycreator.avatar.scene.Scene;
import cc.joycreator.avatar.scene.SceneClock;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What the scene's clock asks about each performer (the pilot's {@code scene.cast()}): the one in hand is the room's own performer
 * (its recorder runs the Record and Play buttons); every other character has a take of its own that a headless recorder plays at the
 * clock's moment. Nothing here draws: {@link #signalsFor} gives the signals a following character takes this frame.
 */
final class ScenePlayers implements SceneClock.Cast {

    /** What the room holds that the players need. */
    interface Env {
        Scene scene();

        Map<String, CharacterDoc> docs();

        Map<String, Take> takes();

        /** Each take's voice ({rate, n, wav}) by cast item id. */
        Map<String, JSONObject> voices();

        String hand();

        TakeRecorder handRecorder();

        double[] boxOf(String id);
    }

    private final Env env;
    private final Map<String, TakeRecorder> rec = new HashMap<>();
    private final Set<String> following = new HashSet<>();
    private final Map<String, cc.joycreator.avatar.perform.TakeVoicePlayer> voicePlayers = new HashMap<>();

    ScenePlayers(Env env) {
        this.env = env;
    }

    private boolean isHand(String id) {
        return id != null && id.equals(env.hand());
    }

    private TakeRecorder playerOf(String id) {
        TakeRecorder r = rec.get(id);
        Take t = env.takes().get(id);
        if (r == null) {
            r = new TakeRecorder();
            rec.put(id, r);
        }
        if (r.take() != t) r.setTake(t);
        return r;
    }

    @Override
    public List<String> ids() {
        List<String> l = new ArrayList<>();
        for (JSONObject it : env.scene().cast()) if (env.docs().containsKey(it.optString("id"))) l.add(it.optString("id"));
        return l;
    }

    @Override
    public double duration(String id) {
        if (isHand(id)) return env.handRecorder().duration();
        Take t = env.takes().get(id);
        return t == null ? 0 : t.n / (double) t.fps;
    }

    @Override
    public boolean hasTake(String id) {
        if (isHand(id)) return env.handRecorder().take() != null && env.handRecorder().take().n > 0;
        Take t = env.takes().get(id);
        return t != null && t.n > 0;
    }

    @Override
    public boolean recording(String id) {
        return isHand(id) && env.handRecorder().recording();
    }

    @Override
    public boolean playing(String id) {
        return isHand(id) && env.handRecorder().playing();
    }

    @Override
    public boolean scrubbing(String id) {
        return false;
    }

    @Override
    public double phase(String id) {
        return isHand(id) ? env.handRecorder().clock() : 0;
    }

    @Override
    public void follow(String id, double ph) {
        following.add(id);
        if (isHand(id)) env.handRecorder().scrubTo(ph);
        else playerOf(id).scrubTo(ph);
    }

    @Override
    public void unfollow(String id) {
        following.remove(id);
        if (isHand(id)) env.handRecorder().stop();
        else playerOf(id).stop();
    }

    @Override
    public void sceneLength(String id, double len) {
    }

    @Override
    public double[] box(String id) {
        return env.boxOf(id);
    }

    @Override
    public double[] headBox(String id) {
        return null;
    }

    /**
     * What a character other than the one in hand does this frame (X6 S8): its own engine's life (blinks, breathing, the idle sway: each
     * character has its own, as in the pilot), its take over that while the scene's clock carries it, and otherwise it watches the one
     * in hand ({@code leadX}: where that one is across the stage, null when nobody is in hand). Null for the one in hand.
     */
    Map<String, Object> signalsFor(String id, double dt, double myX, boolean flip, Double leadX) {
        if (isHand(id)) return null;
        cc.joycreator.avatar.perform.Inputs in = lifeOf(id);
        Map<String, Object> out = new java.util.LinkedHashMap<>(in.frame(dt, System.currentTimeMillis()));
        cc.joycreator.avatar.perform.TakeVoicePlayer vp = voicePlayers.get(id);
        Take t = env.takes().get(id);
        if (!following.contains(id) || t == null) {
            if (vp != null) vp.frame(null, false, 0);                                   // not following: its voice stops
            if (leadX != null) {
                Double was = leans.get(id);
                double lk = cc.joycreator.avatar.scene.SceneWatch.lean(was == null ? 0 : was, leadX, myX, flip, dt);
                leans.put(id, lk);
                cc.joycreator.avatar.scene.SceneWatch.apply(out, lk);
            }
            return out;
        }
        TakeRecorder r = playerOf(id);
        JSONObject voice = env.voices().get(id);
        if (voice != null || vp != null) {                                              // its voice plays with its take (the room's own player, one per character)
            if (vp == null) voicePlayers.put(id, vp = new cc.joycreator.avatar.perform.TakeVoicePlayer());
            vp.frame(voice, true, r.clock());
        }
        List<String> names = new ArrayList<>(t.ch.keySet());
        out.putAll(r.step(0, Collections.<String, Object>emptyMap(), names, Collections.<String>emptySet()));
        return out;
    }

    private final Map<String, cc.joycreator.avatar.perform.Inputs> life = new HashMap<>();
    private final Map<String, Double> leans = new HashMap<>();

    /** This character's own engine (made the first time it is asked for, from its settings and stances). */
    cc.joycreator.avatar.perform.Inputs lifeOf(String id) {
        cc.joycreator.avatar.perform.Inputs in = life.get(id);
        CharacterDoc d = env.docs().get(id);
        if (in == null || (d != null && lifeDoc.get(id) != d)) {
            in = new cc.joycreator.avatar.perform.Inputs();
            if (d != null) {
                in.setSettings(d.json.optJSONObject("settings"));
                in.setStances(d.json);
            } else in.setSettings(null);
            life.put(id, in);
            lifeDoc.put(id, d);
        }
        return in;
    }

    private final Map<String, CharacterDoc> lifeDoc = new HashMap<>();

    /** The scene's clock is carrying this character (Play the whole scene): its take, and so its voice, play with the clock. */
    boolean followed(String id) {
        return following.contains(id);
    }

    /** A take was replaced (recorded, taken back): its player starts from the new one. */
    void forget(String id) {
        rec.remove(id);
    }

    /** Does anyone of the scene speak now? (Not the one in hand: the room plays that voice.) */
    boolean sounding() {
        for (cc.joycreator.avatar.perform.TakeVoicePlayer v : voicePlayers.values()) if (v.sounding()) return true;
        return false;
    }

    /** The scene closed or the room paused: every voice stops and its sound is let go. */
    void releaseVoices() {
        for (cc.joycreator.avatar.perform.TakeVoicePlayer v : voicePlayers.values()) v.release();
        voicePlayers.clear();
    }
}
