package cc.joycreator.avatar.emu;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.sprite.SpriteSheet;
import com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertTrue;

/**
 * The SpriteLab edge cases found on 12-22, each on the real screen, on TEST projects this test makes. Every group runs on
 * its own sheet and none stops the others: one PASS or FAIL line per check, and the test fails at the end if any did. It
 * compiles against the code from before the fixes too (what is new is reached by name, and a missing one is a FAIL), so
 * the same test on that code shows what was broken. The picture picker is answered by the test. Pictures and log.txt:
 * files/avatar-emu/spritelab-edge/.
 */
@RunWith(AndroidJUnit4.class)
public class SpriteLabEdgeTest {
    private interface Group { void run() throws Exception; }

    private final StringBuilder log = new StringBuilder();
    private int fails;
    private File out;
    private Context app;
    private ProjectStorage storage;

    private void check(boolean ok, String what) {
        String line = (ok ? "PASS  " : "FAIL  ") + what;
        Log.i(Emu.TAG, line);
        log.append(line).append('\n');
        if (!ok) fails++;
    }

    private void group(String name, Group g) {
        Log.i(Emu.TAG, "-- " + name);
        try {
            g.run();
        } catch (Throwable t) {
            check(false, name + " stopped: " + t);
        }
        try {   // whatever is still open belongs to this group only
            Emu.ins().runOnMainSync(() -> {
                for (androidx.test.runner.lifecycle.Stage st : androidx.test.runner.lifecycle.Stage.values())
                    for (Activity x : androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(st))
                        if (x instanceof SpriteSheetEditorActivity) x.finish();
            });
        } catch (Throwable ignored) { }
        Emu.sleep(1200);
    }

    // ── reaching in ──────────────────────────────────────────────────────

