package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.motion.MotionBlurModes;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * STU-7c: the authored half of the 20-shot blind A/B corpus (tools/motionref/BLIND_REVIEW.md).
 *
 * <p>Each shot is one Studio project with moving pictures over the still-striped test film. The
 * Studio crop is the real export frame ({@code ExportManager.renderFrame}) with each picture's own
 * Motion Blur card (Natural: 180 degrees, centred). The reference is the converged exposure of the
 * same project with motion blur off: 17 sharp export frames across the shutter, averaged in linear
 * light. The export snaps a frame time to its frame grid, so the samples do not move the render
 * time: each renders the same frame with the pictures' keyframes shifted by -8..+8 ms (16 ms of
 * the 33.3 ms frame), which is the animation at those times. The film's block holds still, so the
 * background is the same in every sample (12-11 Note 9 entry 230: shifting the render time gave
 * two snapped frames, a doubled picture and a ghosted film block).</p>
 *
 * <p>Writes files/motion-emu/blind-corpus/&lt;shot&gt;-studio.png and -reference.png, plus
 * shots.csv and tags.txt for the corpus audit. No pass mark beyond "every shot rendered and
 * moved": a person judges the pairs blind.</p>
 */
@RunWith(AndroidJUnit4.class)
public final class MotionBlindCorpusTest {

    /** Inside film frame 30 (1000..1033 ms): every shutter sample decodes the same film frame. */
    private static final long MS = 1017;
    private static final int HALF = 8;

    /** Adds the shot's pictures; every keyframe time is {@code base + o} ms (o shifts the animation). */
    private interface Build { void add(FaditorProject p, Pics pics, int o); }

    private record Shot(String id, String tags, Build build) {}

    private record Pics(String checker, String spokes, String dot, String ringBlack, String ringWhite,
                        String pairSheet, String flipSheet, String fence, String scene, String white,
                        String darkScene, String darkBlock) {}

