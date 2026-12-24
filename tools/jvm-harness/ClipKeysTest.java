import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.SpineTransform;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.transform.mesh.MeshPoseTrack;
import com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec;
import com.fadcam.ui.faditor.undo.EditActions;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/**
 * A film clip's keyframes stay on the footage they were put on: through a split, a trim of its front, a change of speed,
 * and the Undo of each. Everything here is asked of the values the preview and the export both read (opacity, volume,
 * pan, the picture's move, its bend, the caption look), at the same moment of the FOOTAGE before and after.
 */
public class ClipKeysTest {
    static int fails = 0, passes = 0;

    static void check(boolean c, String n) {
        System.out.println((c ? "PASS  " : "FAIL  ") + n);
        if (c) passes++; else fails++;
    }

    static final long LEN = 10_000;

    static Clip clip(float speed) {
        Clip c = new Clip((android.net.Uri) null, 20_000L);
        c.setOutPointMs(12_000);
        c.setInPointMs(2_000);
        c.setSpeedMultiplier(speed);
        long len = c.getTrimmedDurationMs();
        c.addOrUpdateOpacityKeyframe(len / 5, 1f);
        c.addOrUpdateOpacityKeyframe(len * 4 / 5, 0f);
        c.addOrUpdateVolumeKeyframe(len / 10, 0.2f);
        c.addOrUpdateVolumeKeyframe(len * 7 / 10, 1f);
        TreeMap<Long, Float> pan = new TreeMap<>();
        pan.put(len / 4, -1f);
        pan.put(len * 3 / 4, 1f);
        c.setPanKeys(pan);
        KeyframeSet k = c.getOrCreateSpineTransform();
        k.getOrCreate(SpineTransform.X).put(len / 5, 0.1f, Easing.EASE_IN_OUT);
        k.getOrCreate(SpineTransform.X).put(len * 4 / 5, 0.9f, Easing.LINEAR);
        k.getOrCreate(SpineTransform.SCALE).put(len / 2, 1f, Easing.HOLD);
        k.getOrCreate(SpineTransform.SCALE).put(len * 9 / 10, 2f, Easing.LINEAR);
        MeshWarpSpec m = MeshWarpSpec.lattice(1);
        float[] a = new float[m.arity()], b = new float[m.arity()];
        for (int i = 0; i < b.length; i++) b[i] = 0.3f;
        m.setTrack(new MeshPoseTrack(m.arity()));
        m.track().put(len * 3 / 10, a, "EASE_IN_OUT");
        m.track().put(len * 6 / 10, b, "LINEAR");
        c.setMesh(m);
        List<Clip.CaptionStyleKeyframe> st = new ArrayList<>();
        st.add(new Clip.CaptionStyleKeyframe(0, "one"));
        st.add(new Clip.CaptionStyleKeyframe(3_000, "two"));
        st.add(new Clip.CaptionStyleKeyframe(8_000, "three"));
        c.setCaptionStyleKeyframes(st);
        return c;
    }

    /** Everything drawn or heard at this moment of the footage. */
    static float[] at(Clip c, long sourceMs) {
        long t = Math.round((sourceMs - c.getInPointMs()) / (double) c.getSpeedMultiplier());
        float[] spine = new float[SpineTransform.POSE];
        c.spinePoseAt(t, spine);
        float[] bend = new float[c.getMesh().arity()];
        c.getMesh().track().valueAt(Math.max(0, t), bend);
        String s = c.captionStyleAtClipMs(sourceMs - c.getInPointMs());
        return new float[]{c.opacityAtClipMs(t), c.volumeAt(t), pan(c, t), spine[SpineTransform.CX], spine[SpineTransform.SC],
                bend[0], s.equals("one") ? 1 : s.equals("two") ? 2 : s.equals("three") ? 3 : 0};
    }

    static final String[] NAMES = {"opacity", "volume", "pan", "the move", "the size", "the bend", "the caption look"};

    static float pan(Clip c, long t) {
        java.util.SortedMap<Long, Float> k = c.getPanKeys();
        Long a = null, b = null;
        for (Long x : k.keySet()) { if (x <= t) a = x; else { b = x; break; } }
        if (a == null) return k.get(b);
        if (b == null) return k.get(a);
        return k.get(a) + (k.get(b) - k.get(a)) * (t - a) / (float) (b - a);
    }

    /** The two agree over this stretch of footage; says which of the kinds do not. */
    static void same(String what, Clip was, Clip is, long fromSource, long toSource) {
        float[] worst = new float[NAMES.length];
        for (long s = fromSource; s <= toSource; s += 97) {
            float[] x = at(was, s), y = at(is, s);
            for (int i = 0; i < x.length; i++) worst[i] = Math.max(worst[i], Math.abs(x[i] - y[i]));
        }
        for (int i = 0; i < worst.length; i++) check(worst[i] < 0.006f, what + ": " + NAMES[i] + " (off by " + worst[i] + ")");
    }

