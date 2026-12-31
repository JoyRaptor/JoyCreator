package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.RectF;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;
import android.widget.SeekBar;

import com.fadcam.R;
import com.fadcam.ui.faditor.tools.ObjectDrawer;
import com.fadcam.ui.faditor.transcript.TranscriptPanelView;
import com.fadcam.ui.faditor.transform.TransformOverlayView;
import com.google.android.material.slider.Slider;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * STATE walk, looks and layers: what the StateWalkFilter, StateWalkClipEffect, StateWalkPip, StateWalkCaption and StateWalkFrame tests
 * do, on top of {@link StateWalkMaskHand} and the filmed clips of {@link StateWalkShapeHand}. The buttons are the screen's own.
 */
final class StateWalkEditHand {
    static final int W = StateWalkMaskHand.W, H = StateWalkMaskHand.H;

    final StateWalkMaskHand h;
    final StateWalkShapeHand s;

    StateWalkEditHand(StateWalkMaskHand h) {
        this.h = h;
        s = new StateWalkShapeHand(h);
    }

    // ── what is pressed ──────────────────────────────────────────────────

    void oneStep(int before) {
        if (h.steps() != before + 1) throw new AssertionError((h.steps() - before) + " steps, not one");
    }

    /** The Filter sheet for a clip of the film, the playhead standing on it. */
    void filterSheet(int clip, long at) {
        s.choose(clip);
        h.playhead(at);
        s.tool(R.id.tool_filter);
        h.look.want("Exposure", 6000);
        Look.sleep(1000);
    }

    /** A line or chip of the open sheet. */
    void inSheet(String says) {
        View strip = h.a.getWindow().getDecorView();
        View v = h.look.waitFor("\"" + says + "\" in the sheet", x -> x.getRootView() != strip && Look.says(x, says, true), 6000);
        h.press(v);
        Look.sleep(900);
    }

    /** One of the sheet's sliders pulled to this value, or near it: the value it got is given back. */
    float pullInSheet(String row, float to) {
        Slider bar = (Slider) h.look.waitFor("the slider " + row, x -> x instanceof Slider && Look.says(x, row, true), 6000);
        Look.main(() -> bar.requestRectangleOnScreen(new Rect(0, 0, bar.getWidth(), bar.getHeight()), true));
        Look.sleep(700);
        Rect r = Look.placeNow(bar);
        float from = r.left + bar.getTrackSidePadding(), wide = bar.getTrackWidth(), all = bar.getValueTo() - bar.getValueFrom();
        Look.swipe(from + wide * (bar.getValue() - bar.getValueFrom()) / all, r.exactCenterY(), from + wide * (to - bar.getValueFrom()) / all, r.exactCenterY(), 700);
        Look.sleep(900);
        h.look.info(row + " stands at " + bar.getValue());
        if (Math.abs(bar.getValue() - to) > 0.15f * all) throw new AssertionError(row + " pulled to " + to + " stands at " + bar.getValue());
        return bar.getValue();
    }

    private ObjectDrawer drawer() { return (ObjectDrawer) Look.get(h.a, "objectDrawer"); }

    boolean drawerUp() {
        boolean[] up = {false};
        Look.main(() -> { ObjectDrawer d = drawer(); up[0] = d != null && d.isShowing(); });
        return up[0];
    }

    /** The strip's Adjust for a clip of the film, the playhead standing on it. */
    void effects(int clip, long at) {
        s.choose(clip);
        h.playhead(at);
        s.tool(R.id.tool_adjustment);
        if (!drawerUp()) throw new AssertionError("Adjust opened no drawer");
        h.tab("Effects");
    }

    /** "+ Add effect" and the picture of this one. */
    void addEffect(String name) throws Exception {
        h.pressInDrawer(Look.app().getString(R.string.faditor_fx_add));
        View[] tile = {null};
        for (int i = 0; i < 20 && tile[0] == null; i++) {
            Look.sleep(300);
            Look.main(() -> tile[0] = Look.firstIn(drawer(), v -> v.getContentDescription() != null && v.getContentDescription().toString().startsWith(name + ": ")));
        }
        if (tile[0] == null) throw new AssertionError("no picture of the effect " + name);
        Look.main(() -> tile[0].requestRectangleOnScreen(new Rect(0, 0, tile[0].getWidth(), tile[0].getHeight()), true));
        Look.sleep(900);
        h.look.shot("picker-" + name);
        h.look.tap(tile[0]);
        Look.sleep(1500);
    }

