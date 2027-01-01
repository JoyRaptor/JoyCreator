package com.fadcam.looks;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.RectF;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.SeekBar;

import androidx.core.content.ContextCompat;
import androidx.test.core.app.ActivityScenario;

import com.fadcam.R;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.export.ExportService;
import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.tools.ObjectDrawer;
import com.fadcam.ui.faditor.undo.UndoManager;

import cc.joycreator.fingers.FingerTime;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

/**
 * STATE walk, masks: the hand and the eye the StateWalkMask tests share. The project is made here and saved; from then on Studio is
 * worked by touches on its own buttons. What goes by the editor's own calls is not the thing under test: the playhead (as a
 * tap on a bookmark sets it), choosing what lies only on the timeline, and letting go, so that no handles stand in the picture.
 *
 * <p>How a mask is judged: the same moment is photographed with the object unmasked and without the object at all. Inside the mask
 * the first must show, outside it the second. That holds for whatever lies over or under it, blended or moving.</p>
 */
final class StateWalkMaskHand implements AutoCloseable {
    /** Share of the picture that may differ by more than {@link #LEVELS}: edges and the film's compression (as MotionOrderParityTest). */
    static final double SAME = 0.03;
    static final int LEVELS = 24;
    /** Pictures are compared at this size; a strip this wide on each side of the mask's own edge is not judged. */
    static final int W = 320, H = 180, EDGE = 3;
    static final int BLUE = 0xFF1040E0, RED = 0xFFE02020, YELLOW = 0xFFE0C020, GREEN = 0xFF40D060;

