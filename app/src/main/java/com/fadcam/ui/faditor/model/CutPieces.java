package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.LongUnaryOperator;

/**
 * A film clip cut into pieces within one edit (STU-joybotcuts: Joybot takes the ums out, one or many at once). Everything over it
 * goes by the map of the same cut by hand, {@link FilmGapCut}'s and {@link SoundCutRipple}'s: what lay over film that was taken out
 * begins where the film goes on, and an end stays on its word. The clips' own ripple moves a layer by how far the clip under it
 * moved, and here that was the first piece, which alone keeps the clip's name: it stood still and so did every layer.
 *
 * <p>Other clips may have changed in the same edit; what lies over those goes as it always did.</p>
 */
final class CutPieces extends SoundCutRipple {
    /** As {@code Timeline.speedOf} tells a clip. */
    private static final int SPEED = 0, LEAD = 1, LENGTH = 2, IN = 3, SOURCE = 4, OUT = 5;

    /** The clips before the edit by their start, and of those that were cut up the map, told from the clip's own start. */
    private final TreeMap<Long, String> lay = new TreeMap<>();
    private final Map<String, Cut> cuts = new HashMap<>();
    /** How far what starts at a moment over any other clip goes. */
    private final LongUnaryOperator others;

    private static final class Cut {
        final long start, end, by;
        final SoundCutRipple how;
        /** What was taken out, as the timeline was: in order, apart. */
        final List<long[]> gone = new ArrayList<>();
        /** Where its pieces start now. */
        final List<Long> starts = new ArrayList<>();

        /** @param of the pieces in film order: {start in the file, its end, start on the timeline, length there} */
        Cut(@NonNull long[] was, long start, @NonNull List<long[]> of) {
            this.start = start;
            end = start + was[LENGTH];
            by = of.get(0)[2] - start;
            float speed = Float.intBitsToFloat((int) was[SPEED]);
            long[][] kept = new long[of.size()][];
            for (int i = 0; i < kept.length; i++) {
                long[] p = of.get(i);
                kept[i] = new long[]{start + SpeedSpan.editorRound(speed, p[0] - was[IN]), start + SpeedSpan.editorRound(speed, p[1] - was[IN]), p[2] - by};
            }
            long from = start;
            for (long[] k : kept) {
                if (k[0] > from) gone.add(new long[]{from, k[0]});
                from = k[1];
            }
            if (end > from) gone.add(new long[]{from, end});
            for (long[] p : of) starts.add(p[2]);
            long[] last = of.get(kept.length - 1);
            how = new SoundCutRipple(kept, end, last[2] + last[3] - by);
        }
    }

    private CutPieces(@NonNull LongUnaryOperator others) {
        super(new long[0][], Long.MAX_VALUE, Long.MAX_VALUE);
        this.others = others;
    }

    /**
     * Null when no clip was cut up: then nothing here has a say.
     *
     * @param takenFrom clips told to have had film taken out: one piece left of those is a cut too, of any other it is a trim
     * @param were the clips before the edit by id, {@code now} as they are; {@code before} and {@code after}: where they started
     */
    @Nullable
    static CutPieces of(@NonNull Map<String, long[]> were, @NonNull Map<String, Long> before,
                        @NonNull Map<String, long[]> now, @NonNull Map<String, Long> after,
                        @NonNull Set<String> takenFrom, @NonNull LongUnaryOperator others) {
        List<String> fresh = new ArrayList<>();
        for (String id : now.keySet()) if (!were.containsKey(id)) fresh.add(id);
        if (fresh.isEmpty() && takenFrom.isEmpty()) return null;
        CutPieces all = new CutPieces(others);
        for (Map.Entry<String, long[]> e : were.entrySet()) {
            long[] was = e.getValue();
            Long start = before.get(e.getKey());
            if (start == null || was[SOURCE] == 0 || was[LEAD] != 0) continue;
            List<long[]> of = new ArrayList<>();
            for (Map.Entry<String, long[]> c : now.entrySet()) {
                long[] p = c.getValue();
                if ((c.getKey().equals(e.getKey()) || fresh.contains(c.getKey())) && part(was, p)) {
                    of.add(new long[]{p[IN], p[OUT], after.get(c.getKey()), p[LENGTH]});
                }
            }
            if (of.isEmpty() || now.containsKey(e.getKey()) && (!part(was, now.get(e.getKey())) || of.size() == 1 && !takenFrom.contains(e.getKey()))) continue;
            of.sort((a, b) -> Long.compare(a[0], b[0]));
            if (cutUp(was, of)) all.cuts.put(e.getKey(), new Cut(was, start, of));
        }
        if (all.cuts.isEmpty()) return null;
        for (Map.Entry<String, Long> e : before.entrySet()) all.lay.putIfAbsent(e.getValue(), e.getKey());
        return all;
    }

