package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.RectF;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.SeekBar;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.BlendModes;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Transition;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * STATE walk, titles, transitions, keys and the range of an export: what the StateWalkTitle, StateWalkTransition, StateWalkKeys and
 * StateWalkRange tests do, on top of {@link StateWalkMaskHand} and the two filmed clips of {@link StateWalkFilmHand}. The buttons are
 * the screen's own.
 */
final class StateWalkTitleHand {
    static final int W = StateWalkMaskHand.W, H = StateWalkMaskHand.H;

    final StateWalkMaskHand h;
    final StateWalkFilmHand f;
    final StateWalkShapeHand s;

    StateWalkTitleHand(StateWalkMaskHand h) {
        this.h = h;
        f = new StateWalkFilmHand(h);
        s = new StateWalkShapeHand(h);
    }

    // ── the project ──────────────────────────────────────────────────────

    /** Film A, 4 s, then film B, 3 s; a yellow picture that stands, low in the stack, and a green one over all that goes from left to right, mixed in with Multiply. */
    static FaditorProject films(String name, float y, float size, long from, long to) throws Exception {
        FaditorProject p = StateWalkFilmHand.project(name);
        for (TextOverlayItem o : new ArrayList<>(p.getTimeline().getTextOverlays())) p.getTimeline().removeTextOverlay(o);
        StateWalkMaskHand.picture(p, "still", StateWalkMaskHand.YELLOW, 0.5f, y, size, 1, from, to);
        TextOverlayItem moving = StateWalkMaskHand.picture(p, "moving", StateWalkMaskHand.GREEN, 0.2f, y, size, 9, from, to);
        StateWalkMaskHand.slides(moving, StateWalkMaskHand.X, 0.2f, 0.8f);
        moving.setOverlayBlendMode(BlendModes.MULTIPLY);
        return p;
    }

    /** White words between the two pictures. */
    static void title(FaditorProject p, String words, float y, float size, long from, long to) {
        TextOverlayItem o = new TextOverlayItem(words, 0xFFFFFFFF, 0.5f, y, size, 0f);
        o.setName(words);
        o.setLayerId(words);
        o.setTimeRange(from, to);
        p.getTimeline().addTextOverlay(o);
        p.getTimeline().getOrCreateTrackFlags(words).zIndex = 5;
    }

    // ── titles ───────────────────────────────────────────────────────────

    /** The strip's Text at this moment, the words typed, the drawer closed. The new title is given back. */
    TextOverlayItem addTitle(long at, String words) throws Exception {
        List<TextOverlayItem> had = new ArrayList<>(h.project().getTimeline().getTextOverlays());
        h.letGo();
        h.playhead(at);
        s.tool(R.id.tool_text);
        Look.sleep(2500);
        type(words);
        h.look.shot("typed");
        h.letGo();
        for (TextOverlayItem o : h.project().getTimeline().getTextOverlays()) {
            if (had.contains(o)) continue;
            h.look.info("the new title says \"" + o.getText() + "\", " + o.getStartMs() + "-" + o.getEndMs());
            if (!words.equals(o.getText())) throw new AssertionError("typed \"" + words + "\", the title says \"" + o.getText() + "\"");
            return o;
        }
        throw new AssertionError("Text made no title");
    }

    /** Keys pressed one after the other, into whatever has the cursor. */
    void type(String words) {
        Look.ins().sendStringSync(words);
        Look.sleep(1200);
    }

    private boolean drawerUp() {
        boolean[] up = {false};
        Look.main(() -> {
            com.fadcam.ui.faditor.tools.ObjectDrawer d = (com.fadcam.ui.faditor.tools.ObjectDrawer) Look.get(h.a, "objectDrawer");
            up[0] = d != null && d.isShowing();
        });
        return up[0];
    }

    private boolean opens() {
        for (int i = 0; i < 20 && !drawerUp(); i++) Look.sleep(200);
        return drawerUp();
    }

