package com.fadcam.ui.faditor.pick;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.layers.TimedItem;
import com.fadcam.ui.faditor.layers.Track;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.Timeline;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The push tab (UX-GRP): everything that starts after the playhead slides together, film clips and sounds included.
 *
 * <p>The film opens a gap before the first clip that moves, or grows the gap already there; pulling back closes it and
 * stops at the clip before. Whatever began before the playhead stays, at its own length. With no film clip after the
 * playhead only the layers and sounds move, and pulling stops at what is before them on their lane.</p>
 */
public final class PushMove {

    /** Something that starts this close before the playhead counts as starting at it. */
    static final long NEAR_MS = 50L;

    private final Timeline tl;
    private final FilmState before;
    private final Riders riders;
    @Nullable private final FilmState.GapMaker gaps;
    /** The first film clip that moves, or -1. */
    private final int firstFilm;
    private final int filmCount;
    /** The gap already in front of it (0 = none), and the blend that goes when black opens there. */
    private final long gap, blend;
    private final long floor;

    public PushMove(@NonNull Timeline tl, long atMs, @Nullable FilmState.GapMaker gaps) {
        this.tl = tl;
        this.gaps = gaps;
        this.before = FilmState.capture(tl);
        long from = atMs - NEAR_MS;
        int n = FilmState.realCount(tl), f = -1;
        long[] starts = tl.clipStarts();
        for (int i = 0; i < n && f < 0; i++) if (starts[i] >= from) f = i;
        if (f >= 0 && f < n && FilmState.isGap(tl.getClip(f))) f++;     // the gap itself gives; the clip after it moves
        if (f >= n) f = -1;
        firstFilm = f;
        filmCount = f < 0 ? 0 : n - f;
        gap = f > 0 && FilmState.isGap(tl.getClip(f - 1)) ? FilmState.spanMs(tl.getClip(f - 1)) : 0L;
        blend = f > 0 && gap == 0 ? tl.overlapBeforeClipMs(f) - tl.overlapBeforeClipMs(f - 1) : 0L;
        Set<String> moved = new HashSet<>();
        for (int i = f; f >= 0 && i < n; i++) moved.add(tl.getClip(i).getId());
        riders = new Riders(tl, Riders.pushed(tl, from, moved), moved);
        long room = riders.isEmpty() ? Long.MAX_VALUE : riders.earliest();
        floor = -Math.min(room, f >= 0 ? gap : roomOnLanes());
    }

    /** Is there anything to push from here? */
    public static boolean anything(@NonNull Timeline tl, long atMs) {
        long from = atMs - NEAR_MS;
        long[] starts = tl.clipStarts();
        for (int i = FilmState.realCount(tl) - 1; i >= 0 && starts[i] >= from; i--) {
            if (!FilmState.isGap(tl.getClip(i))) return true;
        }
        return !Riders.startingFrom(tl, from).isEmpty();
    }

    /** Everything that starts from here on, film clips first: what After picks. The film's own black is not a thing. */
    @NonNull
    public static Set<String> idsFrom(@NonNull Timeline tl, long atMs) {
        long from = atMs - NEAR_MS;
        Set<String> out = new java.util.LinkedHashSet<>();
        int n = FilmState.realCount(tl);
        long[] starts = tl.clipStarts();
        for (int i = 0; i < n; i++) {
            if (starts[i] >= from && !FilmState.isGap(tl.getClip(i))) out.add(tl.getClip(i).getId());
        }
        out.addAll(Riders.pushed(tl, from, new HashSet<>(out)));
        return out;
    }

    public boolean isEmpty() { return firstFilm < 0 && riders.isEmpty(); }

    public int count() { return filmCount + riders.starts.size(); }

    /** The first film clip that slides, or -1. */
    public int firstFilm() { return firstFilm; }

    /** How far everything goes when the finger has gone {@code deltaMs}. */
    public long landing(long deltaMs) {
        if (isEmpty()) return 0L;
        long d = Math.max(floor, deltaMs);
        if (firstFilm < 0 || d == 0L) return d;
        if (gaps == null) return 0L;
        long now = FilmState.gapLength(gap + d - blend);
        if (now == 0L && gap == 0L) return 0L;
        return Math.max(floor, now - gap + blend);
    }

    /** Layers and sounds follow the finger as it goes; the film's clips are drawn shifted by the timeline. */
    public void preview(long deltaMs) {
        riders.placeAll(landing(deltaMs));
        tl.rebaselineLinkOffsets();
    }

    public void cancel() {
        before.restoreRiders(tl);
        tl.rebaselineLinkOffsets();
    }

    /** Do it. Null when nothing moved. */
    @Nullable
    public MoveStep commit(long deltaMs) {
        cancel();
        long d = landing(deltaMs);
        if (d == 0L) return null;
        if (firstFilm >= 0) {
            long now = gap + d - blend;
            Clip there = gap > 0 ? tl.getClip(firstFilm - 1) : null;
            Clip black = there != null ? there : gaps.gap(now);
            if (black == null) return null;
            List<Clip> wanted = new ArrayList<>(tl.getClips());
            Clip firstMoved = wanted.get(firstFilm);
            Map<String, Long> was = tl.beginStructural();
            if (there == null) wanted.add(firstFilm, black);
            else if (now <= 0L) wanted.remove(firstFilm - 1);
            if (now > 0L) FilmState.setGapLength(black, now);
            FilmState.reorder(tl, wanted);
            tl.endStructural(was);
            d = tl.captureClipStarts().get(firstMoved.getId()) - was.get(firstMoved.getId());
        }
        riders.placeAll(d);
        tl.resyncAttachedVisualizers();
        tl.rebaselineLinkOffsets();
        return new MoveStep(tl, before, d, count(), firstFilm >= 0, firstFilm >= 0 || riders.hasSound());
    }

    /** How far back the moved layers can go before one meets something that stays on its own lane. */
    private long roomOnLanes() {
        long room = Long.MAX_VALUE;
        long total = tl.getTotalDurationMs();
        List<Track> lanes = new ArrayList<>(tl.getVisualBand());
        lanes.addAll(tl.getAudioTracks());
        for (Track t : lanes) {
            List<long[]> stay = new ArrayList<>();
            List<Long> go = new ArrayList<>();
            for (TimedItem it : t.getItems()) {
                long s = it.getTimelineStartMs();
                if (riders.starts.containsKey(it.getId())) go.add(s);
                else stay.add(new long[]{s, s + it.getDisplayDurationMs(total)});
            }
            if (go.isEmpty()) continue;
            long lead = Collections.min(go);
            for (long[] span : stay) if (span[0] <= lead) room = Math.min(room, Math.max(0L, lead - span[1]));
        }
        return room;
    }
}
