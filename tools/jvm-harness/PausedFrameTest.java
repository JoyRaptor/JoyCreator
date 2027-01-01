import com.fadcam.ui.faditor.player.PausedFrame;

/**
 * STU-8c: a paused film rests on the frame that is on screen, and then the picture, an exact seek and a one-frame
 * export are the same frame.
 *
 * The two outside rules are modelled here as they are: the player's exact seek shows the first frame at or after a
 * time; the one-frame export takes the frame nearest a time.
 *
 *   bash tools/jvm-harness/run-pausedframe.sh
 */
public class PausedFrameTest {
    static int pass = 0, fail = 0;

    static void check(String name, boolean ok) {
        if (ok) { pass++; System.out.println("ok   " + name); }
        else { fail++; System.out.println("FAIL " + name); }
    }

    /** The player's exact seek: the first frame at or after the position. */
    static int exactSeekShows(long[] frameUs, long windowStartUs, long positionMs) {
        long t = windowStartUs + positionMs * 1000L;
        for (int i = 0; i < frameUs.length; i++) if (frameUs[i] >= t) return i;
        return frameUs.length - 1;
    }

    /** The one-frame export: the frame nearest the time. */
    static int exportTakes(long[] frameUs, long windowStartUs, long positionMs) {
        long t = windowStartUs + positionMs * 1000L;
        int best = 0;
        for (int i = 1; i < frameUs.length; i++) {
            if (Math.abs(frameUs[i] - t) < Math.abs(frameUs[best] - t)) best = i;
        }
        return best;
    }

    static long[] steady(int count, long numUs, long den, long startUs) {
        long[] f = new long[count];
        for (int i = 0; i < count; i++) f[i] = startUs + i * numUs / den;
        return f;
    }

    /** Every frame as the drawn one, the clock some frames and a part of a frame ahead. Returns the disagreements. */
    static int sweep(long[] f, long windowStartUs, int lagFrames, boolean oldRule) {
        int wrong = 0;
        for (int d = 1; d + lagFrames + 1 < f.length; d++) {
            for (int part = 0; part < 10; part++) {
                long nowUs = f[d + lagFrames] + (f[d + lagFrames + 1] - f[d + lagFrames]) * part / 10;
                long clockMs = (nowUs - windowStartUs) / 1000L;
                long drawnMs = PausedFrame.positionMs(f[d], windowStartUs);
                long rest = oldRule ? PausedFrame.oldRestAt(clockMs, drawnMs) : PausedFrame.restAt(clockMs, drawnMs);
                if (exactSeekShows(f, windowStartUs, rest) != d || exportTakes(f, windowStartUs, rest) != d) wrong++;
            }
        }
        return wrong;
    }