    private static boolean part(@NonNull long[] of, @NonNull long[] p) {
        return p[SOURCE] == of[SOURCE] && p[SPEED] == of[SPEED] && p[LEAD] == 0 && p[IN] >= of[IN] && p[OUT] <= of[OUT];
    }

    /** Film was taken out and what is left closed up, one after another: not a split, not a copy, not something put in between. */
    private static boolean cutUp(@NonNull long[] was, @NonNull List<long[]> of) {
        long film = 0;
        for (int i = 0; i < of.size(); i++) {
            long[] p = of.get(i), last = i == 0 ? null : of.get(i - 1);
            if (last != null && (p[0] < last[1] || p[2] != last[2] + last[3])) return false;
            film += p[1] - p[0];
        }
        return film < was[OUT] - was[IN];
    }

    /** Where {@code t} is now, going with the clip that {@code by} lay over. */
    private long map(long t, long by) {
        Map.Entry<Long, String> over = lay.floorEntry(by);
        Cut c = over == null ? null : cuts.get(over.getValue());
        return c == null ? t + others.applyAsLong(by) : c.how.map(t) + c.by;
    }

    @Override long map(long t) { return map(t, t); }

    @Override long mapOut(long start, long newStart, long end) {
        boolean touched = false;
        for (Cut c : cuts.values()) touched |= start < c.end && end > c.start;
        long length = end - start, to = touched ? map(end, end - 1) - newStart : length;
        return newStart + (to < 0 || to > length ? length : to);   // parted or slowed down in the same edit: its own length
    }

    /** How far a clip filmed with the film may start from it and still be in step with it; further off, somebody put it there. */
    private static final long IN_STEP_MS = 40;

    /**
     * The webcam filmed with a clip that was cut up is cut with it, and each piece of the one belongs to the piece of the other that
     * starts with it. One that was moved, or cut loose, is a picture like any other. The pieces: they lie where they belong.
     */
    @NonNull
    private List<Clip> filmedWith(@NonNull Timeline tl) {
        List<Clip> laid = new ArrayList<>();
        if (tl.trying) return laid;
        for (Clip pip : new ArrayList<>(tl.getOverlayClips())) {
            Cut c = cuts.get(pip.getLinkedClipId());
            if (c == null) continue;
            if (pip.hasLoopExtension() || Math.abs(pip.getOverlayStartMs() - c.start) > IN_STEP_MS) {
                pip.setLinkedClipId(null);
                continue;
            }
            com.fadcam.ui.faditor.audio.PipsAlong.Swap cut = com.fadcam.ui.faditor.audio.PipsAlong.filmed(tl, pip, c.gone);
            cut.in(tl);
            for (Clip p : cut.made) {
                if (c.by != 0) p.moveOverlayTo(p.getOverlayStartMs() + c.by);
                p.setLinkedClipId(null);
                for (long at : c.starts) {
                    if (Math.abs(p.getOverlayStartMs() - at) <= IN_STEP_MS) Timeline.linkClips(tl.getClip(tl.hostIndexForTime(at)), p);
                }
                laid.add(p);
            }
        }
        return laid;
    }

    /** Everything that was taken out, as the timeline was: in order, apart. */
    @NonNull
    private List<long[]> gone() {
        List<long[]> all = new ArrayList<>();
        for (Cut c : cuts.values()) all.addAll(c.gone);
        all.sort((a, b) -> Long.compare(a[0], b[0]));
        return all;
    }

