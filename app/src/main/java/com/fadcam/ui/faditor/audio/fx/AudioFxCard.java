package com.fadcam.ui.faditor.audio.fx;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * ONE audio effect card on a clip: a type id, an on/off switch and its knob values. The audio
 * twin of the visual {@code FxInstance}, with the same JSON shape so one reader understands both:
 *
 * <pre>{"id":"echo","slot":0,"off":true,"v":{"delayMs":250,"mix":0.4}}</pre>
 *
 * <ul>
 *   <li>{@code slot}: stable number handed out by the stack, never reused, so a future
 *       automation track can name a card that has been moved.</li>
 *   <li>{@code off}: written only when the card is switched off (= bypassed). Absent = on.</li>
 *   <li>{@code v}: only the knobs the user changed. An untouched knob reads its type's default,
 *       so a default card is two keys and a future default retune reaches it.</li>
 * </ul>
 *
 * <p><b>Keys (EQ-1b):</b> {@code "k":[{"t":1200,"v":{...}}]}. One key holds every knob that can move, at a time on the
 * clip's own clock, so a key is a whole setting of the card and the sound travels from one to the next. Which bands an EQ
 * has, and what kind they are, stays the same throughout.</p>
 *
 * <p><b>Only a stretch (W1-P014):</b> {@code "s":[from,to]}, in the RECORDING's own milliseconds, so a cut, a trim or
 * another speed leaves it on the same sound. The card is heard from the one to the other, with a short melt outside each.</p>
 *
 * <p>An UNKNOWN id (saved by a newer build) loads, keeps its raw values and saves back unchanged;
 * the chain simply skips it.</p>
 */
public final class AudioFxCard {

    @NonNull public final String id;
    public final int slot;
    /** False = bypassed: the card stays in the stack, the sound passes it untouched. */
    public boolean enabled = true;
    /** An open EQ card's wire to the sound playing through it: shared by copies, never saved, never compared. */
    @Nullable public EqLive live;
    @NonNull private final Map<String, Float> values = new LinkedHashMap<>();
    /** The stretch of the recording it covers; {@code stretchTo} 0 = the whole clip. */
    private long stretchFrom, stretchTo;
    /** The cleaned copy of its stretch (a Clean card), else null. */
    @Nullable public String file;
    /** How loud along the clip, worked out from the rest of the project (music that steps back); null = as it is. Never saved. */
    @Nullable public long[] curveMs;
    @Nullable public float[] curveGain;
    /** Who talks when, and how loud (a Voices card); measured from the sound and the names on its words, so not what the person set. */
    @Nullable public java.util.List<VoiceTurns.Turn> turns;
    /** What {@link #turns} was measured from: another sound or other names, and it is measured again. */
    public int turnsOf;
    /** A named person's own volume, in dB; those at 0 are not in it. */
    @NonNull private final Map<String, Float> own = new LinkedHashMap<>();
    /** The same on the clip's clock, for the chain ({@link AudioFxStack#onClip}); never saved. */
    double heardFrom, heardTo;

    public AudioFxCard(@NonNull String id, int slot) {
        this.id = id;
        this.slot = slot;
    }

    @Nullable
    public AudioFxTypes.Type type() { return AudioFxTypes.get(id); }

    /** The knob's value, its type's default when never set, 0 for an unknown knob. */
    public float get(@NonNull String name) {
        Float v = values.get(name);
        AudioFxTypes.Type t = type();
        AudioFxTypes.Param p = t == null ? null : t.param(name);
        if (v == null) return p == null ? 0f : p.def;
        return p == null ? v : p.clamp(v);
    }

    /** Set a knob, clamped into its range. An unknown knob on a known type is ignored. */
    public void set(@NonNull String name, float v) {
        AudioFxTypes.Type t = type();
        if (t == null) { values.put(name, v); return; }
        AudioFxTypes.Param p = t.param(name);
        if (p != null) values.put(name, p.clamp(v));
    }

    /** Each named person's own volume, in dB. */
    @NonNull
    public Map<String, Float> own() { return java.util.Collections.unmodifiableMap(own); }

    /** By how much one of its {@link #turns} is turned up or down, in dB. */
    public float gainOf(@NonNull VoiceTurns.Turn t) {
        return turns == null ? 0 : VoiceTurns.gain(t, VoiceTurns.target(turns), get("even") >= 0.5f, own);
    }

