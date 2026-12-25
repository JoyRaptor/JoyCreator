package com.fadcam.ui.faditor.pick;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.Timeline;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Moving the picked set in time, film clips and everything else together (UX-GRP).
 *
 * <p><b>Only layers and sounds picked:</b> they slide by the finger's own time, and stop together at 0.</p>
 *
 * <p><b>Film clips picked too:</b> the film has no holes, so a picked clip lands between two others: every picked run
 * hops the same number of clips, the number whose landing is nearest the finger. Where there is room it slides
 * instead: inside a gap, or past the end of the film (black opens before it). The picked layers go exactly as far as
 * the picked clip they sit on, so they stay over the same footage; things nobody picked stay with theirs.</p>
 *
 * <p>Where it lands is worked out from where the finger IS, never from how long it stayed there.</p>
 */
public final class SetMove {

    private final Timeline tl;
    private final FilmState before;
    private final Riders riders;
    @Nullable private final FilmState.GapMaker gaps;

    /** The film without the editor's black tail, and which of it is picked. */
    private final List<Clip> film = new ArrayList<>();
    private final boolean[] picked;
    private final int filmPicked;
    private final int first;                 // the first picked film clip
    private final Landing[] hops;
    /** One run of picked clips: the gap before and after it, and whether nothing follows it. */
    private final boolean oneRun, endRun;
    private final int runEnd;                // one past the run's last clip
    private final long gapLeft, gapRight, blendLeft;
    /** The film clip each picked layer goes with. */
    private final Map<String, String> clipOfRider = new HashMap<>();

    private static final class Landing {
        final int hop;
        final long left, right;              // gap lengths beside the run; -1 = not a slide
        final long delta;
        Landing(int hop, long left, long right, long delta) {
            this.hop = hop; this.left = left; this.right = right; this.delta = delta;
        }
    }

    public SetMove(@NonNull Timeline tl, @NonNull Collection<String> ids, @Nullable FilmState.GapMaker gaps) {
        this.tl = tl;
        this.gaps = gaps;
        this.before = FilmState.capture(tl);
        int n = FilmState.realCount(tl);
        Set<String> filmIds = new HashSet<>();
        picked = new boolean[n];
        int count = 0, f = -1, runs = 0, end = -1;
        for (int i = 0; i < n; i++) {
            Clip c = tl.getClip(i);
            film.add(c);
            if (!ids.contains(c.getId())) continue;
            picked[i] = true;
            filmIds.add(c.getId());
            if (f < 0) f = i;
            if (i == 0 || !picked[i - 1]) runs++;
            end = i + 1;
            count++;
        }
        filmPicked = count;
        first = f;
        runEnd = end;
        oneRun = runs == 1;
        endRun = oneRun && end == n;
        riders = new Riders(tl, ids, filmIds);
        gapLeft = oneRun && f > 0 && FilmState.isGap(film.get(f - 1)) ? FilmState.spanMs(film.get(f - 1)) : 0L;
        gapRight = oneRun && end < n && FilmState.isGap(film.get(end)) ? FilmState.spanMs(film.get(end)) : 0L;
        blendLeft = oneRun && f > 0 ? tl.overlapBeforeClipMs(f) - tl.overlapBeforeClipMs(f - 1) : 0L;
        hops = count == 0 ? new Landing[0] : allHops();
        long[] starts = tl.clipStarts();
        if (count > 0) for (Map.Entry<String, Long> e : riders.starts.entrySet()) {
            clipOfRider.put(e.getKey(), clipFor(e.getValue(), starts));
        }
    }

    public boolean movesFilm() { return filmPicked > 0; }

    public boolean isEmpty() { return filmPicked == 0 && riders.isEmpty(); }

    public int count() { return filmPicked + riders.starts.size(); }

    /** How far the set goes when the finger has gone {@code deltaMs}. */
    public long landing(long deltaMs) {
        if (filmPicked > 0) return best(deltaMs).delta;
        return riders.isEmpty() ? 0L : Math.max(-riders.earliest(), deltaMs);
    }

