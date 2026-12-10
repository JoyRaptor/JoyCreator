package com.fadcam.ui.faditor.audio.bus;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * W1-P020: the project's sound groups and where each sound goes. Lives on the {@code Timeline}
 * and is written by {@code ProjectStorage} as {@code timeline.audioGroups}, left out when there is
 * nothing in it, so a project without groups is byte-identical. Undo snapshots are project JSON,
 * so they carry it; an in-session undo can also use {@link #copy()} / {@link #copyFrom}.
 *
 * <p><b>Sources.</b> A sound lane is named by its lane id ({@link #laneSource}: a clip's layer id,
 * {@code "audio"} for the default lane, as {@code Timeline.getAudioTracks} groups them). The
 * film's own sound (spine clips and picture-in-picture sound together, as the stems export
 * treats it) is {@link #FILM}. A source routed nowhere (the default) plays exactly as before.</p>
 *
 * <p><b>The drawer's API</b> (no UI is built here; the drawer layout is with the owner):</p>
 * <ul>
 *   <li>groups: {@link #add(String)}, {@link #remove(String)}, {@link #move(int, int)},
 *       {@link #get(String)}, {@link #groups()}</li>
 *   <li>a group's settings: {@link AudioGroup#setName}, {@link AudioGroup#setVolume},
 *       {@link AudioGroup#setMuted}, and its cards through {@link AudioGroup#getAudioFx()}</li>
 *   <li>routing: {@link #route(String, String)} (null = none), {@link #groupOf(String)}</li>
 * </ul>
 * then refreshes the preview levels (group volume and mute are heard in preview; group EFFECTS
 * are heard in the export only, see {@code AudioGroupChain}).
 */
public final class AudioGroups {

    /** The film's own sound as a source; the same key the stems export uses for it. */
    public static final String FILM = "@film";

    /** The lane id the timeline gives clips with no layer id. */
    public static final String DEFAULT_LANE = "audio";

    @NonNull private final List<AudioGroup> groups = new ArrayList<>();
    /** source -> group id, in the order they were routed. */
    @NonNull private final LinkedHashMap<String, String> routes = new LinkedHashMap<>();
    private int nextId = 1;

    /** The source key of a sound lane, from a clip's layer id. */
    @NonNull
    public static String laneSource(@Nullable String layerId) {
        return layerId == null ? DEFAULT_LANE : layerId;
    }

    // ── Groups ──────────────────────────────────────────────────────────────

    @NonNull
    public List<AudioGroup> groups() { return Collections.unmodifiableList(groups); }

    public int size() { return groups.size(); }

    /** Nothing to write: no group and no route. */
    public boolean isEmpty() { return groups.isEmpty() && routes.isEmpty(); }

    @Nullable
    public AudioGroup get(@Nullable String id) {
        if (id == null) return null;
        for (AudioGroup g : groups) if (g.id.equals(id)) return g;
        return null;
    }

    /** A new group at the end, on a fresh id that is never reused. */
    @NonNull
    public AudioGroup add(@NonNull String name) {
        String id;
        do { id = "g" + nextId++; } while (get(id) != null);
        AudioGroup g = new AudioGroup(id, name);
        groups.add(g);
        return g;
    }

    /** Remove a group; whatever was routed to it goes back to none. */
    @Nullable
    public AudioGroup remove(@Nullable String id) {
        AudioGroup g = get(id);
        if (g == null) return null;
        groups.remove(g);
        routes.values().removeIf(v -> v.equals(g.id));
        return g;
    }

    public void move(int from, int to) {
        if (from < 0 || from >= groups.size() || to < 0 || to >= groups.size() || from == to) return;
        groups.add(to, groups.remove(from));
    }

    // ── Routing ─────────────────────────────────────────────────────────────

    /**
     * Send {@code source} to group {@code groupId}; null (or an id that is not a group) routes it
     * nowhere. Returns whether anything changed.
     */
    public boolean route(@NonNull String source, @Nullable String groupId) {
        String before = routes.get(source);
        if (groupId == null || get(groupId) == null) {
            return routes.remove(source) != null;
        }
        if (groupId.equals(before)) return false;
        routes.put(source, groupId);
        return true;
    }

    /** The group {@code source} is routed to, or null (none, or a route to a group that is gone). */
    @Nullable
    public AudioGroup groupOf(@Nullable String source) {
        return source == null ? null : get(routes.get(source));
    }

    /** Every route, source -> group id, read-only (a route to a removed group is never kept). */
    @NonNull
    public Map<String, String> routes() { return Collections.unmodifiableMap(routes); }

    /** The sources routed to {@code groupId}, in routing order. */
    @NonNull
    public List<String> members(@NonNull String groupId) {
        List<String> out = new ArrayList<>();
        if (get(groupId) == null) return out;
        for (Map.Entry<String, String> e : routes.entrySet()) {
            if (e.getValue().equals(groupId)) out.add(e.getKey());
        }
        return out;
    }

    /** What the source's group does to its level: 1 routed nowhere, 0 in a muted group. */
    public float gainFor(@Nullable String source) {
        AudioGroup g = groupOf(source);
        return g == null ? 1f : g.gain();
    }

    // ── JSON ────────────────────────────────────────────────────────────────

    @NonNull
    public JsonObject toJson() {
        JsonObject o = new JsonObject();
        JsonArray arr = new JsonArray();
        for (AudioGroup g : groups) arr.add(g.toJson());
        o.add("groups", arr);
        JsonObject r = new JsonObject();
        for (Map.Entry<String, String> e : routes.entrySet()) r.addProperty(e.getKey(), e.getValue());
        o.add("routes", r);
        o.addProperty("nextId", nextId);
        return o;
    }

    /** Never null and never throws: a broken entry is dropped, never the project load. */
    @NonNull
    public static AudioGroups fromJson(@Nullable JsonObject o) {
        AudioGroups s = new AudioGroups();
        if (o == null) return s;
        try {
            if (o.has("groups") && o.get("groups").isJsonArray()) {
                for (JsonElement el : o.getAsJsonArray("groups")) {
                    if (!el.isJsonObject()) continue;
                    AudioGroup g = AudioGroup.fromJson(el.getAsJsonObject());
                    if (g != null && s.get(g.id) == null) s.groups.add(g);
                }
            }
            if (o.has("routes") && o.get("routes").isJsonObject()) {
                for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("routes").entrySet()) {
                    if (e.getValue().isJsonPrimitive()) s.routes.put(e.getKey(), e.getValue().getAsString());
                }
            }
            if (o.has("nextId")) s.nextId = Math.max(1, o.get("nextId").getAsInt());
        } catch (RuntimeException ignored) {
            // Keep what parsed.
        }
        return s;
    }

    /** Deep copy (undo snapshots). */
    @NonNull
    public AudioGroups copy() {
        AudioGroups s = new AudioGroups();
        s.copyFrom(this);
        return s;
    }

    /** Become {@code other} in place, so a holder of this object sees the restored state. */
    public void copyFrom(@NonNull AudioGroups other) {
        if (other == this) return;
        groups.clear();
        for (AudioGroup g : other.groups) groups.add(g.copy());
        routes.clear();
        routes.putAll(other.routes);
        nextId = other.nextId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof AudioGroups)) return false;
        AudioGroups s = (AudioGroups) o;
        return nextId == s.nextId && groups.equals(s.groups) && routes.equals(s.routes);
    }

    @Override
    public int hashCode() { return groups.hashCode() * 31 + routes.hashCode(); }
}
