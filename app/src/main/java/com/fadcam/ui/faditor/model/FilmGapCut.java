package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Cutting the quiet gaps of a FILM clip (W1-P014i; owner: length changes never desync layers). The clip becomes one clip
 * per kept stretch, and everything on the timeline follows by the same rule as a sound's cut ({@link SoundCutRipple}).
 *
 * <p>The clips' own ripple cannot do this: it moves a layer by how far the clip under it moved, and the clip under it is
 * gone, so a layer over the later words of the cut clip stayed behind (with one clip in the project, every layer did).</p>
 *
 * <p>Pure: no undo and no screen. The editor takes the pieces from {@code audio/QuietTogether}, which is asked about a
 * {@link #standIn}: a sound with the film clip's trim, speed and place.</p>
 */
public final class FilmGapCut {

    private final Timeline tl;
    private final int index;
    private final Clip original;
    private final AudioClip standIn;
    private final List<Clip> clips = new ArrayList<>();
    private final List<Transition> transitions;
    /** Visualisers that rode the clip: it is gone, so they keep their time by the same map as every other layer. */
    private final List<WaveformOverlayInstance> riders = new ArrayList<>();

    /** @param pieces the stand-in's pieces, in order */
    public FilmGapCut(@NonNull Timeline tl, int index, @NonNull AudioClip standIn, @NonNull List<AudioClip> pieces) {
        this.tl = tl;
        this.index = index;
        this.original = tl.getClip(index);
        this.standIn = standIn;
        this.transitions = tl.snapshotTransitions();
        for (WaveformOverlayInstance w : tl.getWaveformOverlays()) {
            if (original.getId().equals(w.getAttachedClipId())) riders.add(w);
        }
        for (AudioClip p : pieces) {
            Clip c = new Clip(original);   // every effect copied, a fresh id
            c.setInPointMs(p.getInPointMs());
            c.setOutPointMs(p.getOutPointMs());
            ClipKeys.piece(original, c);
            clips.add(c);
        }
    }

    /** False when the clip is looped past its own footage: its gaps come round again, so there is no one place to cut. */
    public static boolean canFollow(@NonNull Clip c) { return !c.hasLoopExtension(); }

    @NonNull
    public static AudioClip standIn(@NonNull Timeline tl, int index) {
        Clip c = tl.getClip(index);
        AudioClip a = new AudioClip(c.getSourceUri(), Math.max(c.getSourceDurationMs(), c.getOutPointMs()));
        a.setInPointMs(c.getInPointMs());
        a.setOutPointMs(c.getOutPointMs());
        a.setSpeed(c.getSpeedMultiplier());
        a.setOffsetMs(tl.getClipStartMs(index));
        return a;
    }

    @NonNull
    public List<Clip> clips() { return clips; }

    /** The pieces take the clip's place; a transition on its end stays on the end of the last piece. */
    public void swapIn() {
        if (tl.getClips().indexOf(original) != index) return;   // in already
        tl.removeClip(index);
        for (int i = clips.size() - 1; i >= 0; i--) tl.addClip(index, clips.get(i));
        tl.restoreTransitions(transitions);
        for (int i = 1; i < clips.size(); i++) tl.shiftTransitionsAfterInsert(index);
        for (WaveformOverlayInstance w : riders) w.setAttachedClipId(null);
    }

    public void swapOut() {
        if (tl.getClips().indexOf(clips.get(0)) != index) return;
        for (int i = 0; i < clips.size(); i++) tl.removeClip(index);
        tl.addClip(index, original);
        tl.restoreTransitions(transitions);
        for (WaveformOverlayInstance w : riders) w.setAttachedClipId(original.getId());
    }

    /** Screen and webcam filmed as one stay one: each piece of the film with the webcam's piece that starts with it. */
    private void pair(@NonNull List<Clip> pips) {
        if (original.getLinkedClipId() == null) return;
        String lane = null;
        for (Clip p : pips) if (p.getId().equals(original.getLinkedClipId())) lane = p.getLayerId();
        if (lane == null) return;
        for (int i = 0; i < clips.size(); i++) {
            for (Clip p : pips) {
                if (lane.equals(p.getLayerId()) && Math.abs(p.getOverlayStartMs() - tl.getClipStartMs(index + i)) <= 40) {
                    Timeline.linkClips(clips.get(i), p);
                }
            }
        }
    }

    /**
     * Called with the pieces in place and every layer where it was before the cut: works out both answers and leaves the
     * timeline in the project's own one (ripple: the layers go with their footage; gap: they stay).
     *
     * @param inPlace the pieces of the recordings that were cut with the film: they are where they belong already
     * @param pips    the same for picture-in-pictures with a sound of their own
     */
    @NonNull
    public RippleAnswer.Outcome close(@NonNull List<AudioClip> inPlace, @NonNull List<Clip> pips) {
        RippleAnswer.Times before = RippleAnswer.capture(tl);
        tl.healDanglingHostAnchors();   // a text whose clip was cut up belongs to the piece under it
        RippleAnswer.Times stay = RippleAnswer.capture(tl);
        RippleAnswer.restore(tl, before);

        long[][] kept = new long[clips.size()][];
        for (int i = 0; i < kept.length; i++) {
            Clip c = clips.get(i);
            kept[i] = new long[]{standIn.sourceToTimelineMs(c.getInPointMs()),
                    standIn.sourceToTimelineMs(c.getOutPointMs()), tl.getClipStartMs(index + i)};
        }
        int last = index + clips.size() - 1;
        new SoundCutRipple(kept, standIn.getEndOnTimelineMs(), tl.getClipStartMs(last) + tl.getClipSpanMs(last))
                .move(tl, inPlace, pips);
        tl.healDanglingHostAnchors();
        pair(pips);
        RippleAnswer.Times go = RippleAnswer.capture(tl);

        boolean moved = !"gap".equals(tl.getRippleMode());
        if (!moved) RippleAnswer.restore(tl, stay);
        return new RippleAnswer.Outcome(new Timeline.AnchorShiftResult(), moved ? go : stay, moved ? stay : go, moved);
    }
}
