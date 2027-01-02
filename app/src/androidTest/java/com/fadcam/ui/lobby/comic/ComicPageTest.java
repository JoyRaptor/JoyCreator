package com.fadcam.ui.lobby.comic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.R;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * The lobby's page of panels, held still: each moment of flying into a room and out of a corner, the picture behind the
 * windows from every side, and the depth bench, as pictures in files/avatar-emu/lobby; and what the fingers do.
 */
@RunWith(AndroidJUnit4.class)
@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)
public class ComicPageTest {

    private static final int W = 1080, H = 2078;
    private final Instrumentation ins = InstrumentationRegistry.getInstrumentation();
    private final List<String> said = new java.util.concurrent.CopyOnWriteArrayList<>();
    private Activity screen;
    private FrameLayout over;
    private ComicPage page;
    private volatile boolean asking;

    @Before
    public void open() {
        scale(1);
        Context c = ins.getTargetContext();
        Intent in = new Intent(c, com.fadcam.ui.dialogkit.DialogBenchActivity.class).putExtra("kind", "none").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        // not startActivitySync: it waits until nothing is left to do, and a phone that has just started is never done
        c.startActivity(in);
        long until = SystemClock.uptimeMillis() + 90_000;
        for (screen = null; screen == null; SystemClock.sleep(200)) {
            if (SystemClock.uptimeMillis() > until) throw new AssertionError("no window to draw in");
            ins.runOnMainSync(() -> {
                for (Activity a : androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                        .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)) {
                    if (a instanceof com.fadcam.ui.dialogkit.DialogBenchActivity && !a.isFinishing()) screen = a;
                }
            });
        }
        ins.runOnMainSync(() -> {
            over = new FrameLayout(screen);
            page = new ComicPage(screen, new ComicPage.Host() {
                @Override public void open(@androidx.annotation.NonNull String key, boolean fresh) { said.add((fresh ? "new " : "open ") + key); }
                @Override public boolean hold(@androidx.annotation.NonNull String key, boolean corner) { said.add("hold " + key); return true; }
                @Override public void tune() { said.add("tune"); ComicTuner.show(page); }
                @Override public boolean asking() { return asking; }
                @Override public void away(float e) {}
            });
            page.setHead(230);
            page.setRooms(nine("a", "b", "c", "d", "e", "f", "g", "h", "i"));
            over.addView(page, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            screen.setContentView(over);
            page.setFront(true);
        });
        SystemClock.sleep(1500);                           // not "until idle": a page that moves is never idle
    }

    @After
    public void close() {
        if (screen != null) ins.runOnMainSync(screen::finish);
        scale(0);
    }

    private static void scale(float s) {
        try (ParcelFileDescriptor p = InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .executeShellCommand("settings put global animator_duration_scale " + s)) {
            new ParcelFileDescriptor.AutoCloseInputStream(p).read(new byte[64]);
        } catch (java.io.IOException ignored) { }
        SystemClock.sleep(200);
    }