    public static void main(String[] args) {
        long[] f30 = steady(400, 1_000_000L, 30, 0L);            // 30 a second
        long[] ntsc = steady(400, 1_001_000L, 30, 0L);           // 29.97 a second
        long[] f60 = steady(600, 1_000_000L, 60, 0L);            // 60 a second
        long[] clipped = steady(400, 1_001_000L, 30, 7_000_000L); // a clip whose in-point is 7 s into its file
        long[] uneven = new long[300];                           // a phone recording: frames 28 to 41 ms apart
        long t = 12_345L;
        for (int i = 0; i < uneven.length; i++) { uneven[i] = t; t += 28_000L + (i * 7919L) % 13_000L; }

        // ── the run that showed it ───────────────────────────────────────────────────────────
        long clock = 5570L;
        long drawn = PausedFrame.positionMs(f30[151], 0L);
        check("run 49582524637, old: the picture is frame 151, an exact seek at the clock shows frame 168",
                exactSeekShows(f30, 0L, PausedFrame.oldRestAt(clock, drawn)) == 168);
        check("run 49582524637, old: the export, its time cut to tenths (5500 ms), takes frame 165",
                exportTakes(f30, 0L, 5500L) == 165);
        long rest = PausedFrame.restAt(clock, drawn);
        check("now the film rests at the drawn frame's own time (" + rest + " ms)", rest == 5033L);
        check("now an exact seek there shows frame 151", exactSeekShows(f30, 0L, rest) == 151);
        check("now the export there takes frame 151", exportTakes(f30, 0L, rest) == 151);

        // ── every frame, every film, any lag a decoder can have ─────────────────────────────────────
        for (int lag : new int[] {0, 1, 2, 17, 40}) {
            check("30 a second, picture " + lag + " frames behind the clock: picture, seek and export are one frame",
                    sweep(f30, 0L, lag, false) == 0);
        }
        check("29.97 a second, no lag", sweep(ntsc, 0L, 0, false) == 0);
        check("29.97 a second, 17 frames behind", sweep(ntsc, 0L, 17, false) == 0);
        check("60 a second, 1 frame behind", sweep(f60, 0L, 1, false) == 0);
        check("60 a second, 30 frames behind", sweep(f60, 0L, 30, false) == 0);
        check("a clip that starts 7 s into its file, 2 frames behind", sweep(clipped, 7_000_000L, 2, false) == 0);
        check("a recording with uneven frames, no lag", sweep(uneven, 0L, 0, false) == 0);
        check("a recording with uneven frames, 9 frames behind", sweep(uneven, 0L, 9, false) == 0);

        // ── CONTROL: the old rule, on the same sweeps ──────────────────────────────────────────
        int oldFast = sweep(f30, 0L, 0, true);
        check("CONTROL old rule, a decoder that keeps up: still wrong most of the time (" + oldFast
                + " of " + (400 - 2) * 10 + ": the seek shows the frame after the one on screen)", oldFast > 3000);
        check("CONTROL old rule, 17 frames behind: wrong every time", sweep(f30, 0L, 17, true) == (400 - 2 - 17) * 10);

        // ── a frame drawn a little early is still the picture ──────────────────────────────────────
        long early = PausedFrame.positionMs(f30[100], 0L);       // 3333 ms
        check("a frame handed to the screen 40 ms before its time is the picture", PausedFrame.restAt(early - 40, early) == early);
        check("at the edge of 'early' (" + PausedFrame.AHEAD_MS + " ms) it still is",
                PausedFrame.restAt(early - PausedFrame.AHEAD_MS, early) == early);

        // ── when the drawn frame is no picture of "now": the clock ─────────────────────────────────
        check("nothing drawn since the last jump: the clock", PausedFrame.restAt(4000L, PausedFrame.UNKNOWN) == 4000L);
        check("a drawn frame far ahead (it belongs to a time before a jump back): the clock",
                PausedFrame.restAt(200L, 39_000L) == 200L);
        check("a drawn frame just past 'early': the clock",
                PausedFrame.restAt(early - PausedFrame.AHEAD_MS - 1, early) == early - PausedFrame.AHEAD_MS - 1);
        check("a drawn frame more than " + PausedFrame.BEHIND_MS + " ms behind: the clock",
                PausedFrame.restAt(10_000L, 10_000L - PausedFrame.BEHIND_MS - 1) == 10_000L);
        check("exactly " + PausedFrame.BEHIND_MS + " ms behind is still the picture",
                PausedFrame.restAt(10_000L, 10_000L - PausedFrame.BEHIND_MS) == 10_000L - PausedFrame.BEHIND_MS);
        check("a clock below zero rests at zero", PausedFrame.restAt(-5L, PausedFrame.UNKNOWN) == 0L);

        // ── STU-pausecut: sent to the next clip, is its frame there yet (run 52953494272, pause 1: 136 ms into clip 2) ──
        int shows = exactSeekShows(f30, 0L, 136L);
        check("the frame an exact seek shows is known for it", shows == 5 && PausedFrame.isShownAt(136L, PausedFrame.positionMs(f30[shows], 0L)));
        check("on a frame's own time too", PausedFrame.isShownAt(166L, PausedFrame.positionMs(f30[5], 0L)));
        check("the earlier clip's frame 61 is not it", !PausedFrame.isShownAt(136L, PausedFrame.positionMs(f30[61], 0L)));
        check("the frame before is not it", !PausedFrame.isShownAt(136L, PausedFrame.positionMs(f30[4], 0L)));
        check("nothing drawn is not it", !PausedFrame.isShownAt(0L, PausedFrame.UNKNOWN));
        check("rested on it, export and seek are that frame", exportTakes(f30, 0L, PausedFrame.restAt(136L, 166L)) == 5
                && exactSeekShows(f30, 0L, PausedFrame.restAt(136L, 166L)) == 5);
        check("CONTROL: left where the pause was, the export takes the frame before the one on screen", exportTakes(f30, 0L, 136L) == 4);

        // STU-pausecut: a frame that still counts on the clock of the clip before (run 52979616550)
        long[] at0 = {0L, 0L}, len25 = {2_500_000L, 2_000_000L};
        check("3133 behind a clip of 2500 is 633", PausedFrame.behindTheCutMs(3_133_333L, at0, len25, 1, 946L) == 633L);
        check("3800 is 1300", PausedFrame.behindTheCutMs(3_800_000L, at0, len25, 1, 1588L) == 1300L);
        check("CONTROL: as it came, the film rested on the clock", PausedFrame.restAt(946L, 3133L) == 946L);
        check("sent to 946, its frame 966 is known for the one it shows",
                PausedFrame.isShownAt(946L, PausedFrame.behindTheCutMs(3_466_667L, at0, len25, 1, 946L)));
        check("the earlier clip's own frame 2400 is no frame of here",
                PausedFrame.behindTheCutMs(2_400_000L, at0, len25, 1, 100L) == PausedFrame.UNKNOWN);
        check("trimmed clips: 7 to 9 s, then from 3 s; the frame 400 ms in",
                PausedFrame.behindTheCutMs(9_400_000L, new long[]{7_000_000L, 3_000_000L}, new long[]{2_000_000L, 5_000_000L}, 1, 420L) == 400L);
        check("two cuts behind: 1 s and 2 s, the frame 300 ms in",
                PausedFrame.behindTheCutMs(3_300_000L, new long[]{0L, 5_000_000L, 0L}, new long[]{1_000_000L, 2_000_000L, 4_000_000L}, 2, 310L) == 300L);
        check("a clip before of unknown length gives nothing",
                PausedFrame.behindTheCutMs(3_133_333L, at0, new long[]{-1L, 2_000_000L}, 1, 946L) == PausedFrame.UNKNOWN);
        check("in the first clip there is none before", PausedFrame.behindTheCutMs(3_133_333L, at0, len25, 0, 946L) == PausedFrame.UNKNOWN);

        // ── STU-pauseshift: the exact seek's own frame tells the clock. One recording, 0 to 2.5 s, then from 3 s (0.5 s out) ──
        long[] one = {0L, 3_000_000L}, len = {2_500_000L, 2_000_000L};
        long told = 3_800_000L;   // the frame 1300 ms into the second clip, counted on the first one's clock
        check("CONTROL: as it came it reads 800, half a second early, and seems true at 1290", PausedFrame.positionMs(told, one[1]) == 800L
                && PausedFrame.restAt(1290L, 800L) == 800L);
        long[] shifts = PausedFrame.shiftsUs(one, len, 1, one[1]);
        long shift = PausedFrame.shiftUs(told, one[1], shifts, 0L, 1290L);
        check("sought at 1290, it is 1300", PausedFrame.positionMs(told - shift, one[1]) == 1300L);
        check("the next frames keep that clock", PausedFrame.positionMs(3_833_334L - shift, one[1]) == 1333L);
        check("a second seek there keeps it too", PausedFrame.shiftUs(3_000_000L, one[1], shifts, shift, 490L) == shift);
        check("once the frames tell their own time, that is seen", PausedFrame.shiftUs(3_500_000L, one[1], shifts, shift, 490L) == 0L);
        check("a frame that tells its own time is not moved", PausedFrame.shiftUs(4_300_000L, one[1], shifts, 0L, 1290L) == 0L);
        check("a frame from before the seek tells nothing", PausedFrame.shiftUs(2_466_667L, one[1], shifts, 0L, 136L) == PausedFrame.NO_SHIFT);
        check("two cuts behind", PausedFrame.shiftUs(3_300_000L, 0L, PausedFrame.shiftsUs(new long[]{0L, 5_000_000L, 0L},
                new long[]{1_000_000L, 2_000_000L, 4_000_000L}, 2, 0L), 0L, 290L) == 3_000_000L);
        check("a clip before of unknown length: only its own time is left",
                PausedFrame.shiftsUs(one, new long[]{-1L, 2_000_000L}, 1, one[1]).length == 1);

        // - a seek to the very end shows the last frame, which began before that place -
        long lastTold = 4_466_667L;   // the frame 1966 ms into the second clip (2 s long), on the first one's clock
        check("CONTROL: taken as at or after 1999, the last frame tells nothing", PausedFrame.shiftUs(lastTold, one[1], shifts, 0L, 1999L) == PausedFrame.NO_SHIFT);
        check("sought at 1999 of 2000, it is 1966", PausedFrame.positionMs(lastTold
                - PausedFrame.shiftUs(lastTold, one[1], shifts, 0L, PausedFrame.soughtMs(1999L, 2000L)), one[1]) == 1966L);
        check("the last frame that tells its own time is not moved", PausedFrame.shiftUs(4_966_667L, one[1], shifts, 0L, PausedFrame.soughtMs(1999L, 2000L)) == 0L);
        check("a place before the end stays as it is", PausedFrame.soughtMs(1290L, 2000L) == 1290L);
        check("a very short clip starts at 0, an unknown length changes nothing", PausedFrame.soughtMs(60L, 80L) == 0L && PausedFrame.soughtMs(60L, -1L) == 60L);

        // ── whole milliseconds, rounded DOWN ───────────────────────────────────────────────
        check("a frame at 4404.4 ms is position 4404", PausedFrame.positionMs(4_404_400L, 0L) == 4404L);
        check("a frame at 4404.6 ms is position 4404 too, not 4405", PausedFrame.positionMs(4_404_600L, 0L) == 4404L);
        long[] two = {4_371_033L, 4_404_600L, 4_437_966L};
        check("an exact seek at 4404 shows that frame", exactSeekShows(two, 0L, 4404L) == 1);
        check("CONTROL: rounded to the nearest (4405) the seek shows the NEXT frame", exactSeekShows(two, 0L, 4405L) == 2);
        check("counted from the window's start: a frame at 7.0334 s in a clip from 7 s is position 33",
                PausedFrame.positionMs(7_033_400L, 7_000_000L) == 33L);
        check("a frame before the window's start is below zero, and that reads as unknown",
                PausedFrame.positionMs(6_999_000L, 7_000_000L) < 0L
                        && PausedFrame.restAt(50L, PausedFrame.positionMs(6_999_000L, 7_000_000L)) == 50L);

        System.out.println(pass + " passed, " + fail + " failed");
        System.out.println(fail == 0 ? "PausedFrameTest: PASS" : "PausedFrameTest: FAIL");
        if (fail != 0) System.exit(1);
    }
}
