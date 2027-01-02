package com.fadcam.ui.faditor.player;

/**
 * STU-8c: where a paused film rests.
 *
 * <p>When the film stands still, three things have to be ONE frame: the picture on screen, the playhead, and the
 * frame a one-frame export takes. Each went its own way:</p>
 * <ul>
 *   <li>the picture was the last frame the decoder had managed to draw (17 frames behind on a slow decoder);</li>
 *   <li>the playhead was the player's clock;</li>
 *   <li>an exact seek (the reload after an export, a tap on the timeline) shows the first frame AT OR AFTER a
 *       time;</li>
 *   <li>the one-frame export takes the frame NEAREST a time.</li>
 * </ul>
 * <p>Emulator run 49582524637: the paused picture was frame 151, the playhead's frame 168, the exported frame 165.</p>
 *
 * <p>"At or after" and "nearest" give the same frame when the time is a frame's own time. So a paused film rests ON
 * A FRAME, and the frame is the one on screen: what you see is where you are. The player is moved there with an
 * exact seek, the playhead follows the player, and the export takes the playhead.</p>
 *
 * <p>Pure Java: {@code bash tools/jvm-harness/run-pausedframe.sh}.</p>
 */
public final class PausedFrame {
    private PausedFrame() {}

    /** No frame has been drawn since the last jump. */
    public static final long UNKNOWN = -1L;

    /**
     * The player hands a frame to the screen a little before its time (about 50 ms), so the newest drawn frame can
     * be slightly AHEAD of the clock and is still the picture on screen.
     */
    public static final long AHEAD_MS = 120L;

    /**
     * A decoder that cannot keep up falls behind the clock: 0.57 s on the cloud emulator, and the player gives up
     * on late frames at about half a second. A drawn frame further behind than this is not "a slow decoder": it
     * belongs to something else (another clip, a time before a jump), and the clock is the better answer.
     */
    public static final long BEHIND_MS = 3000L;

    /**
     * A drawn frame's time as a position in the player's own window, in whole milliseconds, rounded DOWN.
     * Down matters: an exact seek shows the first frame at or after the time, so a time rounded UP past the frame
     * (4404.6 ms to 4405) would show the NEXT frame.
     *
     * @param frameUs       the frame's time as the decoder reports it (microseconds on the media's own clock)
     * @param windowStartUs where the player's window starts on that clock (a clipped item starts at its in-point)
     */
    public static long positionMs(long frameUs, long windowStartUs) {
        return Math.floorDiv(frameUs - windowStartUs, 1000L);
    }

    /**
     * STU-pausecut: {@link #positionMs} for a frame whose time still counts on an EARLIER clip's clock.
     *
     * <p>The player reads the next clip ahead. When it is sent into that clip before the picture has crossed the cut,
     * Media3 1.8.0 forgets the change of clock that was waiting ({@code MediaCodecRenderer.onPositionReset}), and the
     * clip's frames come with the lengths of the clips before added: 3133 for 633 behind a clip of 2500.</p>
     *
     * @param startsUs  where each window up to the player's own starts on its media's clock
     * @param lengthsUs how long each of them is; negative when that is not known
     * @param window    the player's own window
     * @return the position in the player's own window that is a believable picture of {@code clockMs}, or
     *         {@link #UNKNOWN}: no earlier clip's clock gives one
     */
    public static long behindTheCutMs(long frameUs, long[] startsUs, long[] lengthsUs, int window, long clockMs) {
        long before = 0L;
        for (int i = window - 1; i >= 0; i--) {
            if (lengthsUs[i] < 0L) return UNKNOWN;
            before += lengthsUs[i];
            long at = positionMs(frameUs, startsUs[i] + before);
            if (at >= 0L && restAt(clockMs, at) == at) return at;
        }
        return UNKNOWN;
    }

    /** STU-pauseshift: no clock gives the frame that was sought. */
    public static final long NO_SHIFT = Long.MIN_VALUE;

    /**
     * STU-pauseshift: how much later than its own time each clock behind the cut ({@link #behindTheCutMs}) would tell a frame of
     * the player's window; 0 first, for a frame that tells its own time. Below 0 the frame is told earlier than it is.
     */
    public static long[] shiftsUs(long[] startsUs, long[] lengthsUs, int window, long windowStartUs) {
        long[] shifts = new long[window + 1];
        int n = 1;
        long before = 0L;
        for (int i = window - 1; i >= 0 && lengthsUs[i] >= 0L; i--) {
            before += lengthsUs[i];
            shifts[n++] = startsUs[i] + before - windowStartUs;
        }
        return java.util.Arrays.copyOf(shifts, n);
    }

    /**
     * STU-pauseshift: the place from which the frame of an exact seek may be. After a clip's last frame there is none "at or after":
     * the player shows that last one, which began before the place that was sought.
     */
    public static long soughtMs(long positionMs, long windowLengthMs) {
        return windowLengthMs > 0L ? Math.max(0L, Math.min(positionMs, windowLengthMs - AHEAD_MS)) : positionMs;
    }

    /**
     * STU-pauseshift: which clock a frame counts on, told by the first frame after an exact seek: that is the first one at or
     * after {@code soughtMs}, so the clock that puts it there is the one. Taken as it came, a clip cut from the same recording
     * read that much too early when less than about 3 s were taken out before it: any place up to the player's own seemed true.
     *
     * @param knownUs the shift the last such frame gave (0 without one): it stays unless it cannot be
     * @return the shift, or {@link #NO_SHIFT}: a frame from before the seek, still on its way to the screen
     */
    public static long shiftUs(long frameUs, long windowStartUs, long[] shiftsUs, long knownUs, long soughtMs) {
        if (isShownAt(soughtMs, positionMs(frameUs - knownUs, windowStartUs))) return knownUs;
        for (long shift : shiftsUs) {
            if (isShownAt(soughtMs, positionMs(frameUs - shift, windowStartUs))) return shift;
        }
        return NO_SHIFT;
    }

    /**
     * Where the player rests after a pause.
     *
     * @param clockMs the player's own position at the pause
     * @param drawnMs the position of the frame on screen ({@link #positionMs}), or {@link #UNKNOWN}
     * @return the position to seek to, exactly: the drawn frame when it is a believable picture of "now", else the
     *         clock (the picture then moves to the clock's frame, which is still better than a picture and a
     *         playhead that disagree)
     */
    public static long restAt(long clockMs, long drawnMs) {
        long clock = Math.max(0L, clockMs);
        if (drawnMs < 0L) return clock;
        if (drawnMs > clock + AHEAD_MS) return clock;
        if (drawnMs < clock - BEHIND_MS) return clock;
        return drawnMs;
    }

    /**
     * STU-pausecut: whether the drawn frame is the one an exact seek to {@code clockMs} shows, the first at or after it.
     * A frame of the clip before, let through while the seek was on its way, is not.
     */
    public static boolean isShownAt(long clockMs, long drawnMs) {
        return drawnMs >= 0L && drawnMs >= clockMs - 1L && drawnMs <= clockMs + AHEAD_MS;
    }

    /** Before 12-15: the playhead stayed on the clock, whatever the picture showed. Kept as the test's control. */
    public static long oldRestAt(long clockMs, long drawnMs) {
        return Math.max(0L, clockMs);
    }
}