    /** A slider of the drawer pulled once to this share of its length. */
    void pullInDrawer(String row, float share) {
        SeekBar[] bar = {null};
        Look.main(() -> bar[0] = (SeekBar) Look.firstIn(drawer(), x -> x instanceof SeekBar && Look.says(x, row, true)));
        if (bar[0] == null) throw new AssertionError("no slider " + row);
        SeekBar b = bar[0];
        Look.main(() -> b.requestRectangleOnScreen(new Rect(0, 0, b.getWidth(), b.getHeight()), true));
        Look.sleep(700);
        Rect r = Look.placeNow(b);
        float from = r.left + b.getPaddingLeft(), wide = r.width() - b.getPaddingLeft() - b.getPaddingRight();
        Look.swipe(from + wide * b.getProgress() / b.getMax(), r.exactCenterY(), from + wide * share, r.exactCenterY(), 900);
        Look.sleep(1200);
        float is = b.getProgress() / (float) b.getMax();
        h.look.info(row + " stands at " + is + " of its length");
        if (Math.abs(is - share) > 0.12f) throw new AssertionError(row + " pulled to " + share + " stands at " + is);
    }

    // ── the handles of a video overlay ───────────────────────────────────

    private TransformOverlayView handles() {
        TransformOverlayView v = (TransformOverlayView) Look.get(h.a, "transformOverlay");
        if (v == null || !v.isShown()) throw new AssertionError("no handles stand round it");
        return v;
    }

    /** Its four corners as the handles have them, x and y in turn from the top left on, in shares of the film. */
    float[] corners() { return inFilm("quad", 4); }

    /** A quick pull: few steps, the first a long one, so that a slow emulator does not make a hold of it (a hold opens the ring). */
    void pull(float x0, float y0, float x1, float y1) {
        float[] p = new float[4];
        Look.main(() -> {
            int[] on = new int[2];
            ((View) Look.get(h.a, "overlayLayer")).getLocationOnScreen(on);
            RectF c = canvas();
            for (int i = 0; i < 2; i++) {
                p[i * 2] = on[0] + c.left + (i == 0 ? x0 : x1) * c.width();
                p[i * 2 + 1] = on[1] + c.top + (i == 0 ? y0 : y1) * c.height();
            }
        });
        long t = android.os.SystemClock.uptimeMillis();
        Look.touch(t, android.view.MotionEvent.ACTION_DOWN, p[0], p[1]);
        for (float k : new float[]{0.45f, 0.6f, 0.75f, 0.9f, 1, 1}) Look.touch(t, android.view.MotionEvent.ACTION_MOVE, p[0] + (p[2] - p[0]) * k, p[1] + (p[3] - p[1]) * k);
        Look.touch(t, android.view.MotionEvent.ACTION_UP, p[2], p[3]);
        Look.sleep(1500);
    }

    float[] turnHandle() { return inFilm("rotateHandle", 1); }

    private float[] inFilm(String field, int points) {
        float[] p = new float[points * 2];
        Look.main(() -> {
            TransformOverlayView v = handles();
            float[] is = (float[]) Look.get(v, field);
            int[] at = new int[2], on = new int[2];
            v.getLocationOnScreen(at);
            ((View) Look.get(h.a, "overlayLayer")).getLocationOnScreen(on);
            RectF c = canvas();
            for (int i = 0; i < points; i++) {
                p[i * 2] = (is[i * 2] + at[0] - on[0] - c.left) / c.width();
                p[i * 2 + 1] = (is[i * 2 + 1] + at[1] - on[1] - c.top) / c.height();
            }
        });
        return p;
    }

