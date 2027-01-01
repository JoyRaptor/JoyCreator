import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.PreviewClock;
import com.fadcam.ui.faditor.model.TimeMap;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.Transition;

import java.util.Random;

/**
 * STU-5, the preview half of the one time authority (PreviewClock). Two promises:
 * <ol>
 *   <li>Where the preview was already right (clips at normal speed, no loop extensions, no clamped
 *       or doubled transitions) NOTHING moves: frozen copies of the old preview code agree with
 *       PreviewClock on thousands of random timelines.</li>
 *   <li>Where it was wrong, it now agrees with the EXPORT ({@link TimeMap}): pinned cases with the
 *       numbers worked by hand.</li>
 * </ol>
 * Run: {@code bash tools/jvm-harness/run-previewclock.sh}
 */
public class PreviewClockTest {

    static int passed, failed;

    static void check(String what, boolean ok) {
        if (ok) passed++; else { failed++; System.out.println("FAIL " + what); }
    }

    static Clip clip(long mediaMs, float speed) {
        Clip c = new Clip(null, 600_000);
        c.setInPointMs(0);
        c.setOutPointMs(mediaMs);
        c.setSpeedMultiplier(speed);
        return c;
    }

    static Timeline timeline(Clip[] clips, long[][] transitions) {
        Timeline tl = new Timeline();
        for (Clip c : clips) tl.addClip(c);
        for (long[] t : transitions) {
            tl.addTransition(new Transition(Transition.Type.CROSS_DISSOLVE, t[1], (int) t[0]));
        }
        return tl;
    }

    // ── frozen copies of the preview code before 2026-11-24 (FaditorEditorActivity) ──

    /** getAbsolutePlayheadMs: the sum of TRIMMED lengths before the clip, plus position / speed. */
    static long legacyAbs(Timeline tl, int idx, long pos) {
        long abs = 0;
        for (int i = 0; i < idx; i++) abs += tl.getClip(i).getTrimmedDurationMs();
        float speed = tl.getClip(idx).getSpeedMultiplier();
        return abs + (speed > 0 ? (long) (pos / speed) : pos);
    }

    /** segmentRelativeForAbsolute. */
    static long legacyRel(Timeline tl, int idx, long abs) {
        long segStart = 0;
        for (int i = 0; i < idx; i++) segStart += tl.getClip(i).getTrimmedDurationMs();
        float speed = tl.getClip(idx).getSpeedMultiplier();
        long off = Math.max(0L, abs - segStart);
        return speed > 0 ? (long) (off * speed) : off;
    }

    /** The playback poll's blend window: {start, length}, with the LAST transition listed on the seam. */
    static long[] legacyWindow(Timeline tl, int seam) {
        Transition t = null;
        for (int i = tl.getTransitions().size() - 1; i >= 0; i--) {
            if (tl.getTransitions().get(i).clipIndex == seam) { t = tl.getTransitions().get(i); break; }
        }
        if (t == null) return null;
        Clip clip = tl.getClip(seam);
        long clipDuration = Math.max(1L, clip.getTrimmedDurationMs());
        long src = Math.max(1L, Math.min(clipDuration, (long) (t.durationMs * clip.getSpeedMultiplier())));
        return new long[]{clipDuration - src, src};
    }

