package com.fadcam.ui.faditor.export;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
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

    /** A sound group's stem key is this prefix and the group's name (lane ids never start with "@"). */
    public static final String GROUP = "@group:";

    /** The name a sound lane gets when nobody named it ({@code Timeline#getAudioTracks}). */
    static final String DEFAULT_LANE_NAME = "Audio";

    private StemPlan() {}

    /** One sound lane as the timeline lists it, top to bottom. */
    public static final class Lane {
        public final String id;
        public final String name;
        /** At least one clip that is not muted, on a lane that is not muted. */
        public final boolean audible;
        /** The sound group the lane is sent to (W1-P020), or null. */
        public final String group;

        public Lane(String id, String name, boolean audible) {
            this(id, name, audible, null);
        }

        public Lane(String id, String name, boolean audible, String group) {
            this.id = id;
            this.name = name;
            this.audible = audible;
            this.group = group == null || group.trim().isEmpty() ? null : group.trim();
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
        List<Lane> heard = new ArrayList<>();
        if (lanes != null) {
            for (Lane lane : lanes) if (lane != null && lane.id != null && lane.audible) heard.add(lane);
        }
        if (heard.isEmpty()) return Collections.emptyList();
        String prefix = sanitize(projectName);
        if (prefix.isEmpty()) prefix = "Export";
        Set<String> used = new HashSet<>();
        List<Stem> stems = new ArrayList<>();
        if (hasFilm) stems.add(new Stem(FILM, prefix + " - " + unique(used, sanitize(filmName))));
        Set<String> groupsDone = new HashSet<>();
        for (int i = 0; lanes != null && i < lanes.size(); i++) {
            Lane lane = lanes.get(i);
            if (!heard.contains(lane)) continue;
            if (lane.group != null) {
                // W1-P020: a sound group is one stem, at the place of its first heard lane.
                if (!groupsDone.add(lane.group)) continue;
                String g = sanitize(lane.group);
                stems.add(new Stem(GROUP + lane.group, prefix + " - " + unique(used, g.isEmpty() ? "Group" : g)));
                continue;
            }
            String name = lane.name == null ? "" : sanitize(lane.name);
            if (name.isEmpty() || DEFAULT_LANE_NAME.equals(name)) name = "Lane " + (i + 1);
            stems.add(new Stem(lane.id, prefix + " - " + unique(used, name)));
        }
        return stems;
    }

    /** Whether the film's own sound is in this export ({@code stem} null = the normal mix). */
    public static boolean takesFilm(String stem) {
        return stem == null || FILM.equals(stem);
    }

    /** Whether the sound lane {@code laneId} is in this export ({@code stem} null = the normal mix). */
    public static boolean takesLane(String stem, String laneId) {
        return takesLane(stem, laneId, null);
    }

    /** As above for a lane sent to {@code group} (null for none): a grouped lane is in its group's stem only. */
    public static boolean takesLane(String stem, String laneId, String group) {
        if (stem == null) return true;
        if (group != null && !group.trim().isEmpty()) return stem.equals(GROUP + group.trim());
        return stem.equals(laneId);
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