    private static List<ComicRoom> nine(String... keys) {
        String[] name = {"Studio", "Capture", "JoyBrush", "Avatar", "TitleScreen", "Sprite Lab", "Library", "Portal", "MusicScape"};
        int[] from = {0xFF62F5C0, 0xFFFF2F92, 0xFF6A5CFF, 0xFFA63BFF, 0xFF2F6BFF, 0xFFD81BC4, 0xFF4FB6F0, 0xFF38E0D0, 0xFFFF8A1E};
        int[] to = {0xFF9CFF7A, 0xFFFF0A78, 0xFF4B8DFF, 0xFF7A2BFF, 0xFF4B5BFF, 0xFFB51BD8, 0xFF7AD0FF, 0xFF3CF0B0, 0xFFFF6A10};
        int[] art = {R.drawable.lobby_room_studio, R.drawable.lobby_room_capture, R.drawable.joybrush_drip_dry, R.drawable.lobby_room_avatar,
                R.drawable.lobby_room_titles, R.drawable.lobby_room_sprites, R.drawable.lobby_room_library, R.drawable.lobby_room_portal, R.drawable.lobby_room_music};
        int[] sign = {com.fadcam.studiokit.R.drawable.ic_room_studio, com.fadcam.studiokit.R.drawable.ic_room_capture, com.fadcam.studiokit.R.drawable.ic_room_joybrush,
                com.fadcam.studiokit.R.drawable.ic_room_avatar, com.fadcam.studiokit.R.drawable.ic_room_textlab, com.fadcam.studiokit.R.drawable.ic_room_spritelab,
                com.fadcam.studiokit.R.drawable.ic_room_library, com.fadcam.studiokit.R.drawable.ic_room_joybrush, com.fadcam.studiokit.R.drawable.ic_room_vislab};
        List<ComicRoom> all = new ArrayList<>();
        for (String k : keys) {
            int i = k.charAt(0) - 'a';
            ComicRoom r = new ComicRoom(k, name[i], from[i], to[i]);
            r.last = i == 0 ? "Moonwalk" : i == 4 ? "Dark Steel" : "What it is for";
            r.when = i == 0 ? "12 min ago" : "";
            r.own = i == 0 || i == 4;
            r.wide = i == 4;
            r.fresh = "New one";
            r.standIn = art[i];
            r.sign = sign[i];
            if (i == 0) r.meets(R.drawable.lobby_figure_bear, .34f, .36f, 1.22f);
            if (i == 1) r.meets(R.drawable.lobby_figure_recorder, .5f, .48f, 1);
            if (i == 3) r.meets(R.drawable.lobby_figure_dino, .32f, .4f, 1.25f);
            if (i == 5) r.meets(R.drawable.lobby_figure_star, .5f, .56f, .9f);
            if (i == 7) r.meets(R.drawable.lobby_figure_computer, .5f, .45f, .96f);
            r.mark = i == 1 ? ComicRoom.Mark.RECORD : i == 7 ? ComicRoom.Mark.ARROW : ComicRoom.Mark.PLUS;
            all.add(r);
        }
        return all;
    }

    /** The page and what stands over it, drawn now at a phone's size. */
    private Bitmap draw() {
        Bitmap[] out = new Bitmap[1];
        ins.runOnMainSync(() -> {
            over.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
            over.layout(0, 0, W, H);
            out[0] = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
            long t = SystemClock.elapsedRealtime();
            over.draw(new Canvas(out[0]));
            Log.i("ComicPageTest", "drawn in " + (SystemClock.elapsedRealtime() - t) + " ms");
        });
        return out[0];
    }

    private void keep(String name, Bitmap... shots) throws Exception {
        int w = W / 2, h = H / 2;
        Bitmap sheet = Bitmap.createBitmap(w * shots.length, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(sheet);
        for (int i = 0; i < shots.length; i++) c.drawBitmap(shots[i], null, new android.graphics.Rect(i * w, 0, i * w + w - 6, h), new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG));
        File dir = new File(ins.getTargetContext().getFilesDir(), "avatar-emu/lobby");
        assertTrue(dir.isDirectory() || dir.mkdirs());
        try (FileOutputStream f = new FileOutputStream(new File(dir, name + ".png"))) { sheet.compress(Bitmap.CompressFormat.PNG, 100, f); }
    }

    private Bitmap pose(int what, float gone, float x, float y) {
        draw();
        ins.runOnMainSync(() -> page.pose(what, gone, x, y));
        return draw();
    }

    @Test
    public void flyingIntoARoomAndIntoACorner() throws Exception {
        for (int what : new int[]{0, 3, 8, 102, 107}) {
            Bitmap[] s = new Bitmap[6];
            for (int i = 0; i < 6; i++) s[i] = pose(what, i / 5f, 0, 0);
            keep("fly_" + what, s);
        }
    }

    @Test
    public void thePicturesLieBehindTheWindows() throws Exception {
        Bitmap left = pose(-1, 0, -1, 0), mid = pose(-1, 0, 0, 0), right = pose(-1, 0, 1, 0);
        keep("depth_sideways", left, mid, right);
        keep("depth_up_down", pose(-1, 0, 0, -1), mid, pose(-1, 0, 0, 1));
        assertNotEquals("nothing moved", 0, compare(left, right));
        ins.runOnMainSync(() -> { page.depth().flipX = true; page.tuned(); });
        Bitmap turned = pose(-1, 0, -1, 0);
        assertEquals("flipped, the left look is the right one", 0, compare(turned, right));
        ins.runOnMainSync(() -> { page.depth().back(); page.tuned(); });
    }