    public static void main(String[] args) throws java.io.IOException {
        Random r = new Random(20261124L);

        // 1. Where the preview was right, nothing moves.
        int absBad = 0, relBad = 0, winBad = 0, tried = 0;
        for (int i = 0; i < 4000; i++) {
            int n = 2 + r.nextInt(4);
            Clip[] cs = new Clip[n];
            for (int k = 0; k < n; k++) cs[k] = clip(1000 + r.nextInt(4000), 1f);
            long[][] tr = new long[0][];
            if (r.nextBoolean()) {   // one modest transition on one seam: within both clips' budgets
                int seam = r.nextInt(n - 1);
                tr = new long[][]{{seam, 100 + r.nextInt(400)}};
            }
            Timeline tl = timeline(cs, tr);
            int idx = r.nextInt(n);
            long pos = r.nextInt((int) cs[idx].getTrimmedDurationMs());
            if (PreviewClock.editorMs(tl, idx, pos) != legacyAbs(tl, idx, pos)) absBad++;
            long abs = tl.getClipStartMs(idx) + r.nextInt((int) cs[idx].getTrimmedDurationMs());
            if (PreviewClock.clipMediaMs(tl, idx, abs) != legacyRel(tl, idx, abs)) relBad++;
            if (tr.length > 0) {
                int seam = (int) tr[0][0];
                long[] old = legacyWindow(tl, seam);
                tried++;
                if (old == null || PreviewClock.blendStartMediaMs(tl, seam) != old[0]
                        || PreviewClock.blendMediaMs(tl, seam) != old[1]) winBad++;
            }
        }
        check("normal speed, no loops: the playhead clock is unchanged (" + absBad + " of 4000 differ)", absBad == 0);
        check("normal speed, no loops: a seek lands where it did (" + relBad + " differ)", relBad == 0);
        check("normal speed, one transition: the blend opens and lasts as before (" + winBad + " of " + tried + " differ)",
                winBad == 0 && tried > 1000);

        // 2. Where it was wrong, it now agrees with the export.
        // (a) A clip at 2x before a 600 ms transition: media 4000 = 2000 on the timeline.
        Timeline fast = timeline(new Clip[]{clip(4000, 2f), clip(2000, 1f)}, new long[][]{{0, 600}});
        check("2x clip: the blend is the export's 600 ms of timeline = 1200 ms of the clip's media",
                PreviewClock.blendMediaMs(fast, 0) == 1200);
        check("2x clip: it opens at media 2800 (timeline 1400), not at media 800 (timeline 400) as before",
                PreviewClock.blendStartMediaMs(fast, 0) == 2800 && legacyWindow(fast, 0)[0] == 800);
        check("2x clip: the blend's length in timeline time is exactly the export's",
                PreviewClock.blendMediaMs(fast, 0) / 2 == TimeMap.effectiveTransitionMs(fast, fast.getTransitions().get(0), 0));

        // (b) A clip at 0.5x: media 2000 = 4000 on the timeline. The old window opened past the media's end.
        Timeline slow = timeline(new Clip[]{clip(2000, 0.5f), clip(2000, 1f)}, new long[][]{{0, 600}});
        check("0.5x clip: the blend opens inside the clip (media 1700) instead of past its end (3700)",
                PreviewClock.blendStartMediaMs(slow, 0) == 1700 && legacyWindow(slow, 0)[0] == 3700);

        // (c) A transition longer than the incoming clip: the export clamps it to that clip.
        Timeline shortB = timeline(new Clip[]{clip(2000, 1f), clip(500, 1f)}, new long[][]{{0, 800}});
        check("a transition longer than the next clip blends for the export's 500 ms, not 800",
                PreviewClock.blendMediaMs(shortB, 0) == 500 && legacyWindow(shortB, 0)[1] == 800);

        // (d) Two transitions on one seam: the export reads the FIRST; the preview read the last.
        Timeline dup = timeline(new Clip[]{clip(3000, 1f), clip(3000, 1f)}, new long[][]{{0, 300}, {0, 900}});
        check("two transitions on one seam: the preview now plays the one the export plays (the first)",
                PreviewClock.transitionAt(dup, 0) == dup.getTransitions().get(0)
                        && PreviewClock.blendMediaMs(dup, 0) == 300 && legacyWindow(dup, 0)[1] == 900);

        // (e) A clip with a loop extension before the one playing: the timeline puts the next clip later.
        Clip looped = clip(2000, 1f);
        looped.setLoopMode(1);
        looped.setLoopAfterMs(1000);
        Timeline loops = timeline(new Clip[]{looped, clip(2000, 1f)}, new long[0][]);
        boolean extended = loops.getClipStartMs(1) == 3000;
        check("the fixture really has a loop extension (the timeline starts the next clip at 3000)", extended);
        check("after a looped clip, the playhead and overlays use the timeline's own clip start",
                !extended || (PreviewClock.editorMs(loops, 1, 0) == 3000 && legacyAbs(loops, 1, 0) == 2000));
        check("after a looped clip, a seek to 3500 lands 500 ms into the next clip (was 1500, past it)",
                !extended || (PreviewClock.clipMediaMs(loops, 1, 3500) == 500 && legacyRel(loops, 1, 3500) == 1500));

        // (f) The playhead during a blend is the editor clock (no jump at the blend's end).
        Timeline three = timeline(new Clip[]{clip(4000, 2f), clip(2000, 1f), clip(2000, 1f)},
                new long[][]{{0, 600}, {1, 600}});
        check("during the second blend, B at media 1400 is editor 3400 (the old blend playhead said 1800)",
                PreviewClock.editorMs(three, 1, 1400) == 3400);

        // 3. The live preview asks PreviewClock (a private copy creeping back in fails here).
        String act = "";
        try {
            act = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(
                    "app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java")), java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException ignored) { }
        check("preview: the seam's transition comes from PreviewClock", act.contains("PreviewClock.transitionAt(timeline, seam)"));
        check("preview: the blend window comes from PreviewClock (poll and scrub)",
                act.contains("PreviewClock.blendMediaMs(project.getTimeline(), selectedClipIndex)")
                        && act.contains("PreviewClock.blendStartMediaMs(project.getTimeline(), segmentIndex)"));
        check("preview: the playhead clock and seeks come from PreviewClock",
                act.contains("PreviewClock.editorMs(tl, idx, positionInCurrentSegmentMs)")
                        && act.contains("PreviewClock.clipMediaMs(tl, idx, absoluteMs)")
                        && act.contains("PreviewClock.editorMs(project.getTimeline(), selectedClipIndex, relativePositionMs)"));

