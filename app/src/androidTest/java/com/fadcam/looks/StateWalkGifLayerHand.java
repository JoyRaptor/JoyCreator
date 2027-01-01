package com.fadcam.looks;

import android.graphics.Bitmap;

import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Timeline;

import java.io.File;
import java.util.Map;
import java.util.TreeMap;

/** The hand of the walks with a GIF on a layer of a project from before GIFs became sprites ({@link StateWalkGifLayerTest}, {@link StateWalkGifLayerLeftTest}). */
abstract class StateWalkGifLayerHand extends StateWalkGifOpenedHand {
    /** The colours of {@link StateWalkGifLiftTest#gif}. */
    static final int[] SEEN = {0xFFE02020, 0xFF20C040, 0xFFE0C020};
    static final long FROM = 600, TO = 3000;
    static final long[] WHEN = {FROM + 200, FROM + 600, FROM + 1000, FROM + 1400};

    Timeline timeline() { return h.project().getTimeline(); }

    String told() { return timeline().getOverlayClips().size() + " film layers, " + timeline().getSpriteOverlays().size() + " sprites, " + h.steps() + " steps"; }

    void is(String when, int films, int sprites, int steps) {
        h.look.info(when + ": " + told());
        if (timeline().getOverlayClips().size() != films || timeline().getSpriteOverlays().size() != sprites || h.steps() != steps) throw new AssertionError(when + ": " + told());
    }

    /** As the app of 31 December saved a GIF on a layer: in the middle, six tenths as large as the film. */
    static Clip onALayer(File gif) {
        Clip c = asBefore(gif);
        c.setOutPointMs(TO - FROM);
        c.setLayerId("gif");
        c.setOverlayStartMs(FROM);
        KeyframeSet place = new KeyframeSet();
        place.getOrCreate(KeyframeSet.X).put(0, 0.5f, Easing.LINEAR);
        place.getOrCreate(KeyframeSet.Y).put(0, 0.5f, Easing.LINEAR);
        place.getOrCreate(KeyframeSet.SCALE).put(0, 0.6f, Easing.LINEAR);
        c.setOverlayTransform(place);
        return c;
    }

    void opened(String group, Clip clip, Walk before, Walk walk) throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand(group)) {
            h = hand;
            f = new StateWalkFilmHand(h);
            FaditorProject p = StateWalkShapeHand.films(group, "B4000");
            p.getTimeline().addOverlayClip(clip);
            p.getTimeline().getOrCreateTrackFlags("gif").zIndex = 3;
            before.go(p);
            h.open(p);
            Look.sleep(15000);
            walk.go(p);
            h.end();
        }
    }

    /** The sheets in the project, and when each was made. */
    Map<String, Long> sheets() {
        Map<String, Long> all = new TreeMap<>();
        File[] in = new File(dir(), "assets").listFiles((d, n) -> n.startsWith("sheet-"));
        if (in != null) for (File one : in) all.put(one.getName(), one.lastModified());
        return all;
    }

    static int apart(int a, int b) {
        return Math.abs((a >> 16 & 255) - (b >> 16 & 255)) + Math.abs((a >> 8 & 255) - (b >> 8 & 255)) + Math.abs((a & 255) - (b & 255));
    }

    static int at(Bitmap b, double x, double y) { return b.getPixel((int) (x * b.getWidth()), (int) (y * b.getHeight())); }

    /** The pictures follow each other; the film shows outside the GIF and, where the GIF is see-through, beside its square too. */
    void due(String when, Bitmap[] seen, int[] colours, boolean through) throws Exception {
        StringBuilder wrong = new StringBuilder();
        Bitmap bare = h.preview(FROM / 2, when + "-before-it");
        for (int i = 0; i < WHEN.length; i++) {
            int mid = at(seen[i], 0.5, 0.5), want = colours[i % 3], beside = at(seen[i], 0.3, 0.5), film = at(bare, 0.3, 0.5), out = at(seen[i], 0.1, 0.5), filmOut = at(bare, 0.1, 0.5);
            h.look.info(when + " at " + WHEN[i] + " ms: in the middle #" + Integer.toHexString(mid) + ", due #" + Integer.toHexString(want) + "; beside it #"
                    + Integer.toHexString(beside) + ", the film #" + Integer.toHexString(film) + "; outside #" + Integer.toHexString(out) + ", the film #" + Integer.toHexString(filmOut));
            if (apart(mid, want) >= 90) wrong.append("at ").append(WHEN[i]).append(" ms the wrong picture; ");
            if (apart(beside, through ? film : want) >= 90) wrong.append("at ").append(WHEN[i]).append(through ? " ms the film is hidden beside the square; " : " ms the GIF is not as wide as it was; ");
            if (apart(out, filmOut) >= 90) wrong.append("at ").append(WHEN[i]).append(" ms the GIF is larger than it was; ");
        }
        if (wrong.length() > 0) throw new AssertionError(when + ": " + wrong);
    }
}