    static String keys(Clip c) {
        StringBuilder b = new StringBuilder();
        for (Clip.OpacityKeyframe k : c.getOpacityKeyframes()) b.append(k.timeMs).append('=').append(k.opacity).append(' ');
        b.append("| ");
        for (com.fadcam.ui.faditor.model.VolumeKeyframe k : c.getVolumeKeyframes()) b.append(k.timeMs).append('=').append(k.volume).append(' ');
        b.append("| ").append(c.getPanKeys()).append(" | ");
        for (com.fadcam.ui.faditor.keyframe.KeyframeTrack t : c.getSpineTransform().tracks())
            for (com.fadcam.ui.faditor.keyframe.Keyframe k : t.keyframes) b.append(t.property).append(k.timeMs).append('=').append(k.value).append(k.easing).append(' ');
        for (MeshPoseTrack.Pose p : c.getMesh().track().poses()) b.append(p.timeMs).append(p.easing).append(' ');
        for (Clip.CaptionStyleKeyframe k : c.getCaptionStyleKeyframes()) b.append(k.timeMs).append(k.styleId).append(' ');
        return b.append(c.getMasterFadeInMs()).append('/').append(c.getMasterFadeOutMs()).toString();
    }

    static void split(float speed) {
        Timeline tl = new Timeline();
        Clip c = clip(speed);
        c.setMasterFadeInMs(400);
        c.setMasterFadeOutMs(600);
        tl.addClip(c);
        String before = keys(c);
        java.util.List<com.fadcam.ui.faditor.model.Transition> tr = tl.snapshotTransitions();
        check(tl.splitAt(0, 7_000) == 0, "it splits at " + speed + "x");
        Clip a = tl.getClip(0), b = tl.getClip(1);
        same("split at " + speed + "x, left half", c, a, 2_000, a.getOutPointMs() - 20);
        same("split at " + speed + "x, right half", c, b, b.getInPointMs() + 20, 11_900);
        check(a.getMasterFadeInMs() == 400 && a.getMasterFadeOutMs() == 0, "the left half keeps the fade in and does not fade out at the cut");
        check(b.getMasterFadeInMs() == 0 && b.getMasterFadeOutMs() == 600, "the right half keeps the fade out and does not fade in at the cut");
        EditActions.SplitClipAction act = new EditActions.SplitClipAction(tl, 0, c, a, b, tr);
        act.undo();
        check(tl.getClipCount() == 1 && keys(tl.getClip(0)).equals(before), "Undo of the split gives every key back exactly");
        act.execute();
        same("redo, right half", c, tl.getClip(1), tl.getClip(1).getInPointMs() + 20, 11_900);
    }

    static void speed(float from, float to) {
        Timeline tl = new Timeline();
        Clip c = clip(from), was = new Clip(c);
        tl.addClip(c);
        String before = keys(c);
        EditActions.SpeedAction act = new EditActions.SpeedAction(tl, c, from, to);
        act.execute();
        same("speed " + from + "x to " + to + "x", was, c, 2_000, 11_900);
        act.undo();
        check(keys(c).equals(before), "Undo of the speed gives every key back exactly");
        act.execute();
        same("redo of the speed", was, c, 2_000, 11_900);
    }

    static void trim(float speed) {
        Timeline tl = new Timeline();
        Clip c = clip(speed), was = new Clip(c);
        tl.addClip(c);
        String before = keys(c);
        EditActions.TrimAction in = new EditActions.TrimAction(tl, c, 2_000, 12_000, 6_000, 12_000);
        in.execute();
        same("front trimmed later at " + speed + "x", was, c, 6_000, 11_900);
        in.undo();
        check(keys(c).equals(before), "Undo of the front trim gives every key back exactly");
        EditActions.TrimAction out = new EditActions.TrimAction(tl, c, 2_000, 12_000, 500, 12_000);
        out.execute();
        same("front pulled earlier at " + speed + "x", was, c, 2_000, 11_900);
        out.undo();
        EditActions.TrimAction end = new EditActions.TrimAction(tl, c, 2_000, 12_000, 2_000, 9_000);
        end.execute();
        check(keys(c).equals(before), "trimming the END moves no key");
    }

