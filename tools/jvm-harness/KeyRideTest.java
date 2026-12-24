import com.fadcam.ui.faditor.fx.FxStack;
import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.keyframe.KeyframeTrack;
import com.fadcam.ui.faditor.layers.TimedItem;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.CompositingSpec;
import com.fadcam.ui.faditor.model.RiderPositions;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.WaveformOverlayInstance;
import com.fadcam.ui.faditor.motion.MotionBlurItem;
import com.fadcam.ui.faditor.motion.MotionShutter;
import com.fadcam.ui.faditor.motion.ShutterKeys;
import com.fadcam.ui.faditor.move.MoveSubject;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;
import com.fadcam.ui.faditor.undo.EditActions;

import java.util.Map;

/**
 * A thing that moves on the timeline takes ALL its keyframes along, whatever clock they are kept on (its own move, an
 * effect's values, a mask's shape, the motion blur's shutter, a look's changes), however it is moved: by hand, by the
 * film in front of it changing length, or by its film clip changing place. A trim moves none. Undo is exact.
 */
public class KeyRideTest {
    static int fails = 0, passes = 0;
    static final long TOTAL = 60_000;

    static void check(boolean c, String n) {
        System.out.println((c ? "PASS  " : "FAIL  ") + n);
        if (c) passes++; else fails++;
    }

    static KeyframeSet set(String track, long at) {
        KeyframeSet k = new KeyframeSet();
        k.getOrCreate(track).put(at, 0f, Easing.EASE_IN_OUT);
        k.getOrCreate(track).put(at + 1_000, 1f, Easing.LINEAR);
        k.getOrCreate(track).put(at + 1_010, 0.5f, Easing.HOLD);     // two keys very close together
        return k;
    }

    static ShutterKeys shutter(long at) {
        return ShutterKeys.of(new long[]{at, at + 1_000}, new double[]{90, 270}, new double[]{0, 0}, new long[]{at + 500}, new double[]{40});
    }

    static CompositingSpec masks(long at) {
        CompositingSpec c = new CompositingSpec();
        c.maskKeys = set("feather", at);
        return c;
    }

    /** First key, last key and last value of each kind, counted from {@code from}. */
    static String keys(KeyframeSet pose, FxStack fx, CompositingSpec masks, MotionBlurItem blur, long from) {
        StringBuilder b = new StringBuilder();
        KeyframeSet[] all = {pose, fx == null ? null : fx.keys, masks == null ? null : masks.maskKeys};
        String[] names = {"move", "effect", "mask"};
        for (int i = 0; i < all.length; i++) {
            if (all[i] == null) continue;
            b.append(names[i]);
            for (KeyframeTrack t : all[i].tracks()) for (com.fadcam.ui.faditor.keyframe.Keyframe k : t.keyframes)
                b.append(' ').append(k.timeMs - from).append('=').append(k.value).append(k.easing);
            b.append("; ");
        }
        ShutterKeys s = blur.getRigidMotionShutterKeys();
        b.append("blur");
        for (long t : s.shutterTimes()) b.append(' ').append(t - from);
        for (long t : s.mixTimes()) b.append(' ').append(t - from);
        return b.toString();
    }

    static Clip pip(long at) {
        Clip c = new Clip((android.net.Uri) null, 20_000L);
        c.setOutPointMs(5_000);
        c.setLayerId("lane");
        c.setOverlayStartMs(at);
        c.setOverlayTransform(set(KeyframeSet.X, at + 500));
        c.getOrCreateFx().keys = set("a", at + 700);
        c.setCompositing(masks(at + 900));
        c.setRigidMotionShutterKeys(shutter(at + 1_100));
        return c;
    }

    static String of(Clip c) { return keys(c.getOverlayTransform(), c.getFx(), c.getCompositing(), c, c.getOverlayStartMs()); }

    static TextOverlayItem text(long at) {
        TextOverlayItem o = new TextOverlayItem("t", "Hello", 0xffffffff, 0.5f, 0.5f, 0.2f, 0f);
        o.setTimeRange(at, at + 5_000);
        o.getKeyframes().getOrCreate(KeyframeSet.X).put(1_000, 0.3f, Easing.LINEAR);
        o.getOrCreateFx().keys = set("a", at + 700);
        o.setCompositing(masks(at + 900));
        o.setRigidMotionShutterKeys(shutter(at + 1_100));
        return o;
    }

    static String of(TextOverlayItem o) { return keys(null, o.getFx(), o.getCompositing(), o, o.getStartMs()); }

    static SpriteOverlayItem sprite(long at) {
        SpriteOverlayItem s = new SpriteOverlayItem("s", "sheet");
        s.setTimeRange(at, at + 5_000);
        s.getOrCreateFx().keys = set("a", at + 700);
        s.setRigidMotionShutterKeys(shutter(at + 1_100));
        return s;
    }