    /** An object's drawer on this tab: chosen by a tap on it, opened by another; where that did nothing, by a double tap. Which it was is told. */
    void drawer(TextOverlayItem o, float x, float y, String tab) throws Exception {
        h.choose(o.getId(), x, y);
        Look.sleep(1500);
        String by = "a tap";
        if (!opens()) h.touchPicture(x, y);
        for (int go = 1; go <= 3 && !opens(); go++) {
            by = "double tap " + go;
            h.touchPicture(x, y);
            Look.sleep(90);
            h.touchPicture(x, y);
        }
        h.look.info("the drawer of \"" + o.getName() + "\" " + (drawerUp() ? "opened by " + by : "did not open"));
        if (!drawerUp()) { h.look.shot("no-drawer"); throw new AssertionError("its drawer did not open"); }
        Look.sleep(900);
        h.tab(tab);
        Look.sleep(1500);
    }

    /** The motion button, one of its pictures and what it goes by; the panel closes with the picture. */
    void motion(String by, String kind) throws Exception {
        h.pressInDrawer("Motion");
        View unit = h.look.want(by, 6000);
        h.look.tap(unit);
        h.look.shot("motion-" + kind);
        h.look.tap(h.look.want(kind, 6000));
        Look.sleep(1500);
    }

    /** Where white words stand between these heights, in shares of the film; null when there are none. The number of white points is in {@link #white}. */
    static RectF words(Bitmap b, float top, float bottom) {
        int l = W, r = -1, t = H, u = -1;
        for (int y = Math.round(top * H); y < bottom * H; y++) for (int x = 0; x < W; x++) {
            if (!isWhite(b.getPixel(x, y))) continue;
            l = Math.min(l, x); r = Math.max(r, x + 1); t = Math.min(t, y); u = Math.max(u, y + 1);
        }
        return r < 0 ? null : new RectF(l / (float) W, t / (float) H, r / (float) W, u / (float) H);
    }

    static int white(Bitmap b, float top, float bottom) {
        int n = 0;
        for (int y = Math.round(top * H); y < bottom * H; y++) for (int x = 0; x < W; x++) if (isWhite(b.getPixel(x, y))) n++;
        return n;
    }

    private static boolean isWhite(int p) { return Math.min(Color.red(p), Math.min(Color.green(p), Color.blue(p))) > 170; }

    /** A layer cut in two at this moment by the strip's Split. */
    void splitLayer(TextOverlayItem o, long at) {
        int had = h.project().getTimeline().getTextOverlays().size();
        h.letGo();
        h.playhead(at);
        Look.main(() -> f.strip().selectLayerItemById(o.getId()));
        h.tool("Split");
        int now = h.project().getTimeline().getTextOverlays().size();
        if (now != had + 1) throw new AssertionError("Split made " + now + " layers of " + had);
    }

    // ── keys, in the drawer's Transform tab ──────────────────────────────

    private SeekBar bar(String row) {
        return (SeekBar) h.look.waitFor("the slider " + row, v -> v instanceof SeekBar && Look.says(v, row, true), 6000);
    }

    /** The diamond in the row of this slider. */
    View diamond(String row) {
        View[] d = {null};
        SeekBar b = bar(row);
        String name = Look.app().getString(R.string.desc_keyframe_toggle);
        Look.main(() -> {
            d[0] = Look.firstIn((View) b.getParent(), v -> Look.says(v, name, true));
            if (d[0] != null) d[0].requestRectangleOnScreen(new Rect(0, 0, d[0].getWidth(), d[0].getHeight()), true);
        });
        if (d[0] == null) throw new AssertionError("no diamond in the row " + row);
        Look.sleep(500);
        return d[0];
    }

    /** The slider's knob pulled along by this share of its length. */
    void pull(String row, float by) {
        SeekBar b = bar(row);
        Rect r = Look.placeNow(b);
        float wide = r.width() - b.getPaddingLeft() - b.getPaddingRight(), x = r.left + b.getPaddingLeft() + wide * b.getProgress() / b.getMax();
        Look.swipe(x, r.exactCenterY(), x + by * wide, r.exactCenterY(), 900);
        Look.sleep(1200);
    }