    /** What a frame costs, at rest and flying: in the log and in frames.txt, to hold against the next build. */
    @Test
    public void whatAFrameCosts() throws Exception {
        StringBuilder all = new StringBuilder();
        List<long[]> got = new java.util.concurrent.CopyOnWriteArrayList<>();
        android.os.HandlerThread t = new android.os.HandlerThread("frames");
        t.start();
        android.view.Window.OnFrameMetricsAvailableListener ear = (w, m, lost) -> got.add(new long[]{
                m.getMetric(android.view.FrameMetrics.TOTAL_DURATION), m.getMetric(android.view.FrameMetrics.DRAW_DURATION),
                m.getMetric(android.view.FrameMetrics.SYNC_DURATION), m.getMetric(android.view.FrameMetrics.COMMAND_ISSUE_DURATION), m.getMetric(android.view.FrameMetrics.SWAP_BUFFERS_DURATION)});
        ins.runOnMainSync(() -> screen.getWindow().addOnFrameMetricsAvailableListener(ear, new android.os.Handler(t.getLooper())));
        SystemClock.sleep(2000);
        got.clear();
        SystemClock.sleep(4000);
        all.append("at rest, ").append(got.size()).append(" frames in 4 s\n");
        float[] at = {0, 0, .2f, .5f, .8f, 1};
        for (int k = 0; k < at.length; k++) {
            final int n = k;
            got.clear();
            for (int i = 0; i < 6; i++) {
                final float x = (i % 2 == 0 ? -1 : 1) * .5f;
                ins.runOnMainSync(() -> page.pose(n == 0 ? -1 : 3, at[n], x, 0));
                SystemClock.sleep(700);
            }
            all.append(n == 0 ? "the page" : "flying " + at[n]).append(": ").append(got.size()).append(" frames, ms total/draw/sync/issue/swap");
            for (long[] f : got) {
                all.append("  ");
                for (long v : f) all.append(v / 1_000_000).append('/');
            }
            all.append('\n');
        }
        Log.i("ComicPageTest", all.toString());
        File dir = new File(ins.getTargetContext().getFilesDir(), "avatar-emu/lobby");
        assertTrue(dir.isDirectory() || dir.mkdirs());
        try (FileOutputStream f = new FileOutputStream(new File(dir, "frames.txt"))) { f.write(all.toString().getBytes()); }
        t.quitSafely();
    }

    /** Their work with no picture of it: the room's own colours, never our picture under their name. */
    @Test
    public void workWithoutAPictureStandsOnItsRoomsColours() throws Exception {
        List<ComicRoom> all = nine("a", "b", "c", "d", "e", "f", "g", "h", "i");
        Bitmap ours = pose(-1, 0, 0, 0);
        for (ComicRoom r : all) { r.own = true; r.last = "Drawing 1"; r.standIn = r.figure = 0; }
        ins.runOnMainSync(() -> page.setRooms(all));
        Bitmap bare = pose(-1, 0, 0, 0);
        keep("no_pictures", ours, bare);
        int x = W / 4, y = Math.round(corner(1)[1]) - 60;
        assertNotEquals("our picture stayed", ours.getPixel(x, y), bare.getPixel(x, y));
    }

    /** A computer's long name goes on in a second line instead of being cut, and who is read to hears no empty time after it. */
    @Test
    public void aLongNameIsSaidWhole() throws Exception {
        List<ComicRoom> all = nine("a", "b", "c", "d", "e", "f", "g", "h", "i");
        ComicRoom portal = all.get(7);
        portal.own = true;
        Bitmap[] got = new Bitmap[2];
        for (int i = 0; i < 2; i++) {                       // only the last letter is another one: cut, both would look the same
            portal.last = i == 0 ? "BLUE-NOTEBOOKS" : "BLUE-NOTEBOOKA";
            ins.runOnMainSync(() -> page.setRooms(all));
            got[i] = pose(-1, 0, 0, 0);
        }
        keep("long_name", got[0]);
        assertTrue("the name is cut", !got[0].sameAs(got[1]));
        String said = null;
        for (int i = 0; i < page.getChildCount(); i++) {
            CharSequence w = page.getChildAt(i).getContentDescription();
            if (w != null && w.toString().contains("BLUE-NOTEBOOKA")) said = w.toString();
        }
        assertTrue("read out: " + said, said != null && said.endsWith("BLUE-NOTEBOOKA"));
    }

