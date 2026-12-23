package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * The ripple check for a SOUND clip whose silences were cut (W1-P014a; owner 11-27: "length changes never desync
 * layers; offer to move the layers; one undo"). The clip's pieces close up, so everything placed after a gap has to
 * come along by what was cut before it, or it plays over the wrong words.
 *
 * <p>In a project with no film the sound is what everything is timed to, so the layers move with it. With film under
 * it they stay on their footage (a sound's cut does not shorten the film). Either way the editor offers the other
 * answer in one tap, the same line a film cut gets ({@code tools/RippleAnswerLine}).</p>
 *
 * <p>The gaps of a FILM clip close by the same map ({@link FilmGapCut}).</p>
 *
 * <p>A recording on another lane that plays ACROSS a gap is cut with this one ({@code audio/QuietTogether}); its pieces
 * come here already in their places.</p>
 */
public final class SoundCutRipple {

    /** An object left with less than this (it lay in a cut gap) keeps this much, or its own length: long enough to be seen. */
    private static final long MIN_LEN_MS = 1000;

    /** For each kept piece in order: its old start, its old end, its new start (timeline ms). */
    private final long[][] kept;
    private final long oldEnd, newEnd;

    SoundCutRipple(long[][] kept, long oldEnd, long newEnd) {
        this.kept = kept;
        this.oldEnd = oldEnd;
        this.newEnd = newEnd;
    }

    @NonNull
    static SoundCutRipple of(@NonNull AudioClip original, @NonNull List<AudioClip> pieces) {
        long[][] k = new long[pieces.size()][];
        for (int i = 0; i < k.length; i++) {
            AudioClip p = pieces.get(i);
            k[i] = new long[]{original.sourceToTimelineMs(p.getInPointMs()),
                    original.sourceToTimelineMs(p.getOutPointMs()), p.getOffsetMs()};
        }
        return new SoundCutRipple(k, original.getEndOnTimelineMs(), pieces.get(pieces.size() - 1).getEndOnTimelineMs());
    }

    /** Where the moment {@code t} of the old timeline is now. A moment inside a cut gap lands on its seam. */
    long map(long t) {
        if (t >= oldEnd) return t - (oldEnd - newEnd);
        long seam = Long.MIN_VALUE;
        for (long[] p : kept) {
            if (t < p[0]) return seam == Long.MIN_VALUE ? Math.min(t, p[2]) : p[2];
            if (t <= p[1]) return p[2] + (t - p[0]);
            seam = p[2] + (p[1] - p[0]);
        }
        return Math.min(seam, newEnd);
    }

    private long mapEnd(long start, long newStart, long end) {
        if (end == Long.MAX_VALUE) return end;   // "to the end of the project"
        return Math.max(newStart + Math.min(MIN_LEN_MS, end - start), map(end));
    }

    /** True when the project has film of the user's own: the automatic black under a layer is not film. */
    public static boolean hasFilm(@NonNull Timeline tl) {
        for (int i = 0; i < tl.getClipCount(); i++) if (!SpineTail.isAutoBlank(tl.getClip(i))) return true;
        return false;
    }

    /** True when the layers go with the sound by default: there is only sound to be in step with, and no gap mode. */
    public static boolean layersFollow(@NonNull Timeline tl) {
        return !hasFilm(tl) && !"gap".equals(tl.getRippleMode());
    }

    @NonNull
    public static RippleAnswer.Outcome close(@NonNull Timeline tl, @NonNull AudioClip original,
                                             @NonNull List<AudioClip> pieces) {
        return close(tl, original, pieces, pieces);
    }

    /**
     * Called with the pieces already in the timeline and every other layer still where it was: works out both answers
     * and leaves the timeline in the default one.
     *
     * @param inPlace every piece the cut made, of this sound and of those cut with it: they stay where they were laid
     */
    @NonNull
    public static RippleAnswer.Outcome close(@NonNull Timeline tl, @NonNull AudioClip original,
                                             @NonNull List<AudioClip> pieces, @NonNull List<AudioClip> inPlace) {
        RippleAnswer.Times stay = RippleAnswer.capture(tl);
        of(original, pieces).move(tl, inPlace);
        RippleAnswer.Times go = RippleAnswer.capture(tl);
        boolean moved = layersFollow(tl);
        if (!moved) RippleAnswer.restore(tl, stay);
        return new RippleAnswer.Outcome(new Timeline.AnchorShiftResult(), moved ? go : stay, moved ? stay : go, moved);
    }

    void move(@NonNull Timeline tl, @NonNull List<AudioClip> pieces) {
        for (TextOverlayItem o : tl.getTextOverlays()) {
            long s = map(o.getStartMs()), e = mapEnd(o.getStartMs(), s, o.getEndMs());
            if (s == o.getStartMs() && e == o.getEndMs()) continue;
            o.setTimeRange(s, e);
            if (o.getHostClipId() != null) tl.attachOverlayToHostUnderStart(o);
        }
        for (com.fadcam.ui.faditor.sprite.SpriteOverlayItem o : tl.getSpriteOverlays()) {
            long s = map(o.getStartMs());
            o.setTimeRange(s, mapEnd(o.getStartMs(), s, o.getEndMs()));
        }
        for (WaveformOverlayInstance o : tl.getWaveformOverlays()) {
            if (o.getAttachedClipId() != null) continue;   // rides its own film clip
            long s = map(o.getStartMs());
            o.setTimeRange(s, mapEnd(o.getStartMs(), s, o.getEndMs()));
        }
        for (AdjustmentLayer o : tl.getAdjustmentLayers()) {
            long s = map(o.getStartMs()), e = mapEnd(o.getStartMs(), s, o.getEndMs());
            o.setStartMs(s);
            o.setDurationMs(e - s);
        }
        // Sounds and picture-in-pictures keep their own length, so on one lane a later one must not land on the one
        // before it when that one plays across a gap: it stops at its end.
        List<Clip> pips = new ArrayList<>(tl.getOverlayClips());
        pips.sort(Comparator.comparingLong(Clip::getOverlayStartMs));
        for (int i = 0; i < pips.size(); i++) {
            Clip c = pips.get(i);
            long old = c.getOverlayStartMs(), s = map(old);
            for (int j = 0; j < i; j++) {
                Clip b = pips.get(j);
                if (Objects.equals(b.getLayerId(), c.getLayerId())) {
                    long bEnd = b.getOverlayStartMs() + b.getTrimmedDurationMs();
                    if (bEnd > s) s = Math.min(old, bEnd);
                }
            }
            c.setOverlayStartMs(s);
        }
        Set<AudioClip> mine = new HashSet<>(pieces);
        List<AudioClip> sounds = new ArrayList<>(tl.getAudioClips());
        sounds.sort(Comparator.comparingLong(AudioClip::getOffsetMs));
        List<AudioClip> placed = new ArrayList<>(pieces);
        for (AudioClip a : sounds) {
            if (mine.contains(a)) continue;
            long old = a.getOffsetMs(), s = map(old);
            for (AudioClip b : placed) {
                if (!Objects.equals(b.getLayerId(), a.getLayerId()) || b.getOffsetMs() > s) continue;
                if (b.getEndOnTimelineMs() > s) s = Math.min(old, b.getEndOnTimelineMs());
            }
            a.setOffsetMs(s);
            placed.add(a);
        }
    }
}
