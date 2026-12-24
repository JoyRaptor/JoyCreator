import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.LayerSplit;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;
import com.fadcam.ui.faditor.transform.mesh.MeshPoseTrack;
import com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec;

/**
 * A text, a picture and a sprite cut in two in the middle of a move play exactly what the whole did, and Undo gives the
 * whole back exactly. Asked of the values the preview and the export both read, at every moment of the project.
 */
public class LayerSplitTest {
    static int fails = 0, passes = 0;

    static void check(boolean c, String n) {
        System.out.println((c ? "PASS  " : "FAIL  ") + n);
        if (c) passes++; else fails++;
    }

    static final long A = 2_000, B = 12_000, TOTAL = 20_000;

    static MeshWarpSpec bend() {
        MeshWarpSpec m = MeshWarpSpec.lattice(1);
        m.setTrack(new MeshPoseTrack(m.arity()));
        float[] a = new float[m.arity()], b = new float[m.arity()];
        for (int i = 0; i < b.length; i++) b[i] = 0.3f;
        m.track().put(1_000, a, "EASE_IN_OUT");
        m.track().put(8_000, b, "LINEAR");
        return m;
    }

    static void keys(KeyframeSet k) {
        k.getOrCreate(KeyframeSet.X).put(1_000, 0.1f, Easing.EASE_IN_OUT);
        k.getOrCreate(KeyframeSet.X).put(9_000, 0.9f, Easing.LINEAR);
        k.getOrCreate(KeyframeSet.Y).put(0, 0.2f, Easing.LINEAR);
        k.getOrCreate(KeyframeSet.Y).put(4_000, 0.4f, Easing.HOLD);
        k.getOrCreate(KeyframeSet.Y).put(7_000, 0.8f, Easing.LINEAR);
        k.getOrCreate(KeyframeSet.ROTATION).put(3_000, 0f, Easing.EASE_IN);
        k.getOrCreate(KeyframeSet.ROTATION).put(6_000, 90f, Easing.EASE_OUT);
        k.getOrCreate(KeyframeSet.ROTATION).put(6_030, -90f, Easing.LINEAR);       // two keys very close together
        k.getOrCreate(KeyframeSet.OPACITY).put(8_000, 0.5f, Easing.LINEAR);        // one key, after the cut
        k.getOrCreate(KeyframeSet.OPACITY).put(9_500, 1f, Easing.LINEAR);
    }

    static TextOverlayItem text() {
        TextOverlayItem o = new TextOverlayItem("t", "Hello", 0xffffffff, 0.5f, 0.5f, 0.2f, 0f);
        o.setTimeRange(A, B);
        o.setLayerId("lane");
        keys(o.getKeyframes());
        o.setMesh(bend());
        o.setTextAnimZonePct(0.1f, 0.2f);          // a one second entrance, a two second exit
        return o;
    }

    static float[] at(TextOverlayItem o, long t) {
        float[] m = new float[o.getMesh().arity()];
        o.getMesh().track().valueAt(Math.max(0, t - o.getStartMs()), m);
        return new float[]{o.ownCenterX(t), o.ownCenterY(t), o.ownRotation(t) / 90f, o.ownOpacity(t), m[0]};
    }

    static float[] at(SpriteOverlayItem o, long t) {
        long l = Math.max(0, t - o.getStartMs());
        float[] m = new float[o.getMesh().arity()];
        o.getMesh().track().valueAt(l, m);
        KeyframeSet k = o.getKeyframes();
        return new float[]{k.valueAt(KeyframeSet.X, l, 0), k.valueAt(KeyframeSet.Y, l, 0),
                k.valueAt(KeyframeSet.ROTATION, l, 0) / 90f, k.valueAt(KeyframeSet.OPACITY, l, 1), m[0]};
    }

    static final String[] NAMES = {"across", "up and down", "turning", "opacity", "the bend"};

    static void same(String what, Object was, Object is, long from, long to) {
        float[] worst = new float[NAMES.length];
        for (long t = from; t <= to; t += 7) {
            float[] x = was instanceof TextOverlayItem ? at((TextOverlayItem) was, t) : at((SpriteOverlayItem) was, t);
            float[] y = is instanceof TextOverlayItem ? at((TextOverlayItem) is, t) : at((SpriteOverlayItem) is, t);
            for (int i = 0; i < x.length; i++) worst[i] = Math.max(worst[i], Math.abs(x[i] - y[i]));
        }
        for (int i = 0; i < worst.length; i++) check(worst[i] < 0.001f, what + ": " + NAMES[i] + " (off by " + worst[i] + ")");
    }

    static boolean near(double a, double b) { return Math.abs(a - b) < 1.5; }