    static String of(SpriteOverlayItem s) { return keys(null, s.getFx(), null, s, s.getStartMs()); }

    static AdjustmentLayer layer(long at) {
        AdjustmentLayer a = new AdjustmentLayer();
        a.setStartMs(at);
        a.setDurationMs(5_000);
        a.setTransform(set(KeyframeSet.OPACITY, at + 500));
        a.getFx().keys = set("a", at + 700);
        a.setCompositing(masks(at + 900));
        a.setRigidMotionShutterKeys(shutter(at + 1_100));
        return a;
    }

    static String of(AdjustmentLayer a) { return keys(a.getTransform(), a.getFx(), a.getCompositing(), a, a.getStartMs()); }

    static WaveformOverlayInstance visualizer(long at) {
        WaveformOverlayInstance w = new WaveformOverlayInstance("w", "bars");
        w.setTimeRange(at, at + 5_000);
        w.getKeyframes().getOrCreate(KeyframeSet.X).put(1_000, 0.3f, Easing.LINEAR);
        w.getVisKeys().keys().getOrCreate("vis_react").put(1_500, 0.3f, Easing.LINEAR);
        w.getVisKeys().lookKeys().put(2_000L, "halo-drop");
        return w;
    }

    static String of(WaveformOverlayInstance w) {
        return w.getKeyframes().get(KeyframeSet.X).keyframes.get(0).timeMs + " "
                + w.getVisKeys().keys().get("vis_react").keyframes.get(0).timeMs + " " + w.getVisKeys().lookKeys().firstKey();
    }

    interface Say { String keys(); }

    /** Moved, trimmed, and each undone. {@code trimmed}: the keys counted from the new start after a front trim by 1000. */
    static void byHand(String what, TimedItem it, Say keys, long at, java.util.function.LongFunction<String> trimmed) {
        MoveSubject m = MoveSubject.of(it);
        String was = keys.keys();
        MoveSubject.Step s = m.moveTo(at + 7_000, TOTAL);
        check(m.startMs() == at + 7_000 && keys.keys().equals(was), what + " moved: every key comes along\n        was " + was + "\n        is  " + keys.keys());
        s.undo();
        check(m.startMs() == at && keys.keys().equals(was), what + ": Undo of the move is exact");
        s.redo();
        check(m.startMs() == at + 7_000 && keys.keys().equals(was), what + ": and Redo");
        s.undo();
        s = m.moveTo(0, TOTAL);
        check(keys.keys().equals(was), what + " moved to the very start: every key comes along");
        s.undo();
        check(keys.keys().equals(was), what + ": Undo of that is exact");
        s = m.stretch(at + 1_000, m.endMs(TOTAL), TOTAL);
        check(m.startMs() == at + 1_000 && keys.keys().equals(trimmed.apply(1_000)), what + " with its front trimmed: no key moves");
        s.undo();
        check(m.startMs() == at && keys.keys().equals(was), what + ": Undo of the trim is exact");
    }

    static Clip film(long len) {
        Clip c = new Clip((android.net.Uri) null, 20_000L);
        c.setOutPointMs(len);
        return c;
    }

    static final long AT = 12_000;

    static void hand() {
        Clip c = pip(AT);
        byHand("a picture-in-picture", TimedItem.ofClip(c, AT), () -> of(c), AT,
                d -> of(pipTrimmed(d)));
        TextOverlayItem o = text(AT);
        byHand("a text", TimedItem.ofTextOverlay(o), () -> of(o), AT, d -> { TextOverlayItem x = text(AT); return keys(null, x.getFx(), x.getCompositing(), x, AT + d); });
        SpriteOverlayItem s = sprite(AT);
        byHand("a sprite", TimedItem.ofSprite(s), () -> of(s), AT, d -> { SpriteOverlayItem x = sprite(AT); return keys(null, x.getFx(), null, x, AT + d); });
        AdjustmentLayer a = layer(AT);
        byHand("an effect layer", TimedItem.ofAdjustment(a), () -> of(a), AT,
                d -> { AdjustmentLayer x = layer(AT); return keys(x.getTransform(), x.getFx(), x.getCompositing(), x, AT + d); });
        WaveformOverlayInstance w = visualizer(AT);
        byHand("a visualizer", TimedItem.ofWaveform(w), () -> of(w), AT, d -> (1_000 - d) + " " + (1_500 - d) + " " + (2_000 - d));
    }

    static Clip pipTrimmed(long d) {
        Clip c = pip(AT);
        c.setOverlayStartMs(AT + d);
        return c;
    }