    public void setOwn(@NonNull String who, float db) {
        if (Math.abs(db) < 0.05f) own.remove(who); else own.put(who, Math.max(-12f, Math.min(12f, db)));
    }

    // ── a stretch ──

    public boolean hasStretch() { return stretchTo > stretchFrom; }

    public long stretchFrom() { return stretchFrom; }

    public long stretchTo() { return stretchTo; }

    /** Heard only from {@code fromMs} to {@code toMs} of the recording. */
    public void setStretch(long fromMs, long toMs) {
        stretchFrom = Math.max(0, fromMs);
        stretchTo = Math.max(stretchFrom, toMs);
    }

    // ── keys ──

    /** How near the playhead a key counts as "here". */
    public static final long NEAR_MS = 60;
    @NonNull private final java.util.TreeMap<Long, Map<String, Float>> keys = new java.util.TreeMap<>();

    public boolean hasKeys() { return !keys.isEmpty(); }

    /** The key times, first to last. */
    @NonNull
    public java.util.List<Long> keyTimes() { return new java.util.ArrayList<>(keys.keySet()); }

    /** The key at the playhead, or null. */
    @Nullable
    public Long keyNear(long ms) {
        Long best = null;
        for (Long t : keys.keySet()) if (Math.abs(t - ms) <= NEAR_MS && (best == null || Math.abs(t - ms) < Math.abs(best - ms))) best = t;
        return best;
    }

    /** The knob at {@code ms} on the clip's clock: between two keys it travels, outside them it holds. */
    public float getAt(@NonNull String name, double ms) {
        AudioFxTypes.Type t = type();
        AudioFxTypes.Param p = t == null ? null : t.param(name);
        if (keys.isEmpty() || p == null || !p.keyed) return get(name);
        long at = (long) Math.floor(ms);
        Map.Entry<Long, Map<String, Float>> a = keys.floorEntry(at), b = keys.higherEntry(at);
        if (a == null) return held(b, name, p);
        if (b == null) return held(a, name, p);
        float x = held(a, name, p), y = held(b, name, p);
        double u = Math.max(0, Math.min(1, (ms - a.getKey()) / (b.getKey() - a.getKey())));
        return p.ratio && x > 0 && y > 0 ? (float) (x * Math.pow(y / x, u)) : (float) (x + (y - x) * u);
    }

    private float held(@NonNull Map.Entry<Long, Map<String, Float>> k, @NonNull String name, @NonNull AudioFxTypes.Param p) {
        Float v = k.getValue().get(name);
        return v == null ? get(name) : p.clamp(v);
    }

    /** Drop a key at {@code ms} holding what is heard there now. */
    public void addKey(long ms) {
        AudioFxTypes.Type t = type();
        if (t == null) return;
        Map<String, Float> v = new LinkedHashMap<>();
        for (AudioFxTypes.Param p : t.params) if (p.keyed) v.put(p.name, getAt(p.name, ms));
        keys.put(Math.max(0, ms), v);
    }

    /** A key at exactly {@code ms} with these values, the rest as they are heard there. */
    public void putKey(long ms, @NonNull Map<String, Float> over) {
        addKey(ms);
        Map<String, Float> k = keys.get(Math.max(0, ms));
        if (k != null) k.putAll(over);
    }

    /** Take a key away and leave nothing behind (the bleeps, whose card is silent at rest). */
    void dropKey(long ms) { keys.remove(ms); }

    /** Take a key away. The last one leaves its setting behind on the card, so the sound does not jump. */
    public void removeKey(long ms) {
        Map<String, Float> v = keys.remove(ms);
        if (v != null && keys.isEmpty()) for (Map.Entry<String, Float> e : v.entrySet()) set(e.getKey(), e.getValue());
    }

    /** Set a knob: on a card with keys, into the key at {@code ms} (made there if need be); else for the whole clip. */
    public void setAt(@NonNull String name, float v, long ms) {
        AudioFxTypes.Type t = type();
        AudioFxTypes.Param p = t == null ? null : t.param(name);
        if (keys.isEmpty() || p == null || !p.keyed) { set(name, v); return; }
        Long k = keyNear(ms);
        if (k == null) { addKey(ms); k = Math.max(0, ms); }
        keys.get(k).put(name, p.clamp(v));
    }

