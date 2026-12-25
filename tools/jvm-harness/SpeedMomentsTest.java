import com.fadcam.ui.faditor.pick.Together;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.EditBracket;
import com.fadcam.ui.faditor.model.RippleAnswer;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Map;

/**
 * A film clip's speed changes: every layer that starts over it still starts on the same moment of its footage (its length
 * is its own), what comes after goes with its clip, what comes before stays. Every speed from 0.25x to 10x, looped clips,
 * clips overlapping at a transition, the last clip and what lies past it, gap mode, things kept together with the clip.
 */
public class SpeedMomentsTest {
    static int pass = 0, fail = 0;
    static void check(boolean ok, String name) { if (ok) pass++; else { fail++; System.out.println("FAIL " + name); } }
    static void near(long got, long want, String name) { check(Math.abs(got - want) <= 1, name + "  (got " + got + ", want " + want + ")"); }

    static Clip clip(long durMs) {
        Clip c = new Clip(null, 600_000);
        c.setInPointMs(0);
        c.setOutPointMs(durMs);
        return c;
    }

    static TextOverlayItem text(long start, long end) {
        TextOverlayItem t = new TextOverlayItem("Hi", 0xFFFFFFFF, 0.5f, 0.5f, 0.1f, 0f);
        t.setTimeRange(start, end);
        return t;
    }

    static Timeline tl;
    static TextOverlayItem before, tied, loose, after, past;
    static AudioClip song, free;
    static Clip pip;
    static AdjustmentLayer glow;

    /** Three 10 s clips; the middle one is the one whose speed changes. Layers at 13 s to 18 s lie over it. */
    static void project(String mode) {
        tl = new Timeline();
        for (int i = 0; i < 3; i++) tl.addClip(clip(10_000));
        tl.setRippleMode(mode);
        tl.addTextOverlay(before = text(9_000, 12_000));
        tl.addTextOverlay(tied = text(13_000, 14_000));
        tl.addTextOverlay(loose = text(14_000, 15_000));
        tl.addTextOverlay(after = text(22_000, 24_000));
        tl.addTextOverlay(past = text(31_000, 32_000));
        for (TextOverlayItem o : new TextOverlayItem[]{before, tied, after}) tl.attachOverlayToHostUnderStart(o);
        song = new AudioClip(null, 30_000);
        song.setOffsetMs(15_000);
        tl.addAudioClip(song);
        free = new AudioClip(null, 30_000);
        free.setOffsetMs(16_000);
        free.setLayerId("other");
        free.setFreeOfFilm(true);
        tl.addAudioClip(free);
        pip = clip(2_000);
        pip.setLayerId("pip");
        pip.setOverlayStartMs(17_000);
        tl.addOverlayClip(pip);
        glow = new AdjustmentLayer();
        glow.setLayerId("fx");
        glow.setStartMs(18_000);
        glow.setDurationMs(1_000);
        tl.addAdjustmentLayer(glow);
    }

    static RippleAnswer.Outcome speed(int clip, float to) {
        Map<String, Long> b = tl.beginStructural();
        EditBracket.Timing was = EditBracket.Timing.capture(tl);
        tl.getClip(clip).setSpeedMultiplier(to);
        RippleAnswer.Outcome o = RippleAnswer.close(tl, b);
        EditBracket.Report r = EditBracket.check("speed", tl, was);
        check(r.ok(), "the edit's own check agrees at " + to + "x: " + r.line());
        return o;
    }

    public static void main(String[] args) {
        for (float s : new float[]{0.25f, 0.5f, 1.35f, 2f, 3.7f, 10f}) {
            project("ripple");
            speed(1, s);
            String at = " at " + s + "x";
            long mid = tl.getClipStartMs(1), next = tl.getClipStartMs(2);
            near(before.getStartMs(), 9_000, "a title over the clip before stays" + at);
            near(tied.getStartMs(), mid + (long) (3_000 / s), "a title over the clip is on its moment" + at);
            near(tied.getEndMs() - tied.getStartMs(), 1_000, "and as long as it was" + at);
            near(tied.getHostOffsetMs(), tied.getStartMs() - mid, "and its place in the clip is written down" + at);
            near(loose.getStartMs(), mid + (long) (4_000 / s), "a title that is not tied, too" + at);
            near(song.getOffsetMs(), mid + (long) (5_000 / s), "a sound" + at);
            near(free.getOffsetMs(), 16_000, "a sound with its stitch open keeps its own time" + at);
            near(pip.getOverlayStartMs(), mid + (long) (7_000 / s), "a picture-in-picture" + at);
            near(glow.getStartMs(), mid + (long) (8_000 / s), "an effect layer" + at);
            near(after.getStartMs(), next + 2_000, "a title over the next clip goes with it" + at);
            near(past.getStartMs(), next + 11_000, "a title past the film goes with the film's end" + at);
            speed(1, 1f);
            near(tied.getStartMs(), 13_000, "back at 1x, back where it was, from" + at);
            near(glow.getStartMs(), 18_000, "the effect layer too, from" + at);
        }
        // The last clip: no clip starts elsewhere, the layers over it and past it still move.
        project("ripple");
        speed(2, 2f);
        near(after.getStartMs(), 21_000, "a title over the last clip, sped up");
        near(past.getStartMs(), 26_000, "a title past the last clip keeps its distance from the end");
        // Gap mode leaves everything at its time.
        project("gap");
        RippleAnswer.Outcome o = speed(1, 2f);
        near(tied.getStartMs(), 13_000, "gap mode: the title stays at its time");
        near(glow.getStartMs(), 18_000, "gap mode: the effect layer too");
        check(o.layersThatDiffer() >= 6, "gap mode: moving them is what is offered (" + o.layersThatDiffer() + ")");
        // Leave them, in a ripple project.
        project("ripple");
        o = speed(1, 2f);
        RippleAnswer.restore(tl, o.other);
        near(tied.getStartMs(), 13_000, "Leave them puts the title back at its time");
        // A clip looped before and after its own footage: the loops keep their time, the footage's moments move.
        project("ripple");
        tl.getClip(1).setLoopMode(Clip.LOOP_MODE_NORMAL);
        tl.getClip(1).setLoopBeforeMs(4_000);
        tl.getClip(1).setLoopAfterMs(3_000);
        after.setTimeRange(29_000, 31_000);
        tl.attachOverlayToHostUnderStart(after);
        speed(1, 2f);
        near(tied.getStartMs(), 13_000, "over the loop before the footage: stays");
        near(song.getOffsetMs(), 14_500, "over the footage: on its moment");
        near(tl.getClipStartMs(2), 22_000, "the looped clip is 5 s shorter");
        // Kept together with the clip.
        project("ripple");
        Together.join(tl, new LinkedHashSet<>(Arrays.asList(tl.getClip(1).getId(), loose.getId())));
        tl.resyncLinkGroups();
        speed(1, 2f);
        tl.resyncLinkGroups();
        near(loose.getStartMs(), 12_000, "a title kept together with the clip is on its moment");
        near(tied.getStartMs(), 11_500, "and the others are not pulled along");
        System.out.println("SpeedMomentsTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
