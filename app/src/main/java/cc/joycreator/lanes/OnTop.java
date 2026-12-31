package cc.joycreator.lanes;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.layers.LayerTrackDef;
import com.fadcam.ui.faditor.layers.TimedItem;
import com.fadcam.ui.faditor.layers.Track;
import com.fadcam.ui.faditor.layers.TrackFlags;
import com.fadcam.ui.faditor.layers.TrackKind;
import com.fadcam.ui.faditor.model.LaneRules;
import com.fadcam.ui.faditor.model.Timeline;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What is new lies on top, where it can be seen, and a copy lies next to its original (STU-w-newunder). The one place that says where a new object's lane and a
 * copy's lane go; the editor and Joybot both ask here.
 *
 * <p>The rows of {@link Timeline#getVisualBand()} run from the TOP down: row 0 is the highest row on the timeline and is drawn
 * last, over all others. A lane that is only created has no place in the order and counts as 0, under every lane that has one.</p>
 */
public final class OnTop {

    /**
     * Where a COPY goes: true, the row directly above its original (higher on the timeline, drawn over it); false, the row
     * directly below (lower on the timeline, drawn under it). The one switch for it. Below, by the owner's ruling of 12-30.
     */
    public static final boolean COPY_ABOVE = false;

    private OnTop() {}

    /** A new lane above everything there is. */
    @NonNull
    public static String newLane(@NonNull Timeline tl, @NonNull TrackKind kind, @NonNull String name) {
        int z = topZ(tl) + 1;
        String id = tl.createLayerTrack(kind, name);
        tl.getOrCreateTrackFlags(id).zIndex = z;
        return id;
    }

    /** Puts a lane that has nothing in it yet above everything there is. */
    public static void raise(@NonNull Timeline tl, @NonNull String lane) {
        List<Track> band = tl.getVisualBand();
        if (!band.isEmpty()) tl.getOrCreateTrackFlags(lane).zIndex = topZ(tl) + 1;
    }

    private static int topZ(Timeline tl) {
        int max = 0;
        for (Track t : tl.getVisualBand()) max = Math.max(max, t.getZIndex());
        return max;
    }

    /**
     * Where each of {@code lanes} (null: the text lane) stands among the rows, from the top: its row, or for a lane that is
     * empty and so has none, the row it would come before.
     */
    @NonNull
    public static int[] rows(@NonNull Timeline tl, @NonNull List<Track> band, @NonNull List<String> lanes) {
        int[] at = new int[lanes.size()];
        for (int i = 0; i < at.length; i++) {
            String id = lanes.get(i) == null ? "text" : lanes.get(i);
            int row = 0;
            while (row < band.size() && !id.equals(band.get(row).getId())) row++;
            if (row == band.size()) {
                TrackFlags f = tl.getTrackFlags(id);
                int z = f == null ? 0 : f.zIndex;
                // of lanes with the same place the text lane comes first; the visualizers never moved lie under all lanes
                for (row = 0; row < band.size(); row++) {
                    Track t = band.get(row);
                    if (t.getZIndex() < z || t.getZIndex() == z && ("text".equals(id) || t.getKind() == TrackKind.VISUALIZER)) break;
                }
            }
            at[i] = row;
        }
        return at;
    }

    /**
     * The lane for a copy that starts and ends where its original does: the row next to the original on {@link #COPY_ABOVE}'s
     * side if it is free over that time, else a new lane put in just there. All other rows keep their order.
     */
    @NonNull
    public static String laneForCopy(@NonNull Timeline tl, @NonNull String original, long startMs, long endMs,
                                     @NonNull TrackKind kind, @NonNull String name) {
        List<Track> band = tl.getVisualBand();
        int at = -1;
        for (int i = 0; i < band.size() && at < 0; i++) {
            if (original(band.get(i), original)) at = i;
        }
        if (at < 0) return newLane(tl, kind, name);
        int next = COPY_ABOVE ? at - 1 : at + 1;
        if (next >= 0 && next < band.size() && free(tl, band.get(next), startMs, endMs, kind == TrackKind.SPRITE)) return band.get(next).getId();

        String made = tl.createLayerTrack(kind, name);
        int row = COPY_ABOVE ? at : at + 1;
        int own = band.get(at).getZIndex();
        // the original's own place, or the one under it, is often enough: then no other row is touched. Which of two lanes with
        // the same place lies higher depends on what they were made for, so it is looked at and not guessed.
        for (int place = own; !COPY_ABOVE && place >= Math.max(0, own - 1); place--) {
            tl.getOrCreateTrackFlags(made).zIndex = place;
            List<Track> now = tl.getVisualBand();
            if (row < now.size() && made.equals(now.get(row).getId()) && original(now.get(at), original)) {
                tl.pruneDefaultTrackFlags();
                return made;
            }
        }
        int z = row < band.size() ? band.get(row).getZIndex() + 1 : own;
        tl.getOrCreateTrackFlags(made).zIndex = z;
        // what lies over it stays over it: moved up only as far as needed
        for (int i = row - 1; i >= 0; i--) {
            z = Math.max(z + 1, band.get(i).getZIndex());
            tl.getOrCreateTrackFlags(band.get(i).getId()).zIndex = z;
        }
        tl.pruneDefaultTrackFlags();
        return made;
    }

    private static boolean original(Track lane, String item) {
        for (TimedItem it : lane.getItems()) if (item.equals(it.getId())) return true;
        return false;
    }

    /** A locked or hidden row takes nothing; a row holds one sprite at most. */
    private static boolean free(Timeline tl, Track lane, long startMs, long endMs, boolean sprite) {
        if (lane.isLocked() || lane.isHidden() || lane.getKind() == TrackKind.AUDIO || lane.getKind() == TrackKind.VISUALIZER) return false;
        long total = tl.getTotalDurationMs();
        for (TimedItem other : lane.getItems()) {
            if (sprite && other.getSprite() != null) return false;
            long from = other.getTimelineStartMs(), length = other.getDisplayDurationMs(total);
            if (length > 0 && LaneRules.overlaps(startMs, endMs, from, from + length)) return false;
        }
        return true;
    }

    /** The rows as they are now, so that one Undo takes a new lane away and puts every other row back where it was. */
    public static final class Rows {
        private final Timeline tl;
        private final List<LayerTrackDef> lanes;
        private final Map<String, Integer> places;

        public Rows(@NonNull Timeline tl) {
            this.tl = tl;
            lanes = new ArrayList<>(tl.getExtraLayerTracks());
            places = places(tl);
        }

        private static Map<String, Integer> places(Timeline tl) {
            Map<String, Integer> z = new LinkedHashMap<>();
            for (Track t : tl.getVisualBand()) z.put(t.getId(), t.getZIndex());
            return z;
        }

        /** Whether a lane was made since. */
        public boolean grew() { return !made().isEmpty(); }

        private List<LayerTrackDef> made() {
            List<LayerTrackDef> made = new ArrayList<>(tl.getExtraLayerTracks());
            made.removeAll(lanes);
            return made;
        }

        /** To be asked for once the change is made: makes it again. */
        @NonNull
        public Runnable again() {
            List<LayerTrackDef> made = made();
            Map<String, Integer> now = changed(places(tl), places);
            return () -> {
                for (LayerTrackDef d : made) if (tl.getLayerTrackDef(d.getId()) == null) tl.restoreLayerTrackDef(d);
                place(now);
            };
        }

        /** To be asked for once the change is made: takes it back. To be run when what lay on the new lanes is gone. */
        @NonNull
        public Runnable back() {
            List<LayerTrackDef> made = made();
            Map<String, Integer> then = changed(places, places(tl));
            return () -> {
                for (LayerTrackDef d : made) {
                    tl.removeLayerTrackDef(d.getId());
                    tl.setTrackFlags(d.getId(), null);
                }
                place(then);
            };
        }

        private static Map<String, Integer> changed(Map<String, Integer> to, @Nullable Map<String, Integer> from) {
            Map<String, Integer> out = new LinkedHashMap<>();
            for (Map.Entry<String, Integer> e : to.entrySet()) {
                if (from == null || !e.getValue().equals(from.get(e.getKey()))) out.put(e.getKey(), e.getValue());
            }
            return Collections.unmodifiableMap(out);
        }

        private void place(Map<String, Integer> z) {
            for (Map.Entry<String, Integer> e : z.entrySet()) tl.getOrCreateTrackFlags(e.getKey()).zIndex = e.getValue();
            tl.pruneDefaultTrackFlags();
        }
    }
}