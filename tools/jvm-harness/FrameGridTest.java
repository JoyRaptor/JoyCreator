import com.fadcam.ui.faditor.timeline.FrameGrid;
import com.fadcam.ui.faditor.timeline.PlayheadCatch;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * STU-8c, frames by deep zoom (owner, 12-15: "zoom into the timeline so you can see individual frames, frame
 * accurate at that zoom"; no frame-step buttons). The timeline zooms in until a frame is finger-wide, and a playhead
 * that lands on a frame line shows exactly that frame through the editor's own seek sum, at any speed and with the
 * film's real (not round) frame times. A slow finger walks frame by frame instead of sticking.
 *
 * <p>Fails first on the code before it: the zoom stopped at 8 (a 60 fps frame 6.7 dp wide) and there was no landing.</p>
 *
 *   bash tools/jvm-harness/run-framegrid.sh
 */
public class FrameGridTest {
    static int pass = 0, fail = 0;

    static void check(String name, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("ok   " + name); }
        else { fail++; System.out.println("FAIL " + name + "  " + detail); }
    }

    /** A 29.97 fps film's frame times (us), as a phone writes them: 0, 33366, 66733, ... */
    static long[] ntsc(int n) {
        long[] p = new long[n];
        for (int i = 0; i < n; i++) p[i] = Math.round(i * 1_000_000.0 * 1001 / 30000);
        return p;
    }

    /** The frame the editor shows at timeline t: last frame at or before in + its seek sum. */
    static int shown(long[] pts, long t, long start, long in, float speed) {
        return FrameGrid.frameAt(pts, (in + FrameGrid.mediaAt(t, start, speed)) * 1000L);
    }

    public static void main(String[] args) throws Exception {
        long[] pts = ntsc(400);

        // ── a frame's start shows that frame, and the ms before it the frame before ──
        for (float speed : new float[]{1f, 1.5f, 0.5f, 2f}) {
            long start = 1000, in = 500;
            int bad = 0, badBefore = 0, first = -1;
            int k0 = FrameGrid.frameAt(pts, in * 1000L) + 1;
            for (int k = k0; k < pts.length - 1; k++) {
                long t = FrameGrid.frameStartMs(pts[k], start, in, speed);
                if (shown(pts, t, start, in, speed) != k) { bad++; if (first < 0) first = k; }
                if (shown(pts, t - 1, start, in, speed) != k - 1) badBefore++;
            }
            check("at " + speed + "x every frame line shows its own frame", bad == 0, bad + " wrong, first " + first);
            check("at " + speed + "x the ms before a line shows the frame before", badBefore == 0, badBefore + " wrong");
        }

        // ── round frame times would lie: rounding to the nearest ms lands on the frame before ──
        int naiveWrong = 0;
        for (int k = 1; k < pts.length; k++) {
            long t = Math.round(pts[k] / 1000.0);
            if (shown(pts, t, 0, 0, 1f) != k) naiveWrong++;
        }
        check("the sanity case: rounding frame times to the nearest ms shows the wrong frame (so the rule matters)",
                naiveWrong > 0, "rounding was never wrong");

        // ── the landing: a finger inside a frame puts the playhead on that frame's line ──
        long start = 2000, in = 0;
        long mid = FrameGrid.frameStartMs(pts[10], start, in, 1f) + 15;
        long s = FrameGrid.snap(pts, mid, start, in, 1f);
        check("a finger inside frame 10 lands the playhead on frame 10's line",
                s == FrameGrid.frameStartMs(pts[10], start, in, 1f) && shown(pts, s, start, in, 1f) == 10, "got " + s);
        check("before the first frame nothing lands", FrameGrid.snap(new long[]{40_000, 73_000, 106_000}, 2010, 2000, 0, 1f)
                == Long.MIN_VALUE, "");
        check("on the last known frame nothing lands (what follows it is not known)",
                FrameGrid.snap(pts, FrameGrid.frameStartMs(pts[399], start, in, 1f) + 5, start, in, 1f) == Long.MIN_VALUE, "");

        // ── a slow finger walks frame by frame (the finger keeps its own place) ──
        float pxPerMs = 3f;                       // 100 px a frame
        int walked = slowDrag(pts, start, pxPerMs, true);
        int stuck = slowDrag(pts, start, pxPerMs, false);
        check("a finger moving 10 px at a time walks through the frames (25 moves = 250 px: frame 2)", walked == 2,
                "reached frame " + walked);
        check("the sanity case: without the finger's own place it sticks on frame 0", stuck == 0, "reached " + stuck);

        // ── the zoom reaches finger-wide frames ──
        String ev = new String(Files.readAllBytes(Paths.get(
                "app/src/main/java/com/fadcam/ui/faditor/timeline/EditorTimelineView.java")), "UTF-8");
        Matcher m = Pattern.compile("MAX_ZOOM\\s*=\\s*([0-9.]+)f").matcher(ev);
        float max = m.find() ? Float.parseFloat(m.group(1)) : 0f;
        Matcher b = Pattern.compile("BASE_DP_PER_SECOND\\s*=\\s*([0-9.]+)f").matcher(ev);
        float base = b.find() ? Float.parseFloat(b.group(1)) : 0f;
        float dp60 = FrameGrid.frameDp(base * max, 60f, 1f);
        check("zoomed all the way in, a 60 fps frame is at least 40 dp wide", dp60 >= 40f, dp60 + " dp");
        check("and wide enough for its own picture", dp60 >= FrameGrid.PICTURES_DP, dp60 + " dp");
        check("a 30 fps frame shows its lines before the zoom's end",
                FrameGrid.frameDp(base * max, 30f, 1f) >= FrameGrid.LINES_DP, "");

        System.out.println("FrameGridTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    /** 25 moves of 10 px from frame 0's line, as the timeline's scrub does; the frame the playhead ends on. */
    static int slowDrag(long[] pts, long start, float pxPerMs, boolean keepFinger) {
        PlayheadCatch c = new PlayheadCatch();
        long shownMs = FrameGrid.frameStartMs(pts[0], start, 0, 1f);
        for (int i = 0; i < 25; i++) {
            float drawnX = shownMs * pxPerMs;
            float fingerX = c.fingerX(drawnX) + 10f;
            long fingerMs = (long) (fingerX / pxPerMs);
            c.step(fingerX, fingerMs, java.util.Collections.<Long>emptyList(), 0L, pxPerMs);
            long f = FrameGrid.snap(pts, fingerMs, start, 0, 1f);
            if (f != Long.MIN_VALUE) {
                if (keepFinger) c.holdAt(fingerMs, f, pxPerMs);
                shownMs = f;
            } else {
                shownMs = fingerMs;
            }
        }
        return shown(pts, shownMs, start, 0, 1f);
    }
}