    final Look look;
    private final ProjectStorage storage = new ProjectStorage(Look.app());
    private final List<String> made = new ArrayList<>();
    private final List<String> films = new CopyOnWriteArrayList<>();
    private final boolean coached;
    private final BroadcastReceiver done = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String p = i.getStringExtra(ExportService.EXTRA_OUTPUT_PATH);
            if (p != null) films.add(p);
        }
    };
    private ActivityScenario<FaditorEditorActivity> scene;
    FaditorEditorActivity a;
    private String id;

    StateWalkMaskHand(String group) {
        look = new Look(group);
        // FFmpeg's ARM code ends the app on this emulator; the film itself does not need it.
        if (!"arm64-v8a".equals(android.os.Build.SUPPORTED_ABIS[0])) com.fadcam.ui.faditor.audio.LoudnessAnalyzer.disabledForTests = true;
        coached = ui().getBoolean("coachmark_item_gestures_shown", false);
        ui().edit().putBoolean("coachmark_item_gestures_shown", true).commit();
        ContextCompat.registerReceiver(Look.app(), done, new IntentFilter(ExportService.ACTION_EXPORT_COMPLETED), ContextCompat.RECEIVER_EXPORTED);
    }

    private static SharedPreferences ui() { return Look.app().getSharedPreferences("faditor_ui", Context.MODE_PRIVATE); }

    @Override public void close() {
        if (scene != null) scene.close();
        Look.app().unregisterReceiver(done);
        for (String p : made) storage.delete(p);
        ui().edit().putBoolean("coachmark_item_gestures_shown", coached).commit();
    }

    // ── the project ──────────────────────────────────────────────────────

    /** A 16:9 film of one blue picture. */
    static FaditorProject film(String name, long ms) throws Exception {
        FaditorProject p = new FaditorProject("TEST walk " + name);
        Clip c = new Clip(Uri.fromFile(flat("blue", BLUE)), 3_600_000);
        c.setImageClip(true);
        c.setOutPointMs(ms);
        p.getTimeline().addClip(c);
        p.setTrueLayerOrder(true);
        return p;
    }

    static File flat(String name, int colour) throws Exception {
        File f = new File(Look.app().getCacheDir(), "TEST-walk-" + name + ".png");
        Bitmap b = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888);
        b.eraseColor(colour);
        try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        return f;
    }

    /** A flat picture on its own lane; {@code size} is its share of the film's width and, being 16:9 too, of its height. */
    static TextOverlayItem picture(FaditorProject p, String name, int colour, float x, float y, float size, int z, long from, long to) throws Exception {
        TextOverlayItem o = TextOverlayItem.createImage(Uri.fromFile(flat(name, colour)).toString(), x, y, size);
        o.setName(name);
        o.setLayerId(name);
        o.setTimeRange(from, to);
        o.setCenter(x, y);
        p.getTimeline().addTextOverlay(o);
        p.getTimeline().getOrCreateTrackFlags(name).zIndex = z;
        return o;
    }

    /** It goes from here to there, evenly, over its whole length. */
    static void slides(TextOverlayItem o, String along, float from, float to) {
        o.getKeyframes().getOrCreate(along).put(0, from, Easing.LINEAR);
        o.getKeyframes().getOrCreate(along).put(o.getEndMs() - o.getStartMs(), to, Easing.LINEAR);
    }

    static final String X = KeyframeSet.X, INSIDE = "Show only inside the box";

    // ── in and out of Studio ─────────────────────────────────────────────

    void open(FaditorProject p) {
        if (!storage.save(p)) throw new AssertionError("the TEST project did not save");
        made.add(p.getId());
        open(p.getId());
    }

    private void open(String project) {
        if (scene != null) scene.close();
        id = project;
        scene = ActivityScenario.launch(new Intent(Look.app(), FaditorEditorActivity.class).putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, project));
        Look.sleep(6000);
        AtomicReference<FaditorEditorActivity> on = new AtomicReference<>();
        scene.onActivity(on::set);
        a = on.get();
        View[] later = {null};
        Look.main(() -> later[0] = Look.first(v -> Look.says(v, "Not now", true)));
        if (later[0] != null) look.tap(later[0]);
    }

    /** Out by Studio's own button at the top, and in again. */
    void leaveAndReopen() {
        try { AtTheTap.tell(look, a, a.findViewById(R.id.btn_close)); } catch (Exception e) { look.info("who gets the tap could not be told: " + e); }
        look.tap(a.findViewById(R.id.btn_close));
        for (int i = 0; i < 40 && !a.isFinishing(); i++) Look.sleep(100);
        if (!a.isFinishing()) throw new AssertionError("the button at the top did not leave Studio");
        Look.sleep(2000);
        open(id);
    }

    /** Studio goes out of sight, as behind another app, and comes back: its players are let go of and made anew. */
    void awayAndBack() {
        scene.moveToState(androidx.lifecycle.Lifecycle.State.CREATED);
        Look.sleep(2000);
        scene.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED);
        Look.sleep(3000);
    }
    FaditorProject project() { return (FaditorProject) Look.get(a, "project"); }

    TextOverlayItem item(String name) {
        for (TextOverlayItem o : project().getTimeline().getTextOverlays()) if (name.equals(o.getName())) return o;
        throw new AssertionError("no " + name + " in the project");
    }

    int steps() { return ((UndoManager) Look.get(a, "undoManager")).getUndoCount(); }

    // ── the hand ─────────────────────────────────────────────────────────

    void playhead(long ms) {
        Look.call(a, "seekMarkerPosition", ms);
        Look.sleep(1200);
    }

    private Rect canvas() {
        Rect at = Look.placeNow((View) Look.get(a, "overlayLayer"));
        RectF r = (RectF) Look.call(a, "computeCanvasRect");
        return new Rect(at.left + Math.round(r.left), at.top + Math.round(r.top), at.left + Math.round(r.right), at.top + Math.round(r.bottom));
    }

    /** 60 ms of finger by the events' own times, not waiting for the app between them: a slow emulator makes a hold of that. */
    void touchPicture(float x, float y) {
        Rect c = canvas();
        FingerTime told = new FingerTime("picture tap");
        touchAt(c, SystemClock.uptimeMillis() - 60, x, y, told);
        told.done();
    }

    /** Two of them, the second finger down 90 ms after the first went up, by their own times too. */
    void touchPictureTwice(float x, float y) {
        Rect c = canvas();
        FingerTime told = new FingerTime("picture double tap");
        long t = SystemClock.uptimeMillis() - 60;
        touchAt(c, t, x, y, told);
        Look.sleep(Math.max(0, t + 210 - SystemClock.uptimeMillis()));
        touchAt(c, t + 150, x, y, told);
        told.done();
    }

    /** Both sent when the finger is up already, so the press is told as sent 60 ms late. */
    private static void touchAt(Rect c, long t, float x, float y, FingerTime told) {
        for (int i = 0; i < 2; i++) {
            MotionEvent e = MotionEvent.obtain(t, t + 60 * i, i == 0 ? MotionEvent.ACTION_DOWN : MotionEvent.ACTION_UP,
                    c.left + x * c.width(), c.top + y * c.height(), 0);
            e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            told.sending(e);
            Look.ins().getUiAutomation().injectInputEvent(e, false);
            e.recycle();
        }
    }

    void dragPicture(float x0, float y0, float x1, float y1) {
        Rect c = canvas();
        Look.swipe(c.left + x0 * c.width(), c.top + y0 * c.height(), c.left + x1 * c.width(), c.top + y1 * c.height(), 700);
        Look.sleep(1200);
    }

    private ObjectDrawer drawer() { return (ObjectDrawer) Look.get(a, "objectDrawer"); }

    private boolean drawerUp() {
        boolean[] up = {false};
        Look.main(() -> { ObjectDrawer d = drawer(); up[0] = d != null && d.isShowing(); });
        return up[0];
    }

    /** One tap on the object chooses it. */
    void choose(String object, float x, float y) {
        touchPicture(x, y);
        for (int i = 0; i < 30; i++) {
            Look.sleep(200);
            if (object.equals(chosen())) return;
        }
        throw new AssertionError("a tap on the picture chose " + chosen() + ", not " + object);
    }

    String chosen() {
        Object[] is = {null};
        Look.main(() -> is[0] = ((com.fadcam.ui.faditor.timeline.EditorTimelineView) Look.get(a, "editorTimeline")).getSelectedLayerItemId());
        return (String) is[0];
    }

    /** Chosen by a tap, its drawer by the next (a video overlay: by a double tap), then the Mask tab. */
    void maskTab(String object, float x, float y, boolean video) throws Exception {
        choose(object, x, y);
        Look.sleep(1500);
        if (video) touchPictureTwice(x, y);
        else touchPicture(x, y);
        for (int i = 0; i < 40 && !drawerUp(); i++) Look.sleep(200);
        if (!drawerUp()) { look.shot("no-drawer"); throw new AssertionError("its drawer did not open"); }
        Look.sleep(900);
        tab("Mask");
    }

    /** An effect layer has nothing to touch in the picture: chosen on its lane, then the strip's Adjust. */
    void effectDrawer(String effect) {
        Look.main(() -> ((com.fadcam.ui.faditor.timeline.EditorTimelineView) Look.get(a, "editorTimeline")).selectLayerItemById(effect));
        Look.sleep(900);
        tool(Look.app().getString(R.string.studio_tool_adjust));
        if (!drawerUp()) throw new AssertionError("Adjust did not open the effect layer's drawer");
    }

    /** The film's own clip chosen, as a tap on it in the timeline does. */
    void film(int clip) {
        letGo();
        Look.call(a, "selectSegment", clip);
        Look.sleep(900);
    }

    void tab(String name) {
        // A press while the drawer is still sliding in is not taken (the emulator stalled for seconds right after an export,
        // run 52999131634): pressed again, as a person would, and said so.
        for (int i = 0; i < 3 && !name.equals(tabNow()); i++) {
            if (i > 0) look.info("the " + name + " tab was not taken at press " + i + ", pressed again");
            press(inDrawer(name));
            Look.sleep(900);
        }
        if (!name.equals(tabNow())) throw new AssertionError("the drawer shows " + tabNow() + ", not " + name);
    }

    /** The open tab by the word on its button: a title's, a document's and a card's tabs are headed by the object's name. */
    private String tabNow() {
        Object[] tab = {null};
        Look.main(() -> {
            List<?> tabs = (List<?>) Look.get(drawer(), "tabs");
            int i = drawer().activeTabIndex();
            tab[0] = i >= 0 && i < tabs.size() ? tabs.get(i) : null;
        });
        return tab[0] == null ? null : String.valueOf(Look.call(tab[0], "pillLabel"));
    }

    private View inDrawer(String says) {
        View[] v = {null};
        for (int i = 0; i < 20 && v[0] == null; i++) {
            Look.main(() -> v[0] = Look.firstIn(drawer(), x -> !(x instanceof SeekBar) && Look.says(x, says, true)));
            if (v[0] == null) Look.sleep(250);
        }
        if (v[0] == null) throw new AssertionError("the drawer has no \"" + says + "\"");
        return v[0];
    }

    /** Brought into sight as a swipe would, then touched. */
    void press(View v) {
        Look.main(() -> v.requestRectangleOnScreen(new Rect(0, 0, v.getWidth(), v.getHeight()), true));
        Look.sleep(500);
        look.tap(v);
    }

    void pressInDrawer(String says) { press(inDrawer(says)); }

    void tick(String says, boolean on) {
        CheckBox box = (CheckBox) inDrawer(says);
        if (box.isChecked() != on) press(box);
        if (box.isChecked() != on) throw new AssertionError("\"" + says + "\" would not be " + (on ? "ticked" : "unticked"));
    }

    /** A slider pulled near its value, then the arrows beside it. {@code least} is the row's lowest value. */
    void slide(String row, int least, int value) {
        SeekBar[] bar = {null};
        Look.main(() -> bar[0] = (SeekBar) Look.firstIn(drawer(), x -> x instanceof SeekBar && Look.says(x, row, true)));
        if (bar[0] == null) throw new AssertionError("no slider " + row);
        SeekBar b = bar[0];
        Look.main(() -> b.requestRectangleOnScreen(new Rect(0, 0, b.getWidth(), b.getHeight()), true));
        Look.sleep(500);
        int want = value - least;
        for (int tries = 0; tries < 3 && Math.abs(b.getProgress() - want) > 6; tries++) {
            Rect r = Look.placeNow(b);
            float from = r.left + b.getPaddingLeft(), wide = r.width() - b.getPaddingLeft() - b.getPaddingRight();
            Look.swipe(from + wide * b.getProgress() / b.getMax(), r.exactCenterY(), from + wide * want / b.getMax(), r.exactCenterY(), 400);
            Look.sleep(400);
        }
        for (int i = 0; i < 40 && b.getProgress() != want; i++) {
            String way = b.getProgress() < want ? "›" : "‹";
            View[] step = {null};
            Look.main(() -> step[0] = Look.firstIn((View) b.getParent(), x -> x instanceof android.widget.TextView && way.contentEquals(((android.widget.TextView) x).getText())));
            look.tap(step[0]);
        }
        if (b.getProgress() != want) throw new AssertionError(row + " stands at " + (b.getProgress() + least) + ", not " + value);
    }

    /** "+", its place and size in hundredths of the film, and "Show only inside the box": without that tick a mask cuts a hole. */
    void addMask(int x, int y, int w, int h) {
        addShape(x, y, w, h);
        tick(INSIDE, true);
    }

    /** "+", its place and size, and nothing else: the tick boxes stay as the app set them. */
    void addShape(int x, int y, int w, int h) {
        pressInDrawer("Add a mask shape");
        Look.sleep(700);
        slide("Centre X", -100, x);
        slide("Centre Y", -100, y);
        slide("Width", 0, w);
        slide("Height", 0, h);
    }

    boolean ticked(String says) { return ((CheckBox) inDrawer(says)).isChecked(); }

    /**
     * The picture as the editor's GPU view draws it right now, the drawer left open. Upright a drawer lies over the picture, so the screen
     * cannot be read: this is the view's own picture, without what lies over it.
     */
    Bitmap pictureNow(String name) throws Exception {
        Bitmap last = null;
        for (int i = 0; i < 10; i++) {
            Look.sleep(1000);
            Bitmap[] b = {null};
            Rect[] at = {null};
            Look.main(() -> {
                View v = Look.firstIn(a.getWindow().getDecorView(), x -> x instanceof com.fadcam.ui.faditor.compositor.FxPreviewTextureView && x.isShown());
                if (v == null) return;
                // Over black, as it lies on the editor's canvas: where a main clip is cut away the view is see-through.
                Bitmap raw = ((android.view.TextureView) v).getBitmap();
                b[0] = Bitmap.createBitmap(raw.getWidth(), raw.getHeight(), Bitmap.Config.ARGB_8888);
                android.graphics.Canvas onBlack = new android.graphics.Canvas(b[0]);
                onBlack.drawColor(0xFF000000);
                onBlack.drawBitmap(raw, 0, 0, null);
                at[0] = Look.place(v);
            });
            if (b[0] == null) throw new AssertionError("the picture is not drawn by the GPU view");
            Rect c = canvas();
            float sx = b[0].getWidth() / (float) at[0].width(), sy = b[0].getHeight() / (float) at[0].height();
            int l = Math.max(0, Math.round((c.left - at[0].left) * sx)), t = Math.max(0, Math.round((c.top - at[0].top) * sy));
            int w = Math.min(b[0].getWidth() - l, Math.round(c.width() * sx)), h = Math.min(b[0].getHeight() - t, Math.round(c.height() * sy));
            Bitmap now = Bitmap.createScaledBitmap(Bitmap.createBitmap(b[0], l, t, w, h), W, H, true);
            if (last != null && off(now, last) < 0.002) { last = now; break; }
            last = now;
        }
        save(last, name);
        return last;
    }

    /**
     * The picture while its Mask tab is open: inside the mask the object, outside it the object at {@code faint} of its strength over
     * what lies under it (0: gone, as in the film); {@code hole}: the other way round. The mask's rim is left out.
     */
    void aided(String name, Bitmap seen, Bitmap with, Bitmap without, RectF mask, float faint, boolean hole) throws Exception {
        int[] s = px(seen), w = px(with), o = px(without), e = new int[W * H];
        int out = 0, outOff = 0, in = 0, inOff = 0;
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            int k = y * W + x;
            boolean inside = x >= mask.left && x < mask.right && y >= mask.top && y < mask.bottom;
            boolean shows = inside != hole;
            e[k] = shows ? w[k] : Color.rgb(Math.round(Color.red(o[k]) + (Color.red(w[k]) - Color.red(o[k])) * faint),
                    Math.round(Color.green(o[k]) + (Color.green(w[k]) - Color.green(o[k])) * faint),
                    Math.round(Color.blue(o[k]) + (Color.blue(w[k]) - Color.blue(o[k])) * faint));
            boolean edge = x > mask.left - EDGE && x < mask.right + EDGE && y > mask.top - EDGE && y < mask.bottom + EDGE
                    && !(x > mask.left + EDGE && x < mask.right - EDGE && y > mask.top + EDGE && y < mask.bottom - EDGE);
            if (edge || !far(w[k], o[k])) continue;
            boolean bad = far(s[k], e[k]);
            if (shows) { in++; if (bad) inOff++; } else { out++; if (bad) outOff++; }
        }
        save(Bitmap.createBitmap(e, W, H, Bitmap.Config.ARGB_8888), name + "-should-be");
        String line = name + ": wrong where the object shows " + pct(inOff / (double) Math.max(1, in)) + " of " + in
                + ", wrong where the mask hides it " + pct(outOff / (double) Math.max(1, out)) + " of " + out + " points";
        look.info(line);
        if (in < 100 || out < 100) throw new AssertionError("the pictures cannot show it: " + line);
        if (inOff > in * SAME || outOff > out * SAME) throw new AssertionError(line);
    }

    /**
     * The share of the mask's rim that carries the outline: the layer over the picture drawn by itself, and crossing the rim at many
     * places a drawn point within a few screen points of it. The outline is drawn there and nowhere else in these films.
     */
    double rim(String name, RectF mask) throws Exception {
        View layer = (View) Look.get(a, "overlayLayer");
        Bitmap[] b = {null};
        RectF[] c = {null};
        Look.main(() -> {
            b[0] = Bitmap.createBitmap(layer.getWidth(), layer.getHeight(), Bitmap.Config.ARGB_8888);
            layer.draw(new android.graphics.Canvas(b[0]));
        });
        c[0] = (RectF) Look.call(a, "computeCanvasRect");
        try (FileOutputStream o = new FileOutputStream(new File(look.dir, name + "-layer.png"))) { b[0].compress(Bitmap.CompressFormat.PNG, 100, o); }
        float sx = c[0].width() / W, sy = c[0].height() / H;
        int reach = Math.max(4, Math.round(sx * 1.5f));
        int crossings = 0, lines = 0;
        for (int side = 0; side < 4; side++) for (int i = 1; i < 20; i++) {
            boolean flat = side < 2;                                  // top and bottom: walk along x, cross in y
            float along = flat ? mask.left + mask.width() * i / 20f : mask.top + mask.height() * i / 20f;
            float at = side == 0 ? mask.top : side == 1 ? mask.bottom : side == 2 ? mask.left : mask.right;
            int ax = Math.round(c[0].left + (flat ? along : at) * sx), ay = Math.round(c[0].top + (flat ? at : along) * sy);
            int dx = flat ? 0 : 1, dy = flat ? 1 : 0;
            if (ax - reach < 0 || ay - reach < 0 || ax + reach >= b[0].getWidth() || ay + reach >= b[0].getHeight()) continue;
            crossings++;
            for (int d = -reach; d <= reach; d++) {
                if (Color.alpha(b[0].getPixel(ax + dx * d, ay + dy * d)) > 60) { lines++; break; }
            }
        }
        double share = lines / (double) Math.max(1, crossings);
        look.info(name + ": the outline on " + pct(share) + " of " + crossings + " crossings of the mask's rim");
        return share;
    }

    void closeDrawer() {
        if (!drawerUp()) return;
        press(inDrawer("Close"));
        for (int i = 0; i < 20 && drawerUp(); i++) Look.sleep(200);
        if (drawerUp()) throw new AssertionError("the drawer did not close");
        Look.sleep(900);
    }

    /**
     * A tool on the strip, swiped into sight and touched. Choosing something else puts the strip in another order and back at its start,
     * a moment after the choice: a tool brought into sight before that is past the screen's edge again, so it is looked at until it stays.
     */
    void tool(String label) {
        Look.sleep(1500);
        View t = look.waitFor("the tool " + label, v -> Look.says(v, label, true), 8000);
        View cell = t;
        while (!cell.hasOnClickListeners() && cell.getParent() instanceof ViewGroup) cell = (View) cell.getParent();
        View hit = cell;
        boolean[] seen = {false};
        for (int i = 0, stayed = 0; i < 12 && stayed < 2; i++) {
            Look.main(() -> {
                Rect r = new Rect();
                seen[0] = hit.isAttachedToWindow() && hit.getGlobalVisibleRect(r) && r.width() >= hit.getWidth();
                if (!seen[0]) hit.requestRectangleOnScreen(new Rect(0, 0, hit.getWidth(), hit.getHeight()), true);
            });
            stayed = seen[0] ? stayed + 1 : 0;
            Look.sleep(700);
        }
        if (!seen[0]) throw new AssertionError("the tool " + label + " could not be brought into sight");
        look.tap(hit);
        Look.sleep(2000);
    }

    void undoTo(int steps) {
        for (int i = 0; i < 12 && steps() > steps; i++) { look.tap(a.findViewById(R.id.btn_undo)); Look.sleep(900); }
        if (steps() != steps) throw new AssertionError("Undo left " + steps() + " steps, not " + steps);
    }

    void redoTo(int steps) {
        for (int i = 0; i < 12 && steps() < steps; i++) { look.tap(a.findViewById(R.id.btn_redo)); Look.sleep(900); }
        if (steps() != steps) throw new AssertionError("Redo came to " + steps() + " steps, not " + steps);
    }

    /** Says where the Mask tab the aids hold on to is, if they still hold one after the drawer closed. */
    private void aidsState() {
        Look.main(() -> {
            try {
                java.lang.reflect.Field f = com.fadcam.ui.faditor.tools.MaskAids.class.getDeclaredField("tabView");
                f.setAccessible(true);
                java.lang.ref.WeakReference<?> r = (java.lang.ref.WeakReference<?>) f.get(null);
                Object v = r == null ? null : r.get();
                if (!(v instanceof View)) return;
                StringBuilder sb = new StringBuilder("aids still hold a tab:");
                for (Object o = v; o instanceof View; o = ((View) o).getParent()) {
                    View w = (View) o;
                    sb.append(' ').append(w.getClass().getSimpleName()).append('[').append(w.getVisibility() == View.VISIBLE ? "vis" : "gone")
                            .append(' ').append(w.getAlpha()).append(w.isAttachedToWindow() ? "" : " detached").append(']');
                }
                look.info(sb.toString());
            } catch (Throwable t) { look.info("aids state: " + t); }
        });
    }

    /** Nothing chosen, so nothing but the film stands in the picture. */
    void letGo() {
        closeDrawer();
        Look.main(() -> ((com.fadcam.ui.faditor.timeline.EditorTimelineView) Look.get(a, "editorTimeline")).selectLayerItemById(null));
        Look.sleep(600);
        aidsState();
    }

    // ── the eye ──────────────────────────────────────────────────────────

    /** The preview as it stands on the screen now, settled or not. */
    Bitmap glance() {
        Bitmap screen = Look.ins().getUiAutomation().takeScreenshot().copy(Bitmap.Config.ARGB_8888, false);
        Rect c = canvas();
        return Bitmap.createScaledBitmap(Bitmap.createBitmap(screen, c.left, c.top, c.width(), c.height()), W, H, true);
    }

    /** The paused preview at this moment, once two looks agree. */
    Bitmap preview(long ms, String name) throws Exception {
        letGo();
        playhead(ms);
        Bitmap last = null;
        for (int i = 0; i < 10; i++) {
            Look.sleep(1000);
            Bitmap now = glance();
            if (last != null && off(now, last) < 0.002) { last = now; break; }
            last = now;
        }
        save(last, name + "-preview-" + ms);
        return last;
    }

    Bitmap[] previews(String name, long... at) throws Exception {
        Bitmap[] b = new Bitmap[at.length];
        for (int i = 0; i < at.length; i++) b[i] = preview(at[i], name);
        return b;
    }

    /** Export, Export now, and the finished film; back in Studio afterwards. */
    String export() throws Exception {
        letGo();
        int had = films.size();
        look.tap(a.findViewById(R.id.btn_export));
        View now = look.want("Export now", 15_000);
        press(now);
        look.waitFor("Export complete", v -> Look.says(v, "Export complete", false), 400_000);
        for (int i = 0; i < 40 && films.size() == had; i++) Look.sleep(250);
        look.shot("export-complete");
        if (films.size() == had) throw new AssertionError("the film was finished, but where it is was not said");
        Look.back();
        Look.sleep(1500);
        return films.get(films.size() - 1);
    }

    private static MediaMetadataRetriever reader(String film) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        if (film.startsWith("content:")) r.setDataSource(Look.app(), Uri.parse(film));
        else r.setDataSource(film.startsWith("file:") ? Uri.parse(film).getPath() : film);
        return r;
    }

    static long length(String film) throws Exception {
        MediaMetadataRetriever r = reader(film);
        try { return Long.parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)); } finally { r.release(); }
    }

    /** The film's own frames are the paused preview's pictures, and it is as long as the project. */
    void filmIsThePreview(String film, String name, long[] at, Bitmap[] preview) throws Exception {
        List<String> wrong = new ArrayList<>();
        long is = length(film), want = project().getTimeline().getTotalDurationMs();
        look.info(name + ": the film is " + is + " ms, the project " + want);
        if (Math.abs(is - want) > 150) wrong.add("the film is " + is + " ms long, the project " + want);
        MediaMetadataRetriever r = reader(film);
        try {
            for (int i = 0; i < at.length; i++) {
                Bitmap b = r.getFrameAtTime(at[i] * 1000, MediaMetadataRetriever.OPTION_CLOSEST);
                if (b == null) { wrong.add("no frame at " + at[i]); continue; }
                Bitmap f = Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), W, H, true);
                save(f, name + "-film-" + at[i]);
                double off = off(f, preview[i]);
                look.info(name + " at " + at[i] + " ms: film against preview " + pct(off));
                if (off > SAME) wrong.add("at " + at[i] + " ms the film differs from the preview on " + pct(off));
            }
        } finally { r.release(); }
        if (!wrong.isEmpty()) throw new AssertionError(name + ": " + wrong);
    }

    /** The mask's place in the film, in hundredths. */
    static RectF mask(float x, float y, float w, float h) {
        return new RectF((x - w / 2) / 100 * W, (y - h / 2) / 100 * H, (x + w / 2) / 100 * W, (y + h / 2) / 100 * H);
    }

    /** Inside the mask what {@code with} shows, outside it what {@code without} shows ({@code hole}: the other way round). */
    void masked(String name, Bitmap seen, Bitmap with, Bitmap without, RectF mask, boolean hole) throws Exception {
        int[] s = px(seen), w = px(with), o = px(without), e = new int[W * H];
        int in = 0, inOff = 0, out = 0, outOff = 0, tells = 0;
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            int k = y * W + x;
            boolean inside = x >= mask.left && x < mask.right && y >= mask.top && y < mask.bottom;
            boolean shows = inside != hole;
            e[k] = shows ? w[k] : o[k];
            boolean edge = x > mask.left - EDGE && x < mask.right + EDGE && y > mask.top - EDGE && y < mask.bottom + EDGE
                    && !(x > mask.left + EDGE && x < mask.right - EDGE && y > mask.top + EDGE && y < mask.bottom - EDGE);
            if (edge || !far(w[k], o[k])) continue;      // where the object makes no difference the mask cannot be seen
            tells++;
            boolean bad = far(s[k], e[k]);
            if (shows) { in++; if (bad) inOff++; } else { out++; if (bad) outOff++; }
        }
        save(Bitmap.createBitmap(e, W, H, Bitmap.Config.ARGB_8888), name + "-should-be");
        double whole = off(seen, Bitmap.createBitmap(e, W, H, Bitmap.Config.ARGB_8888));
        String line = name + ": wrong where the object shows " + pct(inOff / (double) Math.max(1, in)) + " of " + in
                + ", wrong where it is masked away " + pct(outOff / (double) Math.max(1, out)) + " of " + out + " points; whole picture " + pct(whole);
        look.info(line);
        if (tells < W * H / 50 || in < 100 || out < 100) throw new AssertionError("the pictures cannot show it: " + line);
        if (inOff > in * SAME || outOff > out * SAME || whole > SAME) throw new AssertionError(line);
    }

    void same(String name, Bitmap seen, Bitmap want) {
        double off = off(seen, want);
        look.info(name + ": differs on " + pct(off));
        if (off > SAME) throw new AssertionError(name + ": differs on " + pct(off));
    }

    /** Where this colour stands, in shares of the film; null when there is none of it. */
    static RectF where(Bitmap b, int colour) {
        int[] p = px(b);
        int l = W, t = H, r = -1, m = -1;
        for (int y = 1; y < H - 1; y++) for (int x = 1; x < W - 1; x++) {
            int k = y * W + x;
            if (near(p[k], colour) && near(p[k - 1], colour) && near(p[k + 1], colour) && near(p[k - W], colour) && near(p[k + W], colour)) {
                l = Math.min(l, x - 1); r = Math.max(r, x + 2); t = Math.min(t, y - 1); m = Math.max(m, y + 2);
            }
        }
        return r < 0 ? null : new RectF(l / (float) W, t / (float) H, r / (float) W, m / (float) H);
    }

    /** That colour stands from {@code l} to {@code r} and from {@code t} to {@code b}, within two hundredths of the film. */
    void stands(String name, Bitmap seen, int colour, float l, float t, float r, float b) {
        RectF is = where(seen, colour);
        String line = name + ": it stands at " + (is == null ? "nowhere" : is.toShortString()) + ", should be [" + l + "," + t + "][" + r + "," + b + "]";
        look.info(line);
        float e = 0.02f;
        if (is == null || Math.abs(is.left - l) > e || Math.abs(is.top - t) > e || Math.abs(is.right - r) > e || Math.abs(is.bottom - b) > e) {
            throw new AssertionError(line);
        }
    }

    private static boolean near(int a, int b) {
        return Math.abs(Color.red(a) - Color.red(b)) < 50 && Math.abs(Color.green(a) - Color.green(b)) < 50 && Math.abs(Color.blue(a) - Color.blue(b)) < 50;
    }

    private static boolean far(int a, int b) {
        return Math.max(Math.abs(Color.red(a) - Color.red(b)), Math.max(Math.abs(Color.green(a) - Color.green(b)), Math.abs(Color.blue(a) - Color.blue(b)))) > LEVELS;
    }

    static double off(Bitmap a, Bitmap b) {
        int[] x = px(a), y = px(b);
        int n = 0;
        for (int i = 0; i < x.length; i++) if (far(x[i], y[i])) n++;
        return n / (double) x.length;
    }

    private static int[] px(Bitmap b) {
        int[] p = new int[W * H];
        b.getPixels(p, 0, W, 0, 0, W, H);
        return p;
    }

    private static String pct(double share) { return Math.round(share * 1000) / 10.0 + "%"; }

    void save(Bitmap b, String name) throws Exception {
        try (FileOutputStream o = new FileOutputStream(new File(look.dir, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
    }

    void end() {
        if (look.failures() > 0) throw new AssertionError(look.failures() + " step(s) failed:\n" + look.failedLines());
    }
}