    /** On the main thread. */
    private RectF canvas() {
        try {
            java.lang.reflect.Method m = h.a.getClass().getDeclaredMethod("computeCanvasRect");
            m.setAccessible(true);
            return (RectF) m.invoke(h.a);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    static float[] middle(float[] corners) {
        return new float[]{(corners[0] + corners[2] + corners[4] + corners[6]) / 4, (corners[1] + corners[3] + corners[5] + corners[7]) / 4};
    }

    /** The length of its upper side, in widths of the film (which is 16 by 9). */
    static float wide(float[] corners) { return (float) Math.hypot(corners[2] - corners[0], (corners[3] - corners[1]) * 9 / 16); }

    static float turned(float[] corners) { return (float) Math.toDegrees(Math.atan2((corners[3] - corners[1]) * 9 / 16, corners[2] - corners[0])); }

    static RectF round(float[] corners) {
        RectF r = new RectF(9, 9, -9, -9);
        for (int i = 0; i < 4; i++) r.set(Math.min(r.left, corners[i * 2]), Math.min(r.top, corners[i * 2 + 1]), Math.max(r.right, corners[i * 2]), Math.max(r.bottom, corners[i * 2 + 1]));
        return r;
    }

    /** What is not the flat blue film, in shares of the film; null when nothing is. A row or column counts from three such points on. */
    static RectF notBlue(Bitmap b) {
        int[] xs = new int[W], ys = new int[H];
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            int p = b.getPixel(x, y), q = StateWalkMaskHand.BLUE;
            if (Math.abs(Color.red(p) - Color.red(q)) + Math.abs(Color.green(p) - Color.green(q)) + Math.abs(Color.blue(p) - Color.blue(q)) > 90) { xs[x]++; ys[y]++; }
        }
        int l = W, r = -1, t = H, u = -1;
        for (int x = 0; x < W; x++) if (xs[x] >= 3) { l = Math.min(l, x); r = x + 1; }
        for (int y = 0; y < H; y++) if (ys[y] >= 3) { t = Math.min(t, y); u = y + 1; }
        return r < 0 || u < 0 ? null : new RectF(l / (float) W, t / (float) H, r / (float) W, u / (float) H);
    }

    /** What reaches past the film's edge cannot be seen: there it ends at the edge. */
    void standsWhereItsHandlesWere(String name, Bitmap seen, float[] corners) {
        RectF is = notBlue(seen), want = round(corners);
        want.set(Math.max(0, want.left), Math.max(0, want.top), Math.min(1, want.right), Math.min(1, want.bottom));
        String line = name + ": it stands at " + StateWalkShapeHand.said(is) + ", its handles stood at " + StateWalkShapeHand.said(want);
        h.look.info(line);
        float e = 0.025f;
        if (is == null || Math.abs(is.left - want.left) > e || Math.abs(is.top - want.top) > e || Math.abs(is.right - want.right) > e || Math.abs(is.bottom - want.bottom) > e) {
            throw new AssertionError(line);
        }
    }

    // ── words ────────────────────────────────────────────────────────────

    /** A word in the open transcript held down: its own drawer comes. */
    void holdWord(int word) throws Exception {
        TranscriptPanelView list = h.a.findViewById(R.id.transcript_view);
        for (int i = 0; i < 20 && ((float[]) Look.get(list, "wordX")).length <= word; i++) Look.sleep(300);
        float[] at = new float[2];
        Look.main(() -> {
            if (!list.isShown() || ((float[]) Look.get(list, "wordX")).length <= word) return;
            int[] on = new int[2];
            list.getLocationOnScreen(on);
            at[0] = on[0] + ((float[]) Look.get(list, "wordX"))[word] + ((float[]) Look.get(list, "wordW"))[word] / 2;
            at[1] = on[1] + ((float[]) Look.get(list, "wordY"))[word] + (Float) Look.get(list, "lineHeight") / 2 - (Integer) Look.get(list, "scrollY");
        });
        if (at[0] == 0) throw new AssertionError("the transcript does not show word " + word);
        long t = android.os.SystemClock.uptimeMillis();
        Look.touch(t, android.view.MotionEvent.ACTION_DOWN, at[0], at[1]);
        Look.sleep(1200);
        Look.touch(t, android.view.MotionEvent.ACTION_UP, at[0], at[1]);
        Look.sleep(1800);
        h.look.shot("word-drawer");
    }

    /** One of the styles in the row under the picture. */
    void style(String id) throws Exception {
        ViewGroup row = h.a.findViewById(R.id.caption_style_row);
        View[] chip = {null};
        Look.main(() -> chip[0] = Look.firstIn(row, v -> id.equals(v.getTag())));
        if (chip[0] == null || !chip[0].isShown()) throw new AssertionError("the style " + id + " is not on the screen");
        h.press(chip[0]);
        Look.sleep(1500);
        h.look.shot("style-" + id);
    }

    // ── export ───────────────────────────────────────────────────────────

    /** After a finished export the phone's own status bar may lie over the Export button and take the tap: said, and pressed once more. */
    private void tapExport(String name) throws Exception {
        h.look.shot("before-export-" + name);
        h.look.tap(h.a.findViewById(R.id.btn_export));
        try {
            h.look.want("Export now", 8000);
        } catch (AssertionError none) {
            h.look.info(name + ": the first tap on Export opened nothing");
            h.look.tap(h.a.findViewById(R.id.btn_export));
            h.look.want("Export now", 15_000);
        }
    }

    /** {@link StateWalkMaskHand#export} for a walk that has exported before: see {@link #tapExport}. */
    String exportFilm(String name) throws Exception {
        List<?> films = (List<?>) Look.get(h, "films");
        h.letGo();
        int had = films.size();
        tapExport(name);
        h.press(h.look.want("Export now", 8000));
        h.look.waitFor("Export complete", v -> Look.says(v, "Export complete", false), 400_000);
        for (int i = 0; i < 40 && films.size() == had; i++) Look.sleep(250);
        h.look.shot("finished-" + name);
        if (films.size() == had) throw new AssertionError("the film was finished, but where it is was not said");
        Look.back();
        Look.sleep(1500);
        return String.valueOf(films.get(films.size() - 1));
    }

    /** Export, "Export single frame", its format, Export now, and the finished picture. The time stays as the sheet filled it in. */
    String exportFrame(String name, boolean jpg) throws Exception {
        List<?> films = (List<?>) Look.get(h, "films");
        h.letGo();
        int had = films.size();
        tapExport(name);
        Look.sleep(800);
        h.press(h.look.want(Look.app().getString(R.string.export_frame), 6000));
        Look.sleep(900);
        if (jpg) {
            h.press(h.look.want("PNG (no extra loss)", 6000));
            h.look.tap(h.look.want("JPG (smaller)", 6000));
        }
        View label = h.look.want(Look.app().getString(R.string.export_frame_time), 6000);
        Look.main(() -> label.requestRectangleOnScreen(new Rect(0, 0, label.getWidth(), label.getHeight() * 3), true));
        Look.sleep(600);
        h.look.shot("export-" + name);
        h.press(h.look.want("Export now", 8000));
        h.look.waitFor("Export complete", v -> Look.says(v, "Export complete", false), 240_000);
        for (int i = 0; i < 40 && films.size() == had; i++) Look.sleep(250);
        h.look.shot("finished-" + name);
        if (films.size() == had) throw new AssertionError("the picture was finished, but where it is was not said");
        Look.back();
        Look.sleep(1500);
        String at = String.valueOf(films.get(films.size() - 1));
        h.look.info(name + " was saved as " + at.substring(at.lastIndexOf('/') + 1));
        return at;
    }

    Bitmap picture(String path, String name) throws Exception {
        Bitmap b;
        if (path.startsWith("content:")) {
            try (java.io.InputStream in = Look.app().getContentResolver().openInputStream(Uri.parse(path))) { b = android.graphics.BitmapFactory.decodeStream(in); }
        } else b = android.graphics.BitmapFactory.decodeFile(path.startsWith("file:") ? Uri.parse(path).getPath() : path);
        if (b == null) throw new AssertionError("the saved picture cannot be opened");
        h.look.info(name + " is " + b.getWidth() + " by " + b.getHeight());
        if (Math.abs(b.getWidth() * 9 - b.getHeight() * 16) > 32) throw new AssertionError("the saved picture is " + b.getWidth() + " by " + b.getHeight());
        b = Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), W, H, true);
        save(b, name);
        return b;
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