    private static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    private static void set(Object o, String name, Object value) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(o, value);
    }

    /** Calls a method of the room on the main thread; what it throws comes back to the group. */
    private static Object call(Object on, String name, Class<?>[] types, Object... args) throws Exception {
        Object[] got = {null};
        Exception[] bad = {null};
        Emu.ins().runOnMainSync(() -> {
            try {
                Method m = on.getClass().getDeclaredMethod(name, types);
                m.setAccessible(true);
                got[0] = m.invoke(on, args);
            } catch (InvocationTargetException e) {
                bad[0] = new RuntimeException(name + " threw " + e.getCause());
            } catch (Exception e) {
                bad[0] = e;
            }
        });
        if (bad[0] != null) throw bad[0];
        return got[0];
    }

    private static final Class<?>[] NONE = {};

    private static SpriteSheet sheet(SpriteSheetEditorActivity a) throws Exception { return (SpriteSheet) field(a, "sheet"); }

    @SuppressWarnings("unchecked")
    private static String roll(SpriteSheetEditorActivity a) throws Exception {
        StringBuilder sb = new StringBuilder();
        for (int[] f : (List<int[]>) field(a, "labSeq")) sb.append(f[0]).append('x').append(f[1]).append(' ');
        return sb.toString().trim();
    }

    private static int steps(SpriteSheetEditorActivity a) throws Exception { return ((Collection<?>) field(a, "undoStack")).size(); }

    private static void tapCell(SpriteSheetEditorActivity a, int cell) throws Exception {
        call(a, "onCellTappedInLab", new Class<?>[]{int.class}, cell);
        Emu.sleep(900);                                     // past one burst: each tap is its own step
    }

    /** Shows a section with every folded group in it open, so its buttons are there to press. */
    @SuppressWarnings("unchecked")
    private static void section(SpriteSheetEditorActivity a, String id) throws Exception {
        java.util.Set<String> open = (java.util.Set<String>) field(a, "openGroups");
        Emu.ins().runOnMainSync(() -> java.util.Collections.addAll(open, "align", "bake", "cellEd", "exp", "json", "seq", "sheets", "slice1"));
        call(a, "showSection", new Class<?>[]{String.class}, id);
        Emu.sleep(500);
    }

    private static void undo(SpriteSheetEditorActivity a) throws Exception {
        Emu.tap((TextView) field(a, "undoBtn"));
        Emu.sleep(900);
    }

    private static TextView findText(View v, String words) {
        if (v instanceof TextView && v.isShown() && words.equalsIgnoreCase(((TextView) v).getText().toString().trim())) return (TextView) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                TextView t = findText(g.getChildAt(i), words);
                if (t != null) return t;
            }
        }
        return null;
    }

    /** A real tap on a button of the panel, scrolled into view first. */
    private static void press(SpriteSheetEditorActivity a, String words) {
        TextView[] t = {null};
        Emu.ins().runOnMainSync(() -> {
            t[0] = findText(a.getWindow().getDecorView(), words);
            if (t[0] != null) t[0].requestRectangleOnScreen(new android.graphics.Rect(0, 0, t[0].getWidth(), t[0].getHeight()), true);
        });
        if (t[0] == null) throw new AssertionError("no button says \"" + words + "\"");
        Emu.sleep(500);
        Emu.tap(t[0]);
        Emu.sleep(900);
    }

    // ── making things ────────────────────────────────────────────────────

    private static File picture(File dir, String name, int cols, int rows) throws Exception {
        int cell = 96;
        Bitmap b = Bitmap.createBitmap(cols * cell, rows * cell, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < cols * rows; i++) {
            p.setColor(Color.HSVToColor(new float[]{(i * 40f) % 360f, .8f, .9f}));
            float x = (i % cols) * cell, y = (i / cols) * cell;
            c.drawRect(x + 4, y + 4, x + cell - 4, y + cell - 4, p);
        }
        File f = new File(dir, name);
        try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        b.recycle();
        return f;
    }

    /** A TEST project with {@code n} saved 4 x 2 sheets. */
    private FaditorProject project(String name, int n) throws Exception {
        FaditorProject p = new FaditorProject("TEST SpriteLab edge " + name + " (agent)");
        File assets = new File(storage.projectDir(p.getId()), "assets");
        assets.mkdirs();
        for (int i = 0; i < n; i++) {
            SpriteSheet s = SpriteSheet.create("TEST " + (char) ('A' + i), Uri.fromFile(picture(assets, "edge-" + i + ".png", 4, 2)).toString());
            s.setGrid(4, 2);
            p.getSpriteSheets().add(s);
        }
        if (!storage.save(p)) throw new IllegalStateException("the TEST project could not be saved");
        return p;
    }

    private SpriteSheetEditorActivity open(FaditorProject p, String sheetId) {
        Intent i = new Intent(app, SpriteSheetEditorActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(SpriteSheetEditorActivity.EXTRA_PROJECT_ID, p.getId());
        if (sheetId != null) i.putExtra(SpriteSheetEditorActivity.EXTRA_SHEET_ID, sheetId);
        app.startActivity(i);
        SpriteSheetEditorActivity a = Emu.resumed(SpriteSheetEditorActivity.class, 30_000);
        Emu.sleep(2500);
        return a;
    }

    /** Answers the picture picker with {@code file} (null: cancelled) and counts how often it was opened. */
    private static final class Picker extends Instrumentation.ActivityMonitor {
        final AtomicInteger opened = new AtomicInteger();
        volatile File file;

        Picker(File file) { this.file = file; }

        @Override
        public Instrumentation.ActivityResult onStartActivity(Intent intent) {
            if (!Intent.ACTION_OPEN_DOCUMENT.equals(intent.getAction())) return null;
            opened.incrementAndGet();
            File f = file;
            return f == null ? new Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
                    : new Instrumentation.ActivityResult(Activity.RESULT_OK, new Intent().setData(Uri.fromFile(f)));
        }
    }

    private SpriteSheetEditorActivity openNew(FaditorProject p) throws Exception {
        Picker picker = new Picker(picture(Emu.dir("spritelab-edge-in"), "TEST new.png", 3, 3));
        Emu.ins().addMonitor(picker);
        try { return open(p, null); } finally { Emu.ins().removeMonitor(picker); }
    }

    private static void finish(SpriteSheetEditorActivity a) {
        Emu.ins().runOnMainSync(a::finish);
        Emu.sleep(1800);
    }

    private void shot(String name) {
        try { Emu.save(Emu.screen(), new File(out, name + ".png")); } catch (Exception e) { Log.w(Emu.TAG, "no picture " + name, e); }
    }

    /** One second of grey-to-white frames, so a video import has something real to work through. */
    private static File video() throws Exception {
        File f = new File(Emu.dir("spritelab-edge-in"), "TEST clip.mp4");
        int w = 640, h = 480, frames = 30;
        MediaFormat fmt = MediaFormat.createVideoFormat("video/avc", w, h);
        fmt.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
        fmt.setInteger(MediaFormat.KEY_BIT_RATE, 1_000_000);
        fmt.setInteger(MediaFormat.KEY_FRAME_RATE, 30);
        fmt.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
        MediaCodec enc = MediaCodec.createEncoderByType("video/avc");
        MediaMuxer mux = new MediaMuxer(f.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        try {
            enc.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            enc.start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            int sent = 0, track = -1;
            long end = System.currentTimeMillis() + 30_000;
            while (System.currentTimeMillis() < end) {
                if (sent <= frames) {
                    int in = enc.dequeueInputBuffer(10_000);
                    if (in >= 0) {
                        if (sent == frames) enc.queueInputBuffer(in, 0, 0, sent * 33_333L, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        else {
                            ByteBuffer b = enc.getInputBuffer(in);
                            int size = w * h * 3 / 2;
                            byte[] px = new byte[size];
                            java.util.Arrays.fill(px, 0, w * h, (byte) (40 + sent * 6));
                            java.util.Arrays.fill(px, w * h, size, (byte) 128);
                            b.clear();
                            b.put(px);
                            enc.queueInputBuffer(in, 0, size, sent * 33_333L, 0);
                        }
                        sent++;
                    }
                }
                int o = enc.dequeueOutputBuffer(info, 10_000);
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = mux.addTrack(enc.getOutputFormat());
                    mux.start();
                } else if (o >= 0) {
                    ByteBuffer b = enc.getOutputBuffer(o);
                    if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) mux.writeSampleData(track, b, info);
                    enc.releaseOutputBuffer(o, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                }
            }
            mux.stop();
        } finally {
            enc.release();
            mux.release();
        }
        return f;
    }

    private static SpriteSheetEditorActivity newOne(Context app, File file) {
        Picker picker = new Picker(file);
        Emu.ins().addMonitor(picker);
        try {
            app.startActivity(new Intent(app, SpriteSheetEditorActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra("sprite_editor_new_project", true));
            if (file == null) { Emu.sleep(4000); return null; }
            SpriteSheetEditorActivity a = Emu.resumed(SpriteSheetEditorActivity.class, 30_000);
            Emu.sleep(3500);
            return a;
        } finally { Emu.ins().removeMonitor(picker); }
    }

    private static void touch(View v, int action, float x, float y) {
        Emu.ins().runOnMainSync(() -> {
            long t = android.os.SystemClock.uptimeMillis();
            android.view.MotionEvent e = android.view.MotionEvent.obtain(t, t, action, x, y, 0);
            v.dispatchTouchEvent(e);
            e.recycle();
        });
    }

    private static void taps(View v, float x, float y, int n) {
        for (int i = 0; i < n; i++) {
            touch(v, android.view.MotionEvent.ACTION_DOWN, x, y);
            touch(v, android.view.MotionEvent.ACTION_UP, x, y);
        }
    }

    /** The sheet's box in the grid view, as it is drawn now. */
    private static android.graphics.RectF sheetBox(View grid) throws Exception {
        com.fadcam.ui.faditor.sprite.SpriteSheetRenderer rend = (com.fadcam.ui.faditor.sprite.SpriteSheetRenderer) field(grid, "renderer");
        android.graphics.RectF b = new android.graphics.RectF(0, 0, rend.sourceWidth(), rend.sourceHeight());
        ((android.graphics.Matrix) field(grid, "viewMatrix")).mapRect(b);
        return b;
    }

    private void sheetComesBack() throws Exception {
        FaditorProject p = project("lost", 1);
        SpriteSheetEditorActivity a = open(p, p.getSpriteSheets().get(0).getId());
        View g = (View) field(a, "gridView");
        for (String tab : new String[]{"slice", "play", "clips", "out"}) {
            section(a, tab);
            android.graphics.RectF whole = sheetBox(g);
            float cx = g.getWidth() / 2f, cy = g.getHeight() / 2f;
            for (float[] to : new float[][]{{-4000, 0}, {4000, 0}, {0, -4000}, {0, 4000}}) {
                touch(g, android.view.MotionEvent.ACTION_DOWN, cx, cy);
                touch(g, android.view.MotionEvent.ACTION_MOVE, cx + to[0], cy + to[1]);
                touch(g, android.view.MotionEvent.ACTION_UP, cx + to[0], cy + to[1]);
                android.graphics.RectF b = sheetBox(g);
                String at = b.toShortString();
                check(b.intersect(0, 0, g.getWidth(), g.getHeight()) && b.width() > 60 && b.height() > 60,
                        "(16) " + tab + ": dragged far away, a part stays " + at);
            }
            shot("16-" + tab + "-dragged");
            String before = roll(a);
            android.graphics.RectF b = sheetBox(g);
            b.intersect(0, 0, g.getWidth(), g.getHeight());
            taps(g, b.centerX(), b.centerY(), 2);               // on the art itself, where a tap would add
            Emu.sleep(900);
            android.graphics.RectF now = sheetBox(g);
            check(Math.abs(now.left - whole.left) < 3 && Math.abs(now.top - whole.top) < 3 && Math.abs(now.width() - whole.width()) < 3,
                    "(16) " + tab + ": a double tap shows it whole again " + now.toShortString());
            check(before.equals(roll(a)), "(16) " + tab + ": ...and adds nothing (roll \"" + roll(a) + "\")");
        }
        section(a, "play");
        android.graphics.RectF b = sheetBox(g);
        taps(g, b.left + b.width() * .1f, b.top + b.height() * .42f, 3);   // under the number badge, which takes a frame out
        Emu.sleep(900);
        check("0x1 0x1 0x1".equals(roll(a)), "(16) fitted, three quick taps still add it three times (roll \"" + roll(a) + "\")");
    }

    private void tapWhilePlaying() throws Exception {
        FaditorProject p = project("peek", 1);
        SpriteSheetEditorActivity a = open(p, p.getSpriteSheets().get(0).getId());
        tapCell(a, 0);
        tapCell(a, 1);
        section(a, "play");
        Object pv = field(a, "preview");
        call(a, "togglePlay", NONE);
        Emu.sleep(500);
        String was = roll(a);
        tapCell(a, 2);
        check(was.equals(roll(a)), "(17) tapped while playing: the strip is as it was (\"" + roll(a) + "\")");
        check(Boolean.FALSE.equals(call(pv, "isPlaying", NONE)) && Integer.valueOf(2).equals(field(pv, "cursor")),
                "(17) ...and it stops on that frame (" + field(pv, "cursor") + ")");
        check(Integer.valueOf(2).equals(call(a, "currentCell", NONE)), "(17) ...which is the one the panel works on");
        press(a, "this cell");
        Emu.sleep(900);
        check((was + " 2x1").equals(roll(a)), "(17) + this cell then adds that one (\"" + roll(a) + "\")");
        call(a, "togglePlay", NONE);
        Emu.sleep(400);
        tapCell(a, 1);
        check(Integer.valueOf(1).equals(field(a, "labCur")) && (was + " 2x1").equals(roll(a)),
                "(17) a frame of the strip: it stops there (" + field(a, "labCur") + ")");
        tapCell(a, 1);
        check((was + " 2x1 1x1").equals(roll(a)), "(17) stopped, a tap adds as before (\"" + roll(a) + "\")");
        finish(a);

        File gap = picture(Emu.dir("spritelab-edge-in"), "TEST gap.png", 3, 3);   // a GIF's sheet: the last cell is spare
        Bitmap b = android.graphics.BitmapFactory.decodeFile(gap.getPath()).copy(Bitmap.Config.ARGB_8888, true);
        android.graphics.Paint clear = new android.graphics.Paint();
        clear.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR));
        new android.graphics.Canvas(b).drawRect(b.getWidth() * 2 / 3f, b.getHeight() * 2 / 3f, b.getWidth(), b.getHeight(), clear);
        b.setHasAlpha(true);
        try (FileOutputStream o = new FileOutputStream(gap)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        p = project("gap", 1);
        SpriteSheet s = SpriteSheet.create("TEST gap", Uri.fromFile(gap).toString());
        s.setGrid(3, 3);
        p.getSpriteSheets().add(s);
        storage.save(p);
        a = open(p, s.getId());
        section(a, "play");
        tapCell(a, 8);
        check(roll(a).isEmpty(), "(17) an empty cell is not added by a tap (\"" + roll(a) + "\")");
        check(Integer.valueOf(8).equals(call(a, "currentCell", NONE)), "(17) ...but it is shown");
        press(a, "Add all");
        Emu.sleep(900);
        check("0x1 1x1 2x1 3x1 4x1 5x1 6x1 7x1".equals(roll(a)), "(17) Add all leaves it out (\"" + roll(a) + "\")");
        tapCell(a, 8);
        press(a, "this cell");
        Emu.sleep(900);
        check(roll(a).endsWith(" 8x1"), "(17) + this cell adds it on purpose (\"" + roll(a) + "\")");
    }

    /** Colours in the middle of Studio's film, coarsely: a picture drawn as one flat colour has one. */
    private int filmColours() throws Exception {
        View v = Emu.resumed(com.fadcam.ui.faditor.FaditorEditorActivity.class, 5000).findViewById(com.fadcam.R.id.player_container);
        int[] at = new int[2];
        Emu.ins().runOnMainSync(() -> v.getLocationOnScreen(at));
        Bitmap s = Emu.screen();
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (int y = v.getHeight() * 3 / 10; y < v.getHeight() * 7 / 10; y += 4)
            for (int x = v.getWidth() / 10; x < v.getWidth() * 9 / 10; x += 4) seen.add(s.getPixel(at[0] + x, at[1] + y) & 0xF0F0F0);
        return seen.size();
    }

    private void squareFilm() throws Exception {
        FaditorProject p = project("square", 1);
        SpriteSheet s = p.getSpriteSheets().get(0);
        SpriteSheet.Preset clip = new SpriteSheet.Preset(java.util.UUID.randomUUID().toString(), "all");
        for (int i = 0; i < 8; i++) { clip.frames.add(i); clip.weights.add(1); }
        s.getPresets().add(clip);
        File dot = new File(storage.projectDir(p.getId()), "assets/Canvas.png");
        Bitmap b = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
        b.eraseColor(Color.BLACK);
        try (FileOutputStream o = new FileOutputStream(dot)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        com.fadcam.ui.faditor.model.Clip c = new com.fadcam.ui.faditor.model.Clip(Uri.fromFile(dot), 3000);
        c.setImageClip(true);
        c.setAudioMuted(true);
        p.getTimeline().addClip(c);
        p.setCanvasPreset("custom_768_768");
        com.fadcam.ui.faditor.sprite.SpriteOverlayItem o = com.fadcam.ui.faditor.sprite.SpriteOverlayItem.create(s.getId());
        o.setLayerId(com.fadcam.ui.faditor.model.Timeline.spriteLayerIdFor(o));
        o.setCenter(.5f, .5f);
        o.setSizeFraction(.6f);
        o.getFrameTrack().put(com.fadcam.ui.faditor.sprite.FrameTrack.Key.ofPreset(0, clip.id));
        o.setTimeRange(0, 3000);
        p.getTimeline().addSpriteOverlay(o);
        if (!storage.save(p)) throw new IllegalStateException("not saved");
        app.startActivity(new Intent(app, com.fadcam.ui.faditor.FaditorEditorActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(com.fadcam.ui.faditor.FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId()));
        com.fadcam.ui.faditor.FaditorEditorActivity st = Emu.resumed(com.fadcam.ui.faditor.FaditorEditorActivity.class, 30_000);
        Emu.sleep(6000);
        shot("15-square-film");
        check(filmColours() >= 2, "the sprite is a picture, not one flat colour: " + filmColours() + " colours in the film");
        Emu.ins().runOnMainSync(st::finish);
        Emu.sleep(1000);
    }

    private void firstMinutes() throws Exception {
        int before = storage.listProjects().size();
        newOne(app, null);
        check(storage.listProjects().size() == before, "New, then no picture: no empty project is left behind");
        SpriteSheetEditorActivity a = newOne(app, picture(Emu.dir("spritelab-edge-in"), "TEST eight.png", 4, 2));
        SpriteSheet s = sheet(a);
        check(s.getCols() == 4 && s.getRows() == 2, "the grid is read off the picture: " + s.getCols() + " x " + s.getRows());
        check("TEST eight".equals(s.getName()), "it is called what the picture is called: " + s.getName());
        check("0x1 1x1 2x1 3x1 4x1 5x1 6x1 7x1".equals(roll(a)), "every cell is in the strip: " + roll(a));
        Object pv = field(a, "preview");
        Method playing = pv.getClass().getDeclaredMethod("isPlaying");
        playing.setAccessible(true);
        check("play".equals(field(a, "labSection")) && Boolean.TRUE.equals(playing.invoke(pv)), "it lands moving, in Play");
        check(steps(a) == 0, "its arrival is no step to undo: " + steps(a));
        shot("14-lands-moving");
        call(a, "showSection", new Class<?>[]{String.class}, "out");
        Emu.sleep(500);
        shot("14-out");
        press(a, "Use in Studio");
        FaditorProject p = (FaditorProject) field(a, "project");
        com.fadcam.ui.faditor.FaditorEditorActivity st = Emu.resumed(com.fadcam.ui.faditor.FaditorEditorActivity.class, 30_000);
        Emu.sleep(5000);
        shot("14-studio");
        FaditorProject kept = storage.load(p.getId());
        check(kept != null && kept.getTimeline().getSpriteOverlays().size() == 1 && kept.getTimeline().getClipCount() == 1,
                "Studio's project has the sprite and its canvas");
        check(kept != null && kept.getTimeline().getTotalDurationMs() >= 3000, "long enough to see: "
                + (kept == null ? 0 : kept.getTimeline().getTotalDurationMs()) + " ms");
        check("TEST eight".equals(kept == null ? null : kept.getName()), "the project has the picture's name");
        Emu.ins().runOnMainSync(st::finish);
        a = Emu.resumed(SpriteSheetEditorActivity.class, 15_000);
        Emu.sleep(1500);
        call(a, "showSection", new Class<?>[]{String.class}, "out");
        Emu.sleep(500);
        press(a, "Use in Studio");
        st = Emu.resumed(com.fadcam.ui.faditor.FaditorEditorActivity.class, 30_000);
        Emu.sleep(3000);
        kept = storage.load(p.getId());
        check(kept != null && kept.getTimeline().getSpriteOverlays().size() == 1, "asked for again: the same layer, not a second one");
        Emu.ins().runOnMainSync(st::finish);
        Emu.sleep(1000);
    }

    // ── the checks ───────────────────────────────────────────────────────

    @Test
    public void spriteLabEdges() throws Exception {
        out = Emu.dir("spritelab-edge");
        app = Emu.ins().getTargetContext();
        storage = new ProjectStorage(app);

        group("(1) undo after a new sheet", this::newSheetUndo);
        group("(2) every roll edit is a step", this::rollSteps);
        group("(3) edits while the roll plays", this::editsWhilePlaying);
        group("(4) grid limits", this::gridLimits);
        group("(5) the roll being built is kept", this::rollKept);
        group("(6) the screen rebuilt", this::rebuilt);
        group("(7) Save while a video is made into a sheet", this::saveDuringVideo);
        group("(8) Save clip keeps the loop", this::clipKeepsLoop);
        group("(9) undo shows the frame being edited", this::undoShowsCurrent);
        group("(10) a picture that does not arrive", this::failedImport);
        group("(11) numbered frames", this::numberedFrames);
        group("(12) Put back outlives a change of section", this::putBackStays);
        group("(13) Send as GIF, tapped twice", this::gifTwice);
        group("(14) New from the lobby: a sheet of one's own, moving, into Studio", this::firstMinutes);
        group("(15) a square film over a 1 x 1 canvas shows its sprite", this::squareFilm);
        group("(16) the sheet cannot get lost, and a double tap fits it", this::sheetComesBack);
        group("(17) a tap while playing shows, it does not add", this::tapWhilePlaying);

        try (FileOutputStream o = new FileOutputStream(new File(out, "log.txt"))) { o.write(log.toString().getBytes(StandardCharsets.UTF_8)); }
        assertTrue(log.toString(), fails == 0);
    }

    private void newSheetUndo() throws Exception {
        SpriteSheetEditorActivity a = openNew(project("new", 1));
        String uri = sheet(a).getSheetUri();
        check(!uri.isEmpty(), "(1) the picked picture is the new sheet's");
        check(steps(a) == 0, "(1) the import itself is no Undo step (" + steps(a) + ")");
        EditText name = (EditText) field(a, "nameField");
        String arrived = roll(a);                            // a sheet with a clear grid lands with its strip filled
        call(a, "pauseForEdit", NONE);                       // ...and playing, when a tap only shows
        tapCell(a, 1);
        check(!arrived.equals(roll(a)), "(1) a tap adds a frame (roll \"" + roll(a) + "\")");
        Emu.ins().runOnMainSync(() -> name.setText("TEST renamed"));
        Emu.sleep(2500);                                    // the autosave takes the name
        undo(a);
        check(uri.equals(sheet(a).getSheetUri()), "(1) the first Undo leaves the picture there (\"" + sheet(a).getSheetUri() + "\")");
        check(arrived.equals(roll(a)), "(1) ...and takes the tapped frame back (roll \"" + roll(a) + "\")");
        check("TEST renamed".equals(sheet(a).getName()) && "TEST renamed".equals(name.getText().toString()),
                "(1) ...and keeps the typed name (sheet \"" + sheet(a).getName() + "\", box \"" + name.getText() + "\")");
        shot("1-new-sheet-after-undo");
    }

    private void rollSteps() throws Exception {
        FaditorProject p = project("steps", 1);
        SpriteSheet s = p.getSpriteSheets().get(0);
        SpriteSheet.Preset clip = new SpriteSheet.Preset("edge-clip", "TEST clip");
        clip.type = "loop";
        for (int c : new int[]{6, 7}) { clip.frames.add(c); clip.weights.add(1); }
        SpriteSheet.Preset second = new SpriteSheet.Preset("edge-clip-2", "TEST clip 2");
        second.frames.add(1);
        second.weights.add(1);
        s.getPresets().add(clip);
        s.getPresets().add(second);
        storage.save(p);
        SpriteSheetEditorActivity a = open(p, s.getId());
        section(a, "play");
        tapCell(a, 0);
        tapCell(a, 1);
        tapCell(a, 2);
        check(steps(a) == 3, "(2) three taps are three steps (" + steps(a) + ")");
        undo(a);
        check("0x1 1x1".equals(roll(a)), "(2) Undo takes the last tapped frame back (roll \"" + roll(a) + "\")");
        call(a, "redo", NONE);
        Emu.sleep(900);
        check("0x1 1x1 2x1".equals(roll(a)), "(2) ...and Redo puts it there again (roll \"" + roll(a) + "\")");
        undoes(a, "Clear");
        undoes(a, "Add all");
        undoes(a, "Hold +");
        press(a, "Play all");
        call(a, "togglePlay", NONE);
        Emu.sleep(500);
        undo(a);
        check("0x1 1x1 2x1".equals(roll(a)), "(2) Undo after Play all brings the roll back (\"" + roll(a) + "\")");
        for (int c : new int[]{4, 5}) call(a, "onCellTappedInLab", new Class<?>[]{int.class}, c);
        press(a, "Clear");
        undo(a);
        check("0x1 1x1 2x1 4x1 5x1".equals(roll(a)), "(2) Clear straight after quick taps: one Undo brings all of them back (\"" + roll(a) + "\")");
        String was = roll(a);
        call(a, "applyRollDrop", new Class<?>[]{int.class, int.class, boolean.class}, 0, -1, true);
        Emu.sleep(900);
        undo(a);
        check(was.equals(roll(a)), "(2) Undo after a frame is dragged out brings it back (\"" + roll(a) + "\")");
        set(a, "pickedClip", "edge-clip");
        section(a, "clips");
        press(a, "Load into sequence");
        check("6x1 7x1".equals(roll(a)), "(2) a clip loads into the sequence (\"" + roll(a) + "\")");
        undo(a);
        check(was.equals(roll(a)), "(2) Undo after loading a clip brings the roll back (\"" + roll(a) + "\")");
        section(a, "clips");
        set(a, "clipDragFrom", 0);
        set(a, "clipDropAt", 1);
        call(a, "endClipDrag", new Class<?>[]{boolean.class}, true);
        Emu.sleep(900);
        String first = sheet(a).getPresets().get(0).name;
        undo(a);
        check("TEST clip 2".equals(first) && "TEST clip".equals(sheet(a).getPresets().get(0).name),
                "(2) Undo after two clips swap places swaps them back (moved: " + first + " first, now " + sheet(a).getPresets().get(0).name + ")");
    }

    /** Presses a button that changes the roll, checks it did, and that one Undo takes exactly that back. */
    private void undoes(SpriteSheetEditorActivity a, String button) throws Exception {
        String was = roll(a);
        int n = steps(a);
        press(a, button);
        String now = roll(a);
        int made = steps(a) - n;
        undo(a);
        check(!now.equals(was) && made == 1 && was.equals(roll(a)),
                "(2) one Undo after " + button + " (\"" + was + "\" became \"" + now + "\", " + made + " step, back to \"" + roll(a) + "\")");
    }

    private void editsWhilePlaying() throws Exception {
        FaditorProject p = project("playing", 1);
        SpriteSheetEditorActivity a = open(p, p.getSpriteSheets().get(0).getId());
        for (int c = 0; c < 4; c++) tapCell(a, c);
        section(a, "play");
        Object preview = field(a, "preview");
        call(a, "togglePlay", NONE);
        Emu.sleep(600);
        check(Boolean.TRUE.equals(call(preview, "isPlaying", NONE)), "(3) the roll plays");
        for (int i = 0; i < 12; i++) {                      // a slow drag on the preview, as its touch code reports it
            call(a, "nudgeCurrentCell", new Class<?>[]{float.class, float.class}, 2f, 0f);
            Emu.sleep(130);
        }
        int moved = sheet(a).getCellTransforms().size();
        check(moved == 1, "(3) a drag while playing moves one frame only (" + moved + " moved)");
        check(Boolean.FALSE.equals(call(preview, "isPlaying", NONE)), "(3) ...because the edit stops the playing");

        section(a, "slice");
        call(a, "togglePlay", NONE);
        Emu.sleep(300);
        section(a, "slice");                                // the panel names the cell showing now, and playing goes on
        String[] head = {null};
        for (int c = 0; c < 8 && head[0] == null; c++) {
            final String h = "Cell " + c;
            Emu.ins().runOnMainSync(() -> { if (findText(a.getWindow().getDecorView(), h) != null) head[0] = h; });
        }
        int named = head[0] == null ? -1 : Integer.parseInt(head[0].substring(5));
        EditText box = (EditText) field(a, "cellNameField");
        for (String t : new String[]{"b", "bl", "bli", "blin", "blink"}) {
            Emu.ins().runOnMainSync(() -> box.setText(t));
            Emu.sleep(170);
        }
        Object names = sheet(a).getCellNames().toString();
        check(named >= 0 && "blink".equals(sheet(a).cellName(named)) && sheet(a).getCellNames().size() == 1,
                "(3) a name typed under \"" + head[0] + "\" while playing goes to that cell only " + names);
        shot("3-name-while-playing");
    }

    private void gridLimits() throws Exception {
        SpriteSheet s = SpriteSheet.create("TEST", "");
        s.setGrid(100_000, 100_000);
        long n = (long) s.getCols() * s.getRows();
        boolean held = n > 0 && n <= 16384 && s.cellCount() == n;
        check(held, "(4) a grid of 100000 x 100000 is held within bounds (" + s.getCols() + " x " + s.getRows() + ")");
        s.setGrid(600, 1);
        check(s.getCols() == 600, "(4) a real strip of 600 frames keeps them (" + s.getCols() + ")");
        s.setMargins(2_000_000_000, 0);
        check(s.getMarginX() <= 16384, "(4) so is a margin (" + s.getMarginX() + ")");
        if (!held) {   // typing it on the screen would freeze the app and end the run here
            check(false, "(4) a big number typed on the screen (not tried: the grid is not held)");
            return;
        }
        FaditorProject p = project("grid", 1);
        SpriteSheetEditorActivity a = open(p, p.getSpriteSheets().get(0).getId());
        section(a, "slice");
        press(a, "cols");
        android.view.accessibility.AccessibilityNodeInfo box = Emu.find("=4", 5000);
        if (box != null) {
            android.os.Bundle b = new android.os.Bundle();
            b.putCharSequence(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "100000");
            android.view.accessibility.AccessibilityNodeInfo f = Emu.ins().getUiAutomation().findFocus(
                    android.view.accessibility.AccessibilityNodeInfo.FOCUS_INPUT);
            (f != null ? f : box).performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SET_TEXT, b);
        }
        Emu.sleep(600);
        Emu.tapText("=Set", 5000);
        Emu.sleep(2500);
        check(sheet(a).getCols() == 256, "(4) 100000 typed into cols gives " + sheet(a).getCols() + ", and the room still answers");
        shot("4-typed-grid");
    }

    private void rollKept() throws Exception {
        FaditorProject p = project("draft", 1);
        String id = p.getSpriteSheets().get(0).getId();
        SpriteSheetEditorActivity a = open(p, id);
        tapCell(a, 1);
        tapCell(a, 6);
        tapCell(a, 3);
        set(a, "labWrap", "pingpong");
        finish(a);
        a = open(p, id);
        check("1x1 6x1 3x1".equals(roll(a)), "(5) leaving before Save clip keeps the roll (\"" + roll(a) + "\")");
        check("pingpong".equals(field(a, "labWrap")), "(5) ...and how it loops (" + field(a, "labWrap") + ")");
        shot("5-roll-back");
        undo(a);
        check("1x1 6x1".equals(roll(a)), "(5) Undo still steps back through it (\"" + roll(a) + "\")");
        call(a, "redo", NONE);
        Emu.sleep(900);
        finish(a);
        FaditorProject disk = new ProjectStorage(app).load(p.getId());
        disk.spriteSheetById(id).setGrid(2, 2);
        new ProjectStorage(app).save(disk);
        new File(new File(storage.projectDir(p.getId()), "undo"), id + ".sprite-undo").delete();
        a = open(p, id);
        check("1x1 3x1".equals(roll(a)), "(5) frames on cells that are gone stay out, with no undo history either (\"" + roll(a) + "\")");
        section(a, "play");
        press(a, "Clear");
        finish(a);
        a = open(p, id);
        check(roll(a).isEmpty(), "(5) a cleared roll does not come back (\"" + roll(a) + "\")");
    }

    private void rebuilt() throws Exception {
        ActivityInfo info = app.getPackageManager().getActivityInfo(
                new android.content.ComponentName(app, SpriteSheetEditorActivity.class), 0);
        int want = ActivityInfo.CONFIG_UI_MODE | ActivityInfo.CONFIG_SMALLEST_SCREEN_SIZE | ActivityInfo.CONFIG_DENSITY;
        check((info.configChanges & want) == want, "(6) dark mode, split screen and display size do not rebuild the room");
        FaditorProject p = project("rebuilt", 0);
        SpriteSheetEditorActivity a = openNew(p);
        String id = sheet(a).getId();
        Emu.sleep(2000);                                    // the autosave puts it in the project
        Picker picker = new Picker(null);
        Emu.ins().addMonitor(picker);
        try {
            Emu.ins().runOnMainSync(a::recreate);
            Emu.sleep(4000);
            SpriteSheetEditorActivity b = null;
            try { b = Emu.resumed(SpriteSheetEditorActivity.class, 8000); } catch (Throwable ignored) { }
            check(b != null && b != a && id.equals(sheet(b).getId()), "(6) a rebuilt room comes back to the new sheet"
                    + (b == null ? " (it closed)" : ""));
            check(picker.opened.get() == 0, "(6) ...without asking for a picture again (" + picker.opened.get() + " times)");
        } finally {
            Emu.ins().removeMonitor(picker);
        }
        int n = new ProjectStorage(app).load(p.getId()).getSpriteSheets().size();
        check(n == 1, "(6) ...and makes no second sheet (" + n + ")");
    }

    private void saveDuringVideo() throws Exception {
        File clip = video();
        FaditorProject p = project("video", 1);
        // Opened on a saved sheet, then turned into a new, empty one: the picker cannot hand over a video file's type.
        SpriteSheetEditorActivity a = open(p, p.getSpriteSheets().get(0).getId());
        set(a, "isNewSheet", true);
        SpriteSheet blank = SpriteSheet.create("TEST video", "");
        set(a, "sheet", blank);
        call(a, "importVideo", new Class<?>[]{Uri.class}, Uri.fromFile(clip));
        Emu.tapText("=Import", 6000);
        Emu.sleep(60);
        if (!sheet(a).getSheetUri().isEmpty()) Log.i(Emu.TAG, "the video was already a sheet: too quick to press Save during it");
        boolean during = sheet(a).getSheetUri().isEmpty();
        call(a, "save", new Class<?>[]{boolean.class}, false);
        shot("7-video-working");
        boolean[] closing = {false};
        Emu.ins().runOnMainSync(() -> closing[0] = a.isFinishing());
        check(during && !closing[0], "(7) Save while the video is being made does not close the room (still being made: " + during + ")");
        for (int i = 0; i < 60 && sheet(a).getSheetUri().isEmpty() && !closing[0]; i++) Emu.sleep(500);
        check(!sheet(a).getSheetUri().isEmpty(), "(7) ...and the video becomes the sheet (" + sheet(a).getCols() + " x " + sheet(a).getRows() + ")");
        check(steps(a) == 0, "(7) ...without an Undo step (" + steps(a) + ")");
    }

    private void clipKeepsLoop() throws Exception {
        FaditorProject p = project("loop", 1);
        SpriteSheetEditorActivity a = open(p, p.getSpriteSheets().get(0).getId());
        tapCell(a, 0);
        tapCell(a, 1);
        for (String wrap : new String[]{"pingpong", "once"}) {
            section(a, "play");
            set(a, "labWrap", wrap);
            press(a, "Save clip");
            Emu.tapText("=Save", 5000);
            Emu.sleep(1200);
            List<SpriteSheet.Preset> all = sheet(a).getPresets();
            String got = all.isEmpty() ? "no clip" : all.get(all.size() - 1).type;
            check(wrap.equals(got), "(8) a roll set to " + wrap + " saves as " + got);
        }
    }

    private void undoShowsCurrent() throws Exception {
        FaditorProject p = project("current", 1);
        SpriteSheetEditorActivity a = open(p, p.getSpriteSheets().get(0).getId());
        for (int c = 0; c < 3; c++) tapCell(a, c);
        call(a, "focusRoll", new Class<?>[]{int.class, boolean.class}, 0, true);
        call(a, "nudgeCurrentCell", new Class<?>[]{float.class, float.class}, 6f, 0f);
        Emu.sleep(900);
        Object grid = field(a, "gridView");
        call(grid, "setSelectedCell", new Class<?>[]{int.class}, 5);
        undo(a);
        Object current = call(a, "currentCell", NONE), shown = field(field(a, "preview"), "cursor");
        check(current.equals(shown), "(9) after Undo the preview shows the frame a drag would move (shows " + shown + ", moves " + current + ")");
    }

    private void failedImport() throws Exception {
        FaditorProject p = project("import", 1);
        SpriteSheetEditorActivity a = open(p, p.getSpriteSheets().get(0).getId());
        String uri = sheet(a).getSheetUri();
        File assets = new File(storage.projectDir(p.getId()), "assets");
        int before = assets.list().length;
        call(a, "importSheetImage", new Class<?>[]{Uri.class}, Uri.fromFile(new File(assets, "not there.png")));
        Emu.sleep(1200);
        check(uri.equals(sheet(a).getSheetUri()) && assets.list().length == before,
                "(10) a picture that cannot be read changes nothing and leaves no file (" + (assets.list().length - before) + " left)");
        // the write itself: /dev/full takes a file open and then says the disk is full, as a full phone does
        Bitmap b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        Boolean good = null, full = null;
        String why = "";
        File to = new File(out, "written.png");
        try {
            Method m = Class.forName("com.fadcam.ui.faditor.sprite.SheetPng").getDeclaredMethod("write", Bitmap.class, File.class);
            m.setAccessible(true);
            good = (Boolean) m.invoke(null, b, to);
            full = (Boolean) m.invoke(null, b, new File("/dev/full"));
        } catch (ClassNotFoundException | NoSuchMethodException e) {
            why = " (this code does not check whether the picture was written)";
        }
        check(Boolean.TRUE.equals(good) && to.length() > 0, "(10) a sheet picture is written" + why);
        check(Boolean.FALSE.equals(full), "(10) a full disk is noticed" + why);
        to.delete();
    }

    private void numberedFrames() throws Exception {
        FaditorProject p = project("frames", 1);
        SpriteSheetEditorActivity a = open(p, p.getSpriteSheets().get(0).getId());
        section(a, "out");
        call(a, "doBake", new Class<?>[]{boolean.class}, true);
        boolean said = false;
        for (int i = 0; i < 40 && !said; i++) {
            boolean[] on = {false};
            Emu.ins().runOnMainSync(() -> {
                View banner = a.findViewById(com.fadcam.R.id.dialogkit_banner);
                on[0] = banner != null && hasWords(banner, "frames saved in");
            });
            said = on[0];
            if (!said) Emu.sleep(150);
        }
        Emu.sleep(700);                                     // Joybot has arrived: he bows when it worked, winces when not
        shot("11-frames-saved");
        check(said, "(11) numbered frames say where they were saved (11-frames-saved.png shows Joybot's bow, not his wince)");
    }

    private static boolean hasWords(View v, String words) {
        if (v instanceof TextView && ((TextView) v).getText().toString().contains(words)) return true;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++)
            if (hasWords(((ViewGroup) v).getChildAt(i), words)) return true;
        return false;
    }

    private void putBackStays() throws Exception {
        FaditorProject p = project("put back", 2);
        SpriteSheetEditorActivity a = open(p, p.getSpriteSheets().get(0).getId());
        section(a, "out");
        SpriteSheet b = ((FaditorProject) field(a, "project")).spriteSheetById(p.getSpriteSheets().get(1).getId());
        call(a, "confirmRemoveSheet", new Class<?>[]{SpriteSheet.class}, b);
        Emu.tapText("=Remove", 8000);
        Emu.sleep(1500);
        section(a, "play");
        section(a, "out");
        int kept = ((Collection<?>) field(a, "removedSheets")).size();
        check(kept == 1, "(12) a removed sheet can still be put back after looking at another section (" + kept + ")");
        if (kept == 1) {
            if (bring(a, "Put “TEST B” back") == null) {                  // the panel is folded: its heading opens it (both can be below the fold)
                android.view.View head = bring(a, "Sheets in this project");
                check(head != null, "(12) the panel of sheets is in Export");
                if (head != null) Emu.tap(head);
                Emu.sleep(1200);
                bring(a, "Put “TEST B” back");
            }
            check(Emu.find("Put “TEST B” back", 4000) != null, "(12) ...and its chip is on the screen");
        }
    }

    /** The shown text that says {@code words}, scrolled into sight; null when there is none. */
    private static android.view.View bring(Activity a, String words) throws Exception {
        android.view.View[] f = new android.view.View[1];
        Emu.ins().runOnMainSync(() -> {
            f[0] = saying(a.getWindow().getDecorView(), words.toLowerCase(java.util.Locale.ROOT));
            if (f[0] != null) f[0].requestRectangleOnScreen(new android.graphics.Rect(0, 0, f[0].getWidth(), f[0].getHeight()), true);
        });
        Emu.sleep(800);
        return f[0];
    }

    private static android.view.View saying(android.view.View v, String words) {
        if (!v.isShown()) return null;
        if (v instanceof android.widget.TextView && ((android.widget.TextView) v).getText().toString().toLowerCase(java.util.Locale.ROOT).contains(words)) return v;
        if (v instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) {
            android.view.View f = saying(((android.view.ViewGroup) v).getChildAt(i), words);
            if (f != null) return f;
        }
        return null;
    }

    private void gifTwice() throws Exception {
        FaditorProject p = project("gif", 1);
        SpriteSheetEditorActivity a = open(p, p.getSpriteSheets().get(0).getId());
        SpriteSheet.Preset clip = new SpriteSheet.Preset("edge-gif", "TEST gif");
        clip.type = "loop";
        for (int c = 0; c < 8; c++) { clip.frames.add(c); clip.weights.add(2); }
        AtomicInteger sheets = new AtomicInteger();
        Instrumentation.ActivityMonitor share = new Instrumentation.ActivityMonitor() {
            @Override public Instrumentation.ActivityResult onStartActivity(Intent i) {
                if (!Intent.ACTION_CHOOSER.equals(i.getAction())) return null;
                sheets.incrementAndGet();
                return new Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null);
            }
        };
        Emu.ins().addMonitor(share);
        try {
            Object renderer = field(a, "renderer");
            Method m = Class.forName("com.fadcam.ui.faditor.sprite.ClipGifShare").getDeclaredMethod("share",
                    Activity.class, renderer.getClass(), SpriteSheet.Preset.class, float.class);
            m.setAccessible(true);
            Emu.ins().runOnMainSync(() -> {
                try {
                    m.invoke(null, a, renderer, clip, 8f);
                    m.invoke(null, a, renderer, clip, 8f);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });
            for (int i = 0; i < 60 && sheets.get() == 0; i++) Emu.sleep(500);
            Emu.sleep(5000);                                // a second one would come right behind
            check(sheets.get() == 1, "(13) two quick taps open one share sheet (" + sheets.get() + ")");
            Emu.ins().runOnMainSync(() -> {
                try { m.invoke(null, a, renderer, clip, 8f); } catch (Exception e) { throw new RuntimeException(e); }
            });
            for (int i = 0; i < 60 && sheets.get() == 1; i++) Emu.sleep(500);
            check(sheets.get() == 2, "(13) ...and it can be sent again afterwards (" + sheets.get() + ")");
        } finally {
            Emu.ins().removeMonitor(share);
        }
    }
}