    @Test public void authoredShots() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "motion-emu-corpus-still-film.mp4");
        MotionFootageTransitionTest.film(film, 640, 360, 60, true);
        File dir = MotionEmu.dir("blind-corpus");
        Pics pics = pictures(app);

        Shot[] shots = {
                new Shot("still", "still", (p, x, o) -> {
                    TextOverlayItem a = pic(x.checker(), 0.5f, 0.5f, 0.3f);
                    a.addKeyframeAt(100 + o);
                    a.addKeyframeAt(1800 + o);
                    p.getTimeline().addTextOverlay(a);
                }),
                new Shot("slide-slow", "translation", (p, x, o) -> slide(p, x.checker(), 0.35f, 0.65f, 0.5f, o)),
                new Shot("slide-fast", "translation", (p, x, o) -> slide(p, x.checker(), 0.1f, 0.9f, 0.5f, o)),
                new Shot("zoom", "zoom", (p, x, o) -> {
                    TextOverlayItem a = pic(x.checker(), 0.5f, 0.5f, 0.1f);
                    a.addKeyframeAt(100 + o);
                    a.setSizeFraction(0.7f);
                    a.addKeyframeAt(1800 + o);
                    p.getTimeline().addTextOverlay(a);
                }),
                new Shot("spoked-wheel", "spoked-wheel", (p, x, o) -> {
                    TextOverlayItem a = pic(x.spokes(), 0.5f, 0.5f, 0.45f);
                    a.addKeyframeAt(100 + o);
                    a.setRotationDeg(720f);
                    a.addKeyframeAt(1800 + o);
                    p.getTimeline().addTextOverlay(a);
                }),
                new Shot("crossing", "crossing translation", (p, x, o) -> {
                    slide(p, x.checker(), 0.15f, 0.85f, 0.45f, o);
                    slide(p, x.spokes(), 0.85f, 0.15f, 0.55f, o);
                }),
                new Shot("curved-arm", "bezier-arm", (p, x, o) -> {
                    TextOverlayItem a = pic(x.checker(), 0.2f, 0.8f, 0.2f);
                    a.setRotationDeg(-40f);
                    a.addKeyframeAt(100 + o);
                    a.setCenter(0.5f, 0.2f);
                    a.setRotationDeg(0f);
                    a.addKeyframeAt(950 + o);
                    a.setCenter(0.8f, 0.8f);
                    a.setRotationDeg(40f);
                    a.addKeyframeAt(1800 + o);
                    p.getTimeline().addTextOverlay(a);
                }),
                new Shot("highlight", "highlight-streak", (p, x, o) -> slide(p, x.dot(), 0.1f, 0.9f, 0.3f, o)),
                new Shot("edge-black", "transparent-black", (p, x, o) -> slide(p, x.ringBlack(), 0.15f, 0.85f, 0.5f, o)),
                new Shot("edge-white", "transparent-white", (p, x, o) -> slide(p, x.ringWhite(), 0.15f, 0.85f, 0.5f, o)),
                new Shot("slide-diagonal", "translation", (p, x, o) -> {
                    TextOverlayItem a = pic(x.checker(), 0.15f, 0.2f, 0.22f);
                    a.addKeyframeAt(100 + o);
                    a.setCenter(0.85f, 0.8f);
                    a.addKeyframeAt(1800 + o);
                    p.getTimeline().addTextOverlay(a);
                }),
                new Shot("slide-vertical", "translation", (p, x, o) -> {
                    TextOverlayItem a = pic(x.spokes(), 0.5f, 0.1f, 0.25f);
                    a.addKeyframeAt(100 + o);
                    a.setCenter(0.5f, 0.9f);
                    a.addKeyframeAt(1800 + o);
                    p.getTimeline().addTextOverlay(a);
                }),
                new Shot("zoom-out", "zoom", (p, x, o) -> {
                    TextOverlayItem a = pic(x.spokes(), 0.5f, 0.5f, 0.8f);
                    a.addKeyframeAt(100 + o);
                    a.setSizeFraction(0.15f);
                    a.addKeyframeAt(1800 + o);
                    p.getTimeline().addTextOverlay(a);
                }),
                // A hold key jumps the picture 3 ms after the rendered frame, inside the shutter: the
                // exposure holds both places; a blur must not smear a streak between them. The export
                // renders on its 30 fps grid and MS (1017) comes out as the frame at 1033.3 ms: a jump
                // at 1012..1028 never showed (Note 9 entry 280) and one at 995..1003 always had
                // (entry 290), both 0.00% on both sides.
                // Two drawings swap every 33 ms while the sprite slides; one swap lands 3 ms after the
                // rendered frame (1033.3 ms), inside the shutter. The exposure holds both drawings;
                // a blur must not morph one into the other.
                new Shot("alternate-drawing", "alternate-drawing translation", (p, x, o) -> {
                    com.fadcam.ui.faditor.sprite.SpriteOverlayItem a = sprite(p, x.pairSheet(), 2, 0.2f, 0.5f);
                    for (int j = -28; j <= 23; j++) {
                        a.getFrameTrack().put(com.fadcam.ui.faditor.sprite.FrameTrack.Key.ofCell(1036 + 33L * j + o,
                                (j & 1) == 0 ? 1 : 0));
                    }
                    a.addKeyframeAt(100 + o);
                    a.setCenter(0.8f, 0.5f);
                    a.addKeyframeAt(1800 + o);
                }),
                // An 8 fps flipbook that does not move: drawings change every 125 ms (at 1000 and
                // 1125), so the frame at 1033.3 ms sits inside a hold. Holds stay sharp.
                new Shot("flipbook-hold", "flipbook-hold", (p, x, o) -> {
                    com.fadcam.ui.faditor.sprite.SpriteOverlayItem a = sprite(p, x.flipSheet(), 4, 0.5f, 0.5f);
                    for (int j = 0; j < 15; j++) {
                        a.getFrameTrack().put(com.fadcam.ui.faditor.sprite.FrameTrack.Key.ofCell(125L * j + o, j % 4));
                    }
                }),
                // A fence of bars (a repeating pattern) pans fast over the film: 0.04 of the frame
                // width in 33 ms (about 25 px). Repeating detail is where a motion estimate aliases.
                new Shot("fence-pan", "fence-pan translation", (p, x, o) -> {
                    TextOverlayItem a = pic(x.fence(), -0.5f, 0.5f, 2.2f);
                    a.addKeyframeAt(100 + o);
                    a.setCenter(1.5f, 0.5f);
                    a.addKeyframeAt(1800 + o);
                    p.getTimeline().addTextOverlay(a);
                }),
                // The background grows (a zoom) while the subject keeps its size and place: the
                // look of a dolly zoom. Only the background should smear, radially.
                new Shot("dolly-zoom", "dolly-zoom zoom", (p, x, o) -> {
                    TextOverlayItem bg = pic(x.scene(), 0.5f, 0.5f, 1.0f);
                    bg.addKeyframeAt(100 + o);
                    bg.setSizeFraction(2.4f);
                    bg.addKeyframeAt(1800 + o);
                    p.getTimeline().addTextOverlay(bg);
                    TextOverlayItem subject = pic(x.spokes(), 0.5f, 0.55f, 0.3f);
                    subject.addKeyframeAt(100 + o);
                    subject.addKeyframeAt(1800 + o);
                    p.getTimeline().addTextOverlay(subject);
                }),
                // A white flash pops on 3 ms after the rendered frame (1033.3 ms) and off 33 ms later,
                // over a sliding picture: the exposure is part lit; nothing should streak.
                new Shot("flash", "flash translation", (p, x, o) -> {
                    slide(p, x.checker(), 0.1f, 0.9f, 0.5f, o);
                    TextOverlayItem f = pic(x.white(), 0.5f, 0.5f, 1.0f);
                    com.fadcam.ui.faditor.keyframe.KeyframeTrack op =
                            f.getKeyframes().getOrCreate(com.fadcam.ui.faditor.keyframe.KeyframeSet.OPACITY);
                    op.put(100 + o, 0f, com.fadcam.ui.faditor.keyframe.Easing.HOLD);
                    op.put(1036 + o, 0.85f, com.fadcam.ui.faditor.keyframe.Easing.HOLD);
                    op.put(1069 + o, 0f, com.fadcam.ui.faditor.keyframe.Easing.HOLD);
                    p.getTimeline().addTextOverlay(f);
                }),
                // A dim, grainy picture slides over a dark, grainy full-frame picture: low light.
                new Shot("low-light", "low-light translation", (p, x, o) -> {
                    p.getTimeline().addTextOverlay(pic(x.darkScene(), 0.5f, 0.5f, 1.0f));
                    slide(p, x.darkBlock(), 0.1f, 0.9f, 0.5f, o);
                }),
                new Shot("step-key", "step-key", (p, x, o) -> {
                    TextOverlayItem a = pic(x.checker(), 0.3f, 0.5f, 0.22f);
                    a.addKeyframeAt(100 + o);
                    a.setCenter(0.7f, 0.5f);
                    a.addKeyframeAt(1036 + o);
                    a.getKeyframes().getOrCreate(com.fadcam.ui.faditor.keyframe.KeyframeSet.X)
                            .put(100 + o, 0.3f, com.fadcam.ui.faditor.keyframe.Easing.HOLD);
                    p.getTimeline().addTextOverlay(a);
                }),
        };

        StringBuilder csv = new StringBuilder("shot_id,studio,reference\n");
        StringBuilder tags = new StringBuilder();
        List<String> flat = new ArrayList<>();
        for (Shot s : shots) {
            Bitmap studio = MotionFootageTransitionTest.render(app, project(film, pics, s, true, 0), MS);
            Bitmap sharp = null;
            double[] sum = null;
            for (int k = -HALF; k <= HALF; k++) {
                // the animation at MS + k: its keyframes k ms earlier, rendered at MS
                Bitmap b = MotionFootageTransitionTest.render(app, project(film, pics, s, false, -k), MS);
                if (k == 0) sharp = b;
                sum = accumulate(sum, b);
            }
            Bitmap reference = average(sum, 2 * HALF + 1, studio.getWidth(), studio.getHeight());
            MotionEmu.save(studio, new File(dir, s.id() + "-studio.png"));
            MotionEmu.save(reference, new File(dir, s.id() + "-reference.png"));
            csv.append(s.id()).append(',').append(s.id()).append("-studio.png,").append(s.id()).append("-reference.png\n");
            tags.append(s.id()).append(' ').append(s.tags()).append('\n');
            double blurred = MotionFootageTransitionTest.differs(studio, sharp);
            double refMoved = MotionFootageTransitionTest.differs(reference, sharp);
            double off = MotionFootageTransitionTest.differs(studio, reference);
            String line = String.format(Locale.ROOT, "blind-corpus %s at %d ms: studio vs sharp %.2f%%, reference vs sharp "
                    + "%.2f%%, studio vs reference %.2f%%", s.id(), MS, blurred * 100, refMoved * 100, off * 100);
            MotionEmu.log(line);
            flat.add(line);
            if (!"still".equals(s.id()) && !"flipbook-hold".equals(s.id())) {
                // a share of the whole frame: the highlight is a small dot (0.10% on the Note 9, entry 250)
                assertTrue("the reference shows the motion: " + line, refMoved > 0.0005);
            }
        }
        write(new File(dir, "shots.csv"), csv.toString());
        write(new File(dir, "tags.txt"), tags.toString());
        write(new File(dir, "measured.txt"), String.join("\n", flat) + "\n");
    }

    private static FaditorProject project(File film, Pics pics, Shot s, boolean blur, int o) {
        FaditorProject p = new FaditorProject("motion-emu-corpus-" + s.id() + (blur ? "" : "-sharp"));
        Clip c = new Clip(Uri.fromFile(film), 2000);
        c.setOutPointMs(1900);
        c.setAudioMuted(true);
        p.getTimeline().addClip(c);
        s.build().add(p, pics, o);
        for (TextOverlayItem item : p.getTimeline().getTextOverlays()) {
            item.setLayerId("text");
            item.setTimeRange(0, 1900);
            if (blur) MotionBlurModes.LIVE.applyTo(item);
        }
        for (com.fadcam.ui.faditor.sprite.SpriteOverlayItem item : p.getTimeline().getSpriteOverlays()) {
            item.setLayerId("text");
            item.setTimeRange(0, 1900);
            if (blur) {
                item.setRigidMotionBlurEnabled(true);
                item.setRigidMotionShutter(com.fadcam.ui.faditor.motion.MotionShutter.Controls.NATURAL);
            }
        }
        p.getTimeline().getOrCreateTrackFlags("text").zIndex = 1;
        p.setMotionBlurEnabled(blur);
        return p;
    }

    private static TextOverlayItem pic(String uri, float x, float y, float size) {
        TextOverlayItem a = TextOverlayItem.createImage(uri, x, y, size);
        a.setCenter(x, y);
        return a;
    }

    /** A sprite of a {@code cells}-wide sheet at (x, y), its sheet added to the project. */
    private static com.fadcam.ui.faditor.sprite.SpriteOverlayItem sprite(FaditorProject p, String sheetUri, int cells,
                                                                        float x, float y) {
        com.fadcam.ui.faditor.sprite.SpriteSheet sheet = new com.fadcam.ui.faditor.sprite.SpriteSheet(
                "motion-emu-sheet-" + cells, "motion-emu-sheet-" + cells, sheetUri);
        sheet.setGrid(cells, 1);
        p.getSpriteSheets().add(sheet);
        com.fadcam.ui.faditor.sprite.SpriteOverlayItem a =
                com.fadcam.ui.faditor.sprite.SpriteOverlayItem.create(sheet.getId());
        a.setSizeFraction(0.25f);
        a.setCenter(x, y);
        p.getTimeline().addSpriteOverlay(a);
        return a;
    }

    private static void slide(FaditorProject p, String uri, float x0, float x1, float y, int o) {
        TextOverlayItem a = pic(uri, x0, y, 0.22f);
        a.addKeyframeAt(100 + o);
        a.setCenter(x1, y);
        a.addKeyframeAt(1800 + o);
        p.getTimeline().addTextOverlay(a);
    }

    // ---- linear-light average ----

    private static double toLinear(int c) {
        double v = c / 255.0;
        return v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    }

    private static int toSrgb(double v) {
        double s = v <= 0.0031308 ? v * 12.92 : 1.055 * Math.pow(v, 1 / 2.4) - 0.055;
        return Math.max(0, Math.min(255, (int) Math.round(s * 255)));
    }

    static double[] accumulate(double[] sum, Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        if (sum == null) sum = new double[w * h * 3];
        for (int i = 0; i < px.length; i++) {
            sum[i * 3] += toLinear((px[i] >> 16) & 255);
            sum[i * 3 + 1] += toLinear((px[i] >> 8) & 255);
            sum[i * 3 + 2] += toLinear(px[i] & 255);
        }
        return sum;
    }

    static Bitmap average(double[] sum, int n, int w, int h) {
        int[] px = new int[w * h];
        for (int i = 0; i < px.length; i++) {
            px[i] = Color.rgb(toSrgb(sum[i * 3] / n), toSrgb(sum[i * 3 + 1] / n), toSrgb(sum[i * 3 + 2] / n));
        }
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        out.setPixels(px, 0, w, 0, 0, w, h);
        return out;
    }

    // ---- pictures ----

    private static Pics pictures(Context app) throws Exception {
        return new Pics(save(app, "corpus-checker", checker()), save(app, "corpus-spokes", spokes()),
                save(app, "corpus-dot", dot()), save(app, "corpus-ring-black", ring(Color.BLACK)),
                save(app, "corpus-ring-white", ring(Color.WHITE)), save(app, "corpus-pair-sheet", pairSheet()),
                save(app, "corpus-flip-sheet", flipSheet()), save(app, "corpus-fence", fence()),
                save(app, "corpus-scene", scene(1f, 11)), save(app, "corpus-white", white()),
                save(app, "corpus-dark-scene", scene(0.18f, 12)), save(app, "corpus-dark-block", darkBlock()));
    }

    private static String save(Context app, String name, Bitmap b) throws Exception {
        File f = new File(app.getCacheDir(), "motion-emu-" + name + ".png");
        try (FileOutputStream out = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        return Uri.fromFile(f).toString();
    }

    /** Two 128 px drawings side by side: a raised arm and a lowered one (thick strokes, clear). */
    private static Bitmap pairSheet() {
        Bitmap b = Bitmap.createBitmap(256, 128, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint body = new Paint(Paint.ANTI_ALIAS_FLAG);
        body.setColor(Color.rgb(250, 200, 60));
        body.setStrokeWidth(14);
        body.setStrokeCap(Paint.Cap.ROUND);
        for (int cell = 0; cell < 2; cell++) {
            float ox = cell * 128;
            c.drawCircle(ox + 64, 30, 18, body);
            c.drawLine(ox + 64, 48, ox + 64, 96, body);
            c.drawLine(ox + 64, 96, ox + 44, 124, body);
            c.drawLine(ox + 64, 96, ox + 84, 124, body);
            if (cell == 0) c.drawLine(ox + 64, 60, ox + 112, 14, body);   // arm up
            else c.drawLine(ox + 64, 60, ox + 112, 100, body);          // arm down
            c.drawLine(ox + 64, 60, ox + 20, 80, body);
        }
        return b;
    }

    /** Four 128 px drawings of a ball at four heights (a hand-drawn bounce on fours). */
    private static Bitmap flipSheet() {
        Bitmap b = Bitmap.createBitmap(512, 128, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint ball = new Paint(Paint.ANTI_ALIAS_FLAG);
        ball.setColor(Color.rgb(240, 80, 120));
        Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        edge.setColor(Color.WHITE);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(6);
        int[] heights = {100, 64, 24, 64};
        for (int cell = 0; cell < 4; cell++) {
            c.drawCircle(cell * 128 + 64, heights[cell], 20, ball);
            c.drawCircle(cell * 128 + 64, heights[cell], 20, edge);
        }
        return b;
    }

    /** Wooden-fence bars: 12 px boards every 32 px, gaps transparent, 1280 x 360. */
    private static Bitmap fence() {
        Bitmap b = Bitmap.createBitmap(1280, 360, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint board = new Paint();
        for (int x = 0; x < 1280; x += 32) {
            board.setColor(Color.rgb(200, 150, 90));
            c.drawRect(x, 0, x + 12, 360, board);
            board.setColor(Color.rgb(120, 80, 40));
            c.drawRect(x + 10, 0, x + 12, 360, board);
        }
        return b;
    }

    /** A 640 x 360 scene of random soft-edged blobs (no repeat), at {@code bright} of full level. */
    private static Bitmap scene(float bright, long seed) {
        Bitmap b = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        java.util.Random r = new java.util.Random(seed);
        c.drawColor(Color.rgb(Math.round(70 * bright), Math.round(80 * bright), Math.round(95 * bright)));
        Paint blob = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < 90; i++) {
            blob.setColor(Color.rgb(Math.round((60 + r.nextInt(195)) * bright),
                    Math.round((60 + r.nextInt(195)) * bright), Math.round((60 + r.nextInt(195)) * bright)));
            c.drawCircle(r.nextInt(640), r.nextInt(360), 6 + r.nextInt(30), blob);
        }
        if (bright < 0.5f) addGrain(b, r, 10);
        return b;
    }

    /** A dim block of random cells with grain (a low-light subject). */
    private static Bitmap darkBlock() {
        Bitmap b = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        java.util.Random r = new java.util.Random(13);
        Paint cell = new Paint();
        for (int y = 0; y < 128; y += 16) {
            for (int x = 0; x < 128; x += 16) {
                cell.setColor(Color.rgb(20 + r.nextInt(60), 20 + r.nextInt(50), 15 + r.nextInt(40)));
                c.drawRect(x, y, x + 16, y + 16, cell);
            }
        }
        addGrain(b, r, 12);
        return b;
    }

    private static void addGrain(Bitmap b, java.util.Random r, int amount) {
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        for (int i = 0; i < px.length; i++) {
            int n = r.nextInt(2 * amount + 1) - amount;
            int cr = Math.max(0, Math.min(255, ((px[i] >> 16) & 255) + n));
            int cg = Math.max(0, Math.min(255, ((px[i] >> 8) & 255) + n));
            int cb = Math.max(0, Math.min(255, (px[i] & 255) + n));
            px[i] = Color.rgb(cr, cg, cb);
        }
        b.setPixels(px, 0, w, 0, 0, w, h);
    }

    /** A plain white 640 x 360 frame. */
    private static Bitmap white() {
        Bitmap b = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888);
        b.eraseColor(Color.WHITE);
        return b;
    }

    /** An 8x8 checkerboard, red and cyan: plenty of edges to smear. */
    private static Bitmap checker() {
        Bitmap b = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint paint = new Paint();
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                paint.setColor(((x + y) & 1) == 0 ? Color.rgb(250, 60, 40) : Color.rgb(20, 230, 240));
                c.drawRect(x * 32, y * 32, x * 32 + 32, y * 32 + 32, paint);
            }
        }
        return b;
    }

    /** A wheel of twelve spokes on a transparent ground (the spinning-wheel case). */
    private static Bitmap spokes() {
        Bitmap b = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.rgb(250, 210, 40));
        paint.setStrokeWidth(10f);
        for (int i = 0; i < 12; i++) {
            double a = Math.PI * 2 * i / 12;
            c.drawLine(128, 128, (float) (128 + 118 * Math.cos(a)), (float) (128 + 118 * Math.sin(a)), paint);
        }
        paint.setStyle(Paint.Style.STROKE);
        c.drawCircle(128, 128, 118, paint);
        return b;
    }

    /** A small hot-white dot with a soft glow: a highlight that should streak. */
    private static Bitmap dot() {
        Bitmap b = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new RadialGradient(64, 64, 60, new int[]{Color.argb(200, 255, 240, 200),
                Color.argb(90, 255, 220, 160), Color.TRANSPARENT}, new float[]{0f, 0.4f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(64, 64, 60, paint);
        // a hard hot core: the glow alone moved under 24 levels a pixel (entry 240 read 0.00%)
        paint.setShader(null);
        paint.setColor(Color.WHITE);
        c.drawCircle(64, 64, 14, paint);
        return b;
    }

    /** A solid ring of {@code color} on a transparent ground: its soft edges show any alpha fringe. */
    private static Bitmap ring(int color) {
        Bitmap b = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(40f);
        c.drawCircle(128, 128, 90, paint);
        return b;
    }

    static void write(File f, String s) throws Exception {
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(s.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
    }
}
