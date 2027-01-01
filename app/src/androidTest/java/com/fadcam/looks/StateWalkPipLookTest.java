package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.effects.EffectStack;
import com.fadcam.ui.faditor.effects.LutManager;
import com.fadcam.ui.faditor.fx.FxGradeMigration;
import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.CompositingSpec;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.motion.MotionShutter;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Locale;

/**
 * STATE walk (STU-pipfilter): the look of a small video is drawn, in the preview and in the film alike. One small video after another over
 * a blue film, first all without a look and then all with Warm but one: a film, a still, keyed, masked, bent, half seen through, moving
 * with blur, moving with blur and keyed, one with effect cards. Each side is held against the same small video without its look: at least
 * four fifths of what the table should change is there. What the key took out stays out. The one without a look is the picture it was.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkPipLookTest {
    private static final int W = StateWalkMaskHand.W, H = StateWalkMaskHand.H, MS = 1000, AT = 500;
    /** Few to a film: every small video is a pass over the whole film, and the emulator draws them by software. */
    private static final String[] FIRST = {"none", "film", "still", "keyed"}, SECOND = {"keyed-still", "masked", "bent", "half"}, THIRD = {"blurred", "blurred-keyed", "cards"};
    private static final int ORANGE = 0xF09018, GREEN = 0xFF20C040;
    /** Of 255 on the average point of the small video: how far the film may lie from the preview, unless it lay further without a look. */
    private static final double NEAR = 6;
    private static final double LEAST = 0.8;

    // ── the project ──────────────────────────────────────────────────────

    private static FaditorProject project(String[] cases, boolean look) throws Exception {
        FaditorProject p = StateWalkMaskHand.film("small looks " + look, (long) MS * cases.length);
        p.setMotionBlurEnabled(true);
        for (int i = 0; i < cases.length; i++) small(p, cases[i], (long) MS * i, look && !cases[i].equals("none"));
        return p;
    }

    private static void small(FaditorProject p, String as, long from, boolean look) throws Exception {
        Clip c = as.endsWith("still") ? still() : StateWalkShapeHand.clip('A', MS);
        c.setOutPointMs(MS);
        c.setAudioMuted(true);
        c.setLayerId("small");
        c.setOverlayStartMs(from);
        KeyframeSet at = new KeyframeSet();
        if (as.startsWith("blurred")) {
            at.getOrCreate(KeyframeSet.X).put(from + 300, 0.35f, Easing.LINEAR);
            at.getOrCreate(KeyframeSet.X).put(from + 700, 0.65f, Easing.LINEAR);
            c.setRigidMotionBlurEnabled(true);
            c.setRigidMotionShutter(new MotionShutter.Controls(360, MotionShutter.Timing.TRAILING, 0, 100));
        } else at.getOrCreate(KeyframeSet.X).put(from, 0.5f, Easing.LINEAR);
        at.getOrCreate(KeyframeSet.Y).put(from, 0.5f, Easing.LINEAR);
        at.getOrCreate(KeyframeSet.SCALE).put(from, 0.6f, Easing.LINEAR);
        if (as.equals("half")) at.getOrCreate(KeyframeSet.OPACITY).put(from, 0.5f, Easing.LINEAR);
        c.setOverlayTransform(at);
        CompositingSpec spec = new CompositingSpec();
        if (as.contains("keyed")) {
            spec.keyEnabled = true;
            spec.keyColor = as.endsWith("still") ? GREEN & 0xFFFFFF : ORANGE;
            spec.keyTolerance = as.endsWith("still") ? 0.18f : 0.32f;
            spec.keyFuzziness = 0.1f;
            c.setCompositing(spec);
        } else if (as.equals("masked")) {
            CompositingSpec.MaskShape m = spec.addShape();
            m.w = 0.4f;
            m.h = 0.4f;
            c.setCompositing(spec);
        } else if (as.equals("bent")) {
            MeshWarpSpec bend = MeshWarpSpec.lattice(1);
            bend.handles()[0] = 0.12f;
            bend.handles()[1] = 0.12f;
            c.setMesh(bend);
        } else if (as.equals("cards")) {
            c.getEffectStack().setSaturation(0);
            if (!FxGradeMigration.migrate(c.getEffectStack(), c.getOrCreateFx())) throw new AssertionError("no cards were made");
        }
        if (look) warm(c);
        p.getTimeline().addOverlayClip(c);
        p.getTimeline().getOrCreateTrackFlags("small").zIndex = 9;
    }

    private static void warm(Clip c) {
        EffectStack s = c.getEffectStack();
        s.setLutEnabled(true);
        s.setLutId(LutManager.BUILTIN_WARM);
        s.setLutIntensity(1);
    }

    /** Left half grey-red, right half green. */
    private static Clip still() throws Exception {
        File f = new File(Look.app().getCacheDir(), "TEST-walk-small-look.png");
        Bitmap b = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888);
        b.eraseColor(GREEN);
        Paint red = new Paint();
        red.setColor(0xFFA07878);
        new Canvas(b).drawRect(0, 0, 320, 360, red);
        try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        Clip c = new Clip(Uri.fromFile(f), 3_600_000);
        c.setImageClip(true);
        return c;
    }

    // ── the table, reckoned here ─────────────────────────────────────────

    private int[] table;
    private int side;

    private int through(double r, double g, double b) {
        if (table == null) {
            Bitmap t = LutManager.loadBitmap(Look.app(), LutManager.BUILTIN_WARM);
            side = t.getWidth();
            table = new int[side * side * side];
            t.getPixels(table, 0, side, 0, 0, side, side * side);
        }
        double[] at = {r / 255 * (side - 1), g / 255 * (side - 1), b / 255 * (side - 1)}, out = new double[3];
        for (int k = 0; k < 8; k++) {
            double part = 1;
            int[] i = new int[3];
            for (int d = 0; d < 3; d++) {
                double v = Math.max(0, Math.min(side - 1, at[d]));
                int low = Math.min(side - 2, (int) v);
                boolean up = (k >> d & 1) == 1;
                part *= up ? v - low : 1 - (v - low);
                i[d] = low + (up ? 1 : 0);
            }
            int c = table[(i[0] * side + i[1]) * side + i[2]];
            out[0] += part * Color.red(c);
            out[1] += part * Color.green(c);
            out[2] += part * Color.blue(c);
        }
        return Color.rgb((int) Math.round(out[0]), (int) Math.round(out[1]), (int) Math.round(out[2]));
    }

    private static int[] rgb(int c) { return new int[]{Color.red(c), Color.green(c), Color.blue(c)}; }

    private static double far(int a, int b) {
        int[] x = rgb(a), y = rgb(b);
        return Math.max(Math.abs(x[0] - y[0]), Math.max(Math.abs(x[1] - y[1]), Math.abs(x[2] - y[2])));
    }

    // ── what is asked ────────────────────────────────────────────────────

    /** The middle of the small video, well inside its edges wherever it stands. */
    private static boolean inside(int x, int y) { return x > W * 0.26 && x < W * 0.74 && y > H * 0.26 && y < H * 0.74; }

    /** The change that the table should make, and how much of it is there; {@code back} is what stands behind the small video. */
    private void shows(StateWalkMaskHand h, String name, String as, Bitmap plain, Bitmap looked, int back) {
        double along = 0, all = 0, should = 0;
        int n = 0;
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            int was = plain.getPixel(x, y);
            if (!inside(x, y) || far(was, back) < 40) continue;
            int[] p = rgb(was), l = rgb(looked.getPixel(x, y)), b = rgb(back), e;
            if (as.equals("half")) {
                int through = through(2 * p[0] - b[0], 2 * p[1] - b[1], 2 * p[2] - b[2]);
                e = new int[]{(Color.red(through) + b[0]) / 2, (Color.green(through) + b[1]) / 2, (Color.blue(through) + b[2]) / 2};
            } else e = rgb(through(p[0], p[1], p[2]));
            for (int d = 0; d < 3; d++) {
                along += (double) (l[d] - p[d]) * (e[d] - p[d]);
                all += (double) (e[d] - p[d]) * (e[d] - p[d]);
                should += Math.abs(e[d] - p[d]) / 3.0;
            }
            n++;
        }
        String line = String.format(Locale.ROOT, "%s: %.0f%% of the change the table should make, %.1f of 255 on the average of %d points", name, 100 * along / Math.max(1, all), should / Math.max(1, n), n);
        h.look.info(line);
        if (n < W * H / 50 || should / n < 3) throw new AssertionError("the pictures cannot show it: " + line);
        if (along / all < LEAST || along / all > 1.3) throw new AssertionError(line);
    }

    /** What the key or the mask took out is still out, and no edge is changed more than the picture itself. */
    private void clean(StateWalkMaskHand h, String name, Bitmap plain, Bitmap looked, int back) {
        int out = 0, bad = 0, edges = 0, in = 0;
        double edge = 0, inner = 0;
        for (int y = 1; y < H - 1; y++) for (int x = 1; x < W - 1; x++) {
            int was = plain.getPixel(x, y), is = looked.getPixel(x, y);
            if (far(was, back) < 20) {
                out++;
                if (far(is, back) > 40) bad++;
                continue;
            }
            boolean beside = far(plain.getPixel(x - 1, y), back) < 20 || far(plain.getPixel(x + 1, y), back) < 20 || far(plain.getPixel(x, y - 1), back) < 20 || far(plain.getPixel(x, y + 1), back) < 20;
            if (beside) { edges++; edge += far(is, was); } else { in++; inner += far(is, was); }
        }
        String line = String.format(Locale.ROOT, "%s: %d of %d points outside it are not the film behind; its edge changed by %.1f, its middle by %.1f", name, bad, out, edge / Math.max(1, edges), inner / Math.max(1, in));
        h.look.info(line);
        if (bad > out * 0.01 || edge / Math.max(1, edges) > 1.3 * inner / Math.max(1, in) + 5) throw new AssertionError(line);
    }

    private static double apart(Bitmap a, Bitmap b) {
        double[] by = new double[3];
        int n = 0;
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            if (!inside(x, y)) continue;
            int[] p = rgb(a.getPixel(x, y)), q = rgb(b.getPixel(x, y));
            for (int d = 0; d < 3; d++) by[d] += Math.abs(p[d] - q[d]);
            n++;
        }
        return Math.max(by[0], Math.max(by[1], by[2])) / n;
    }

    /** The film's look lies as near to the preview's as the two lay without one. */
    private void alike(StateWalkMaskHand h, String name, Bitmap film, Bitmap seen, Bitmap plainFilm, Bitmap plainSeen) {
        double is = apart(film, seen), was = apart(plainFilm, plainSeen);
        String line = String.format(Locale.ROOT, "%s: film against preview %.1f of 255 apart on the average point, without a look %.1f", name, is, was);
        h.look.info(line);
        if (is > Math.max(NEAR, was + 2)) throw new AssertionError(line);
    }

    /** The table comes before the cards: with its colours pulled out by a card it is a plain grey, not a warm one. */
    private static void grey(StateWalkMaskHand h, String name, Bitmap b, Bitmap plain) {
        double red = 0, blue = 0, changed = 0;
        int n = 0;
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            if (!inside(x, y)) continue;
            int[] c = rgb(b.getPixel(x, y));
            red += c[0] - c[1];
            blue += c[2] - c[1];
            changed += far(b.getPixel(x, y), plain.getPixel(x, y));
            n++;
        }
        String line = String.format(Locale.ROOT, "%s: red lies %.1f and blue %.1f from green, and it is %.1f from the one without a look", name, red / n, blue / n, changed / n);
        h.look.info(line);
        if (Math.max(Math.abs(red), Math.abs(blue)) / n > 4) throw new AssertionError(line);
    }

    private static Bitmap[] frames(StateWalkMaskHand h, String film, String name, long[] at) throws Exception {
        android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
        try {
            if (film.startsWith("content:")) r.setDataSource(Look.app(), Uri.parse(film));
            else r.setDataSource(film.startsWith("file:") ? Uri.parse(film).getPath() : film);
            Bitmap[] b = new Bitmap[at.length];
            for (int i = 0; i < at.length; i++) {
                b[i] = Bitmap.createScaledBitmap(r.getFrameAtTime(at[i] * 1000, android.media.MediaMetadataRetriever.OPTION_CLOSEST).copy(Bitmap.Config.ARGB_8888, false), W, H, true);
                h.save(b[i], name + "-film-" + at[i]);
            }
            return b;
        } finally { r.release(); }
    }

    /** A moving blurred one is shown sharp at first and then as the film has it, once that one frame is made: it is waited for. */
    private static Bitmap[] sees(StateWalkMaskHand h, StateWalkEditHand e, String name, String[] cases, long[] at) throws Exception {
        Bitmap[] b = new Bitmap[at.length];
        for (int i = 0; i < at.length; i++) {
            b[i] = e.see(at[i], name);
            if (!cases[i].startsWith("blurred")) continue;
            Bitmap sharp = b[i];
            for (int k = 0; k < 60 && StateWalkMaskHand.off(b[i], sharp) < 0.01; k++) { Look.sleep(1000); b[i] = h.glance(); }
            h.look.info(name + ", " + cases[i] + ": the paused picture became another on " + StateWalkMaskHand.off(b[i], sharp) + " of its points");
            h.save(b[i], name + "-settled-" + at[i]);
        }
        return b;
    }

    // ── the walks ────────────────────────────────────────────────────────

    @Test public void plainStillAndKeyed() throws Exception { looks("walk-small-looks-1", FIRST); }

    @Test public void maskedBentAndHalfSeen() throws Exception { looks("walk-small-looks-2", SECOND); }

    @Test public void movingWithBlurAndCards() throws Exception { looks("walk-small-looks-3", THIRD); }

    private void looks(String group, String[] cases) throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand(group)) {
            StateWalkEditHand e = new StateWalkEditHand(h);
            e.s.ownFilms();
            long[] at = new long[cases.length];
            for (int i = 0; i < at.length; i++) at[i] = (long) MS * i + AT;
            h.open(project(cases, false));
            Bitmap[] plain = sees(h, e, "0-plain", cases, at), plainFilm = frames(h, h.export(), "0-plain", at);
            h.open(project(cases, true));
            Bitmap[] seen = sees(h, e, "1-warm", cases, at), film = frames(h, h.export(), "1-warm", at);
            for (int i = 0; i < at.length; i++) {
                int k = i;
                String as = cases[i];
                if (as.equals("none")) {
                    h.look.step(as + "-is-as-it-was", () -> {
                        double a = apart(seen[k], plain[k]), b = apart(film[k], plainFilm[k]);
                        h.look.info("without a look: preview " + a + ", film " + b + " of 255 from before");
                        if (a > 1 || b > 2) throw new AssertionError("the small video without a look changed: preview " + a + ", film " + b);
                    });
                    continue;
                }
                if (as.equals("cards")) {
                    h.look.step(as + "-table-first", () -> { grey(h, "preview", seen[k], plain[k]); grey(h, "film", film[k], plainFilm[k]); });
                } else {
                    h.look.step(as + "-in-the-preview", () -> shows(h, as + ", preview", as, plain[k], seen[k], StateWalkMaskHand.BLUE));
                    h.look.step(as + "-in-the-film", () -> shows(h, as + ", film", as, plainFilm[k], film[k], StateWalkMaskHand.BLUE));
                }
                h.look.step(as + "-alike", () -> alike(h, as, film[k], seen[k], plainFilm[k], plain[k]));
                if (as.contains("keyed") || as.equals("masked")) h.look.step(as + "-no-fringe", () -> {
                    clean(h, as + ", preview", plain[k], seen[k], StateWalkMaskHand.BLUE);
                    clean(h, as + ", film", plainFilm[k], film[k], StateWalkMaskHand.BLUE);
                });
            }
            h.end();
        }
    }

    /**
     * What a look costs while the film plays: a small masked video, which the GL preview draws either way, without a look, with Warm, and with Warm on the main clip in its place. Told, not
     * judged: how many frames a second that preview drew and how long one took it. Each is played twice, in turns.
     */
    @Test public void whatALookCostsWhilePlaying() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-small-look-cost")) {
            StateWalkEditHand e = new StateWalkEditHand(h);
            e.s.ownFilms();
            for (int round = 1; round <= 2; round++) for (String on : new String[]{"none", "small", "main"}) {
                FaditorProject p = StateWalkMaskHand.film("look cost " + on, 4000);
                small(p, "masked", 0, on.equals("small"));
                if (on.equals("main")) warm(p.getTimeline().getClip(0));
                Clip c = p.getTimeline().getOverlayClips().get(0);
                c.setOutPointMs(4000);
                h.open(p);
                e.see(200, "cost-" + on + "-" + round);
                com.fadcam.ui.faditor.compositor.FxPreviewTextureView v = h.a.findViewById(com.fadcam.R.id.fx_preview_view);
                android.view.View play = h.a.findViewById(com.fadcam.R.id.btn_play_pause);
                Look.main(play::performClick);
                Look.sleep(1000);
                long frames = v.getPilotFrameCount(), from = System.nanoTime(), ns = ((Number) Look.get(v, "pilotTotalFrameNs")).longValue();
                Look.sleep(2500);
                long drew = v.getPilotFrameCount() - frames, took = ((Number) Look.get(v, "pilotTotalFrameNs")).longValue() - ns;
                double s = (System.nanoTime() - from) / 1e9;
                Look.main(play::performClick);
                h.look.info(String.format(Locale.ROOT, "cost, round %d, Warm on %s: %.1f frames a second, %.1f ms to draw one (%d frames)", round, on, drew / s, took / 1e6 / Math.max(1, drew), drew));
                if (drew < 2) throw new AssertionError("NOT TRIED: the preview drew " + drew + " frames in " + s + " seconds");
            }
            h.end();
        }
    }

    /** A clip of the main track that has a look is lifted onto a layer: the look goes with it, saved and opened anew too. */
    @Test public void aLiftedClipKeepsItsLook() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-lifted-look")) {
            StateWalkEditHand e = new StateWalkEditHand(h);
            e.s.ownFilms();
            Bitmap[] seen = new Bitmap[2], film = new Bitmap[2];
            for (int i = 0; i < 2; i++) {
                FaditorProject p = StateWalkMaskHand.film("lifted " + i, 3000);
                Clip c = StateWalkShapeHand.clip('A', 2000);
                if (i == 1) warm(c);
                p.getTimeline().addClip(c);
                h.open(p);
                Look.call(h.a, "selectSegment", 1);
                Look.sleep(1200);
                Look.call(h.a, "moveSelectedClipToLayer");
                Look.sleep(1500);
                if (h.project().getTimeline().getOverlayClips().size() != 1) throw new AssertionError("the clip was not lifted");
                Clip up = h.project().getTimeline().getOverlayClips().get(0);
                h.look.info("lifted, it starts at " + up.getOverlayStartMs() + " ms, look " + up.getEffectStack().getLutId());
                Look.main(() -> up.moveOverlayTo(500));      // over the blue film, where the film cannot end under it
                Look.call(h.a, "refreshOverlayPreview");
                Look.call(h.a, "scheduleAutoSave");
                Look.sleep(3000);
                h.open(new ProjectStorage(Look.app()).load(p.getId()));
                seen[i] = e.see(1500, i == 0 ? "0-plain" : "1-warm");
                film[i] = frames(h, h.export(), i == 0 ? "0-plain" : "1-warm", new long[]{1500})[0];
                Look.sleep(8000);
            }
            h.look.step("in-the-preview", () -> shows(h, "lifted, preview", "lifted", seen[0], seen[1], StateWalkMaskHand.BLUE));
            h.look.step("in-the-film", () -> shows(h, "lifted, film", "lifted", film[0], film[1], StateWalkMaskHand.BLUE));
            h.look.step("alike", () -> alike(h, "lifted", film[1], seen[1], film[0], seen[0]));
            h.end();
        }
    }
}