    /** The landing one clip earlier (-1) or later (+1) of a set with film clips in it; 0 when that way is the end. */
    long nextHop(int way) {
        long best = 0L;
        for (Landing l : hops) {
            if (l.hop == way) best = l.delta;
        }
        return best;
    }

    /**
     * Where on the film as it is now the picked clips would go in: the edge they lead with, moved by the landing.
     * -1 when no film clip is picked, or when they would stay where they are.
     */
    public long landingSeamMs(long deltaMs) {
        if (filmPicked == 0) return -1L;
        long d = best(deltaMs).delta;
        if (d == 0L) return -1L;
        if (d < 0L) return tl.getClipStartMs(first) + d;
        int last = first;
        while (last + 1 < film.size() && picked[last + 1]) last++;
        return tl.getClipStartMs(last) + FilmState.spanMs(film.get(last)) + d;
    }

    /**
     * Show the drag as it goes: layers alone follow the finger. A set with film clips changes nothing until the
     * finger lifts (the timeline draws where it will land), because the player is running on that film.
     */
    public void preview(long deltaMs) {
        if (filmPicked > 0) return;
        riders.placeAll(landing(deltaMs));
        tl.rebaselineLinkOffsets();         // what was not picked stays, kept together or not
    }

    public void cancel() {
        if (filmPicked > 0) return;
        before.restoreRiders(tl);
        tl.rebaselineLinkOffsets();
    }

    /** Do it. Null when nothing moved. */
    @Nullable
    public MoveStep commit(long deltaMs) {
        cancel();
        long d = landing(deltaMs);
        if (d == 0L) return null;
        if (filmPicked == 0) {
            riders.placeAll(d);
        } else {
            Landing l = best(deltaMs);
            List<Clip> wanted = l.left >= 0 ? slid(l) : hopped(l.hop);
            if (wanted == null) return null;
            Map<String, Long> was = tl.beginStructural();
            if (l.left > 0 && gapLeft > 0) FilmState.setGapLength(film.get(first - 1), l.left);
            if (l.right > 0 && gapRight > 0) FilmState.setGapLength(film.get(runEnd), l.right);
            FilmState.reorder(tl, wanted);
            tl.endStructural(was);                      // what nobody picked stays with its footage
            Map<String, Long> now = tl.captureClipStarts();
            for (Map.Entry<String, Long> e : riders.starts.entrySet()) {
                String host = clipOfRider.get(e.getKey());
                riders.place(e.getKey(), e.getValue() + now.get(host) - was.get(host));
            }
            d = now.get(film.get(first).getId()) - was.get(film.get(first).getId());
        }
        tl.resyncAttachedVisualizers();
        tl.rebaselineLinkOffsets();
        return new MoveStep(tl, before, d, count(), filmPicked > 0, filmPicked > 0 || riders.hasSound());
    }

    // ── where it can land ──────────────────────────────────────────────────────────────────────────────────────

    /** Every whole-clip landing. All runs hop together, so the one nearest an end stops them all. */
    @NonNull
    private Landing[] allHops() {
        int unpicked = film.size() - filmPicked;
        int leftMost = 0, rightMost = 0, seen = 0;
        boolean any = false;
        long[] unpickedStart = new long[unpicked + 1];
        for (int i = 0; i < film.size(); i++) {
            if (!picked[i]) {
                unpickedStart[seen + 1] = unpickedStart[seen] + FilmState.spanMs(film.get(i));
                seen++;
            } else {
                if (!any) { leftMost = seen; any = true; }
                rightMost = seen;
            }
        }
        List<Landing> out = new ArrayList<>();
        for (int k = -leftMost; k <= unpicked - rightMost; k++) {
            out.add(new Landing(k, -1, -1, unpickedStart[leftMost + k] - unpickedStart[leftMost]));
        }
        return out.toArray(new Landing[0]);
    }