    static void heal(float speed) {
        Timeline tl = new Timeline();
        Clip c = clip(speed);
        c.setMasterFadeInMs(400);
        c.setMasterFadeOutMs(600);
        tl.addClip(c);
        tl.splitAt(0, 7_000);
        Clip a = tl.getClip(0), b = tl.getClip(1);
        a.setOutPointMs(b.getOutPointMs());
        com.fadcam.ui.faditor.model.ClipKeys.join(a, b);
        same("split and healed at " + speed + "x", c, a, 2_000, 11_900);
        check(a.getOpacityKeyframes().size() == c.getOpacityKeyframes().size()
                && a.getVolumeKeyframes().size() == c.getVolumeKeyframes().size(), "healing leaves no key behind at the seam");
        check(a.getMasterFadeInMs() == 400 && a.getMasterFadeOutMs() == 600, "healed, it fades in and out as before");
        // a key added on the right half before healing is still there after it
        tl = new Timeline();
        Clip d = clip(speed);
        tl.addClip(d);
        tl.splitAt(0, 7_000);
        a = tl.getClip(0);
        b = tl.getClip(1);
        long t = b.getTrimmedDurationMs() / 2;
        b.addOrUpdateOpacityKeyframe(t, 0.95f);
        Clip edited = new Clip(b);
        a.setOutPointMs(b.getOutPointMs());
        com.fadcam.ui.faditor.model.ClipKeys.join(a, b);
        same("a change made to the right half is kept by healing", edited, a, 7_020, 11_900);
    }

    static void sound() {
        com.fadcam.ui.faditor.model.AudioClip a = new com.fadcam.ui.faditor.model.AudioClip((android.net.Uri) null, 20_000L);
        a.setOutPointMs(12_000);
        a.setInPointMs(2_000);
        a.addOrUpdateVolumeKeyframe(0, 0f);
        a.addOrUpdateVolumeKeyframe(1_000, 1f);
        a.addOrUpdateVolumeKeyframe(4_000, 0.2f);
        a.addOrUpdateVolumeKeyframe(9_000, 1f);
        a.addOrUpdateVolumeKeyframe(10_000, 0f);
        TreeMap<Long, Float> pan = new TreeMap<>();
        pan.put(3_000L, -1f);
        a.setPanKeys(pan);
        EditActions.AudioSpeedAction act = new EditActions.AudioSpeedAction(a, 1f, 3f);
        act.execute();
        check(a.getVolumeKeyframes().get(2).timeMs == 1_333, "a sound's dip stays on its word when the sound is made faster");
        check(a.getPanKeys().firstKey() == 1_000L, "so does its pan");
        check(a.getVolumeKeyframes().get(4).timeMs == a.getTrimmedDurationMs(), "its fade-out still ends on its end");
        act.undo();
        check(a.getVolumeKeyframes().get(2).timeMs == 4_000 && a.getPanKeys().firstKey() == 3_000L, "Undo gives them back exactly");
    }

    static void pip() {
        Clip c = clip(2f);
        c.setLayerId("lane");
        c.setOverlayStartMs(5_000);
        Clip was = new Clip(c);
        com.fadcam.ui.faditor.model.ItemOpsBind.PipState st = com.fadcam.ui.faditor.model.ItemOpsBind.state(c);
        Clip r = com.fadcam.ui.faditor.model.ItemOpsBind.cut(c, 5_000 + 2_400, "right");
        float[] x = new float[c.getMesh().arity()], y = new float[c.getMesh().arity()];
        was.getMesh().track().valueAt(2_600, x);
        r.getMesh().track().valueAt(200, y);
        check(Math.abs(x[0] - y[0]) < 0.004f && x[0] > 0.01f, "a bend on a picture-in-picture carries on across its cut");
        com.fadcam.ui.faditor.model.ItemOpsBind.restore(c, st);
        com.fadcam.ui.faditor.model.ItemOpsBind.trim(c, st, com.fadcam.ui.faditor.model.ItemOps.trimLeftTo(
                com.fadcam.ui.faditor.model.ItemOpsBind.of(c), 6_000, 0, 500));
        c.getMesh().track().valueAt(1_600, y);
        check(Math.abs(x[0] - y[0]) < 0.004f, "and stays on its footage when the front is trimmed");
        com.fadcam.ui.faditor.model.ItemOpsBind.restore(c, st);
        check(keys(c).equals(keys(was)), "Undo of both gives every key back exactly");
    }

    public static void main(String[] args) {
        heal(1f);
        heal(2f);
        sound();
        pip();
        split(1f);
        split(2f);
        split(0.7f);
        speed(1f, 2f);
        speed(2f, 0.5f);
        trim(1f);
        trim(2f);
        System.out.println(passes + " passed, " + fails + " failed");
        if (fails > 0) System.exit(1);
    }
}
