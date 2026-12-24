package com.fadcam.ui.faditor.pick;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.RiderPositions;
import com.fadcam.ui.faditor.model.SpineTail;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.Transition;
import com.fadcam.ui.faditor.model.WaveformOverlayInstance;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The film at one moment: the clips in order, how long each gap is, the transitions, and where every layer sat.
 * A set move or a push is undone by putting this back (UX-GRP). The film has no start times and no holes: a clip
 * starts where the one before it ends, and an empty stretch is a black clip named {@link #GAP_NAME}.
 */
public final class FilmState {

    /** The name the editor gives the black spacer a gap delete leaves; the only black clip a move may resize. */
    public static final String GAP_NAME = "Gap";
    /** A film clip is never shorter than this. */
    public static final long MIN_GAP_MS = 100L;

    /** Makes a black gap clip of a length; the editor supplies it (it needs a file on disk). */
    public interface GapMaker { @Nullable Clip gap(long ms); }

    private final List<Clip> order;
    private final long[] outs;
    private final List<Transition> transitions;
    private final RiderPositions riders;
    /** Visualizers tied to a clip: {clip id, offset, length, sound source}. */
    private final Map<String, Object[]> tied = new HashMap<>();

    /** The lane each layer and sound was in: a move that finds its lane taken goes to another. */
    private final Map<String, String> lanes = new HashMap<>();

    private FilmState(@NonNull Timeline tl) {
        for (com.fadcam.ui.faditor.model.TextOverlayItem o : tl.getTextOverlays()) lanes.put(o.getId(), o.getLayerId());
        for (com.fadcam.ui.faditor.sprite.SpriteOverlayItem o : tl.getSpriteOverlays()) lanes.put(o.getId(), o.getLayerId());
        for (Clip o : tl.getOverlayClips()) lanes.put(o.getId(), o.getLayerId());
        for (com.fadcam.ui.faditor.model.AudioClip o : tl.getAudioClips()) lanes.put(o.getId(), o.getLayerId());
        order = new ArrayList<>(tl.getClips());
        outs = new long[order.size()];
        for (int i = 0; i < outs.length; i++) outs[i] = order.get(i).getOutPointMs();
        transitions = tl.snapshotTransitions();
        riders = RiderPositions.capture(tl);
        for (WaveformOverlayInstance w : tl.getWaveformOverlays()) {
            if (w.getAttachedClipId() == null) continue;
            tied.put(w.getId(), new Object[]{w.getAttachedClipId(), w.getAttachOffsetMs(),
                    w.getAttachDurationMs(), w.getAudioSourceRef()});
        }
    }

    @NonNull
    public static FilmState capture(@NonNull Timeline tl) { return new FilmState(tl); }

    /** Clips, gap lengths and transitions back as they were. */
    void restoreFilm(@NonNull Timeline tl) {
        setOrder(tl, order);
        for (int i = 0; i < outs.length; i++) {
            Clip c = order.get(i);
            if (isGap(c) && c.getOutPointMs() != outs[i]) c.setOutPointMs(outs[i]);
        }
        tl.restoreTransitions(transitions);
    }

    /** Every layer back at its recorded time and in its lane, anchors included. */
    void restoreRiders(@NonNull Timeline tl) {
        for (WaveformOverlayInstance w : tl.getWaveformOverlays()) {
            Object[] t = tied.get(w.getId());
            if (t == null) continue;
            w.setAttachedClipId((String) t[0]);
            w.setAttachOffsetMs((Long) t[1]);
            w.setAttachDurationMs((Long) t[2]);
            w.setAudioSourceRef((String) t[3]);
        }
        riders.restore(tl);
        for (com.fadcam.ui.faditor.model.TextOverlayItem o : tl.getTextOverlays()) {
            if (lanes.containsKey(o.getId())) o.setLayerId(lanes.get(o.getId()));
        }
        for (com.fadcam.ui.faditor.sprite.SpriteOverlayItem o : tl.getSpriteOverlays()) {
            if (lanes.containsKey(o.getId())) o.setLayerId(lanes.get(o.getId()));
        }
        for (Clip o : tl.getOverlayClips()) if (lanes.containsKey(o.getId())) o.setLayerId(lanes.get(o.getId()));
        for (com.fadcam.ui.faditor.model.AudioClip o : tl.getAudioClips()) {
            if (lanes.containsKey(o.getId())) o.setLayerId(lanes.get(o.getId()));
        }
        tl.resyncAttachedVisualizers();
    }

    public static boolean isGap(@NonNull Clip c) {
        return c.isImageClip() && GAP_NAME.equals(c.getDisplayName());
    }

    /** On-timeline length of a film clip. */
    static long spanMs(@NonNull Clip c) {
        return c.hasLoopExtension() ? c.getVisualDurationMs() : c.getTrimmedDurationMs();
    }

    /** How many film clips are the user's: all but the editor's own black tail, which is always last. */
    public static int realCount(@NonNull Timeline tl) {
        int n = tl.getClipCount();
        return n > 0 && SpineTail.isAutoBlank(tl.getClip(n - 1)) ? n - 1 : n;
    }

    /** A gap's length: nothing, or at least the shortest clip the film allows. */
    static long gapLength(long wantedMs) {
        if (wantedMs < MIN_GAP_MS / 2) return 0L;
        return Math.max(MIN_GAP_MS, wantedMs);
    }

    static void setGapLength(@NonNull Clip gap, long ms) {
        long out = gap.getInPointMs() + com.fadcam.ui.faditor.model.PreviewClock.mediaSpanRound(gap.getSpeedMultiplier(), ms);
        if (gap.getSourceDurationMs() < out) gap.setSourceDurationMs(out);
        gap.setOutPointMs(out);
    }

    private static void setOrder(@NonNull Timeline tl, @NonNull List<Clip> wanted) {
        for (int i = tl.getClipCount() - 1; i >= 0; i--) tl.removeClip(i);
        for (Clip c : wanted) tl.addClip(c);
    }

    /**
     * Put the film in a new order; a transition stays between the two clips it joins, and goes when they part
     * (undo brings it back).
     */
    static void reorder(@NonNull Timeline tl, @NonNull List<Clip> wanted) {
        List<Clip> before = new ArrayList<>(tl.getClips());
        List<Transition> kept = new ArrayList<>();
        for (Transition t : tl.snapshotTransitions()) {
            if (t.clipIndex < 0 || t.clipIndex + 1 >= before.size()) continue;
            int left = indexOf(wanted, before.get(t.clipIndex));
            if (left < 0 || left + 1 >= wanted.size() || wanted.get(left + 1) != before.get(t.clipIndex + 1)) continue;
            t.clipIndex = left;
            kept.add(t);
        }
        setOrder(tl, wanted);
        tl.restoreTransitions(kept);
    }

    /** By identity: two clips are the same clip only when they are the same object. */
    static int indexOf(@NonNull List<Clip> in, @NonNull Clip c) {
        for (int i = 0; i < in.size(); i++) if (in.get(i) == c) return i;
        return -1;
    }
}
