package com.fadcam.ui.faditor.compositor;

/**
 * W1-P015 rest: which picture-in-pictures need a sound-only player in the preview. Pure, for the harness
 * (tools/jvm-harness/run-pipsound.sh).
 *
 * <p>The preview has at most {@code FxPreviewTextureView.MAX_LIVE_PIPS} live PiP decoders (the top-most one and,
 * with the GL composite on, one below it); every other PiP on screen is a still and was silent, while the export
 * mixes every opted-in PiP's sound. So: a PiP on screen at the playhead, with a picture (not an image), not hidden,
 * with sound to give (volume above 0 now, which is also where its opt-in, mutes and lane mutes are answered), and
 * with no live decoder already sounding it, gets one of {@link #CAP} sound-only players, nearest the front first
 * (the end of the list is the top), as the live tier picks.</p>
 */
public final class PipSoundPick {

    private PipSoundPick() { }

    /** At most this many sound-only players (audio decoders are cheap; four overlapping PiPs is already a lot). */
    public static final int CAP = 4;

    /**
     * @param starts   each PiP's start on the timeline, ms (list order: the end is the top-most)
     * @param lengths  each PiP's length on the timeline, ms
     * @param picture  false for an image PiP (no sound)
     * @param hidden   the PiP or its lane is hidden
     * @param live     a live decoder already plays this PiP (top-most or the tier below)
     * @param volume   its sound level at the playhead (0 = nothing to hear)
     * @param nowMs    the playhead
     * @return indices of the PiPs to sound, top-most first, at most {@link #CAP}
     */
    public static int[] pick(long[] starts, long[] lengths, boolean[] picture, boolean[] hidden, boolean[] live,
                             float[] volume, long nowMs) {
        int[] out = new int[CAP];
        int n = 0;
        for (int i = starts.length - 1; i >= 0 && n < CAP; i--) {
            if (!picture[i] || hidden[i] || live[i] || !(volume[i] > 0f)) continue;
            if (nowMs < starts[i] || nowMs > starts[i] + Math.max(0L, lengths[i])) continue;
            out[n++] = i;
        }
        return java.util.Arrays.copyOf(out, n);
    }
}
