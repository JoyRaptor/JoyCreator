package com.fadcam.ui.faditor.timeline;

/**
 * How much of the timeline is drawn, and whether anything is (STU-4, Note 9 12-05).
 *
 * <p>A sound-only project has no picture clip on the spine, by design (a sound-only project stays without picture:
 * {@code model/SpineTail}). The timeline used to measure itself by the spine alone, so such a project drew no ruler,
 * no playhead and no clip, although its length read 00:15 and Play made sound. The span is now the spine's length,
 * or, when there is no spine, where the last sound ends. A project with a spine is measured exactly as before.</p>
 */
public final class DrawnSpan {

    private DrawnSpan() {}

    /** The length the ruler, the rows and the scroll cover: the spine's, or the sounds' when there is no spine. */
    public static long spanMs(int spineClips, long spineEndMs, long soundsEndMs) {
        return spineClips > 0 ? spineEndMs : Math.max(0L, soundsEndMs);
    }

    /** True when there is nothing to draw past the backgrounds: no spine and no sound. */
    public static boolean drawsNothing(int spineRects, int sounds) {
        return spineRects == 0 && sounds == 0;
    }
}
