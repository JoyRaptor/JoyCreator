package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;

/**
 * How long the automatic black clip at the end of the spine ("Blank (auto)") should be: the picture every layer
 * past the last real clip composites onto. The editor applies the answer; this class only decides it, so the rule
 * is testable without the editor (tools/jvm-harness/SpineTailTest).
 *
 * <p><b>Why it cannot run away.</b> The target is measured from the user's real content with the auto-blank left
 * out, and open-ended layers ("to the end of the project") never ask for length, so re-running converges.
 * A cap backs that up in case some other pass ever starts tracking the project length.
 */
public final class SpineTail {

    /** Display name of the black clip the editor owns: made, resized and removed without asking. */
    public static final String AUTO_BLANK_NAME = "Blank (auto)";

    /** Below this a tail is a sliver: visual noise on the timeline, not a fix. */
    public static final long MIN_MS = 100;

    private SpineTail() { }

    /** What to do with the tail. */
    public static final class Plan {
        /** Index of the existing auto-blank (always the last clip), or -1 if there is none. */
        public final int autoIndex;
        /** Length the tail should have; 0 means no tail. */
        public final long neededMs;
        /** True when the cap shortened the need (the editor logs it loudly). */
        public final boolean capped;
        /** What the need was before the cap. */
        public final long wantedMs;

        Plan(int autoIndex, long neededMs, boolean capped, long wantedMs) {
            this.autoIndex = autoIndex;
            this.neededMs = neededMs;
            this.capped = capped;
            this.wantedMs = wantedMs;
        }

        public boolean hasAuto() { return autoIndex >= 0; }
    }

    public static boolean isAutoBlank(Clip c) {
        return c != null && AUTO_BLANK_NAME.equals(c.getDisplayName());
    }

    /** How many of the spine's clips are the user's own: all but the automatic black at the end. */
    public static int realClipCount(@NonNull Timeline tl) {
        int n = tl.getClipCount();
        return n > 0 && isAutoBlank(tl.getClip(n - 1)) ? n - 1 : n;
    }

    /**
     * Where the film ends, sounds and the automatic black left out: the end of the last clip, or of a picture, title,
     * sprite or small video added at the end ({@link AddedAtEnd}) that stays longer. 0 when there is nothing to see. A sound that ends after this runs past the film.
     */
    public static long filmEndMs(@NonNull Timeline tl) {
        int n = realClipCount(tl);
        long end = n > 0 ? tl.getClipStartMs(n - 1) + tl.getClipSpanMs(n - 1) : 0;
        return Math.max(end, Math.max(tl.maxBoundedPictureEndMs(), AddedAtEnd.videosEndMs(tl)));
    }

    @NonNull
    public static Plan plan(@NonNull Timeline tl) {
        int n = tl.getClipCount();
        int lastIdx = n - 1;
        boolean hasAuto = n > 0 && isAutoBlank(tl.getClip(lastIdx));
        // No real clip: a sound-only project stays without picture (an audio project's own kind), and a grade over
        // nothing shows nothing. Only a layer that shows something of its own asks for black under it. Before
        // 12-05 a project with no clips never got any, so a lone picture had no length: 00:00 and no ruler.
        boolean noRealClip = n == 0 || (n == 1 && hasAuto);
        long videosEndMs = AddedAtEnd.videosEndMs(tl);
        if (noRealClip && Math.max(tl.maxBoundedPictureEndMs(), videosEndMs) < MIN_MS) return new Plan(hasAuto ? 0 : -1, 0, false, 0);

        // Spine length WITHOUT the auto-blank: the fixed point that makes this idempotent.
        long realSpineMs = 0;
        int realCount = hasAuto ? lastIdx : n;
        for (int i = 0; i < realCount; i++) {
            Clip c = tl.getClip(i);
            realSpineMs += c.hasLoopExtension() ? c.getVisualDurationMs() : c.getTrimmedDurationMs();
        }
        realSpineMs -= tl.overlapBeforeClipMs(realCount);   // clips that overlap at a transition end sooner

        // Audio counts as something the spine must cover: a song with pictures placed along it is a music video,
        // and the export already appended black over that region, so file and timeline now agree.
        // So does a small video added at the film's end.
        long filesEndMs = Math.max(tl.maxAudioEndMs(), videosEndMs);
        long neededMs = Math.max(tl.maxBoundedOverlayEndMs(), filesEndMs) - realSpineMs;
        if (neededMs < MIN_MS) neededMs = 0;

        // Backstop: correct behaviour cannot reach it. Sounds and videos are exempt (a real file's length cannot be the
        // runaway this guards against, and cutting a six-minute song to a minute of picture would be a bug).
        long capMs = Math.max(Math.max(60_000L, realSpineMs), filesEndMs - realSpineMs);
        long wanted = neededMs;
        boolean capped = false;
        if (neededMs > capMs) { neededMs = capMs; capped = true; }
        return new Plan(hasAuto ? lastIdx : -1, neededMs, capped, wanted);
    }
}
