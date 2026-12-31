package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.RectF;
import android.net.Uri;
import android.view.View;

import com.fadcam.R;
import com.fadcam.ui.faditor.crop.CropOverlayView;
import com.fadcam.ui.faditor.export.ReversedSegmentCache;
import com.fadcam.ui.faditor.model.BlendModes;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.motion.emu.MotionFootageTransitionTest;
import com.fadcam.ui.faditor.pick.FilmState;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;

/**
 * STATE walk, the film clip's own shape and time: what the crop, turn, loop, fast tap and moved line tests do to it, on top of
 * {@link StateWalkMaskHand}. The tools are the strip's own buttons; clips are touched on the timeline.
 *
 * <p>Two filmed clips, 640 by 360, whose pictures tell their number: an orange block (film A, middle rows) goes right two pixels a
 * frame, a blue one (film B, near the top) goes left. So a picture says which film and which frame it is, and B's block, being
 * neither in the middle nor in the middle's height, says how the picture is turned, mirrored and cut.</p>
 */
final class StateWalkShapeHand {
    static final int FPS = 30, LONG = 4000;

    final StateWalkMaskHand h;

    StateWalkShapeHand(StateWalkMaskHand h) { this.h = h; }

    // ── the project ──────────────────────────────────────────────────────

    static Clip clip(char film, int ms) throws Exception {
        File f = new File(Look.app().getFilesDir(), "TEST_walk_shape_" + film + "2.mp4");
        if (!f.exists()) {
            File part = new File(f.getPath() + ".part");
            StateWalkFilmMaker.make(part, FPS, LONG * FPS / 1000, film != 'A');
            if (!part.renameTo(f)) throw new AssertionError("the test's film " + film + " was not made");
        }
        Clip c = new Clip(Uri.fromFile(f), LONG);
        c.setOutPointMs(ms);
        return c;
    }

    /** The test's own films from their first picture on: a black one there would be taken for Studio's. */
    void ownFilms() {
        for (char film : new char[]{'A', 'B'}) h.look.step("0-own-film-" + film, () -> {
            clip(film, LONG);
            android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
            try {
                r.setDataSource(new File(Look.app().getFilesDir(), "TEST_walk_shape_" + film + "2.mp4").getPath());
                for (int i : new int[]{0, 1, 2, 45, LONG * FPS / 1000 - 1}) {
                    Frame is = read(r.getFrameAtIndex(i));
                    h.look.info("own film " + film + ", picture " + i + " is " + is);
                    if (!is.is(new Frame(film, i), 0.6)) throw new AssertionError("picture " + i + " of the test's film " + film + " is " + is);
                }
            } finally { r.release(); }
        });
    }

    /** These clips one after the other, as "A2000 B3000"; layers are the test's own. */
    static FaditorProject films(String name, String clips) throws Exception {
        FaditorProject p = new FaditorProject("TEST walk " + name);
        for (String c : clips.split(" ")) p.getTimeline().addClip(clip(c.charAt(0), Integer.parseInt(c.substring(1))));
        p.setTrueLayerOrder(true);
        return p;
    }

    /** Over the film: a yellow picture that stands at the left and a green one, mixed in with Multiply, that moves at the right. */
    static void layers(FaditorProject p, long from, long to) throws Exception {
        StateWalkMaskHand.picture(p, "still", StateWalkMaskHand.YELLOW, 0.12f, 0.5f, 0.14f, 1, from, to);
        TextOverlayItem moving = StateWalkMaskHand.picture(p, "moving", StateWalkMaskHand.GREEN, 0.74f, 0.5f, 0.14f, 9, from, to);
        StateWalkMaskHand.slides(moving, StateWalkMaskHand.X, 0.74f, 0.9f);
        moving.setOverlayBlendMode(BlendModes.MULTIPLY);
    }

