package com.fadcam.ui.faditor.audio.bus;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.audio.fx.AudioFxStack;
import com.google.gson.JsonObject;

/**
 * W1-P020 sound GROUP (a bus): a named place several sounds are sent to, so they can be turned
 * up, muted or given effects TOGETHER. Lanes (and the film's own sound) are routed to a group in
 * {@link AudioGroups}; this object holds only the group's own settings.
 *
 * <p>Its effect cards are an ordinary {@link AudioFxStack}, the same cards a clip has, so the
 * drawer edits a group's cards with the calls it already uses for a clip's. They run on the SUM
 * of everything routed here (one reverb for the whole group, not one per lane), then the
 * group's volume; see {@code AudioGroupChain} and {@code ExportManager}'s sub-mix pass.</p>
 */
public final class AudioGroup {

    public static final float MIN_VOLUME = 0f;
    public static final float MAX_VOLUME = 2f;

    @NonNull public final String id;
    @NonNull private String name;
    private float volume = 1f;
    private boolean muted;
    @NonNull private final AudioFxStack fx = new AudioFxStack();

    public AudioGroup(@NonNull String id, @NonNull String name) {
        this.id = id;
        this.name = name;
    }

    @NonNull public String getName() { return name; }

    public void setName(@NonNull String name) { this.name = name; }

    /** Linear gain over everything routed here, 0 to 2 (1 = as it is). */
    public float getVolume() { return volume; }

    public void setVolume(float v) {
        if (Float.isNaN(v)) return;
        volume = Math.max(MIN_VOLUME, Math.min(MAX_VOLUME, v));
    }

    public boolean isMuted() { return muted; }

    public void setMuted(boolean m) { muted = m; }

    /** The group's effect cards, first-heard first. Edit through {@link AudioFxStack}'s methods. */
    @NonNull public AudioFxStack getAudioFx() { return fx; }

    /** What the group does to a sound's level: 0 when muted, else its volume. */
    public float gain() { return muted ? 0f : volume; }

    /**
     * Whether the group must be heard as ONE summed signal: a switched-on card (an echo or a room
     * on the sum is not the same sound as one per lane). Volume and mute alone never need it:
     * a gain is linear, so turning each member down by g adds up to the sum turned down by g.
     */
    public boolean needsSubmix() { return !muted && fx.hasActive(); }

    // ── JSON: defaults are left out ─────────────────────────────────────────

    @NonNull
    public JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("id", id);
        o.addProperty("name", name);
        if (volume != 1f) o.addProperty("volume", volume);
        if (muted) o.addProperty("muted", true);
        if (!fx.isEmpty()) o.add("audioFx", fx.toJson());
        return o;
    }

    /** Null for an entry without an id; never throws. */
    @Nullable
    public static AudioGroup fromJson(@Nullable JsonObject o) {
        if (o == null) return null;
        try {
            if (!o.has("id") || o.get("id").isJsonNull()) return null;
            String id = o.get("id").getAsString();
            if (id.isEmpty()) return null;
            String name = o.has("name") && !o.get("name").isJsonNull()
                    ? o.get("name").getAsString() : "Group";
            AudioGroup g = new AudioGroup(id, name);
            if (o.has("volume")) g.setVolume(o.get("volume").getAsFloat());
            if (o.has("muted")) g.muted = o.get("muted").getAsBoolean();
            if (o.has("audioFx") && o.get("audioFx").isJsonObject()) {
                g.fx.copyFrom(AudioFxStack.fromJson(o.getAsJsonObject("audioFx")));
            }
            return g;
        } catch (RuntimeException e) {
            return null;
        }
    }

    @NonNull
    public AudioGroup copy() {
        AudioGroup g = new AudioGroup(id, name);
        g.volume = volume;
        g.muted = muted;
        g.fx.copyFrom(fx);
        return g;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof AudioGroup)) return false;
        AudioGroup g = (AudioGroup) o;
        return id.equals(g.id) && name.equals(g.name) && volume == g.volume
                && muted == g.muted && fx.equals(g.fx);
    }

    @Override
    public int hashCode() { return id.hashCode(); }
}
