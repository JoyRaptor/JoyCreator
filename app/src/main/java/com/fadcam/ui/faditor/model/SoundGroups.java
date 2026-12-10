package com.fadcam.ui.faditor.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * W1-P020 "send sounds to groups": sound lanes sent to a named group share that group's level and
 * mute, the way a mixer's bus works. A lane in no group plays as before (gain 1).
 *
 * <ul>
 *   <li>The group's level (0 to 200%) multiplies over each clip's own level, fades and curve.</li>
 *   <li>A muted group silences its lanes exactly as muting each lane would, in the preview and
 *       the export ({@code LayerPreviewController.isAudioClipTrackMuted} asks here).</li>
 *   <li>A stems export writes one file per group, holding all of its lanes ({@code StemPlan}).</li>
 * </ul>
 *
 * <p>Pure Java, keyed by the sound lane's id ({@code AudioClip#getLayerId()}, "audio" for the
 * default lane). A group with no lanes left is dropped. Saved as one "soundGroups" object in the
 * project ({@code ProjectStorage}); absent for every project that never made a group.</p>
 */
public final class SoundGroups {

    public static final float MAX_LEVEL = 2f;

    /** One group: its name, level and mute. */
    public static final class Group {
        public final String name;
        private float level = 1f;
        private boolean muted;

        Group(String name) { this.name = name; }

        public float getLevel() { return level; }
        public boolean isMuted() { return muted; }
    }

    private final LinkedHashMap<String, Group> groups = new LinkedHashMap<>();
    private final LinkedHashMap<String, String> laneGroup = new LinkedHashMap<>();

    public boolean isEmpty() { return laneGroup.isEmpty(); }

    /** The group a lane is sent to, or null. */
    public String groupOf(String laneId) {
        return laneId == null ? null : laneGroup.get(laneId);
    }

    /** The groups in the order they were made. */
    public List<Group> all() {
        return Collections.unmodifiableList(new ArrayList<>(groups.values()));
    }

    public Group group(String name) {
        return name == null ? null : groups.get(name);
    }

    /** The lanes sent to {@code name}, in the order they were sent. */
    public List<String> lanesOf(String name) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, String> e : laneGroup.entrySet()) if (e.getValue().equals(name)) out.add(e.getKey());
        return out;
    }

    /**
     * Send a lane to a group by name (made if it does not exist yet), or to none when
     * {@code name} is null or blank. A group left with no lanes is dropped.
     */
    public void send(String laneId, String name) {
        if (laneId == null) return;
        String clean = name == null ? "" : name.trim();
        String before = laneGroup.remove(laneId);
        if (!clean.isEmpty()) {
            if (!groups.containsKey(clean)) groups.put(clean, new Group(clean));
            laneGroup.put(laneId, clean);
        }
        if (before != null && !laneGroup.containsValue(before)) groups.remove(before);
    }

    public void setLevel(String name, float level) {
        Group g = groups.get(name);
        if (g != null) g.level = clampLevel(level);
    }

    public void setMuted(String name, boolean muted) {
        Group g = groups.get(name);
        if (g != null) g.muted = muted;
    }

    /** Whether a lane's group is muted (false for a lane in no group). */
    public boolean isLaneSilenced(String laneId) {
        Group g = groups.get(groupOf(laneId));
        return g != null && g.muted;
    }

    /** What a lane's sound is multiplied by: 1 in no group, 0 when its group is muted, else the group's level. */
    public float gainOfLane(String laneId) {
        Group g = groups.get(groupOf(laneId));
        if (g == null) return 1f;
        return g.muted ? 0f : g.level;
    }

    public static float clampLevel(float level) {
        if (Float.isNaN(level)) return 1f;
        return Math.max(0f, Math.min(MAX_LEVEL, level));
    }

    /** Deep copy, for undo snapshots. */
    public SoundGroups copy() {
        SoundGroups c = new SoundGroups();
        c.copyFrom(this);
        return c;
    }

    /** Replace everything with {@code other}'s contents (undo restore, load). */
    public void copyFrom(SoundGroups other) {
        groups.clear();
        laneGroup.clear();
        for (Group g : other.groups.values()) {
            Group n = new Group(g.name);
            n.level = g.level;
            n.muted = g.muted;
            groups.put(n.name, n);
        }
        laneGroup.putAll(other.laneGroup);
    }

    /** Same sends, levels and mutes (to tell whether a sheet changed anything, for its one undo step). */
    public boolean sameAs(SoundGroups other) {
        if (other == null || !laneGroup.equals(other.laneGroup) || groups.size() != other.groups.size()) return false;
        for (Group g : groups.values()) {
            Group o = other.groups.get(g.name);
            if (o == null || o.muted != g.muted || Math.abs(o.level - g.level) > 0.0001f) return false;
        }
        return true;
    }

    /** A name for a new group that is not taken yet: "Group 1", "Group 2"... with {@code base} as the word. */
    public String nextName(String base) {
        String b = base == null || base.trim().isEmpty() ? "Group" : base.trim();
        for (int n = 1; ; n++) {
            String name = b + " " + n;
            if (!groups.containsKey(name)) return name;
        }
    }

    /** Lane id to group name, in send order (for saving). */
    public Map<String, String> sends() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(laneGroup));
    }

    /** Rebuild from saved parts; groups without lanes are ignored. */
    public void restore(Map<String, String> sends, Map<String, float[]> levelAndMute) {
        groups.clear();
        laneGroup.clear();
        for (Map.Entry<String, String> e : sends.entrySet()) send(e.getKey(), e.getValue());
        if (levelAndMute == null) return;
        for (Map.Entry<String, float[]> e : levelAndMute.entrySet()) {
            Group g = groups.get(e.getKey());
            if (g == null || e.getValue() == null || e.getValue().length < 2) continue;
            g.level = clampLevel(e.getValue()[0]);
            g.muted = e.getValue()[1] != 0f;
        }
    }
}