    /**
     * The backward copy a ping-pong plays, put where Studio looks for it: Studio makes it with FFmpeg, whose code this emulator cannot
     * run. Same frames, last first. What is tested is what Studio does with the copy, not the making of it.
     */
    void backwardCopy(int clip) throws Exception {
        Clip c = timeline().getClip(clip);
        long in = c.getInPointMs(), out = c.getOutPointMs();
        File to = new ReversedSegmentCache(Look.app()).fileFor(c.getSourceUri(), in, out);
        if (to.exists()) return;
        int first = (int) (in * FPS / 1000), n = (int) ((out - in) * FPS / 1000), variant = isA(c) ? 0 : 1;
        Method with = null, draw = null;
        for (Method m : MotionFootageTransitionTest.class.getDeclaredMethods()) {
            if (m.getName().equals("filmWith")) with = m;
            if (m.getName().equals("drawBouncing")) draw = m;
        }
        if (with == null || draw == null) throw new AssertionError("the maker of the test's films has changed");
        with.setAccessible(true);
        draw.setAccessible(true);
        Method paint = draw;
        IntConsumer each = i -> {
            try { paint.invoke(null, first + n - 1 - i, variant); } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        };
        File part = new File(to.getParentFile(), "TEST-part-" + to.getName());
        with.invoke(null, part, 640, 360, n, FPS, each);
        if (!part.renameTo(to)) throw new AssertionError("the backward copy was not put in place");
    }

    // ── what the project holds ───────────────────────────────────────────

    Timeline timeline() { return h.project().getTimeline(); }

    static boolean isA(Clip c) { return c.getSourceUri().toString().contains("shape_A"); }

    /** Clips without the black one Studio adds itself where a layer outlasts the film. */
    int clips() { return FilmState.realCount(timeline()); }

    /** How long the clip's own pass lasts. */
    static double pass(Clip c) { return (c.getOutPointMs() - c.getInPointMs()) / (double) c.getSpeedMultiplier(); }

    static double length(Clip c) { return pass(c) + c.getLoopBeforeMs() + c.getLoopAfterMs(); }

    double startOf(int clip) {
        double at = 0;
        for (int i = 0; i < clip; i++) at += length(timeline().getClip(i));
        return at;
    }