    /** An empty sheet, or one with hardly a speck on it, is no picture of anybody's work; a few lines on paper are. */
    @Test
    public void anEmptySheetIsNoPicture() {
        Bitmap sheet = Bitmap.createBitmap(1024, 512, Bitmap.Config.ARGB_8888);
        assertTrue("an empty sheet", ComicCollage.nothingOn(sheet));
        android.graphics.Paint p = new android.graphics.Paint();
        p.setColor(0xFFFF4080);
        new Canvas(sheet).drawRect(500, 250, 512, 262, p);
        assertTrue("a speck on it", ComicCollage.nothingOn(sheet));
        new Canvas(sheet).drawRect(440, 130, 600, 400, p);
        assertTrue("a figure on it", !ComicCollage.nothingOn(sheet));
        Bitmap paper = Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888);
        new Canvas(paper).drawColor(0xFFFFFFFF);
        p.setColor(0xFF000000);
        new Canvas(paper).drawRect(100, 400, 500, 412, p);
        assertTrue("a line on paper", !ComicCollage.nothingOn(paper));
        assertTrue("paper has its own light", !ComicCollage.wantsLight(paper));
        assertTrue("a figure in colour needs none", !ComicCollage.wantsLight(sheet));
        Bitmap black = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888);
        new Canvas(black).drawColor(0xFF000000);
        assertTrue("a black film", ComicCollage.nothingOn(black) && !ComicCollage.wantsLight(black));
    }

    /** A sprite drawn in dark lines on clear paper, as on the owner's phone: the room's colours stand behind it, and it is seen. */
    @Test
    public void aDarkDrawingHasLightBehindIt() throws Exception {
        Bitmap sheet = darkFigure();
        assertTrue("it is a picture", !ComicCollage.nothingOn(sheet));
        assertTrue("and wants light", ComicCollage.wantsLight(sheet));
        List<ComicRoom> all = nine("a", "b", "c", "d", "e", "f", "g", "h", "i");
        ComicRoom r = all.get(5);
        r.own = true;
        r.standIn = 0;
        r.last = "Walk";
        r.picture = sheet;
        ins.runOnMainSync(() -> page.setRooms(all));
        Bitmap got = pose(-1, 0, 0, 0);
        keep("dark_drawing", got);
        float[] m = corner(5);
        float lit = android.graphics.Color.luminance(got.getPixel(Math.round(m[0] - got.getWidth() * .213f), Math.round(m[1] - got.getWidth() * .065f)));
        assertTrue("the drawing stands in the dark: " + lit, lit > .06f);
    }

    private static Bitmap darkFigure() {
        Bitmap sheet = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(sheet);
        android.graphics.Paint p = new android.graphics.Paint();
        p.setColor(0xFF26222C);
        p.setStyle(android.graphics.Paint.Style.STROKE);
        p.setStrokeWidth(10);
        c.drawRect(190, 120, 322, 230, p);
        c.drawRect(210, 230, 302, 420, p);
        c.drawLine(302, 250, 360, 220, p);
        p.setStyle(android.graphics.Paint.Style.FILL);
        c.drawRect(225, 160, 237, 180, p);
        c.drawRect(275, 160, 287, 180, p);
        return sheet;
    }

    /** Somebody's second day: a few black lines on white paper, a nearly black film, and one thing in the Library. */
    @Test
    public void whitePaperAndADarkFilm() throws Exception {
        Bitmap paper = Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888), film = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888);
        new Canvas(film).drawColor(0xFF080809);
        Canvas c = new Canvas(paper);
        c.drawColor(0xFFFFFFFF);
        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        p.setStyle(android.graphics.Paint.Style.STROKE);
        p.setStrokeWidth(14);
        c.drawCircle(300, 420, 150, p);
        c.drawLine(120, 700, 480, 640, p);
        List<ComicRoom> all = nine("a", "b", "c", "d", "e", "f", "g", "h", "i");
        for (int i : new int[]{1, 2, 6}) {
            ComicRoom r = all.get(i);
            r.own = true;
            r.standIn = 0;
            r.last = i == 1 ? "Video" : i == 2 ? "Drawing 1" : "1 item";
            r.picture = i == 1 ? film : i == 2 ? paper : ComicCollage.of(java.util.Collections.singletonList(paper), r.from, r.to);
        }
        ins.runOnMainSync(() -> page.setRooms(all));
        Bitmap got = pose(-1, 0, 0, 0);
        keep("second_day", got);
        float[] m = corner(2);
        int sheet = got.getPixel(Math.round(m[0]) - 330, Math.round(m[1]) - 30);
        assertTrue("the paper glares: " + Integer.toHexString(sheet), android.graphics.Color.luminance(sheet) < .62f);
    }

    /** With a question over the page it stays in the room it flew into, and comes back when that is gone. */
    @Test
    public void aQuestionKeepsTheRoomBehindIt() {
        draw();
        asking = true;
        tap(300, 500, 60);
        until("open a");
        SystemClock.sleep(2500);
        boolean[] is = new boolean[1];
        ins.runOnMainSync(() -> is[0] = page.home());
        assertTrue("it flew back under the question", !is[0]);
        asking = false;
        ins.runOnMainSync(() -> page.answered());
        home();
    }

    /** Capture's first page: Joybot's round begins in the dark, a touch ends it and lights everything, a tap takes that way, Back goes. */
    @Test
    public void captureShowsWhatItCanDo() throws Exception {
        ComicPrefs.of(screen).edit().remove("capture_toured").commit();
        androidx.activity.ComponentActivity owner = (androidx.activity.ComponentActivity) screen;
        CaptureFirst[] f = new CaptureFirst[1];
        CaptureFirst.Host host = new CaptureFirst.Host() {
            @Override public boolean take(@androidx.annotation.NonNull CaptureFirst.Way way) {
                said.add("take " + way.key);
                return way != CaptureFirst.Way.FOUR;       // that one asks first
            }
            @Override public void gone() { said.add("gone"); }
        };
        Runnable show = () -> {
            f[0] = new CaptureFirst(screen, 0xFFFA3D5D, 0xFFFF008C, true, host);
            over.addView(f[0], new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            f[0].come(owner.getOnBackPressedDispatcher(), owner);
            touched = f[0];
        };
        ins.runOnMainSync(show);
        boolean[] is = new boolean[1];
        for (int i = 0; i < 300 && !is[0]; i++) { SystemClock.sleep(100); ins.runOnMainSync(() -> is[0] = f[0].touring()); }
        assertTrue("Joybot never set out", is[0]);
        SystemClock.sleep(3500);
        keep("capture_round", draw());
        tap(W * .62f, 60, 60);                             // the top, between the name and Joybot: nothing is there
        SystemClock.sleep(3000);
        ins.runOnMainSync(() -> is[0] = f[0].touring());
        assertTrue("a touch did not end his round", !is[0]);
        keep("capture_first", draw());
        float[] b = new float[4];
        ins.runOnMainSync(() -> System.arraycopy(f[0].page().where(f[0].at(CaptureFirst.Way.FOUR)), 0, b, 0, 4));
        tap(b[0] + b[2] * .4f, b[1] + b[3] * .4f, 60);      // something is asked first: the page stays
        until("take four");
        SystemClock.sleep(3000);
        assertTrue("the page went before the answer", !said.contains("gone"));
        ins.runOnMainSync(() -> f[0].answered());            // put away again: back to the whole page, and it can be used
        home(f[0].page());
        ins.runOnMainSync(() -> System.arraycopy(f[0].page().where(f[0].at(CaptureFirst.Way.VOICE)), 0, b, 0, 4));
        tap(b[0] + b[2] * .4f, b[1] + b[3] * .4f, 60);      // the voice
        until("take voice");
        until("gone");
        said.clear();
        ins.runOnMainSync(show);
        SystemClock.sleep(4000);
        ins.runOnMainSync(() -> is[0] = f[0].touring());
        assertTrue("his round came a second time", !is[0]);
        ins.runOnMainSync(() -> owner.getOnBackPressedDispatcher().onBackPressed());
        until("gone");
        assertEquals("[gone]", said.toString());
    }

    private static int compare(Bitmap a, Bitmap b) {
        int[] p = new int[W * H], q = new int[W * H];
        a.getPixels(p, 0, W, 0, 0, W, H);
        b.getPixels(q, 0, W, 0, 0, W, H);
        int n = 0;
        for (int i = 0; i < p.length; i++) if (p[i] != q[i]) n++;
        return n;
    }

    private void shell(String cmd) throws Exception {
        try (java.io.InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(ins.getUiAutomation().executeShellCommand(cmd))) { while (in.read() >= 0) { } }
    }

    /** Left, top, right and bottom of what differs. */
    private static int[] changed(Bitmap a, Bitmap b) {
        int[] p = new int[W * H], q = new int[W * H], r = {W, H, 0, 0};
        a.getPixels(p, 0, W, 0, 0, W, H);
        b.getPixels(q, 0, W, 0, 0, W, H);
        for (int i = 0; i < p.length; i++) if (p[i] != q[i]) {
            r[0] = Math.min(r[0], i % W); r[1] = Math.min(r[1], i / W);
            r[2] = Math.max(r[2], i % W); r[3] = Math.max(r[3], i / W);
        }
        return r;
    }

    /** The owner's painting drips down its wall, the view goes with it, and it comes to rest under the room's name. */
    @Test
    public void thePaintRuns() throws Exception {
        List<ComicRoom> all = nine("a", "b", "c", "d", "e", "f", "g", "h", "i");
        ComicRoom c = all.get(2);
        c.standIn = R.drawable.joybrush_drip_dry;
        c.wet = R.drawable.joybrush_drip_wet;
        c.ran = R.drawable.joybrush_drip_when;
        c.main = new float[]{.13f, .37f, .70f, .90f};
        c.last = "Flowing realistic paint";
        ins.runOnMainSync(() -> { page.setRooms(all); page.pose(-1, 0, 0, 0); });
        draw();
        List<Bitmap> few = new ArrayList<>();
        for (int k = 0; k <= 30; k++) {
            final float t = k / 30f;
            ins.runOnMainSync(() -> page.pours(2, t));
            Bitmap now = draw();
            if (k % 10 == 0) few.add(now);
            Bitmap half = Bitmap.createScaledBitmap(Bitmap.createBitmap(now, W / 2 - W / 12, H / 4, W / 2 + W / 12, H / 3), (W / 2 + W / 12) * 2 / 3, H * 2 / 9, true);
            File dir = new File(ins.getTargetContext().getFilesDir(), "avatar-emu/lobby");
            try (FileOutputStream o = new FileOutputStream(new File(dir, String.format(java.util.Locale.US, "drip_%02d.jpg", k)))) { half.compress(Bitmap.CompressFormat.JPEG, 86, o); }
        }
        assertTrue("it runs", compare(few.get(0), few.get(1)) > 2000 && compare(few.get(2), few.get(3)) > 2000);
        keep("drip", few.toArray(new Bitmap[0]));
    }

    @Test
    public void twoFingersBringTheBenchAndItWorks() throws Exception {
        draw();
        long t = SystemClock.uptimeMillis();
        send(t, 0, MotionEvent.ACTION_DOWN, 300, 900);
        send(t, 30, MotionEvent.ACTION_POINTER_DOWN | 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT, 300, 900, 700, 900);
        SystemClock.sleep(700);
        send(t, 750, MotionEvent.ACTION_POINTER_UP | 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT, 300, 900, 700, 900);
        send(t, 760, MotionEvent.ACTION_UP, 300, 900);
        assertEquals("[tune]", said.toString());
        View bench = over.findViewById(R.id.lobby_comic_tuner);
        assertNotNull(bench);
        keep("bench", draw());
        float was = page.depth().depth[ComicDepth.PICTURE];
        View line = ((ViewGroup) bench).getChildAt(3);
        ins.runOnMainSync(() -> {
            MotionEvent e = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, line.getWidth() * .8f, line.getHeight() / 2f, 0);
            line.dispatchTouchEvent(e);
            e.recycle();
        });
        assertNotEquals(was, page.depth().depth[ComicDepth.PICTURE], .5f);
        keep("bench_pulled", draw());
        assertEquals("the value is kept", page.depth().depth[ComicDepth.PICTURE], ComicDepth.read(screen).depth[ComicDepth.PICTURE], .01f);
        ins.runOnMainSync(() -> { page.depth().back(); page.depth().write(screen); ComicTuner.show(page); });
        assertNull(over.findViewById(R.id.lobby_comic_tuner));
    }

    /** Nothing recorded yet: Capture's panel shows what it can do, one picture after the other, each cutting in behind a slanted edge. */
    @Test
    public void captureShowsOnePictureAfterTheOther() throws Exception {
        List<ComicRoom> all = nine("a", "b", "c", "d", "e", "f", "g", "h", "i");
        ComicRoom c = all.get(1);
        CaptureFirst.slides(screen);                       // asks the cameras
        c.meets(0, .5f, .5f, 1);
        c.slides = CaptureFirst.slides(screen);
        c.standIn = c.slides.get(0).photo;
        ins.runOnMainSync(() -> { page.setRooms(all); page.pose(-1, 0, 0, 0); });
        shell("settings put global animator_duration_scale 1");      // it rests on a phone that wants no movement
        Bitmap still = draw();
        long until = SystemClock.uptimeMillis() + 15_000;
        int moved = 0;
        while (moved < 20_000 && SystemClock.uptimeMillis() < until) { SystemClock.sleep(500); moved = compare(still, draw()); }
        shell("settings put global animator_duration_scale 0");
        assertTrue("nobody touches it and the next one comes: " + moved, moved >= 20_000);
        Bitmap last = null;
        for (int k = 0; k < c.slides.size(); k++) {
            final int n = k;
            ins.runOnMainSync(() -> page.slide(1, n, 0));
            Bitmap now = draw();
            keep("reel_" + k, now);
            if (last != null) assertTrue("the next picture is another one", compare(last, now) > 20_000);
            last = now;
        }
        ins.runOnMainSync(() -> page.slide(1, 0, .45f));
        keep("reel_cut", draw());
        ins.runOnMainSync(() -> { c.slides = null; c.standIn = 0; c.own = true; c.last = "Recording"; page.setRooms(all); });
        keep("reel_over", draw());
    }

    /** Something is being recorded: Capture's line counts behind a red light, and its corner stops it with nobody going anywhere. */
    @Test
    public void aRecordingIsSeenAndStoppedFromHere() throws Exception {
        List<ComicRoom> all = nine("a", "b", "c", "d", "e", "f", "g", "h", "i");
        ComicRoom c = all.get(1);
        c.mark = ComicRoom.Mark.STOP;
        c.slides = CaptureFirst.slides(screen);
        c.standIn = c.slides.get(0).photo;
        c.last = c.aloud = "Recording";
        c.fresh = "Stop recording";
        c.take = new ComicRoom.Take("Recording", "12:07", "Screen · 48 GB free", true);
        ins.runOnMainSync(() -> { page.breath = 1; page.setRooms(all); page.pose(-1, 0, 0, 0); });
        draw();
        SystemClock.sleep(4500);
        Bitmap before = draw();
        ins.runOnMainSync(() -> { c.take = new ComicRoom.Take("Recording", "12:08", "Screen · 48 GB free", true); page.said(); });
        Bitmap after = draw();
        int[] at = changed(before, after);
        float d = screen.getResources().getDisplayMetrics().density;
        assertTrue("the picture stands still and only the last figure changes: " + java.util.Arrays.toString(at), at[2] > at[0] && at[2] - at[0] < 64 * d && at[3] - at[1] < 80 * d);
        List<Bitmap> looks = new ArrayList<>();
        looks.add(after);
        ins.runOnMainSync(() -> { c.take = new ComicRoom.Take("Paused", "1:02:07", "Camera · 48 GB free", false); page.said(); });
        looks.add(draw());
        ins.runOnMainSync(() -> { c.take = new ComicRoom.Take("Waiting", null, "Camera · 900 MB free", false); page.said(); });
        looks.add(draw());
        ins.runOnMainSync(() -> { c.take = new ComicRoom.Take("Recording", "0:09", "Voice", true); page.breath = 0; page.said(); });
        looks.add(draw());
        keep("recording", looks.toArray(new Bitmap[0]));
        float[] m = corner(1);
        tap(m[0], m[1], 60);
        until("new b");
        ins.runOnMainSync(() -> assertTrue("it flew into the corner", page.home()));
    }

    @Test
    public void aTapACornerAndAHold() {
        draw();
        tap(300, 1000, 60);                                // Capture
        until("open b");
        ins.runOnMainSync(() -> page.setFront(false));
        ins.runOnMainSync(() -> page.setFront(true));      // and back out of it
        home();
        said.clear();
        float[] m = corner(2);
        tap(m[0], m[1], 60);
        until("new c");
        ins.runOnMainSync(() -> page.setFront(false));
        ins.runOnMainSync(() -> page.setFront(true));
        home();
        said.clear();
        tap(300, 1000, 900);
        until("hold b");
        SystemClock.sleep(500);
        assertEquals("a held panel does not open too", 1, said.size());
    }

    @Test
    public void theRoomIsFoundAgainWhenItsPlaceChanged() {
        draw();
        float[] m = corner(5);
        tap(m[0], m[1] - 200, 60);
        until("open f");
        ins.runOnMainSync(() -> page.setFront(false));
        ins.runOnMainSync(() -> page.setRooms(nine("f", "b", "c", "d", "e", "a", "g", "h", "i")));
        ins.runOnMainSync(() -> page.setFront(true));
        home();
        draw();
        said.clear();
        tap(500, 500, 60);
        until("open f");
    }

    /** The page has flown all the way back. */
    private void home() { home(page); }

    private void home(ComicPage page) {
        boolean[] is = new boolean[1];
        for (int i = 0; i < 200 && !is[0]; i++) {
            SystemClock.sleep(100);
            ins.runOnMainSync(() -> is[0] = page.home());
        }
        assertTrue("it never came back", is[0]);
        SystemClock.sleep(300);
    }

    private float[] corner(int i) {
        float[] o = new float[2];
        ins.runOnMainSync(() -> System.arraycopy(page.markOf(i), 0, o, 0, 2));
        return o;
    }

    private void tap(float x, float y, long ms) {
        long t = SystemClock.uptimeMillis();
        send(t, 0, MotionEvent.ACTION_DOWN, x, y);
        SystemClock.sleep(ms);
        send(t, ms, MotionEvent.ACTION_UP, x, y);
    }

    /** What the touches go to; nothing named: the lobby's page. */
    private View touched;

    private void send(long t, long at, int action, float... xy) {
        ins.runOnMainSync(() -> {
            int n = xy.length / 2;
            MotionEvent.PointerProperties[] who = new MotionEvent.PointerProperties[n];
            MotionEvent.PointerCoords[] where = new MotionEvent.PointerCoords[n];
            for (int i = 0; i < n; i++) {
                who[i] = new MotionEvent.PointerProperties();
                who[i].id = i;
                who[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
                where[i] = new MotionEvent.PointerCoords();
                where[i].x = xy[i * 2];
                where[i].y = xy[i * 2 + 1];
                where[i].pressure = where[i].size = 1;
            }
            MotionEvent e = MotionEvent.obtain(t, t + at, action, n, who, where, 0, 0, 1, 1, 0, 0, android.view.InputDevice.SOURCE_TOUCHSCREEN, 0);
            (touched == null ? page : touched).dispatchTouchEvent(e);
            e.recycle();
        });
    }

    private void until(String what) {
        long end = SystemClock.uptimeMillis() + 15_000;
        while (SystemClock.uptimeMillis() < end) {
            if (said.contains(what)) return;
            SystemClock.sleep(50);
        }
        throw new AssertionError("no \"" + what + "\", only " + said);
    }
}