    static void text(long cut) {
        TextOverlayItem o = text(), was = o.copyWithNewId("was");
        TextOverlayItem.TransformSnapshot before = o.snapshotTransform();
        LayerSplit.TextState whole = LayerSplit.whole(o);
        TextOverlayItem r = LayerSplit.cut(o, cut, TOTAL, "right");
        same("text cut at " + cut + ", left", was, o, A, cut);
        same("text cut at " + cut + ", right", was, r, cut, B);
        check(o.getEndMs() == cut && r.getStartMs() == cut && r.getEndMs() == B && "lane".equals(r.getLayerId()), "the halves meet, on one lane");
        check(near(o.getTextAnimInPct() * o.motionSpanMs(TOTAL), Math.min(1_000, (cut - A) / 2)) && o.getTextAnimOutPct() == 0f, "the entrance stays on the left, a second long (half of a short piece at most)");
        check(near(r.getTextAnimOutPct() * r.motionSpanMs(TOTAL), Math.min(2_000, (B - cut) / 2)) && r.getTextAnimInPct() == 0f, "the exit goes to the right, two seconds long (half of a short piece at most)");
        whole.restore();
        check(o.snapshotTransform().matches(before) && Math.abs(o.getTextAnimInPct() - 0.1f) < 1e-6 && Math.abs(o.getTextAnimOutPct() - 0.2f) < 1e-6
                && !o.hasMotionRange(), "Undo gives the whole text back");
        // pulling the right half's front back out shows the earlier part of the move again
        r.setTrimmedTimeRange(A, B, TOTAL);
        same("the right half pulled out to the old start", was, r, A, B);
    }

    static void motionRange() {
        TextOverlayItem o = text();
        o.setMotionRange(3_000, 9_000);
        LayerSplit.TextState whole = LayerSplit.whole(o);
        LayerSplit.cut(o, 6_000, TOTAL, "r");
        whole.restore();
        check(o.getMotionStartMs() == 3_000 && o.getMotionEndMs() == 9_000, "Undo gives a motion range back whole");
        TextOverlayItem r = LayerSplit.cut(o, 10_000, TOTAL, "r");
        check(o.getMotionEndMs() == 9_000 && o.getTextAnimOutPct() > 0f, "an animation that ends before the cut stays on the left as it was");
        check(r.hasMotionRange() && r.getMotionEndMs() <= 10_001, "and text that had left does not come back on the right");
        o = text();
        o.setTimeRange(A, Long.MAX_VALUE);
        r = LayerSplit.cut(o, 6_000, TOTAL, "r");
        check(o.getEndMs() == 6_000 && r.getEndMs() == Long.MAX_VALUE, "one that runs to the end still does");
        check(Math.round(r.getTextAnimOutPct() * r.motionSpanMs(TOTAL)) == 3_600, "its exit keeps its length");
        check(LayerSplit.cut(o, 6_000, TOTAL, "x") == null && LayerSplit.cut(o, A, TOTAL, "x") == null, "a cut on an edge is refused");
    }

    static void picture() {
        TextOverlayItem o = TextOverlayItem.createImage("file:///a.png", 0.5f, 0.5f, 0.4f);
        o.setTimeRange(A, B);
        o.setMesh(bend());
        KeyframeSet k = o.getKeyframes();
        k.getOrCreate(KeyframeSet.X).put(0, 0.2f, Easing.LINEAR);
        k.getOrCreate(KeyframeSet.X).put(10_000, 0.8f, Easing.LINEAR);
        k.get(KeyframeSet.X).keyframes.get(0).presetOwned = true;
        k.get(KeyframeSet.X).keyframes.get(1).presetOwned = true;
        o.setImageFadeInMs(500, TOTAL);
        o.setImageFadeOutMs(700, TOTAL);
        TextOverlayItem was = o.copyWithNewId("was");
        TextOverlayItem.TransformSnapshot before = o.snapshotTransform();
        LayerSplit.TextState whole = LayerSplit.whole(o);
        TextOverlayItem r = LayerSplit.cut(o, 6_000, TOTAL, "r");
        same("a picture with a ready-made pan, left", was, o, A, 6_000);
        same("a picture with a ready-made pan, right", was, r, 6_000, B);
        check(o.getImageFadeInMs() == 500 && o.getImageFadeOutMs() == 0 && r.getImageFadeInMs() == 0 && r.getImageFadeOutMs() == 700,
                "it fades in on the left and out on the right, not at the cut");
        r.setTrimmedTimeRange(7_000, B, TOTAL);
        same("the right half trimmed afterwards does not replay the pan", was, r, 7_000, B);
        whole.restore();
        check(o.snapshotTransform().matches(before) && o.hasPresetOwnedKeys(), "Undo gives the picture and its ready-made pan back");
    }

    static void sprite() {
        SpriteOverlayItem s = new SpriteOverlayItem("s", "sheet");
        s.setTimeRange(A, B);
        s.setMesh(bend());
        keys(s.getKeyframes());
        s.setFadeInMs(300);
        s.setFadeOutMs(400);
        SpriteOverlayItem was = s.copyWithNewId("was");
        SpriteOverlayItem.TransformSnapshot before = s.snapshotTransform();
        LayerSplit.SpriteState whole = LayerSplit.whole(s);
        SpriteOverlayItem r = LayerSplit.cut(s, 7_015, TOTAL, "r");
        same("sprite, left", was, s, A, 7_015);
        same("sprite, right", was, r, 7_015, B);
        check(s.getFadeInMs() == 300 && s.getFadeOutMs() == 0 && r.getFadeInMs() == 0 && r.getFadeOutMs() == 400, "a sprite does not fade at the cut");
        r.setTrimmedTimeRange(8_000, B);
        same("the right half's front trimmed", was, r, 8_000, B);
        whole.restore();
        check(s.snapshotTransform().matches(before) && s.getEndMs() == B, "Undo gives the sprite back");
    }

    public static void main(String[] args) {
        text(7_000);
        text(8_015);      // between two keys 30 ms apart
        text(3_500);
        motionRange();
        picture();
        sprite();
        System.out.println(passes + " passed, " + fails + " failed");
        if (fails > 0) System.exit(1);
    }
}