    /** Without moving the playhead: the picture becomes this one, in eight seconds at most. */
    void becomes(String name, Bitmap want) throws Exception {
        h.letGo();
        Bitmap b = s.now(name);
        for (int i = 0; i < 8 && StateWalkMaskHand.off(b, want) > StateWalkMaskHand.SAME; i++) { Look.sleep(1000); b = s.now(name); }
        h.same(name + ", the playhead not moved", b, want);
    }

    void changed(String name, Bitmap seen, Bitmap from, double least) {
        double off = StateWalkMaskHand.off(seen, from);
        h.look.info(name + ": changed on " + pct(off));
        if (off < least) throw new AssertionError(name + ": changed on " + pct(off) + " only");
    }

    /** The drawer closed, the playhead not moved: the film as it is then. */
    Bitmap uncovered(String name) throws Exception {
        h.closeDrawer();
        Look.sleep(1500);
        return s.now(name);
    }

    /** The drawer again, for the clip that is chosen already. */
    void effectsAgain() {
        s.tool(R.id.tool_adjustment);
        if (!drawerUp()) throw new AssertionError("Adjust opened no drawer");
        h.tab("Effects");
    }

    /** The yellow picture low in the middle; what is above it is not looked at, as a look may make other things yellow. */
    void yellowStands(Bitmap seen) {
        Bitmap b = seen.copy(Bitmap.Config.ARGB_8888, true);
        new android.graphics.Canvas(b).drawRect(0, 0, W, 0.72f * H, new android.graphics.Paint());
        h.stands("the yellow picture", b, StateWalkMaskHand.YELLOW, 0.42f, 0.8f, 0.58f, 0.96f);
    }