    @NonNull
    private Landing best(long deltaMs) {
        Landing best = null;
        for (Landing l : hops) {
            if (best == null || Math.abs(l.delta - deltaMs) < Math.abs(best.delta - deltaMs)) best = l;
        }
        Landing slide = slide(deltaMs);
        if (slide != null && Math.abs(slide.delta - deltaMs) <= Math.abs(best.delta - deltaMs)) best = slide;
        return best;
    }

    /** The nearest place with room to slide, or null. */
    @Nullable
    private Landing slide(long deltaMs) {
        if (!oneRun || gaps == null) return null;
        if (gapLeft == 0 && gapRight == 0 && !endRun) return null;
        long blend = gapLeft == 0 ? blendLeft : 0L;      // the blend that goes when black opens before the run
        long left = FilmState.gapLength(gapLeft + deltaMs - blend);
        long right = 0L;
        if (!endRun) {
            left = Math.min(left, gapLeft + gapRight);
            right = gapLeft + gapRight - left;
            if (right > 0 && right < FilmState.MIN_GAP_MS) { left += right; right = 0L; }
        }
        if (left == gapLeft) return new Landing(0, left, right, 0L);
        return new Landing(0, left, right, left - gapLeft + (left > 0 ? blend : 0L));
    }

    @NonNull
    private List<Clip> hopped(int k) {
        List<Clip> still = new ArrayList<>();
        for (int i = 0; i < film.size(); i++) if (!picked[i]) still.add(film.get(i));
        List<Clip> out = new ArrayList<>();
        int seen = 0, next = 0;                          // next = how many unpicked clips are already placed
        for (int i = 0; i < film.size(); i++) {
            if (!picked[i]) { seen++; continue; }
            while (next < seen + k) out.add(still.get(next++));
            out.add(film.get(i));
        }
        while (next < still.size()) out.add(still.get(next++));
        return withTail(out);
    }

    /** The run between its two gaps, each made, resized or taken away; null when a gap could not be made. */
    @Nullable
    private List<Clip> slid(@NonNull Landing l) {
        int from = gapLeft > 0 ? first - 1 : first;
        int to = gapRight > 0 ? runEnd + 1 : runEnd;
        Clip left = gap(gapLeft > 0 ? film.get(first - 1) : null, l.left);
        Clip right = gap(gapRight > 0 ? film.get(runEnd) : null, l.right);
        if ((l.left > 0 && left == null) || (l.right > 0 && right == null)) return null;
        List<Clip> out = new ArrayList<>(film.subList(0, from));
        if (left != null) out.add(left);
        out.addAll(film.subList(first, runEnd));
        if (right != null) out.add(right);
        out.addAll(film.subList(to, film.size()));
        return withTail(out);
    }

    @Nullable
    private Clip gap(@Nullable Clip there, long ms) {
        if (ms <= 0) return null;
        if (there == null) return gaps == null ? null : gaps.gap(ms);
        return there;                                    // commit gives it its new length
    }

    @NonNull
    private List<Clip> withTail(@NonNull List<Clip> out) {
        for (int i = film.size(); i < tl.getClipCount(); i++) out.add(tl.getClip(i));
        return out;
    }

    /** The picked clip a layer sits on, else the picked clip nearest to it. */
    @NonNull
    private String clipFor(long startMs, @NonNull long[] starts) {
        int under = 0, near = first;
        long best = Long.MAX_VALUE;
        for (int i = 0; i < film.size(); i++) {
            long s = starts[i];
            if (s <= startMs) under = i;
            if (!picked[i]) continue;
            long e = s + FilmState.spanMs(film.get(i));
            long far = startMs < s ? s - startMs : Math.max(0L, startMs - e);
            if (far < best) { best = far; near = i; }
        }
        return film.get(picked[under] ? under : near).getId();
    }
}
