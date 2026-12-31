package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The PREVIEW half of the one time authority (STU-5). {@link TimeMap} answers "where does editor
 * time t land in the exported file"; this answers the questions the live preview asks, with the
 * same clip starts, the same transition and the same transition length the export uses:
 * <ul>
 *   <li>where on the timeline a player position in a master clip is ({@link #editorMs});</li>
 *   <li>the inverse, a timeline time back to a position in the clip ({@link #clipMediaMs});</li>
 *   <li>which transition a seam has, and how long its blend is in the outgoing clip's own media
 *       time ({@link #transitionAt}, {@link #blendMediaMs}).</li>
 * </ul>
 *
 * <p><b>Units.</b> A player position is MEDIA ms from the clip's in-point: it advances at the
 * clip's speed. A timeline (editor) time is that divided by the speed. Mixing the two is what made
 * the preview disagree with the export on a clip that is not at normal speed (code review 11-11).</p>
 *
 * <p>Pure Java: {@code tools/jvm-harness/PreviewClockTest.java} pins it against frozen copies of the
 * code it replaced, and against {@link TimeMap}.</p>
 */
public final class PreviewClock {

    private PreviewClock() {}

    /**
     * The editor-clock time of {@code mediaPosMs} (player position, media ms from the in-point) in
     * master clip {@code idx}: the clip's start ON THE TIMELINE (the same sum the timeline draws,
     * loop extensions included) plus the position divided by the clip's speed.
     *
     * <p>Replaces the preview's own sum of TRIMMED lengths, which left out an earlier clip's loop
     * extension (so captions, overlays and the time display ran early after a looped clip), and
     * the blend's playhead, which divided earlier clips by their speed twice and took the
     * transitions off (it showed the file's clock, then jumped at the end of the blend).</p>
     */
    public static long editorMs(@NonNull Timeline tl, int idx, long mediaPosMs) {
        if (idx < 0 || idx >= tl.getClipCount()) return Math.max(0L, mediaPosMs);
        Clip c = tl.getClip(idx);
        long start = tl.getClipStartMs(idx);
        if (c == null) return start + mediaPosMs;
        float speed = c.getSpeedMultiplier();
        return start + (speed > 0f ? (long) (mediaPosMs / speed) : mediaPosMs);
    }

    /**
     * The master clip at a timeline moment: the first one that has not ended yet, so inside a blend, where clips overlap,
     * the outgoing one (as in seeking). At or past the film's end the last one; -1 when there is none. A running sum of
     * the clips' lengths, as six places had it, is late by every overlap before the moment.
     */
    public static int clipAt(@NonNull Timeline tl, long editorMs) {
        int n = tl.getClipCount();
        long lengths = 0L;
        long[] overlaps = tl.overlapsBeforeClips();
        for (int i = 0; i < n; i++) {
            lengths += tl.getClipSpanMs(i);
            if (editorMs < lengths - overlaps[i]) return i;
        }
        return n - 1;
    }

    /** The inverse of {@link #editorMs}: a timeline time to a media position in clip {@code idx}. */
    public static long clipMediaMs(@NonNull Timeline tl, int idx, long editorMs) {
        if (idx < 0 || idx >= tl.getClipCount()) return Math.max(0L, editorMs);
        Clip c = tl.getClip(idx);
        long local = Math.max(0L, editorMs - tl.getClipStartMs(idx));
        if (c == null) return local;
        float speed = c.getSpeedMultiplier();
        return speed > 0f ? (long) (local * speed) : local;
    }

    /**
     * Where a seek to timeline time {@code editorMs} goes in clip {@code idx}, in the unit the player's seekInClip takes:
     * media ms from the start of the clip's VISUAL length, loop extensions included (the engine picks the forward or the
     * backward rep). Clamped to that length. The seek used to be clamped to the trimmed source, so Jump to time 0:19 on an
     * 18 s clip ping-ponged to 22 s landed on 18.021 (STU-F7, Note 9, 11-28).
     */
    /** STU-8ab: how far before a clip's end a still loop's after-hold seeks: one frame at 30 fps, so an exact seek lands
     *  on the last frame (or, at 60 fps, the one before it). */
    public static final long STILL_HOLD_BACK_MS = 34L;

    public static long seekMediaMs(@NonNull Timeline tl, int idx, long editorMs) {
        if (idx < 0 || idx >= tl.getClipCount()) return Math.max(0L, editorMs);
        Clip c = tl.getClip(idx);
        if (c == null) return clipMediaMs(tl, idx, editorMs);
        long local = Math.max(0L, Math.min(editorMs - tl.getClipStartMs(idx), c.getVisualDurationMs()));
        float speed = c.getSpeedMultiplier();
        long mediaLen = Math.max(0L, c.getOutPointMs() - c.getInPointMs());
        if (c.hasLoopExtension() && c.getLoopMode() == Clip.LOOP_MODE_STILL && !c.isImageClip()) {
            // STU-8ab: a still loop holds the clip's first frame before it and its last frame after it, and the player
            // holds only the clip's own pass (the engine adds no windows for the holds). The seek was measured along the
            // whole held length: inside the after-hold it ran past the clip's end and the paused preview showed the
            // clip's FIRST frame, and the before-hold shifted the pass. The export's still frame is taken at
            // this same moment (STU-stilllayers). The player seeks exactly, to the first frame AT OR AFTER the time, and
            // there is none at outPoint - 1 (the last frame starts a frame earlier): nothing was drawn and the opening
            // frame stayed up (emulator run of d7b389a48). So the hold aims one frame (at 30 fps) before the end.
            long pass = local - c.getLoopBeforeMs();
            if (pass <= 0L) return 0L;
            long m = speed > 0f ? (long) (pass * speed) : pass;
            return Math.min(m, Math.max(0L, mediaLen - STILL_HOLD_BACK_MS));
        }
        long media = speed > 0f ? (long) (local * speed) : local;
        return c.hasLoopExtension() ? media : Math.min(media, mediaLen);
    }

    /** The transition on the seam after clip {@code seam}, as the export reads it (the FIRST listed). */
    @Nullable
    public static Transition transitionAt(@NonNull Timeline tl, int seam) {
        return TimeMap.transitionAtSeam(tl, seam);
    }

    /**
     * How long the blend at {@code seam} lasts in the OUTGOING clip's media time: the export's own
     * clamped transition length ({@link TimeMap#effectiveTransitionMs}: never more than either clip
     * can give, shared when a clip has a transition on both sides) times that clip's speed, at
     * least 1 and at most the clip's own media length. 0 when the seam has no transition.
     */
    public static long blendMediaMs(@NonNull Timeline tl, int seam) {
        if (seam < 0 || seam >= tl.getClipCount()) return 0L;
        Transition t = transitionAt(tl, seam);
        if (t == null) return 0L;
        Clip a = tl.getClip(seam);
        long mediaLen = Math.max(1L, a.getOutPointMs() - a.getInPointMs());
        long eff = TimeMap.effectiveTransitionMs(tl, t, seam);
        long media = Math.round(eff * (double) Math.max(0.1f, a.getSpeedMultiplier()));
        return Math.max(1L, Math.min(mediaLen, media));
    }

    /**
     * How far into clip {@code idx}'s own media the blend before it reaches: where the preview hands over to the clip
     * once clips overlap at a transition (STU-5 choice A). The export plays that head under the blend, so the clip goes
     * on from there; starting it at its in-point plays its head twice. 0 without a transition before it. Kept a frame
     * short of the clip's end so a blend longer than the clip never parks it at its out point.
     */
    public static long headMediaMs(@NonNull Timeline tl, int idx) {
        int seam = idx - 1;
        if (seam < 0 || idx >= tl.getClipCount()) return 0L;
        Transition t = transitionAt(tl, seam);
        if (t == null) return 0L;
        Clip b = tl.getClip(idx);
        long eff = TimeMap.effectiveTransitionMs(tl, t, seam);
        long media = Math.round(eff * (double) Math.max(0.1f, b.getSpeedMultiplier()));
        long mediaLen = Math.max(0L, b.getOutPointMs() - b.getInPointMs());
        return Math.max(0L, Math.min(media, mediaLen - 40L));
    }

    /** Where in the outgoing clip's media time the blend at {@code seam} opens. */
    public static long blendStartMediaMs(@NonNull Timeline tl, int seam) {
        if (seam < 0 || seam >= tl.getClipCount()) return 0L;
        Clip a = tl.getClip(seam);
        long mediaLen = Math.max(1L, a.getOutPointMs() - a.getInPointMs());
        return mediaLen - blendMediaMs(tl, seam);
    }

    /**
     * Where, in the media time of the pass through the clip now playing, the blend at {@code seam} opens; the pass started
     * [passStartVisualMs] into the clip's visual length (its loop-before, plus the passes already played).
     * {@link Long#MAX_VALUE}: not on this pass. A looped clip blends only on its LAST pass, where its visual length runs
     * out (STU-F7: opening it on every pass loaded the next clip under a held frame on the first pass and froze the
     * picture for the rest of the loop). A clip without a loop has one pass and blends where it always did.
     */
    public static long blendOpensAtInPass(@NonNull Timeline tl, int seam, long passStartVisualMs) {
        if (seam < 0 || seam >= tl.getClipCount()) return Long.MAX_VALUE;
        Clip a = tl.getClip(seam);
        if (!a.hasLoopExtension()) return blendStartMediaMs(tl, seam);
        long remainingVisual = a.getVisualDurationMs() - Math.max(0L, passStartVisualMs);
        if (remainingVisual > a.getTrimmedDurationMs()) return Long.MAX_VALUE;
        long passMedia = Math.round(Math.max(0L, remainingVisual) * (double) Math.max(0.1f, a.getSpeedMultiplier()));
        return Math.max(0L, passMedia - blendMediaMs(tl, seam));
    }
    // ── STU-8e: the one home for a span converted at a clip's speed ─────────────────────────────────────────────────
    // The same as SpeedSpan (the one implementation, with no dependencies), for code that already speaks to PreviewClock.

    /** Film ms of a timeline span at {@code speed}: {@code (long) (timelineMs * speed)}. */
    public static long mediaSpan(float speed, long timelineMs) {
        return SpeedSpan.media(speed, timelineMs);
    }

    /** Timeline ms of a film span at {@code speed}: {@code (long) (mediaMs / speed)}. */
    public static long editorSpan(float speed, long mediaMs) {
        return SpeedSpan.editor(speed, mediaMs);
    }

    /** As {@link #mediaSpan}, rounded in double maths: {@code Math.round(timelineMs * (double) speed)}. */
    public static long mediaSpanRound(double speed, double timelineMs) {
        return SpeedSpan.mediaRound(speed, timelineMs);
    }

    /** As {@link #editorSpan}, rounded in double maths: {@code Math.round(mediaMs / (double) speed)}. */
    public static long editorSpanRound(double speed, double mediaMs) {
        return SpeedSpan.editorRound(speed, mediaMs);
    }

    /** As {@link #mediaSpan}, rounded in FLOAT maths: {@code Math.round(timelineMs * speed)} with a float speed. */
    public static long mediaSpanRoundF(float speed, long timelineMs) {
        return SpeedSpan.mediaRoundF(speed, timelineMs);
    }

    /** As {@link #editorSpanRound}, not rounded: for sound, where a sample is far shorter than a millisecond. */
    public static double editorSpanExact(double speed, double mediaMs) { return speed > 0 ? mediaMs / speed : mediaMs; }

    /** Timeline ms of a film span, rounded UP: {@code (long) Math.ceil(mediaMs / speed)} (enough timeline for it). */
    public static long editorSpanCeil(double speed, double mediaMs) {
        return SpeedSpan.editorCeil(speed, mediaMs);
    }

    /** {@link #mediaSpan} at a clip's own speed. */
    public static long mediaSpan(@NonNull Clip c, long timelineMs) {
        return mediaSpan(c.getSpeedMultiplier(), timelineMs);
    }

    /** {@link #editorSpan} at a clip's own speed. */
    public static long editorSpan(@NonNull Clip c, long mediaMs) {
        return editorSpan(c.getSpeedMultiplier(), mediaMs);
    }
}