    /**
     * The other microphones of the talk lose what the film lost, by the road of the cut by hand; each piece lies where its moment of the
     * film went. One whose pieces would lie over each other (the clips were put in another order too), or of which nothing is left, stays whole.
     */
    @NonNull
    private List<AudioClip> soundsAlong(@NonNull Timeline tl, @NonNull Set<String> along, @NonNull List<long[]> gone, @NonNull Set<String> went) {
        List<AudioClip> laid = new ArrayList<>();
        for (AudioClip a : new ArrayList<>(tl.getAudioClips())) {
            List<AudioClip> pieces = along.contains(a.getId()) ? com.fadcam.ui.faditor.audio.QuietTogether.without(a, gone) : null;
            if (pieces == null || pieces.isEmpty()) continue;
            long end = Long.MIN_VALUE;
            for (AudioClip p : pieces) {
                p.setOffsetMs(map(a.sourceToTimelineMs(p.getInPointMs())));
                if (end != Long.MIN_VALUE && p.getOffsetMs() < end - IN_STEP_MS) { pieces = null; break; }
                end = p.getEndOnTimelineMs();
            }
            if (pieces == null) continue;
            int at = tl.getAudioClips().indexOf(a);
            tl.removeAudioClip(a);
            tl.insertAudioClips(at, pieces);
            for (AudioClip p : pieces) tl.carryLinks(a.getId(), p.getId());
            laid.addAll(pieces);
            went.add(a.getId());
        }
        return laid;
    }

    /** The same for floating videos that talk. */
    @NonNull
    private List<Clip> picturesAlong(@NonNull Timeline tl, @NonNull Set<String> along, @NonNull List<long[]> gone, @NonNull Set<String> went) {
        List<Clip> were = new ArrayList<>(tl.getOverlayClips());
        com.fadcam.ui.faditor.audio.PipsAlong pips = com.fadcam.ui.faditor.audio.PipsAlong.heard(tl, false);
        List<AudioClip> with = new ArrayList<>();
        for (AudioClip a : pips.sounds()) if (along.contains(pips.idOf(a))) with.add(a);
        com.fadcam.ui.faditor.audio.PipsAlong.Swap cut = pips.cut(tl, with, gone);
        cut.in(tl);
        for (Clip c : were) if (along.contains(c.getId()) && !tl.getOverlayClips().contains(c)) went.add(c.getId());
        for (Clip p : cut.made) {
            for (AudioClip a : pips.sounds()) {
                if (!a.getSourceUri().equals(p.getSourceUri()) || !("pip:" + p.getLayerId()).equals(a.getLayerId())
                        || p.getInPointMs() < a.getInPointMs() || p.getInPointMs() >= a.getOutPointMs()) continue;
                p.moveOverlayTo(map(a.sourceToTimelineMs(p.getInPointMs())));
                break;
            }
        }
        return cut.made;
    }

    /**
     * Every layer, bookmark and region goes with its film.
     *
     * @param along the other microphones of the talk, by id
     * @return those of them that were cut
     */
    @NonNull
    Set<String> follow(@NonNull Timeline tl, @NonNull Timeline.AnchorShiftResult told, @NonNull Set<String> along) {
        RippleAnswer.Times was = RippleAnswer.capture(tl);
        // A visualizer that rode the clip keeps its time by this map, as by hand: the first piece alone is not its clip.
        for (WaveformOverlayInstance w : tl.getWaveformOverlays()) if (cuts.containsKey(w.getAttachedClipId())) w.setAttachedClipId(null);
        List<AudioClip> free = new ArrayList<>();
        for (AudioClip a : tl.getAudioClips()) if (a.isFreeOfFilm()) free.add(a);
        Map<AudioCrossfade, long[]> fades = new HashMap<>();
        for (AudioCrossfade x : tl.getAudioCrossfades()) if (FadesAlong.freeOfFilm(tl, x)) fades.put(x, new long[]{x.getStartMs(), x.getEndMs()});
        List<Clip> pictures = new ArrayList<>(filmedWith(tl));
        Set<String> went = new HashSet<>();
        if (!along.isEmpty() && !tl.trying) {
            List<long[]> gone = gone();
            free.addAll(soundsAlong(tl, along, gone, went));
            pictures.addAll(picturesAlong(tl, along, gone, went));
        }
        move(tl, free, pictures);
        for (Map.Entry<AudioCrossfade, long[]> e : fades.entrySet()) e.getKey().setTimeRange(e.getValue()[0], e.getValue()[1]);
        tl.healDanglingHostAnchors();
        RippleAnswer.Times is = RippleAnswer.capture(tl);
        Set<String> moved = new HashSet<>();
        for (Map.Entry<String, long[]> e : was.spans.entrySet()) {
            long[] now = is.spans.get(e.getKey());
            if (now == null || now[0] != e.getValue()[0] || !e.getKey().startsWith("p:") && !e.getKey().startsWith("a:") && now[1] != e.getValue()[1]) moved.add(e.getKey());
        }
        for (String key : moved) (key.startsWith("t:") ? told.movedOverlayIds : told.movedObjectIds).add(key.substring(2));
        return went;
    }
}