    /** The diamond held, and a curve picked. */
    void curve(String row, String name) throws Exception {
        h.look.hold(diamond(row), 1000, null);
        View tile = h.look.want(name, 6000);
        h.look.shot("curves");
        h.look.tap(tile);
        Look.sleep(1200);
    }

    // ── the transitions bar ──────────────────────────────────────────────

    List<Transition> transitions() { return h.project().getTimeline().getTransitions(); }

    String kinds() {
        StringBuilder b = new StringBuilder();
        for (Transition t : transitions()) {
            b.append(t.type).append(t.glTransitionId == null ? "" : " " + t.glTransitionId).append(' ').append(t.durationMs).append(" ms at ").append(t.clipIndex)
                    .append(t.squeeze ? " squeezed; " : "; ");
        }
        return b + "film " + h.project().getTimeline().getTotalDurationMs() + " ms";
    }

    boolean card() {
        boolean[] up = {false};
        Look.main(() -> {
            View v = h.a.findViewById(R.id.transition_inspector);
            up[0] = (Boolean) Look.get(h.a, "transitionPanelOpen") && v.isShown();
        });
        return up[0];
    }

    /** A transition's own card, by a double tap on it. */
    void openCard(int transition) {
        h.letGo();
        com.fadcam.ui.faditor.model.Timeline t = h.project().getTimeline();
        h.playhead(t.getClipStartMs(transitions().get(transition).clipIndex + 1) + transitions().get(transition).durationMs / 2);
        for (int go = 0; go < 2 && !card(); go++) {
            float[] at = new float[2];
            Look.main(() -> {
                EditorTimelineView strip = f.strip();
                try {
                    java.lang.reflect.Method m = EditorTimelineView.class.getDeclaredMethod("getTransitionRect", int.class, float.class);
                    m.setAccessible(true);
                    RectF r = (RectF) m.invoke(strip, transition, 6 * StateWalkShapeHand.dp());
                    int[] on = new int[2];
                    strip.getLocationOnScreen(on);
                    at[0] = on[0] + r.centerX() - (Float) Look.get(strip, "scrollOffsetPx");
                    at[1] = on[1] + ((RectF) ((List<?>) Look.get(strip, "segRects")).get(0)).centerY();
                } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
            });
            Look.doubleTapAt(at[0], at[1]);
            Look.sleep(2000);
        }
        if (!card()) throw new AssertionError("a double tap on the transition did not open its card");
    }

    void closeCard() {
        if ((Boolean) Look.get(h.a, "transitionPanelOpen")) h.look.tap(h.a.findViewById(R.id.transition_panel_close));
        Look.sleep(1200);
    }

    /** One of the open bar's cards by its button. */
    void press(int id) { h.press(h.a.findViewById(id)); Look.sleep(1500); }

    /** A value of the card touched, and a line of the list it opens. */
    void choose(int value, String line) throws Exception {
        press(value);
        h.look.shot("list");
        h.look.tap(line.endsWith(":") ? h.look.wantPart(line, 6000) : h.look.want(line, 6000));
        Look.sleep(1500);
    }

    // ── the eye ──────────────────────────────────────────────────────────

    /** The paused preview, given time first: after a jump the emulator shows the film's last picture for some seconds more. */
    Bitmap see(long ms, String name) throws Exception {
        h.letGo();
        h.playhead(ms);
        Look.sleep(2000);
        return h.preview(ms, name);
    }

    Bitmap[] sees(String name, long... at) throws Exception {
        Bitmap[] b = new Bitmap[at.length];
        for (int i = 0; i < at.length; i++) b[i] = see(at[i], name);
        return b;
    }

    /** Our FFmpeg is an ARM library: it dies translated, and the export of a part ends with it. */
    static boolean partsCanBeMade() { return !android.os.Build.SUPPORTED_ABIS[0].startsWith("x86"); }

