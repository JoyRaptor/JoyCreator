import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.PreviewClock;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.Transition;
import com.fadcam.ui.faditor.player.BlendRest;
import com.fadcam.ui.faditor.player.PictureBlend;

/**
 * STU-5q: a picture clip plays through the blend that ends it, and a picture that comes in under a blend goes on from
 * the head the blend showed. The film is walked tick by tick the way the editor's own timer walks it, on the real
 * timeline and clock classes. The old rule is the control: a picture's timer never met a blend and every picture
 * started at its first millisecond, so no blend was drawn, the playhead stepped back by the blend's length at each
 * hand-over and the film ran that much longer than the file.
 *
 *   bash tools/jvm-harness/run-pictureblend.sh
 */
public class PictureBlendTest {
    static int pass = 0, fail = 0;

    static void check(String name, boolean ok) {
        if (ok) { pass++; System.out.println("ok   " + name); }
        else { fail++; System.out.println("FAIL " + name); }
    }

    static Clip picture(long ms) {
        Clip c = new Clip(null, 600_000);
        c.setInPointMs(0);
        c.setOutPointMs(ms);
        c.setImageClip(true);
        return c;
    }

    /** Pictures of these lengths, with a blend of blends[i] ms after picture i (0 = a hard cut). */
    static Timeline film(boolean overlap, long[] lengths, long[] blends) {
        Timeline tl = new Timeline();
        for (long l : lengths) tl.addClip(picture(l));
        for (int i = 0; i < blends.length; i++) {
            if (blends[i] > 0) tl.addTransition(new Transition(Transition.Type.values()[0], (int) blends[i], i));
        }
        tl.setClipsOverlapAtTransitions(overlap);
        return tl;
    }

    static final class Walk {
        long blendTicks;            // ticks on which a blend was drawn
        long worstStepBack;         // the furthest the playhead went BACK from one tick to the next, ms
        long filmMs;                // how long the film played, ms of timer
        boolean progressRises = true;
        float firstProgress = -1f, lastProgress = -1f;
    }

    /** The editor's timer, a tick at a time: where the clip is, the blend it draws, the hand-over to the next. */
    static Walk play(Timeline tl, boolean oldRule, long tickMs) {
        Walk w = new Walk();
        int idx = 0;
        long pos = 0L;
        long lastHead = 0L;
        float lastP = -1f;
        for (long guard = 0; guard < 2_000_000L && idx < tl.getClipCount(); guard++) {
            Clip c = tl.getClip(idx);
            long len = c.getTrimmedDurationMs();
            boolean seam = idx < tl.getClipCount() - 1 && PreviewClock.transitionAt(tl, idx) != null;
            long blendMs = seam ? PreviewClock.blendMediaMs(tl, idx) : 0L;
            long blendStart = seam ? PreviewClock.blendStartMediaMs(tl, idx) : 0L;
            PictureBlend.Step s = oldRule ? PictureBlend.oldStep(pos, len, blendStart, blendMs)
                    : PictureBlend.step(pos, len, blendStart, blendMs);
            if (s == PictureBlend.Step.OVER) {
                idx++;
                if (idx >= tl.getClipCount()) break;
                long head = seam && tl.isClipsOverlapAtTransitions() ? PreviewClock.headMediaMs(tl, idx) : 0L;
                pos = oldRule ? PictureBlend.oldStartOffsetMs(head) : PictureBlend.startOffsetMs(head);
                lastP = -1f;
                continue;   // the same tick shows the next clip
            }
            if (s == PictureBlend.Step.BLEND) {
                float p = BlendRest.clockProgress(pos, blendStart, blendMs);
                w.blendTicks++;
                if (p < lastP) w.progressRises = false;
                if (w.firstProgress < 0f) w.firstProgress = p;
                w.lastProgress = p;
                lastP = p;
            }
            long head = PreviewClock.editorMs(tl, idx, pos);
            w.worstStepBack = Math.max(w.worstStepBack, lastHead - head);
            lastHead = head;
            pos += tickMs;
            w.filmMs += tickMs;
        }
        return w;
    }

