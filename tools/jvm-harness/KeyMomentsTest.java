import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.layers.KeyMoments;
import com.fadcam.ui.faditor.layers.TimedItem;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.TextOverlayItem;

import java.util.Arrays;
import java.util.List;

/** ACC-1h: a thing's keyframes as moments in the project's time, whatever they are kept in. */
public class KeyMomentsTest {
    static int bad;

    static void eq(String what, Object want, Object got) {
        boolean ok = String.valueOf(want).equals(String.valueOf(got));
        if (!ok) bad++;
        System.out.println((ok ? "PASS  " : "FAIL  ") + what + (ok ? "" : "  want " + want + " got " + got));
    }

    static String times(List<KeyMoments.Moment> m) {
        StringBuilder b = new StringBuilder();
        for (KeyMoments.Moment x : m) b.append(x.timeMs()).append(x.what()).append(' ');
        return b.toString().trim();
    }

    public static void main(String[] a) throws Exception {
        TextOverlayItem t = new TextOverlayItem("HI", 0xFFFFFFFF, .5f, .5f, .1f, 0f);
        t.setTimeRange(1000, 5000);
        KeyframeSet s = t.getKeyframes();
        s.getOrCreate(KeyframeSet.X).put(0, .1f, Easing.LINEAR);
        s.getOrCreate(KeyframeSet.X).put(2000, .9f, Easing.HOLD);
        s.getOrCreate(KeyframeSet.OPACITY).put(2040, .5f, Easing.LINEAR);
        s.getOrCreate(KeyframeSet.OPACITY).put(3000, 1f, Easing.LINEAR);
        TimedItem it = TimedItem.ofTextOverlay(t);
        List<KeyMoments.Moment> m = KeyMoments.of(it, 1000, 5000);
        eq("keys that stand together are one", "1000[x] 3000[x, opacity] 4000[opacity]", times(m));
        eq("a step later", 500L, m.get(1).moveBy(500));
        eq("moves both", "1000[x] 3500[x, opacity] 4000[opacity]", times(KeyMoments.of(it, 1000, 5000)));
        eq("its curve goes with it", Easing.HOLD, s.get(KeyframeSet.X).keyframes.get(1).easing);
        eq("the first cannot leave the thing's start", 0L, KeyMoments.of(it, 1000, 5000).get(0).moveBy(-100));
        eq("nor the last its end", 1000L, KeyMoments.of(it, 1000, 5000).get(2).moveBy(9000));
        eq("no key passes the next of its kind", 1459L, KeyMoments.of(it, 1000, 5000).get(1).moveBy(9000));
        for (KeyMoments.Moment x : KeyMoments.of(it, 1000, 5000)) if (x.what().contains("x")) x.remove();
        eq("a kind with no keys left is gone", false, s.hasProperty(KeyframeSet.X));

        Clip c = new Clip((android.net.Uri) null, 60_000);
        c.setInPointMs(0);
        c.setOutPointMs(4000);
        c.setVolumeKeyframes(Arrays.asList(new Clip.VolumeKeyframe(0, 1f), new Clip.VolumeKeyframe(1500, 0.5f)));
        c.setOpacityKeyframes(Arrays.asList(new Clip.OpacityKeyframe(1500, .3f), new Clip.OpacityKeyframe(2500, 1f)));
        c.getOrCreateSpineTransform().getOrCreate(KeyframeSet.SCALE).put(3000, 2f, Easing.LINEAR);
        TimedItem film = TimedItem.ofClip(c, 10_000);
        m = KeyMoments.of(film, 10_000, 14_000);
        eq("a film clip's, in the project's time", "10000[volume] 11500[volume, opacity] 12500[opacity] 13000[scale]", times(m));
        eq("as heard", 0.5f, m.get(1).volume());
        eq("no volume here", -1f, m.get(2).volume());
        eq("louder", true, m.get(1).volumeBy(0.1f));
        eq("by that much", 60, Math.round(m.get(1).volume() * 100));
        eq("silence is the least", true, m.get(1).volumeBy(-5f) && m.get(1).volume() == 0f && !m.get(1).volumeBy(-1f));
        m.get(1).remove();
        eq("removed from both", "10000[volume] 12500[opacity] 13000[scale]", times(KeyMoments.of(film, 10_000, 14_000)));
        eq("none is none", 0, KeyMoments.of(TimedItem.ofClip(new Clip((android.net.Uri) null, 1000), 0), 0, 1000).size());

        System.out.println(bad == 0 ? "ALL PASS" : bad + " FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }
}
