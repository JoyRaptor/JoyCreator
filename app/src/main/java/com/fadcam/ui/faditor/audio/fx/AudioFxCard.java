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

    public boolean isSet(@NonNull String name) { return values.containsKey(name); }

    /** Every knob back to its default. */
    public void reset() { values.clear(); }

    @NonNull
    public AudioFxCard copy() { return copyAs(slot); }

    @NonNull
    AudioFxCard copyAs(int newSlot) {
        AudioFxCard c = new AudioFxCard(id, newSlot);
        c.enabled = enabled;
        c.live = live;
        c.values.putAll(values);
        return c;
    }

    @NonNull
    public JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("id", id);
        o.addProperty("slot", slot);
        if (!enabled) o.addProperty("off", true);
        if (!values.isEmpty()) {
            JsonObject v = new JsonObject();
            for (Map.Entry<String, Float> e : values.entrySet()) v.addProperty(e.getKey(), e.getValue());
            o.add("v", v);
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
            if (o.has("v") && o.get("v").isJsonObject()) {
                for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("v").entrySet()) {
                    try {
                        c.set(e.getKey(), e.getValue().getAsFloat());
                    } catch (RuntimeException ignored) {
                        // One bad knob falls back to its default.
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
        return slot == c.slot && enabled == c.enabled && id.equals(c.id) && values.equals(c.values);
    }

    @Override
    public int hashCode() {
        int r = id.hashCode();
        r = 31 * r + slot;
        r = 31 * r + (enabled ? 1 : 0);
        return 31 * r + values.hashCode();
    }
}