    /** The clip's front moved {@code byMs} later: keys keep their place on the sound; what now lies before it is one key at 0. */
    public void moveKeys(long byMs) {
        if (byMs == 0 || keys.isEmpty()) return;
        AudioFxCard was = copy();
        keys.clear();
        for (Map.Entry<Long, Map<String, Float>> e : was.keys.entrySet())
            if (e.getKey() - byMs >= 0) keys.put(e.getKey() - byMs, e.getValue());
        if (was.keys.firstKey() - byMs < 0 && !keys.containsKey(0L)) {
            AudioFxTypes.Type t = type();
            Map<String, Float> v = new LinkedHashMap<>();
            if (t != null) for (AudioFxTypes.Param p : t.params) if (p.keyed) v.put(p.name, was.getAt(p.name, byMs));
            keys.put(0L, v);
        }
    }

    /** The clip's speed changed: a key that was at {@code t} is at {@code t * ratio} (old speed / new speed), on the same sound. */
    public void retimeKeys(double ratio) {
        if (ratio == 1d || !(ratio > 0d) || keys.isEmpty()) return;
        java.util.TreeMap<Long, Map<String, Float>> was = new java.util.TreeMap<>(keys);
        keys.clear();
        for (Map.Entry<Long, Map<String, Float>> e : was.entrySet()) keys.put(Math.round(e.getKey() * ratio), e.getValue());
    }

    void copyKeys(@NonNull AudioFxCard from) {
        keys.clear();
        for (Map.Entry<Long, Map<String, Float>> e : from.keys.entrySet()) keys.put(e.getKey(), new LinkedHashMap<>(e.getValue()));
    }

    /** This card with every knob as it is at {@code ms}, and no keys. */
    @NonNull
    AudioFxCard at(double ms) {
        AudioFxCard c = copyWithoutKeys(slot);   // asked for every buffer of the sound: not with all the keys each time
        AudioFxTypes.Type t = type();
        if (t != null) for (AudioFxTypes.Param p : t.params) if (p.keyed) c.set(p.name, getAt(p.name, ms));
        return c;
    }

    /** The last key at or before {@code ms}, or null. */
    @Nullable
    Long keyUpTo(long ms) { return keys.floorKey(ms); }

    /** The first key after {@code ms}, or null. */
    @Nullable
    Long keyAfter(long ms) { return keys.higherKey(ms); }

    /** A knob that moves, as the key at exactly {@code key} has it; as the card has it where there is no key. */
    float atKey(@Nullable Long key, @NonNull String name) {
        Map.Entry<Long, Map<String, Float>> k = key == null ? null : keys.floorEntry(key);
        AudioFxTypes.Type t = type();
        AudioFxTypes.Param p = t == null ? null : t.param(name);
        return k == null || p == null ? get(name) : held(k, name, p);
    }

    public boolean isSet(@NonNull String name) { return values.containsKey(name); }

    /** Every knob back to its default. */
    public void reset() { values.clear(); keys.clear(); own.clear(); }

    @NonNull
    public AudioFxCard copy() { return copyAs(slot); }

    @NonNull
    AudioFxCard copyAs(int newSlot) {
        AudioFxCard c = copyWithoutKeys(newSlot);
        c.copyKeys(this);
        return c;
    }

    @NonNull
    private AudioFxCard copyWithoutKeys(int newSlot) {
        AudioFxCard c = new AudioFxCard(id, newSlot);
        c.enabled = enabled;
        c.live = live;
        c.file = file;
        c.curveMs = curveMs;
        c.curveGain = curveGain;
        c.stretchFrom = stretchFrom;
        c.stretchTo = stretchTo;
        c.heardFrom = heardFrom;
        c.heardTo = heardTo;
        c.values.putAll(values);
        c.own.putAll(own);
        c.turns = turns;
        c.turnsOf = turnsOf;
        return c;
    }

