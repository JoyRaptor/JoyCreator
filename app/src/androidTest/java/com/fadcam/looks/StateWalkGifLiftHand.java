package com.fadcam.looks;

import android.net.Uri;
import android.view.View;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;

import java.io.File;
import java.util.List;
import java.util.function.Consumer;

/** The hand of the walks with a GIF lifted to a layer ({@link StateWalkGifLiftKeepsTest}, {@link StateWalkGifLiftOrderTest}). */
abstract class StateWalkGifLiftHand {
    StateWalkMaskHand h;
    StateWalkFilmHand f;
    File assets;

    interface Walk { void go() throws Exception; }

    Timeline timeline() { return h.project().getTimeline(); }

    /** The film's clips without the black that the app lays at the end by itself, under a layer that lasts longer than the film. */
    static int clips(Timeline t) { return com.fadcam.ui.faditor.model.SpineTail.realClipCount(t); }

    String told() {
        Timeline t = timeline();
        return clips(t) + " clips, " + t.getOverlayClips().size() + " film layers, " + t.getSpriteOverlays().size() + " sprites";
    }

    void is(int clips, int films, int sprites) {
        h.look.info(told());
        Timeline t = timeline();
        if (clips(t) != clips || t.getOverlayClips().size() != films || t.getSpriteOverlays().size() != sprites) throw new AssertionError(told());
    }

    int sheets() {
        File[] all = assets.listFiles((d, n) -> n.startsWith("sheet-"));
        return all == null ? 0 : all.length;
    }

    void putIn(File gif, int clips) {
        h.playhead(0);
        Look.sleep(800);
        Look.call(h.a, "onImageAssetPicked", Uri.fromFile(gif));
        for (int i = 0; i < 240 && timeline().getClipCount() < clips; i++) Look.sleep(500);
        if (timeline().getClipCount() != clips) throw new AssertionError("the GIF is not on the track: " + told());
        Look.sleep(3000);
    }

    void arrow() {
        f.tapClip(0, 1500);
        h.press(h.a.findViewById(R.id.tool_move));
        Look.sleep(1000);
        h.look.tap(h.a.findViewById(R.id.move_layer_up));
    }

    void drawerAway() {
        boolean[] up = {false};
        Look.main(() -> { View v = h.a.findViewById(R.id.move_layer_up); up[0] = v != null && v.isShown(); });
        if (up[0]) Look.back();
        Look.sleep(1500);
    }

    /** A project of one film with the GIF put in before it. */
    void with(String group, int w, int high, int pictures, int ms, Walk walk) throws Exception {
        File gif = StateWalkGifLiftTest.gif(group, w, high, pictures, ms);
        try (StateWalkMaskHand hand = new StateWalkMaskHand(group)) {
            h = hand;
            f = new StateWalkFilmHand(h);
            h.open(StateWalkShapeHand.films(group, "B4000"));
            putIn(gif, 2);
            assets = new File(new com.fadcam.ui.faditor.project.ProjectStorage(Look.app()).projectDir(h.project().getId()), "assets");   // where the GIF's film lies, and its sheet will
            if (!assets.equals(new File(timeline().getClip(0).getSourceUri().getPath()).getParentFile())) throw new AssertionError("the GIF's film lies in " + timeline().getClip(0).getSourceUri());
            walk.go();
            h.end();
        } finally { gif.delete(); }
    }

    /** It stays a film on its layer, with the note, in one step, and no sheet is left. */
    void staysAFilm(String group, int w, int high, int pictures, int note, Consumer<Clip> change) throws Exception {
        with(group, w, high, pictures, 100, () -> h.look.step("stays-a-film", () -> {
            Clip clip = timeline().getClip(0);
            Look.main(() -> change.accept(clip));
            int steps = h.steps();
            arrow();
            h.look.want(h.a.getString(note), 40000);
            h.look.shot("told");
            is(1, 1, 0);
            if (timeline().getOverlayClips().get(0) != clip) throw new AssertionError("another clip lies on the layer");
            if (h.steps() != steps + 1) throw new AssertionError((h.steps() - steps) + " steps");
            if (sheets() != 0) throw new AssertionError(sheets() + " sheets are left");
        }));
    }

    /** The rows from the top, and the place each has. */
    String rows() {
        StringBuilder all = new StringBuilder();
        for (com.fadcam.ui.faditor.layers.Track r : timeline().getVisualBand()) all.append(r.getId()).append(' ').append(r.getZIndex()).append("; ");
        return all.toString();
    }

    int white(long ms, String name) throws Exception {
        android.graphics.Bitmap b = h.preview(ms, name);
        int n = 0;
        for (int y = 0; y < b.getHeight(); y++) for (int x = 0; x < b.getWidth(); x++) {
            int p = b.getPixel(x, y);
            if ((p >> 16 & 255) > 200 && (p >> 8 & 255) > 200 && (p & 255) > 200) n++;
        }
        h.look.info(name + " at " + ms + " ms: " + n + " white points of the title; rows " + rows());
        return n;
    }

    int row(SpriteOverlayItem s) {
        List<com.fadcam.ui.faditor.layers.Track> band = timeline().getVisualBand();
        for (int i = 0; i < band.size(); i++) for (com.fadcam.ui.faditor.layers.TimedItem it : band.get(i).getItems()) if (s.getId().equals(it.getId())) return i;
        return -1;
    }
}