    /** The film in front of them gets shorter: they all move with what they lay over. */
    static void ripple() {
        Timeline tl = new Timeline();
        tl.setRippleMode("ripple");
        Clip first = film(8_000);
        tl.addClip(first);
        tl.addClip(film(20_000));
        Clip c = pip(AT);
        TextOverlayItem o = text(AT);
        SpriteOverlayItem s = sprite(AT);
        AdjustmentLayer a = layer(AT);
        WaveformOverlayInstance w = visualizer(AT);
        tl.addOverlayClip(c);
        tl.addTextOverlay(o);
        tl.addSpriteOverlay(s);
        tl.addAdjustmentLayer(a);
        tl.addWaveformOverlay(w);
        String[] was = {of(c), of(o), of(s), of(a), of(w)};
        String[] names = {"a picture-in-picture", "a text", "a sprite", "an effect layer", "a visualizer"};
        RiderPositions places = RiderPositions.capture(tl);
        Map<String, Long> before = tl.beginStructural();
        first.setOutPointMs(5_000);
        tl.endStructural(before);
        check(c.getOverlayStartMs() == AT - 3_000 && o.getStartMs() == AT - 3_000 && a.getStartMs() == AT - 3_000
                && s.getStartMs() == AT - 3_000 && w.getStartMs() == AT - 3_000, "the clip in front made 3 s shorter: all five moved 3 s earlier");
        String[] is = {of(c), of(o), of(s), of(a), of(w)};
        for (int i = 0; i < was.length; i++) check(is[i].equals(was[i]), names[i] + " carried by the film: every key comes along");
        first.setOutPointMs(8_000);
        places.restore(tl);
        is = new String[]{of(c), of(o), of(s), of(a), of(w)};
        check(c.getOverlayStartMs() == AT && o.getStartMs() == AT, "Undo puts them back");
        for (int i = 0; i < was.length; i++) check(is[i].equals(was[i]), names[i] + ": Undo of that is exact");
    }

    static String film(Timeline tl, Clip c) {
        return keys(null, c.getFx(), c.getCompositing(), c, tl.getClipStartMs(tl.getClips().indexOf(c)));
    }

    /** A film clip's own effect keys stay on its footage when clips before it change, and through its own edits. */
    static void filmClip() {
        Timeline tl = new Timeline();
        Clip first = film(8_000), c = film(10_000), last = film(4_000);
        tl.addClip(first);
        tl.addClip(c);
        tl.addClip(last);
        c.getOrCreateFx().keys = set("a", 8_000 + 6_000);
        c.setCompositing(masks(8_000 + 6_500));
        c.setRigidMotionShutterKeys(shutter(8_000 + 7_000));
        tl.resyncAttachedVisualizers();
        String was = film(tl, c);
        EditActions.TrimAction t = new EditActions.TrimAction(tl, first, 0, 8_000, 0, 5_000);
        t.execute();
        check(tl.getClipStartMs(1) == 5_000 && film(tl, c).equals(was), "the clip before it trimmed: a film clip's effect, mask and blur keys stay on its footage\n        was " + was + "\n        is  " + film(tl, c));
        t.undo();
        check(film(tl, c).equals(was), "Undo of that is exact");

        Map<String, Long> b = tl.beginStructural();
        tl.moveClip(1, 0);
        tl.endStructural(b);
        check(tl.getClipStartMs(0) == 0 && film(tl, c).equals(was), "dragged to the front of the film: they come along");
        b = tl.beginStructural();
        tl.moveClip(0, 1);
        tl.endStructural(b);
        check(film(tl, c).equals(was), "and back");

        // its own front trimmed by 2 s: the keys are 2 s nearer to its start
        t = new EditActions.TrimAction(tl, c, 0, 10_000, 2_000, 10_000);
        t.execute();
        check(c.getFx().keys.tracks().iterator().next().keyframes.get(0).timeMs == 8_000 + 4_000, "its own front trimmed: its effect stays on the footage");
        t.undo();
        check(film(tl, c).equals(was), "Undo of that is exact");

        EditActions.SpeedAction sp = new EditActions.SpeedAction(tl, c, 1f, 2f);
        sp.execute();
        check(c.getFx().keys.tracks().iterator().next().keyframes.get(0).timeMs == 8_000 + 3_000, "twice the speed: its effect stays on the footage");
        sp.undo();
        check(film(tl, c).equals(was), "Undo of that is exact");

        tl.splitAt(1, 5_000);
        Clip r = tl.getClip(2);
        check(r.getFx().keys.tracks().iterator().next().keyframes.get(0).timeMs == 8_000 + 6_000, "cut in two: the right half's effect plays at the same moment as before");
        t = new EditActions.TrimAction(tl, first, 0, 8_000, 0, 6_000);
        t.execute();
        check(r.getFx().keys.tracks().iterator().next().keyframes.get(0).timeMs == 6_000 + 6_000, "and stays with it when the film before is trimmed");
    }