    /** Without its finest lines: letter edges and the thin frame Studio draws round chosen words are no difference then. */
    static Bitmap soft(Bitmap b) {
        Bitmap small = b;
        for (int by = 2; by <= 8; by *= 2) small = Bitmap.createScaledBitmap(small, W / by, H / by, true);
        return Bitmap.createScaledBitmap(small, W, H, true);
    }

    /** Only what lies between these heights, drawn as large as a whole picture. */
    static Bitmap band(Bitmap b, float top, float bottom) {
        int t = Math.round(top * H);
        return Bitmap.createScaledBitmap(Bitmap.createBitmap(b, 0, t, W, Math.round(bottom * H) - t), W, H, true);
    }

    static String pct(double share) { return Math.round(share * 1000) / 10.0 + "%"; }

    void save(Bitmap b, String name) throws Exception {
        try (FileOutputStream o = new FileOutputStream(new File(h.look.dir, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
    }

    /**
     * The film is these previews, and as long as the project. One frame earlier or later is let pass: which of two frames a moment on
     * their border shows is not asked here. {@code top} to {@code bottom}: the part that is looked at once more by itself, where up
     * to {@code part} of the points may differ. {@code soft}: see {@link #soft}. The frames are given back.
     */
    Bitmap[] film(String film, String name, long[] at, Bitmap[] seen, float top, float bottom, double part, boolean soft) throws Exception {
        List<String> wrong = new ArrayList<>();
        Bitmap[] frames = new Bitmap[at.length];
        long is = StateWalkMaskHand.length(film), want = h.project().getTimeline().getTotalDurationMs();
        h.look.info(name + ": the film is " + is + " ms, the project " + want);
        if (Math.abs(is - want) > 150) wrong.add("the film is " + is + " ms long, the project " + want);
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            if (film.startsWith("content:")) r.setDataSource(Look.app(), Uri.parse(film));
            else r.setDataSource(film.startsWith("file:") ? Uri.parse(film).getPath() : film);
            for (int i = 0; i < at.length; i++) {
                double least = 2;
                StringBuilder all = new StringBuilder();
                for (int k = -1; k <= 1; k++) {
                    Bitmap b = r.getFrameAtTime(Math.max(0, at[i] * 1000 + k * 33_333L), MediaMetadataRetriever.OPTION_CLOSEST);
                    if (b == null) continue;
                    b = Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), W, H, true);
                    double off = soft ? StateWalkMaskHand.off(soft(b), soft(seen[i])) : StateWalkMaskHand.off(b, seen[i]);
                    all.append(k).append(": ").append(pct(off)).append("  ");
                    if (off < least) { least = off; frames[i] = b; }
                }
                if (frames[i] == null) { wrong.add("no picture at " + at[i]); continue; }
                save(frames[i], name + "-film-" + at[i]);
                Bitmap f = band(frames[i], top, bottom), p = band(seen[i], top, bottom);
                double there = soft ? StateWalkMaskHand.off(soft(f), soft(p)) : StateWalkMaskHand.off(f, p);
                h.look.info(name + " at " + at[i] + " ms: film against preview, by frames beside it: " + all + " and in the part looked at " + pct(there));
                if (least > StateWalkMaskHand.SAME) wrong.add("at " + at[i] + " ms the film differs from the preview on " + pct(least));
                if (there > part) wrong.add("at " + at[i] + " ms the part looked at differs on " + pct(there));
            }
        } finally { r.release(); }
        if (!wrong.isEmpty()) throw new AssertionError(name + ": " + wrong);
        return frames;
    }

    void film(String film, String name, long[] at, Bitmap[] seen) throws Exception { film(film, name, at, seen, 0, 1, StateWalkMaskHand.SAME, false); }

    /** One step for each moment: the same picture as before. */
    void same(String name, long[] at, Bitmap[] seen, Bitmap[] want) {
        for (int i = 0; i < at.length; i++) {
            int k = i;
            h.look.step(name + "-" + at[i], () -> h.same(name + " at " + at[k], seen[k], want[k]));
        }
    }
}