    String told() {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < timeline().getClipCount(); i++) {
            Clip c = timeline().getClip(i);
            s.append(isA(c) ? "A " : "B ").append(c.getInPointMs()).append('-').append(c.getOutPointMs()).append(" at ").append(c.getSpeedMultiplier())
                    .append("x, loop ").append(c.getLoopMode()).append(" -").append(c.getLoopBeforeMs()).append(" +").append(c.getLoopAfterMs()).append("; ");
        }
        return s + "together " + timeline().getTotalDurationMs() + " ms";
    }

    // ── the hand ─────────────────────────────────────────────────────────

    EditorTimelineView strip() { return (EditorTimelineView) Look.get(h.a, "editorTimeline"); }

    static float dp() { return Look.app().getResources().getDisplayMetrics().density; }

    long head() {
        long[] at = {0};
        Look.main(() -> at[0] = strip().getPlayheadPositionMs());
        return at[0];
    }

    int picked() {
        int[] i = {-1};
        Look.main(() -> i[0] = (Integer) Look.get(strip(), "selectedIndex"));
        return i[0];
    }

    /** A clip's bar, in screen pixels. */
    RectF bar(int clip) {
        RectF[] r = {null};
        Look.main(() -> {
            EditorTimelineView t = strip();
            r[0] = new RectF((RectF) ((List<?>) Look.get(t, "segRects")).get(clip));
            int[] at = new int[2];
            t.getLocationOnScreen(at);
            r[0].offset(at[0] - (Float) Look.get(t, "scrollOffsetPx"), at[1]);
        });
        return r[0];
    }

    /** One tap on the clip's bar, {@code after} ms from its start; the playhead stood {@code beside} ms before that. Says the moment touched. */
    double tapBar(int clip, double after, double beside) {
        h.playhead(Math.max(0, Math.round(startOf(clip) + after - beside)));
        RectF r = bar(clip);
        double all = length(timeline().getClip(clip));
        Look.tapAt(r.left + (float) (r.width() * after / all), r.centerY());
        Look.sleep(1500);
        return startOf(clip) + after;
    }

    /** The clip chosen by a tap in its middle. */
    void choose(int clip) {
        h.letGo();
        double middle = length(timeline().getClip(clip)) / 2;
        for (int go = 0; go < 2; go++) {       // a clip chosen already lets go at the first tap
            tapBar(clip, middle, 300);
            if (picked() == clip) return;
        }
        throw new AssertionError("a tap on clip " + clip + " chose " + picked());
    }

    /** A tool of the strip by its button (its words change with what the clip has), brought into sight and touched. */
    void tool(int id) {
        Look.sleep(1500);
        View hit = h.a.findViewById(id);
        boolean[] seen = {false};
        for (int i = 0, stayed = 0; i < 12 && stayed < 2; i++) {
            Look.main(() -> {
                Rect r = new Rect();
                seen[0] = hit.isShown() && hit.getGlobalVisibleRect(r) && r.width() >= hit.getWidth();
                if (!seen[0]) hit.requestRectangleOnScreen(new Rect(0, 0, hit.getWidth(), hit.getHeight()), true);
            });
            stayed = seen[0] ? stayed + 1 : 0;
            Look.sleep(700);
        }
        if (!seen[0]) throw new AssertionError("the tool could not be brought into sight");
        h.look.tap(hit);
        Look.sleep(1300);
    }

    /** The Speed tool, one of its chips, and the sheet put away with Back; the clip is chosen already. */
    void speed(int clip, String chip, float is) throws Exception {
        View tool = h.a.findViewById(R.id.tool_speed);
        tool(R.id.tool_speed);
        h.look.want("Playback speed", 6000);
        View[] c = {null};
        Look.main(() -> c[0] = Look.first(v -> v.hasOnClickListeners() && v.getRootView() != tool.getRootView() && Look.says(v, chip, true)));
        if (c[0] == null) throw new AssertionError("the Speed sheet has no " + chip);
        for (int go = 0; go < 4; go++) {       // the row is wider than the screen
            Rect r = Look.placeNow(c[0]);
            int wide = Look.app().getResources().getDisplayMetrics().widthPixels;
            if (r.right <= wide - 16 * dp()) break;
            Look.swipe(wide * 0.75f, r.exactCenterY(), wide * 0.35f, r.exactCenterY(), 500);
            Look.sleep(1200);
        }
        h.look.tap(c[0]);
        h.look.shot("speed-" + chip);
        Look.back();
        if (timeline().getClip(clip).getSpeedMultiplier() != is) {
            throw new AssertionError(chip + " touched, the clip runs at " + timeline().getClip(clip).getSpeedMultiplier());
        }
    }

    /** The Loop tool, these of its buttons, and its cross. */
    void loop(int... buttons) throws Exception {
        tool(R.id.tool_loop);
        for (int b : buttons) { h.press(h.a.findViewById(b)); Look.sleep(600); }
        h.look.shot("loop-drawer");
        h.look.tap(h.a.findViewById(R.id.loop_drawer_close));
        Look.sleep(1200);
        h.look.info("the loop drawer left: " + told());
    }

    /** Split at this moment, the first piece thrown away. */
    void cutOffTheStart(long at) {
        int had = clips();
        choose(0);
        h.playhead(at);
        h.tool("Split");
        if (clips() != had + 1) throw new AssertionError("Split made " + clips() + " clips of " + had);
        choose(0);
        h.tool("Delete");
        if (clips() != had) throw new AssertionError("Delete left " + clips() + " clips");
        h.look.info("cut: " + told());
    }

    // ── the crop tool ────────────────────────────────────────────────────

    CropOverlayView frame() { return h.a.findViewById(R.id.crop_overlay); }

    void openCrop() {
        tool(R.id.tool_crop);
        for (int i = 0; i < 20 && !frame().isActive(); i++) Look.sleep(250);
        if (!frame().isActive()) throw new AssertionError("Crop opened no frame");
        Look.sleep(1500);
    }

    void chip(String shape) { h.press(h.look.want("Crop: " + shape, 5000)); Look.sleep(500); }

    void cropButton(int id) { h.press(h.a.findViewById(id)); Look.sleep(1500); }

    /** Where the crop tool says the picture is, in screen pixels. */
    private RectF cropPicture() {
        RectF[] r = {null};
        Look.main(() -> {
            r[0] = new RectF((RectF) Look.get(frame(), "picture"));
            int[] at = new int[2];
            frame().getLocationOnScreen(at);
            r[0].offset(at[0], at[1]);
        });
        return r[0];
    }

    float[] kept() {
        float[][] k = {null};
        Look.main(() -> k[0] = frame().getNormalisedCropBounds());
        return k[0];
    }

    /** A finger from one place of the picture to another, in its shares. */
    void dragCrop(float x0, float y0, float x1, float y1) {
        RectF p = cropPicture();
        Look.swipe(p.left + x0 * p.width(), p.top + y0 * p.height(), p.left + x1 * p.width(), p.top + y1 * p.height(), 700);
        Look.sleep(900);
    }

    /** What the person sees while the frame is up: the picture under it and where the block is in that. */
    View4 underTheFrame(String name) throws Exception {
        h.look.shot(name);
        RectF p = cropPicture();
        Bitmap screen = Look.ins().getUiAutomation().takeScreenshot().copy(Bitmap.Config.ARGB_8888, false);
        Bitmap b = Bitmap.createBitmap(screen, Math.round(p.left), Math.round(p.top), Math.round(p.width()), Math.round(p.height()));
        RectF block = blue(b);
        h.look.info(name + ": the frame keeps " + java.util.Arrays.toString(kept()) + " of a picture " + Math.round(p.width()) + " by " + Math.round(p.height())
                + ", the block is at " + said(block));
        if (block == null) throw new AssertionError("no block under the frame");
        return new View4(block, p.width(), p.height());
    }

    // ── the eye: how the picture lies ────────────────────────────────────

    /** A picture that lies somehow: its shape, and where the block is in it, in its own shares. */
    static final class View4 {
        final RectF block;
        final float wide, high;

        View4(RectF block, float wide, float high) { this.block = block; this.wide = wide; this.high = high; }

        View4 leftRight() { return new View4(new RectF(1 - block.right, block.top, 1 - block.left, block.bottom), wide, high); }

        View4 upsideDown() { return new View4(new RectF(block.left, 1 - block.bottom, block.right, 1 - block.top), wide, high); }

        /** A quarter turn to the right. */
        View4 turned() { return new View4(new RectF(1 - block.bottom, block.left, 1 - block.top, block.right), high, wide); }

        View4 cut(float... k) {
            float w = k[2] - k[0], t = k[3] - k[1];
            return new View4(new RectF((block.left - k[0]) / w, (block.top - k[1]) / t, (block.right - k[0]) / w, (block.bottom - k[1]) / t), wide * w, high * t);
        }

        /** The place of the whole picture in a 16:9 film: as large as fits, in the middle. */
        RectF place() {
            float s = Math.min(16 / wide, 9 / high), w = wide * s / 16, t = high * s / 9;
            return new RectF(0.5f - w / 2, 0.5f - t / 2, 0.5f + w / 2, 0.5f + t / 2);
        }

        RectF blockInFilm() {
            RectF p = place();
            return new RectF(p.left + block.left * p.width(), p.top + block.top * p.height(), p.left + block.right * p.width(), p.top + block.bottom * p.height());
        }
    }

    /** Where film B's block stands, in shares of the picture; null when it does not. */
    static RectF blue(Bitmap b) { return spread(b, p -> Color.blue(p) - Color.red(p) > 90, 0.3); }

    /** What is not black. */
    static RectF lit(Bitmap b) { return spread(b, p -> Math.max(Color.red(p), Math.max(Color.green(p), Color.blue(p))) > 32, 0.45); }

    private static RectF spread(Bitmap b, java.util.function.IntPredicate is, double share) {
        int w = b.getWidth(), t = b.getHeight(), mostX = 0, mostY = 0;
        int[] p = new int[w * t], xs = new int[w], ys = new int[t];
        b.getPixels(p, 0, w, 0, 0, w, t);
        for (int i = 0; i < p.length; i++) if (is.test(p[i])) { mostX = Math.max(mostX, ++xs[i % w]); mostY = Math.max(mostY, ++ys[i / w]); }
        if (mostX < t / 25 || mostY < w / 25) return null;
        int l = w, r = -1, o = t, u = -1;
        for (int x = 0; x < w; x++) if (xs[x] > mostX * share) { l = Math.min(l, x); r = x + 1; }
        for (int y = 0; y < t; y++) if (ys[y] > mostY * share) { o = Math.min(o, y); u = y + 1; }
        return new RectF(l / (float) w, o / (float) t, r / (float) w, u / (float) t);
    }

    static String said(RectF r) { return r == null ? "nowhere" : String.format(Locale.US, "[%.3f,%.3f][%.3f,%.3f]", r.left, r.top, r.right, r.bottom); }

    /** The picture and the block stand where this view puts them, within two hundredths of the film. */
    void lies(String what, Bitmap seen, View4 should) {
        RectF pic = lit(seen), block = blue(seen);
        String line = what + ": picture " + said(pic) + ", should be " + said(should.place()) + "; block " + said(block) + ", should be " + said(should.blockInFilm());
        h.look.info(line);
        if (!near(pic, should.place()) || !near(block, should.blockInFilm())) throw new AssertionError(line);
    }

    /** The paused preview at these moments, a step for each: it lies as it should, at once or within eight more seconds. */
    Bitmap[] lie(String name, long[] at, View4[] was, java.util.function.UnaryOperator<View4> how) throws Exception {
        Bitmap[] b = new Bitmap[at.length];
        for (int i = 0; i < at.length; i++) {
            int k = i;
            View4 should = how.apply(was[i]);
            b[i] = h.preview(at[i], name);
            for (int go = 0; go < 4 && !(near(lit(b[i]), should.place()) && near(blue(b[i]), should.blockInFilm())); go++) {
                h.look.info(name + " at " + at[i] + " ms is not yet so: block " + said(blue(b[i])) + ", should be " + said(should.blockInFilm()));
                Look.sleep(2000);
                b[i] = now(name + "-later-" + at[i]);
            }
            h.look.step(name + "-" + at[i], () -> lies(name + "-" + at[k], b[k], should));
        }
        return b;
    }

    private static boolean near(RectF a, RectF b) {
        float e = 0.025f;
        return a != null && Math.abs(a.left - b.left) < e && Math.abs(a.top - b.top) < e && Math.abs(a.right - b.right) < e && Math.abs(a.bottom - b.bottom) < e;
    }

    // ── the eye: which frame it is ───────────────────────────────────────

    static final class Frame {
        final char film;
        final double number;

        Frame(char film, double number) { this.film = film; this.number = number; }

        boolean is(Frame o, double slack) { return film != '-' && film == o.film && Math.abs(number - o.number) <= slack; }

        @Override public String toString() { return film == '-' ? "no film" : String.format(Locale.US, "%s frame %.1f", film, number); }
    }

    /** Read from a picture that is neither turned nor cut. The middle of a block's two sides holds when compression softens both. */
    static Frame read(Bitmap picture) {
        Bitmap b = Bitmap.createScaledBitmap(picture.copy(Bitmap.Config.ARGB_8888, false), 640, 360, true);
        double a = left(b, 130, 230, false), other = left(b, 30, 115, true);
        if (a >= 0 && other < 0) return new Frame('A', (a - 20) / 2);
        if (other >= 0 && a < 0) return new Frame('B', (460 - other) / 2);
        return new Frame('-', 0);
    }

    private static double left(Bitmap b, int top, int bottom, boolean blue) {
        int first = -1, last = -1;
        int[] col = new int[bottom - top];
        for (int x = 0; x < 640; x++) {
            b.getPixels(col, 0, 1, x, top, 1, bottom - top);
            int n = 0;
            for (int p : col) if ((blue ? Color.blue(p) - Color.red(p) : Color.red(p) - Color.blue(p)) > 60) n++;
            if (n > col.length / 2) { if (first < 0) first = x; last = x; }
        }
        return first < 0 || last - first < 100 || last - first > 140 ? -1 : (first + last + 1) / 2.0 - 60;
    }

    /**
     * What must show at this moment. After a clip's own pass a loop starts again from its first frame, a ping-pong goes back from its last
     * and then forward again, a still stays on its last. Before the pass a ping-pong comes back to the first frame, a still is the first.
     */
    Frame due(double ms) {
        int n = clips(), i = 0;
        double at = 0;
        while (i < n - 1 && ms >= at + length(timeline().getClip(i))) at += length(timeline().getClip(i++));
        Clip c = timeline().getClip(i);
        double pass = pass(c), in = ms - at - c.getLoopBeforeMs(), own = in;
        if (in >= pass || in < 0) {
            double past = in < 0 ? -in : in - pass;
            boolean back = (long) (past / pass) % 2 == 0;
            double leg = past % pass;
            if (c.getLoopMode() == Clip.LOOP_MODE_STILL) own = in < 0 ? 0 : pass - 1;
            else if (c.getLoopMode() == Clip.LOOP_MODE_PING_PONG) own = in < 0 == back ? leg : pass - leg;
            else own = in < 0 ? c.getLoopBeforeMs() + in : leg;
            own = Math.max(0, Math.min(own, pass - 1));
        }
        return new Frame(isA(c) ? 'A' : 'B', Math.floor((c.getInPointMs() + own * c.getSpeedMultiplier()) * FPS / 1000 + 0.02));
    }

    /** The film's part of the screen as it is, nothing moved. */
    Bitmap now(String name) throws Exception {
        Rect on = Look.placeNow((View) Look.get(h.a, "overlayLayer"));
        RectF c = (RectF) Look.call(h.a, "computeCanvasRect");
        Bitmap screen = Look.ins().getUiAutomation().takeScreenshot().copy(Bitmap.Config.ARGB_8888, false);
        Bitmap b = Bitmap.createScaledBitmap(Bitmap.createBitmap(screen, on.left + Math.round(c.left), on.top + Math.round(c.top),
                Math.round(c.width()), Math.round(c.height())), StateWalkMaskHand.W, StateWalkMaskHand.H, true);
        try (FileOutputStream o = new FileOutputStream(new File(h.look.dir, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        return b;
    }

    /** What the screen shows once it is the frame due, or after eight more seconds: slow is not wrong. */
    Bitmap settled(Bitmap first, String name, double at, double slack) throws Exception {
        Bitmap b = first;
        for (int i = 0; i < 4 && !read(b).is(due(at), slack); i++) {
            h.look.info(name + " at " + Math.round(at) + " ms: " + read(b) + " and not yet " + due(at));
            Look.sleep(2000);
            b = now(name + "-later-" + Math.round(at));
        }
        return b;
    }

    /** The paused preview at this moment once it is the picture wanted, or after eight more seconds: slow is not wrong. */
    Bitmap like(long at, String name, Bitmap want) throws Exception {
        Bitmap b = h.preview(at, name);
        for (int i = 0; i < 4 && StateWalkMaskHand.off(b, want) > 0.02; i++) {
            h.look.info(name + " at " + at + " ms: not yet the picture wanted, differs on " + Math.round(StateWalkMaskHand.off(b, want) * 1000) / 10.0 + "%");
            Look.sleep(2000);
            b = now(name + "-later-" + at);
        }
        return b;
    }

    void isDue(String name, Bitmap b, double at, double slack) {
        String line = name + " at " + Math.round(at) + " ms: " + read(b) + ", due " + due(at);
        h.look.info(line);
        if (!read(b).is(due(at), slack)) throw new AssertionError(line);
    }

    /** The paused preview at these moments, each the frame due, a step for each. */
    Bitmap[] previews(String name, double slack, long... at) throws Exception {
        Bitmap[] b = new Bitmap[at.length];
        for (int i = 0; i < at.length; i++) {
            int k = i;
            b[i] = settled(h.preview(at[i], name), name, at[i], slack);
            h.look.step(name + "-" + at[i], () -> isDue(name, b[k], at[k], slack));
        }
        return b;
    }

    /** The film's frames at these moments, each the frame due; its pictures were saved by {@link StateWalkMaskHand#filmIsThePreview}. */
    void filmIsDue(String film, String name, double slack, long... at) throws Exception {
        android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
        try {
            if (film.startsWith("content:")) r.setDataSource(Look.app(), Uri.parse(film));
            else r.setDataSource(film.startsWith("file:") ? Uri.parse(film).getPath() : film);
            for (long ms : at) h.look.step(name + "-" + ms, () -> isDue(name, r.getFrameAtTime(ms * 1000, android.media.MediaMetadataRetriever.OPTION_CLOSEST), ms, slack));
        } finally { r.release(); }
    }
}
