package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * WHERE A FILMED CLIP'S OWN MOTION BLUR MAY RUN (STU-7, owner plan 11-28 step 1).
 *
 * <p>One answer for the live preview ({@code FxLivePreviewController}) and the export
 * ({@code ExportManager} / {@code HighFootageExportEffect}), so the two blur the same frames.
 * A {@link Span} is one continuous run of the clip's source: the frames in it are played in
 * order, each one frame after the last, so the flow between two neighbours is real motion and
 * the shutter may reach from one to the next. Everything outside a span is drawn sharp.</p>
 *
 * <p><b>Transitions.</b> The export plays a transition as its own piece, A's tail and B's head
 * blended ({@code ExportManager.buildTransitionItem}); the preview draws the blend over A's tail
 * and starts B past its head. So the span of a clip is its main pass less the outgoing tail and
 * the incoming head, cut with the export's own arithmetic (the seam-clamped
 * {@link TimeMap#effectiveTransitionMs}, rounded to source ms exactly as the export trims the
 * main item). A frame under a blend is never in a span, and the span's ends are fences, so no
 * shutter reaches across a seam. A project with transitions still blurs every clip body.</p>
 *
 * <p><b>Clock.</b> A span maps a source time to the editor clock the shutter keys, fences and
 * every other item read: {@code editorOrigin + (source - sourceOrigin) / speed}. That is the
 * preview's decoder anchor ({@code PreviewDecoderClock.Anchor}) and the timeline's own placement
 * of the clip ({@link PreviewClock#editorMs}), so a frame gets the same editor time whichever
 * route draws it.</p>
 *
 * <p>Pure: no Android, no media. {@code tools/jvm-harness/FootageSpansTest.java} pins it.</p>
 */
public final class FootageSpans {

    private FootageSpans() {}

    /** Which pass of a clip a span is: its own, or a loop repeat (a leg) before or after it. */
    public enum Pass { MAIN, BEFORE, AFTER }

    /**
     * One continuous run of source frames that may blur, and its place on the editor clock.
     * {@code rep} numbers a loop repeat in the order the export lays them (0 for the main pass).
     * {@code reversed}: a ping-pong loop's backward leg. Its source times are then in the clip's
     * baked reversed copy ({@link PingPongLeg}), the file that leg plays, where they run forward
     * like any other: the copy's earlier frames are the clip's later ones.
     */
    public record Span(int clipIndex, Pass pass, int rep, long sourceStartUs, long sourceEndUs,
                       long sourceOriginUs, long editorOriginUs, double speed, boolean reversed) {

        /** The editor (timeline) time of source time {@code sourceUs}. */
        public long editorUs(long sourceUs) {
            return editorOriginUs + Math.round((sourceUs - sourceOriginUs) / speed);
        }

        public long editorStartUs() { return editorUs(sourceStartUs); }

        public long editorEndUs() { return editorUs(sourceEndUs); }

        /** Does the source window {@code [fromUs, toUs]} lie wholly inside this span? */
        public boolean covers(long fromUs, long toUs) {
            return fromUs >= sourceStartUs && toUs <= sourceEndUs && fromUs < toUs;
        }
    }

    /**
     * Can this clip's footage blur at all? The clip-level rules both routes share. The project
     * switch, the launch gate and the decoder are the callers' business.
     *
     * <p><b>Crop</b> blurs: both routes gather on the whole decoded source frame first (the
     * export's High stage is the clip's first effect, the preview's gather runs before its crop
     * pass) and crop the blurred picture after, so the flow never sees the crop's edge.</p>
     *
     * <p><b>A placement that moves</b> (a spine transform with keys that change) keeps its own
     * rigid shutter and the footage stays sharp. Running the two one after the other would smear
     * each pixel along the motion in the picture AND then along the placement's motion: a
     * parallelogram where the real exposure is one line along their sum (they add up per
     * instant, they do not convolve). Doing it right needs one pass that moves each tap by both,
     * which neither pass does today. A placement that is armed but holds still (no track with a
     * second key) is a fixed frame after the gather, so the footage blurs.</p>
     *
     * <p>Mesh and corner pin stay sharp: they warp per pixel after the gather, which a rigid
     * placement shutter does not describe either.</p>
     *
     * <p><b>Loops</b>: a NORMAL loop blurs inside every pass and stays sharp across each loop
     * seam, which is a cut (the source jumps from its out-point back to its in-point). A
     * ping-pong loop blurs inside every leg too, its backward legs on their own file (STU-7o,
     * 12-16): each leg is a continuous run of one file and every turn is a fence. A still loop
     * holds one frame, so it stays sharp.</p>
     */
    public static boolean eligible(@Nullable Clip clip) {
        if (clip == null || clip.isImageClip() || !clip.blurOn()
                || (clip.hasLoopExtension() && clip.getLoopMode() != Clip.LOOP_MODE_NORMAL
                        && clip.getLoopMode() != Clip.LOOP_MODE_PING_PONG)
                || clip.hasMesh() || clip.hasCornerPin() || placementMoves(clip)) {
            return false;
        }
        float speed = clip.getSpeedMultiplier();
        if (!Float.isFinite(speed) || speed <= 0f) return false;
        var shutter = clip.blurShutter();
        var keys = clip.blurKeys();
        // Any length: a trail past one frame sums the real earlier frames (FootageTrailPlan).
        return keys.everBlurs(shutter);
    }

    /**
     * The main pass of master clip {@code index} outside both of its transitions, or null when
     * the clip cannot blur or nothing of it is left once the blends take their share.
     */
    @Nullable
    public static Span body(@NonNull Timeline timeline, int index) {
        if (index < 0 || index >= timeline.getClipCount()) return null;
        Clip clip = timeline.getClip(index);
        if (!eligible(clip)) return null;
        TimeMap map = TimeMap.of(timeline);
        // A looped clip touching a transition: the export plays the blend from its own pass and
        // the loop-after repeats after the blend, the preview blends on its last pass. Until
        // the two agree on where that seam is, the whole clip stays sharp.
        if (clip.hasLoopExtension() && (map.headMs(index) > 0 || map.seamMs(index) > 0)) return null;
        float speed = clip.getSpeedMultiplier();
        long inMs = clip.getInPointMs();
        long outMs = clip.getOutPointMs();
        // The export's main-item trim (ExportManager.buildComposition), to the millisecond.
        long startMs = inMs;
        long head = map.headMs(index);
        if (head > 0) startMs = Math.min(outMs, inMs + Math.round(head * speed));
        long endMs = outMs;
        long tail = map.seamMs(index);
        if (tail > 0) endMs = Math.max(startMs, outMs - Math.round(tail * speed));
        // buildClipItem never reads past the end of the file.
        long sourceMs = clip.getSourceDurationMs();
        if (sourceMs > 0) endMs = Math.min(endMs, sourceMs);
        if (endMs <= startMs) return null;
        long editorOriginMs = map.clipEditorStartMs(index) + mainPassOffsetMs(clip);
        return new Span(index, Pass.MAIN, 0, startMs * 1000L, endMs * 1000L, inMs * 1000L,
                editorOriginMs * 1000L, speed, false);
    }

    /** {@link #loopPass(Timeline, int, boolean, int, boolean)} with no reversed copy at hand. */
    @Nullable
    public static Span loopPass(@NonNull Timeline timeline, int index, boolean before, int rep) {
        return loopPass(timeline, index, before, rep, false);
    }

    /**
     * Repeat {@code rep} of a loop's extension before ({@code before}) or after the clip's own
     * pass, or null. The repeats are the export's ({@code ExportManager.buildLoopExtensionItem})
     * and the gapless preview's ({@code MasterPlaybackEngine.addLoopReps}): {@code ceil(extension
     * / pass)} of them, laid in order, each {@code min(pass, extension - rep * pass)} ms, the last
     * one cut short. Which file and window each plays is {@link PingPongLeg}'s, the rule both
     * use: a NORMAL loop replays from the in-point; a ping-pong loop whose reversed copy exists
     * ({@code reversedReady}, as the caller found it) alternates backward and forward legs, and
     * without the copy replays forward as a NORMAL loop does.
     */
    @Nullable
    public static Span loopPass(@NonNull Timeline timeline, int index, boolean before, int rep,
                                boolean reversedReady) {
        Span main = body(timeline, index);
        if (main == null || rep < 0) return null;
        Clip clip = timeline.getClip(index);
        if (!clip.hasLoopExtension()) return null;
        long passMs = clip.getTrimmedDurationMs();
        long extensionMs = before ? clip.getLoopBeforeMs() : clip.getLoopAfterMs();
        if (passMs <= 0 || extensionMs <= 0) return null;
        int reps = (int) Math.ceil(extensionMs / (double) passMs);
        if (rep >= reps) return null;
        long playedMs = Math.min(passMs, extensionMs - (long) rep * passMs);
        if (playedMs <= 0) return null;
        float speed = clip.getSpeedMultiplier();
        long spanMs = Math.max(1L, (long) (playedMs * speed));
        boolean pingPong = !Clip.PING_PONG_PARKED && reversedReady
                && clip.getLoopMode() == Clip.LOOP_MODE_PING_PONG;
        PingPongLeg leg = PingPongLeg.of(before, reps, rep, clip.getInPointMs(), clip.getOutPointMs(),
                spanMs, pingPong);
        long startMs = leg.startMs;
        long endMs = leg.endMs;
        long sourceMs = clip.getSourceDurationMs();
        // A forward leg never reads past the end of the file; the reversed copy is the trim's own length.
        if (!leg.reverse && sourceMs > 0) endMs = Math.min(endMs, sourceMs);
        if (endMs <= startMs) return null;
        long clipStartMs = TimeMap.of(timeline).clipEditorStartMs(index);
        long passStartMs = before
                ? clipStartMs + Math.min((long) rep * passMs, clip.getLoopBeforeMs())
                : clipStartMs + clip.getLoopBeforeMs() + passMs + (long) rep * passMs;
        return new Span(index, before ? Pass.BEFORE : Pass.AFTER, rep, startMs * 1000L, endMs * 1000L,
                startMs * 1000L, passStartMs * 1000L, speed, leg.reverse);
    }

    /**
     * The pass of clip {@code index} whose own start sits at editor time {@code passStartMs}: the
     * main pass, or the loop repeat laid there. How the legacy preview player, which replays one
     * decoder from the in-point at every wrap and only knows how far into the loop it is, finds
     * the pass it is playing. Null when no pass starts there.
     */
    @Nullable
    public static Span passStartingAt(@NonNull Timeline timeline, int index, long passStartMs) {
        Span main = body(timeline, index);
        if (main == null) return null;
        if (main.editorOriginUs() == passStartMs * 1000L) return main;
        Clip clip = timeline.getClip(index);
        if (!clip.hasLoopExtension()) return null;
        for (int side = 0; side < 2; side++) {
            for (int rep = 0; ; rep++) {
                Span s = loopPass(timeline, index, side == 0, rep);
                if (s == null) break;
                if (s.editorOriginUs() == passStartMs * 1000L) return s;
            }
        }
        return null;
    }

    /** Does the clip's spine placement change over time (any track with two or more keys)? */
    public static boolean placementMoves(@NonNull Clip clip) {
        var keys = clip.getSpineTransform();
        return clip.isSpineTransformArmed() && keys != null && keys.isAnimated();
    }

    /** Where the clip's own pass starts inside its visual span: after its loop-before. */
    static long mainPassOffsetMs(@NonNull Clip clip) {
        return clip.hasLoopExtension() && !clip.isImageClip() ? clip.getLoopBeforeMs() : 0L;
    }

    /** Index of {@code clip} on the master track by identity, or -1 (a filler, a PiP). */
    public static int indexOf(@NonNull Timeline timeline, @NonNull Clip clip) {
        for (int i = 0; i < timeline.getClipCount(); i++) {
            if (timeline.getClip(i) == clip) return i;
        }
        return -1;
    }
}