    /** Off the film onto a lane, moved there, and back. */
    static void laneAndBack() {
        Timeline tl = new Timeline();
        Clip first = film(8_000), c = film(10_000);
        tl.addClip(first);
        tl.addClip(c);
        tl.addClip(film(9_000));
        c.getOrCreateFx().keys = set("a", 8_000 + 3_000);
        c.setRigidMotionShutterKeys(shutter(8_000 + 7_000));
        tl.resyncAttachedVisualizers();
        String was = film(tl, c);
        Map<String, Long> b = tl.beginStructural();
        tl.demoteToLayer(1, "lane");
        tl.endStructural(b);
        MoveSubject.of(TimedItem.ofClip(c, c.getOverlayStartMs())).moveTo(2_000, TOTAL);
        check(of(c).equals(was), "a film clip put on a lane and moved there keeps its effect on its footage");
        b = tl.beginStructural();
        tl.promoteToMaster(c, 2);
        tl.endStructural(b);
        check(tl.getClips().indexOf(c) == 2 && film(tl, c).equals(was), "and when it goes back into the film somewhere else");
    }

    static void copies() {
        TextOverlayItem o = text(AT);
        String was = of(o);
        TextOverlayItem c = o.copyWithNewId("copy");
        c.setTimeRange(30_000, 35_000);
        check(of(c).equals(was) && of(o).equals(was), "a copy put elsewhere has the same keys in the same places, the original keeps its own");
        TextOverlayItem.TransformSnapshot before = o.snapshotTransform();
        o.setTimeRange(20_000, 25_000);
        TextOverlayItem.TransformSnapshot after = o.snapshotTransform();
        o.restoreTransform(before);
        check(o.getStartMs() == AT && of(o).equals(was), "Undo by the menu's snapshot takes them back");
        o.restoreTransform(after);
        check(o.getStartMs() == 20_000 && of(o).equals(was), "and Redo forward");
    }

    static void presetKeys() {
        TextOverlayItem o = TextOverlayItem.createImage("file:///a.png", 0.5f, 0.5f, 0.4f);
        o.setTimeRange(0, 10_000);
        KeyframeTrack x = o.getKeyframes().getOrCreate(KeyframeSet.X);
        x.put(0, 0.2f, Easing.LINEAR);
        x.put(9_000, 0.8f, Easing.LINEAR);
        for (com.fadcam.ui.faditor.keyframe.Keyframe k : x.keyframes) k.presetOwned = true;
        o.moveKeyframeLocalTime(9_000, 5_000);
        KeyframeTrack now = o.getKeyframes().get(KeyframeSet.X);
        check(now != null && now.keyframes.size() == 2 && now.keyframes.get(1).timeMs == 5_000 && !o.hasPresetOwnedKeys(),
                "moving one key of a ready-made picture move keeps the move, and makes it the person's own");
        o.getKeyframes().getOrCreate(KeyframeSet.SCALE_X).put(0, 2f, Easing.LINEAR);
        o.clearKeyframes();
        check(o.getKeyframes().isEmpty(), "Clear all keyframes leaves none behind");
    }

    /** The export draws a title once and keeps it while its stamp stays: every kind of key must change the stamp. */
    static void titles() {
        TextOverlayItem o = new TextOverlayItem("t", "Hello", 0xffffffff, 0.5f, 0.5f, 0.2f, 0f);
        o.setTimeRange(1_000, 9_000);
        check(o.momentStamp(2_000).equals(o.momentStamp(3_000)), "a title that stands still is drawn once in the export");
        for (String track : new String[]{KeyframeSet.X, KeyframeSet.SCALE_X, KeyframeSet.SCALE_Y, KeyframeSet.OPACITY,
                TextOverlayItem.TRACK_STROKE_WIDTH, TextOverlayItem.TRACK_GLOW_RADIUS, TextOverlayItem.TRACK_SHADOW_RADIUS,
                TextOverlayItem.TRACK_SHADOW_ANGLE, TextOverlayItem.TRACK_SHADOW_DISTANCE}) {
            TextOverlayItem k = o.copyWithNewId("k");
            k.getKeyframes().getOrCreate(track).put(0, 0f, Easing.LINEAR);
            k.getKeyframes().getOrCreate(track).put(8_000, 1f, Easing.LINEAR);
            check(!k.momentStamp(2_000).equals(k.momentStamp(3_000)), "only " + track + " keyed: the export redraws the title as it changes");
        }
    }

    public static void main(String[] args) {
        titles();
        hand();
        ripple();
        filmClip();
        laneAndBack();
        copies();
        presetKeys();
        System.out.println(passes + " passed, " + fails + " failed");
        if (fails > 0) System.exit(1);
    }
}