        // STU-F7 (11-28, Note 9): an 18 s clip ping-ponged 4 s further, then a 1 s transition into the next clip. The
        // preview opened the blend near the end of the clip's FIRST pass (17 s), loaded the next clip under a held frame
        // while the clock ran on through the extension, and the picture froze (frame 30, 1.000 s) for 4 s.
        Clip pong = clip(18_000, 1f);
        pong.setLoopMode(Clip.LOOP_MODE_PING_PONG);
        pong.setLoopAfterMs(4_000);
        Timeline loopTl = timeline(new Clip[]{pong, clip(18_000, 1f)}, new long[][]{{0, 1_000}});
        check("a looped clip's first pass does not open the blend (its extension is still to play)",
                PreviewClock.blendOpensAtInPass(loopTl, 0, 0L) == Long.MAX_VALUE);
        long lastPass = PreviewClock.blendOpensAtInPass(loopTl, 0, 18_000L);
        check("its last pass opens the blend 1 s before the extension ends (3 s into the 4 s pass), got " + lastPass,
                lastPass == 3_000L);
        Timeline plain = timeline(new Clip[]{clip(18_000, 1f), clip(18_000, 1f)}, new long[][]{{0, 1_000}});
        check("a clip without a loop opens it where it always did",
                PreviewClock.blendOpensAtInPass(plain, 0, 0L) == PreviewClock.blendStartMediaMs(plain, 0));
        check("preview: the poll opens the blend by the pass-aware rule",
                act.contains("PreviewClock.blendOpensAtInPass("));

        // A seek into a loop extension (STU-F7 seek, 11-28): Jump to time 0:19 on an 18 s clip ping-ponged to 22 s landed
        // on 18.021, the end of the file, because the seek was clamped to the trimmed source. The player's seekInClip
        // takes the whole visual length (it picks the forward or the backward rep), so the seek must too.
        Clip pongSeek = clip(18_000, 1f);
        pongSeek.setLoopMode(Clip.LOOP_MODE_PING_PONG);
        pongSeek.setLoopAfterMs(4_000);
        Timeline seekTl = timeline(new Clip[]{pongSeek}, new long[0][]);
        check("a seek to 0:19 on a 22 s ping-pong goes 19 s into the clip's visual length, got "
                + PreviewClock.seekMediaMs(seekTl, 0, 19_000L), PreviewClock.seekMediaMs(seekTl, 0, 19_000L) == 19_000L);
        check("a seek past the end stops at the end of the extension",
                PreviewClock.seekMediaMs(seekTl, 0, 30_000L) == 22_000L);
        Clip before = clip(10_000, 2f);
        before.setLoopMode(Clip.LOOP_MODE_NORMAL);
        before.setLoopBeforeMs(2_000);
        Timeline beforeTl = timeline(new Clip[]{before}, new long[0][]);
        check("a loop before the clip counts too, in media ms at 2x: 1 s in is 2000",
                PreviewClock.seekMediaMs(beforeTl, 0, 1_000L) == 2_000L);
        Timeline plainTl = timeline(new Clip[]{clip(10_000, 1f)}, new long[0][]);
        check("a clip without a loop still stops at its own end",
                PreviewClock.seekMediaMs(plainTl, 0, 12_000L) == 10_000L);
        // STU-8ab: a still loop holds its first frame before the clip and its last frame after it.
        Clip still = clip(2_000, 1f);
        still.setLoopMode(Clip.LOOP_MODE_STILL);
        still.setLoopAfterMs(1_900);
        Timeline stillTl = timeline(new Clip[]{still}, new long[0][]);
        check("still loop: inside the after-hold the seek holds the last frame (1966: an exact seek lands on it), got "
                + PreviewClock.seekMediaMs(stillTl, 0, 2_900L), PreviewClock.seekMediaMs(stillTl, 0, 2_900L) == 1_966L);
        check("still loop: at the very end of the hold, still the last frame",
                PreviewClock.seekMediaMs(stillTl, 0, 3_900L) == 1_966L);
        check("still loop: inside the clip's own pass, the pass's own time",
                PreviewClock.seekMediaMs(stillTl, 0, 700L) == 700L);
        Clip stillBefore = clip(2_000, 2f);
        stillBefore.setLoopMode(Clip.LOOP_MODE_STILL);
        stillBefore.setLoopBeforeMs(1_000);
        stillBefore.setLoopAfterMs(1_000);
        Timeline sbTl = timeline(new Clip[]{stillBefore}, new long[0][]);
        check("still loop: inside the before-hold, the first frame (0)", PreviewClock.seekMediaMs(sbTl, 0, 600L) == 0L);
        check("still loop at 2x: 0.5 s into the pass (after a 1 s hold) is 1000 media ms, got "
                + PreviewClock.seekMediaMs(sbTl, 0, 1_500L), PreviewClock.seekMediaMs(sbTl, 0, 1_500L) == 1_000L);
        check("still loop at 2x: the after-hold holds 1966", PreviewClock.seekMediaMs(sbTl, 0, 2_500L) == 1_966L);
        Clip normalSame = clip(2_000, 1f);
        normalSame.setLoopMode(Clip.LOOP_MODE_NORMAL);
        normalSame.setLoopAfterMs(1_900);
        check("a NORMAL loop is unchanged: 2.9 s goes 2900 along its visual length",
                PreviewClock.seekMediaMs(timeline(new Clip[]{normalSame}, new long[0][]), 0, 2_900L) == 2_900L);
        check("the timeline seek uses it, and does not write a clamped fraction back over the playhead",
                act.contains("PreviewClock.seekMediaMs(") && act.contains("if (!isDragging && !clip.hasLoopExtension()) {"));

