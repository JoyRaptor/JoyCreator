package com.fadcam.ui.faditor.export;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * W1-P020 "Export stems": which sound files a stems export writes. One per sound lane that is
 * heard in the mix, plus one for the film's own sound (spine clips + picture-in-picture sound).
 * Every stem is the whole timeline long, so they line up in any audio program and add back up to
 * the normal mix. Pure Java: the export dialog builds the plan, the audio-only composition asks
 * {@link #takesFilm} / {@link #takesLane} which parts of the mix a stem keeps.
 */
public final class StemPlan {

    /** The stem key for the film's own sound. Lane stems use the lane's id as their key. */
    public static final String FILM = "@film";

    /** Prefix of a sound group's stem key ({@link #groupKey}). Lane ids never start with it. */
    public static final String GROUP_PREFIX = "@group:";

    /** The name a sound lane gets when nobody named it ({@code Timeline#getAudioTracks}). */
    static final String DEFAULT_LANE_NAME = "Audio";

    private StemPlan() {}

    /** One sound lane as the timeline lists it, top to bottom. */
    public static final class Lane {
        public final String id;
        public final String name;
        /** At least one clip that is not muted, on a lane that is not muted. */
        public final boolean audible;

        public Lane(String id, String name, boolean audible) {
            this.id = id;
            this.name = name;
            this.audible = audible;
        }
    }

    /** One file to write: its key (see {@link #FILM}) and its extension-free name. */
    public static final class Stem {
        public final String key;
        public final String fileName;

        Stem(String key, String fileName) {
            this.key = key;
            this.fileName = fileName;
        }
    }

    /** One sound group as the stems plan needs it (from {@code AudioGroups}). */
    public static final class Group {
        public final String id;
        public final String name;
        public final boolean muted;

        public Group(String id, String name, boolean muted) {
            this.id = id;
            this.name = name;
            this.muted = muted;
        }
    }

    public static List<Stem> create(String projectName, boolean hasFilm, List<Lane> lanes) {
        return create(projectName, hasFilm, lanes, "Film sound");
    }

    /**
     * The stems for a project, film first, then the lanes in order. A lane that is muted or empty
     * is left out, as it is left out of the mix. Empty when no lane is heard: then there is
     * nothing to split, and the dialog does not offer stems.
     */
    public static List<Stem> create(String projectName, boolean hasFilm, List<Lane> lanes,
                                    String filmName) {
        return create(projectName, hasFilm, lanes, filmName, null, null);
    }

    /**
     * As above, with sound GROUPS: a lane (or the film) routed to a group is not its own stem;
     * the group is one stem instead, holding its members' sub-mix with the group's effects and
     * volume on the sum. A group that is muted, or that nothing heard is routed to, is left out,
     * as a muted lane is. Group stems come after the lanes, in group order.
     *
     * @param routes source (lane id, or {@link #FILM}) to group id; a route to a group not in
     *               {@code groups} counts as no route
     */
    public static List<Stem> create(String projectName, boolean hasFilm, List<Lane> lanes,
                                    String filmName, List<Group> groups, Map<String, String> routes) {
        Map<String, Group> byId = new HashMap<>();
        if (groups != null) for (Group g : groups) if (g != null && g.id != null) byId.put(g.id, g);
        List<Lane> heard = new ArrayList<>();
        if (lanes != null) {
            for (Lane lane : lanes) if (lane != null && lane.id != null && lane.audible) heard.add(lane);
        }
        if (heard.isEmpty()) return Collections.emptyList();
        String prefix = sanitize(projectName);
        if (prefix.isEmpty()) prefix = "Export";
        Set<String> used = new HashSet<>();
        Set<String> heardGroups = new HashSet<>();
        List<Stem> stems = new ArrayList<>();
        Group filmGroup = groupOf(FILM, byId, routes);
        if (hasFilm && filmGroup == null) {
            stems.add(new Stem(FILM, prefix + " - " + unique(used, sanitize(filmName))));
        } else if (hasFilm) {
            heardGroups.add(filmGroup.id);
        }
        for (int i = 0; lanes != null && i < lanes.size(); i++) {
            Lane lane = lanes.get(i);
            if (!heard.contains(lane)) continue;
            Group g = groupOf(lane.id, byId, routes);
            if (g != null) { heardGroups.add(g.id); continue; }
            String name = lane.name == null ? "" : sanitize(lane.name);
            if (name.isEmpty() || DEFAULT_LANE_NAME.equals(name)) name = "Lane " + (i + 1);
            stems.add(new Stem(lane.id, prefix + " - " + unique(used, name)));
        }
        for (int i = 0; groups != null && i < groups.size(); i++) {
            Group g = groups.get(i);
            if (g == null || g.id == null || g.muted || !heardGroups.contains(g.id)) continue;
            String name = g.name == null ? "" : sanitize(g.name);
            if (name.isEmpty()) name = "Group " + (i + 1);
            stems.add(new Stem(groupKey(g.id), prefix + " - " + unique(used, name)));
        }
        return stems;
    }

    /** The stem key of sound group {@code groupId}. */
    public static String groupKey(String groupId) {
        return GROUP_PREFIX + groupId;
    }

    /** The group id a stem key names, or null when the stem is not a group's. */
    public static String groupIdOf(String stem) {
        return stem != null && stem.startsWith(GROUP_PREFIX) ? stem.substring(GROUP_PREFIX.length()) : null;
    }

    private static Group groupOf(String source, Map<String, Group> byId, Map<String, String> routes) {
        if (routes == null) return null;
        String id = routes.get(source);
        return id == null ? null : byId.get(id);
    }

    /** Whether the film's own sound is in this export ({@code stem} null = the normal mix). */
    public static boolean takesFilm(String stem) {
        return stem == null || FILM.equals(stem);
    }

    /** Whether the sound lane {@code laneId} is in this export ({@code stem} null = the normal mix). */
    public static boolean takesLane(String stem, String laneId) {
        return stem == null || stem.equals(laneId);
    }

    /**
     * Group-aware form: {@code groupId} is the group the film is routed to (null = none). Grouped,
     * the film belongs to its group's stem and to no film stem.
     */
    public static boolean takesFilm(String stem, String groupId) {
        if (stem == null) return true;
        return groupId == null ? FILM.equals(stem) : stem.equals(groupKey(groupId));
    }

    /** Group-aware form of {@link #takesLane(String, String)}; see {@link #takesFilm(String, String)}. */
    public static boolean takesLane(String stem, String laneId, String groupId) {
        if (stem == null) return true;
        return groupId == null ? stem.equals(laneId) : stem.equals(groupKey(groupId));
    }

    private static String unique(Set<String> used, String name) {
        String out = name;
        for (int n = 2; !used.add(out.toLowerCase(java.util.Locale.ROOT)); n++) out = name + " " + n;
        return out;
    }

    /** Same characters stripped as a named-region export's file name (RegionExportPlan). */
    static String sanitize(String value) {
        if (value == null) return "";
        return value.trim().replaceAll("[/\\\\:*?\"<>|]", "").trim();
    }
}