    void save(Bitmap b, String name) throws Exception {
        try (FileOutputStream o = new FileOutputStream(new File(h.look.dir, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
    }

    /** A picture without its layers: they stand below 0.7, where the films have nothing but their upright bars. */
    static Bitmap filmOnly(Bitmap b) {
        Bitmap c = b.copy(Bitmap.Config.ARGB_8888, true);
        int[] row = new int[W];
        c.getPixels(row, 0, W, 0, 123, W, 1);
        for (int y = 124; y < H; y++) c.setPixels(row, 0, W, 0, y, W, 1);
        return c;
    }

    /** What differs above this height only. */
    static double offAbove(Bitmap a, Bitmap b, float bottom) {
        int rows = Math.round(bottom * H);
        Bitmap x = Bitmap.createScaledBitmap(Bitmap.createBitmap(a, 0, 0, W, rows), W, H, false), y = Bitmap.createScaledBitmap(Bitmap.createBitmap(b, 0, 0, W, rows), W, H, false);
        return StateWalkMaskHand.off(x, y);
    }

    static String pct(double share) { return Math.round(share * 1000) / 10.0 + "%"; }

    /** Export, what {@code choose} does in its sheet, Export now, and the finished film. */
    String export(String name, Look.Body choose) throws Exception {
        List<?> films = (List<?>) Look.get(h, "films");
        h.letGo();
        int had = films.size();
        openExport();
        choose.run();
        h.look.shot("export-" + name);
        h.press(h.look.want("Export now", 8000));
        h.look.waitFor("Export complete", v -> Look.says(v, "Export complete", false), 400_000);
        for (int i = 0; i < 40 && films.size() == had; i++) Look.sleep(250);
        if (films.size() == had) throw new AssertionError("the film was finished, but where it is was not said");
        Look.back();
        Look.sleep(1500);
        return (String) films.get(films.size() - 1);
    }

    void openExport() {
        h.look.tap(h.a.findViewById(R.id.btn_export));
        h.look.want("Export now", 15_000);
        Look.sleep(800);
    }

    /**
     * The film is these previews, and as long as it should be; it begins {@code from} ms into the project. One frame earlier or later
     * is let pass, as a fast blend moves many points a frame.
     */
    void film(String film, String name, long from, long length, long[] at, Bitmap[] seen) throws Exception {
        List<String> wrong = new ArrayList<>();
        long is = StateWalkMaskHand.length(film);
        h.look.info(name + ": the film is " + is + " ms, should be " + length);
        if (Math.abs(is - length) > 120) wrong.add("the film is " + is + " ms long, should be " + length);
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            if (film.startsWith("content:")) r.setDataSource(Look.app(), Uri.parse(film));
            else r.setDataSource(film.startsWith("file:") ? Uri.parse(film).getPath() : film);
            for (int i = 0; i < at.length; i++) {
                double least = 2;
                int by = 0;
                Bitmap best = null;
                StringBuilder all = new StringBuilder();
                for (int k = -1; k <= 1; k++) {
                    long us = (at[i] - from) * 1000 + k * 33_333L;
                    if (us < 0 || us > is * 1000) continue;
                    Bitmap b = r.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST);
                    if (b == null) continue;
                    b = Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), W, H, true);
                    double off = StateWalkMaskHand.off(b, seen[i]);
                    all.append(k).append(": ").append(pct(off)).append("  ");
                    if (off < least) { least = off; by = k; best = b; }
                }
                if (best == null) { wrong.add("no picture at " + at[i]); continue; }
                save(best, name + "-film-" + at[i]);
                h.look.info(name + " at " + at[i] + " ms: film against preview, by frames beside it: " + all);
                if (least > StateWalkMaskHand.SAME) wrong.add("at " + at[i] + " ms the film differs from the preview on " + pct(least) + " (frame " + by + ")");
            }
        } finally { r.release(); }
        if (!wrong.isEmpty()) throw new AssertionError(name + ": " + wrong);
    }

    void film(String film, String name, long[] at, Bitmap[] seen) throws Exception {
        film(film, name, 0, h.project().getTimeline().getTotalDurationMs(), at, seen);
    }

    /** One step for each moment: the same picture as before. */
    void same(String name, long[] at, Bitmap[] seen, Bitmap[] want) {
        for (int i = 0; i < at.length; i++) {
            int k = i;
            h.look.step(name + "-" + at[i], () -> h.same(name + " at " + at[k], seen[k], want[k]));
        }
    }
}