        // ── STU-8e: the span helpers give exactly what the hand-written lines gave ──────────────────────────────────────
        boolean same = true;
        float[] speeds = {0.25f, 0.5f, 0.75f, 1f, 1.1f, 1.25f, 1.5f, 1.75f, 2f, 3f, 4f, 0.3333f, 2.7f};
        for (float sp : speeds) {
            for (long ms = -50; ms < 3_700_000L; ms += (ms < 2_000 ? 1 : 997)) {
                same &= PreviewClock.mediaSpan(sp, ms) == (long) (ms * sp);
                same &= PreviewClock.editorSpan(sp, ms) == (long) (ms / sp);
                same &= PreviewClock.mediaSpanRound(sp, ms) == Math.round(ms * (double) sp);
                same &= PreviewClock.editorSpanRound(sp, ms) == Math.round(ms / (double) sp);
            }
        }
        check("span helpers: identical to the hand-written float and double lines at 13 speeds, -50 ms to 1 h", same);
        check("span helpers: a speed of 0 leaves the span alone (the hand lines divided by zero)",
                PreviewClock.editorSpan(0f, 500L) == 500L && PreviewClock.mediaSpan(0f, 500L) == 500L
                        && PreviewClock.editorSpanRound(0d, 500L) == 500L);

        // ── the clip at a moment ─────────────────────────────────────────────
        // Four clips of 3 s, 0.5 s blends after the first three. Overlapped they start at 0, 2.5, 5 and 7.5 s.
        Clip[] four = {clip(3_000, 1f), clip(6_000, 2f), clip(1_500, 0.5f), clip(3_000, 1f)};
        Timeline lapped = timeline(four, new long[][]{{0, 500}, {1, 500}, {2, 500}});
        lapped.setClipsOverlapAtTransitions(true);
        check("overlapped clips start at 0, 2500, 5000, 7500", lapped.getClipStartMs(1) == 2_500 && lapped.getClipStartMs(2) == 5_000
                && lapped.getClipStartMs(3) == 7_500);
        check("inside a blend the outgoing clip owns the moment", PreviewClock.clipAt(lapped, 2_700) == 0 && PreviewClock.clipAt(lapped, 5_499) == 1);
        check("8.2 s is the fourth clip (a sum of lengths said the third)", PreviewClock.clipAt(lapped, 8_200) == 3);
        check("past the end: the last; no clips: none", PreviewClock.clipAt(lapped, 99_000) == 3 && PreviewClock.clipAt(new Timeline(), 0) == -1);
        lapped.setClipsOverlapAtTransitions(false);
        boolean sums = true;
        for (long ms = 0; ms < 12_000; ms += 50) sums &= PreviewClock.clipAt(lapped, ms) == ms / 3_000;
        check("end to end it is the plain sum of the lengths", sums);
        String chat = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(
                "app/src/main/java/com/fadcam/ui/faditor/ai/ChatPane.java")), java.nio.charset.StandardCharsets.UTF_8);
        check("the player's tick, the preview after an Undo, after a trim or loop, after a new speed, after a lost GIF or the files' catalog, and Joybot all ask it", act.split("PreviewClock.clipAt\\(", -1).length == 7
                && chat.split("PreviewClock.clipAt\\(", -1).length == 3);

        System.out.println("PreviewClockTest: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