    @NonNull
    public JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("id", id);
        o.addProperty("slot", slot);
        if (!enabled) o.addProperty("off", true);
        if (hasStretch()) {
            com.google.gson.JsonArray s = new com.google.gson.JsonArray();
            s.add(stretchFrom);
            s.add(stretchTo);
            o.add("s", s);
        }
        if (file != null) o.addProperty("f", file);
        if (!own.isEmpty()) {
            JsonObject w = new JsonObject();
            for (Map.Entry<String, Float> e : own.entrySet()) w.addProperty(e.getKey(), e.getValue());
            o.add("own", w);
        }
        if (turns != null) {
            com.google.gson.JsonArray all = new com.google.gson.JsonArray();
            for (VoiceTurns.Turn t : turns) {
                com.google.gson.JsonArray one = new com.google.gson.JsonArray();
                one.add(t.from);
                one.add(t.to);
                one.add(t.db);
                if (t.who != null) one.add(t.who);
                all.add(one);
            }
            o.add("turns", all);
            o.addProperty("of", turnsOf);
        }
        if (!values.isEmpty()) {
            JsonObject v = new JsonObject();
            for (Map.Entry<String, Float> e : values.entrySet()) v.addProperty(e.getKey(), e.getValue());
            o.add("v", v);
        }
        if (!keys.isEmpty()) {
            com.google.gson.JsonArray k = new com.google.gson.JsonArray();
            for (Map.Entry<Long, Map<String, Float>> e : keys.entrySet()) {
                JsonObject one = new JsonObject(), v = new JsonObject();
                for (Map.Entry<String, Float> f : e.getValue().entrySet()) v.addProperty(f.getKey(), f.getValue());
                one.addProperty("t", e.getKey());
                one.add("v", v);
                k.add(one);
            }
            o.add("k", k);
        }
        return o;
    }

    /** Null only for an entry with no id. Bad values degrade to defaults, never fail the load. */
    @Nullable
    public static AudioFxCard fromJson(@Nullable JsonObject o) {
        if (o == null || !o.has("id")) return null;
        try {
            AudioFxCard c = new AudioFxCard(o.get("id").getAsString(),
                    o.has("slot") ? o.get("slot").getAsInt() : 0);
            c.enabled = !(o.has("off") && o.get("off").getAsBoolean());
            if (o.has("f")) c.file = o.get("f").getAsString();
            if (o.has("own")) for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("own").entrySet()) c.setOwn(e.getKey(), e.getValue().getAsFloat());
            if (o.has("turns")) {
                java.util.List<VoiceTurns.Turn> all = new java.util.ArrayList<>();
                for (JsonElement e : o.getAsJsonArray("turns")) {
                    com.google.gson.JsonArray one = e.getAsJsonArray();
                    all.add(new VoiceTurns.Turn(one.get(0).getAsLong(), one.get(1).getAsLong(), one.get(2).getAsFloat(), one.size() > 3 ? one.get(3).getAsString() : null));
                }
                c.turns = all;
                c.turnsOf = o.get("of").getAsInt();
            }
            if (o.has("s")) c.setStretch(o.getAsJsonArray("s").get(0).getAsLong(), o.getAsJsonArray("s").get(1).getAsLong());
            if (o.has("v") && o.get("v").isJsonObject()) {
                for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("v").entrySet()) {
                    try {
                        c.set(e.getKey(), e.getValue().getAsFloat());
                    } catch (RuntimeException ignored) {
                        // One bad knob falls back to its default.
                    }
                }
            }
            if (o.has("k") && o.get("k").isJsonArray()) {
                for (JsonElement el : o.getAsJsonArray("k")) {
                    try {
                        JsonObject one = el.getAsJsonObject();
                        Map<String, Float> v = new LinkedHashMap<>();
                        for (Map.Entry<String, JsonElement> e : one.getAsJsonObject("v").entrySet()) v.put(e.getKey(), e.getValue().getAsFloat());
                        c.keys.put(Math.max(0, one.get("t").getAsLong()), v);
                    } catch (RuntimeException ignored) {
                        // One bad key is left out.
                    }
                }
            }
            return c;
        } catch (RuntimeException e) {
            return null;
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof AudioFxCard)) return false;
        AudioFxCard c = (AudioFxCard) o;
        return slot == c.slot && enabled == c.enabled && stretchFrom == c.stretchFrom && stretchTo == c.stretchTo && java.util.Objects.equals(file, c.file) && id.equals(c.id) && own.equals(c.own) && values.equals(c.values) && keys.equals(c.keys);
    }

    @Override
    public int hashCode() {
        int r = id.hashCode();
        r = 31 * r + slot;
        r = 31 * r + (enabled ? 1 : 0);
        r = 31 * r + own.hashCode();
        r = 31 * r + Long.hashCode(stretchFrom * 31 + stretchTo);
        return 31 * (31 * r + values.hashCode()) + keys.hashCode();
    }
}
