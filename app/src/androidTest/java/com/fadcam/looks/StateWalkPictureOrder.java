package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;

import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.BlendModes;
import com.fadcam.ui.faditor.model.FaditorProject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * STATE walk, layer order: pictures only a shader can draw (keyed, bent, blended), under and over an Invert layer, on the blue film.
 * What each point must show is worked out from the colours: under the layer everything is inverted, over it only what lies beneath the
 * picture is. The paused preview and the finished film are both held to that, and to each other.
 */
final class StateWalkPictureOrder {
    static final long MS = 2000;
    private static final long[] AT = {500, 1500};
    /** A point of the film may be this far from the worked-out colour: the video's own colour rounding. */
    private static final int NEAR = 26;

    private record Point(String what, float x, float y, int colour) {}

    final FaditorProject project;
    private final List<Point> points = new ArrayList<>();

    StateWalkPictureOrder(String name) throws Exception {
        project = StateWalkMaskHand.film("order " + name, MS);
        AdjustmentLayer l = new AdjustmentLayer();
        l.setLayerId("effect");
        l.setStartMs(0);
        l.setDurationMs(MS);
        l.getFx().add("invert");
        project.getTimeline().addAdjustmentLayer(l);
        project.getTimeline().getOrCreateTrackFlags("effect").zIndex = 5;
    }

    void shows(String what, float x, float y, int colour) { points.add(new Point(what, x, y, colour)); }

    static int inverted(int c) { return Color.rgb(255 - Color.red(c), 255 - Color.green(c), 255 - Color.blue(c)); }

    /** {@code over} laid on {@code beneath} in this mode. */
    static int mixed(int beneath, int over, String mode) {
        float[] m = BlendModes.blend(parts(beneath), parts(over), BlendModes.modeCode(mode));
        int[] c = new int[3];
        for (int i = 0; i < 3; i++) c[i] = Math.round(255 * Math.max(0f, Math.min(1f, m[i])));
        return Color.rgb(c[0], c[1], c[2]);
    }

    private static float[] parts(int c) { return new float[] {Color.red(c) / 255f, Color.green(c) / 255f, Color.blue(c) / 255f}; }

    void walk(String name) throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-order-" + name)) {
            h.open(project);
            Bitmap[] seen = h.previews("1", AT);
            for (int i = 0; i < AT.length; i++) {
                int k = i;
                h.look.step("the-preview-" + AT[i], () -> held(h, "preview at " + AT[k], seen[k]));
            }
            h.look.step("the-film-is-the-preview", () -> h.filmIsThePreview(h.export(), "2", AT, seen));
            for (long at : AT) {
                h.look.step("the-film-" + at, () -> {
                    Bitmap film = BitmapFactory.decodeFile(new File(h.look.dir, "2-film-" + at + ".png").getPath());
                    if (film == null) throw new AssertionError("no picture of the film at " + at);
                    held(h, "film at " + at, film);
                });
            }
            h.end();
        }
    }

    private void held(StateWalkMaskHand h, String where, Bitmap b) {
        List<String> wrong = new ArrayList<>();
        for (Point p : points) {
            int x = Math.round(p.x * b.getWidth()), y = Math.round(p.y * b.getHeight()), n = 0;
            int[] sum = new int[3];
            for (int dy = -2; dy <= 2; dy++) for (int dx = -2; dx <= 2; dx++, n++) {
                int c = b.getPixel(x + dx, y + dy);
                sum[0] += Color.red(c); sum[1] += Color.green(c); sum[2] += Color.blue(c);
            }
            int is = Color.rgb(sum[0] / n, sum[1] / n, sum[2] / n);
            boolean ok = Math.abs(Color.red(is) - Color.red(p.colour)) <= NEAR && Math.abs(Color.green(is) - Color.green(p.colour)) <= NEAR
                    && Math.abs(Color.blue(is) - Color.blue(p.colour)) <= NEAR;
            String line = p.what + " is " + Integer.toHexString(is) + ", should be " + Integer.toHexString(p.colour);
            h.look.info(where + ": " + line);
            if (!ok) wrong.add(line);
        }
        if (!wrong.isEmpty()) throw new AssertionError(where + ": " + wrong);
    }
}