    static String read(String path) {
        try {
            return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(path)), "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    public static void main(String[] args) {
        final long TICK = 50L;   // the editor's playhead tick

        // ── where the clip is, a tick at a time ──────────────────────────────────────────────────────────────────
        check("before the blend the picture plays alone", PictureBlend.step(3_999, 10_000, 4_000, 6_000) == PictureBlend.Step.PLAY);
        check("the blend opens on its first millisecond", PictureBlend.step(4_000, 10_000, 4_000, 6_000) == PictureBlend.Step.BLEND);
        check("its last millisecond is still the blend", PictureBlend.step(9_999, 10_000, 4_000, 6_000) == PictureBlend.Step.BLEND);
        check("the clip's end is the hand-over", PictureBlend.step(10_000, 10_000, 4_000, 6_000) == PictureBlend.Step.OVER);
        check("a picture with no transition after it never blends",
                PictureBlend.step(9_000, 10_000, 0, 0) == PictureBlend.Step.PLAY
                        && PictureBlend.step(10_000, 10_000, 0, 0) == PictureBlend.Step.OVER);
        check("a blend as long as the picture is the blend from its first tick",
                PictureBlend.step(0, 3_000, 0, 3_000) == PictureBlend.Step.BLEND);
        check("control: the old timer never met a blend",
                PictureBlend.oldStep(4_000, 10_000, 4_000, 6_000) == PictureBlend.Step.PLAY
                        && PictureBlend.oldStep(9_999, 10_000, 4_000, 6_000) == PictureBlend.Step.PLAY);
        check("a picture after a blend starts at the head the blend showed", PictureBlend.startOffsetMs(6_000) == 6_000);
        check("a picture after a hard cut starts at its first millisecond", PictureBlend.startOffsetMs(0) == 0
                && PictureBlend.startOffsetMs(-5) == 0);
        check("control: the old rule started every picture at its first millisecond", PictureBlend.oldStartOffsetMs(6_000) == 0);

        // ── a film of three pictures, as the export lays it: red 10 s, blue 14 s, green 8 s, two 6 s blends ───────
        long[] lengths = {10_000, 14_000, 8_000};
        long[] blends = {6_000, 6_000};
        Timeline tl = film(true, lengths, blends);
        long fileMs = PreviewClock.editorMs(tl, 2, lengths[2]);   // the end of the last clip on the editor's clock
        check("the film is the three pictures less the two blends (20 s)", fileMs == 20_000);

        Walk now = play(tl, false, TICK);
        Walk old = play(tl, true, TICK);
        check("playing, both blends are drawn for their whole length (" + now.blendTicks + " ticks of " + TICK + " ms)",
                now.blendTicks == (blends[0] + blends[1]) / TICK);
        check("a blend's progress only rises, from its start to near its end (" + now.firstProgress + " to "
                + now.lastProgress + ")", now.progressRises && now.firstProgress == 0f && now.lastProgress > 0.98f);
        check("the playhead never steps back (" + now.worstStepBack + " ms)", now.worstStepBack <= 0);
        check("the film plays for the file's length (" + now.filmMs + " of " + fileMs + " ms)",
                Math.abs(now.filmMs - fileMs) <= 3 * TICK);
        check("control: the old timer drew no blend", old.blendTicks == 0);
        check("control: the old playhead stepped back by a blend's length at the hand-over (" + old.worstStepBack + " ms)",
                old.worstStepBack >= blends[0] - TICK);
        check("control: the old film ran both blends longer than the file (" + old.filmMs + " ms)",
                Math.abs(old.filmMs - (fileMs + blends[0] + blends[1])) <= 3 * TICK);

        // ── many films: lengths, blends and hard cuts mixed ────────────────────────────────────────────────────────
        java.util.Random r = new java.util.Random(5);
        int films = 0, back = 0, longOrShort = 0, undrawn = 0, oldBack = 0;
        for (int n = 0; n < 300; n++) {
            int count = 2 + r.nextInt(5);
            long[] ls = new long[count];
            long[] bs = new long[count - 1];
            long blendSum = 0;
            for (int i = 0; i < count; i++) ls[i] = 2_000 + 50L * r.nextInt(200);
            for (int i = 0; i < count - 1; i++) {
                // a blend no longer than half of either neighbour, so each clip's two blends cannot meet
                long most = Math.min(ls[i], ls[i + 1]) / 2;
                bs[i] = r.nextInt(4) == 0 ? 0 : 50L * (1 + r.nextInt((int) Math.max(1, most / 50 - 1)));
                blendSum += bs[i];
            }
            Timeline t = film(true, ls, bs);
            long end = PreviewClock.editorMs(t, count - 1, ls[count - 1]);
            Walk a = play(t, false, TICK);
            Walk b = play(t, true, TICK);
            films++;
            if (a.worstStepBack > 0) back++;
            if (Math.abs(a.filmMs - end) > (count + 1) * TICK) longOrShort++;
            if (Math.abs(a.blendTicks * TICK - blendSum) > (count + 1) * TICK) undrawn++;
            if (blendSum > 0 && b.worstStepBack > 0) oldBack++;
        }
        check(films + " films of pictures: the playhead never steps back (" + back + " did)", back == 0);
        check("each plays for the file's length (" + longOrShort + " did not)", longOrShort == 0);
        check("each blend is drawn for its length (" + undrawn + " were not)", undrawn == 0);
        check("control: with the old rule the playhead stepped back in the films that have a blend (" + oldBack + ")",
                oldBack > 200);

        // ── without the overlap (the older clock) a picture still starts at its first millisecond ─────────────────
        Timeline apart = film(false, lengths, blends);
        Walk apartNow = play(apart, false, TICK);
        check("clips that do not overlap: the blends are drawn too (" + apartNow.blendTicks + " ticks)",
                apartNow.blendTicks == (blends[0] + blends[1]) / TICK);
        check("clips that do not overlap: the playhead never steps back (" + apartNow.worstStepBack + " ms)",
                apartNow.worstStepBack <= 0);

        // ── the editor asks these rules ────────────────────────────────────────────────────────────────────────────
        String act = read("app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java");
        check("the picture timer's tick asks where the clip is",
                act.contains("com.fadcam.ui.faditor.player.PictureBlend.step(positionMs, clipDuration, pictureBlendStart,"));
        check("a shader blend out of a picture takes the picture's timer as its clock",
                act.contains("long clock = picture ? getImagePlaybackPositionMs() : playerManager.getCurrentPosition();"));
        check("the hand-over gives a picture the head the blend showed",
                act.contains("com.fadcam.ui.faditor.player.PictureBlend.startOffsetMs(")
                        && act.contains("startImagePlayback(startMediaMs);")
                        && !act.contains("if (next != null && !next.isImageClip()) {"));
        check("a pause inside a picture's blend rests the blend", act.contains("if (transitionPlaybackActive) restInsideBlend();"));
        check("a shader blend out of a picture that runs to its end stops the picture's timer",
                act.contains("if (pictureLeadsBlend(seam)) handOver(this::stopImagePlayback);"));
        // The stop itself does not record the place: the pause button records it first, and a second record counted the
        // time since play twice (emulator run 49667599595: paused at 10.6 s, the timer read 21.2 s).
        check("the picture timer's stop does not record its place a second time",
                !act.contains("if (imagePlaybackActive) imagePlaybackStartOffsetMs = getImagePlaybackPositionMs();"));

        System.out.println("PictureBlendTest: " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }
}
