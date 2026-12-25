package com.fadcam.opengl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Shader;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Log;
import android.view.Surface;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.CameraType;
import com.fadcam.Constants;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.dualcam.DualCameraConfig;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/**
 * The painter of a take, old and ours, given the very same pictures: what reaches the film and the page must be the same,
 * pixel by pixel. And what ours does better: a photo leaves the film alone, a lost page comes back, boxes keep their shape.
 */
@RunWith(AndroidJUnit4.class)
public class PainterTwinTest {
    private static final String TAG = "PainterTwin";
    private static final int W = 640, H = 360;

    private Context context;
    private CameraType camera;

    @Before public void before() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        camera = SharedPreferencesManager.getInstance(context).getCameraSelection();
    }

    @After public void after() {
        PhoneHold.holdForTest(-1);
        choose(camera);
    }

    private void choose(CameraType c) {
        SharedPreferencesManager.getInstance(context).sharedPreferences.edit()
                .putString(Constants.PREF_CAMERA_SELECTION, c.toString()).commit();
    }

    /** One way of filming. */
    private static final class Case {
        String name;
        int filmW = H, filmH = W, sensor = 90, hold = -1;
        int camW, camH, pageW, pageH;
        boolean screen, front, mirror, showAll, swapped, secondFilmed = true;
        String stamp = "";
        float stops;
        DualCameraConfig both;
        int[] turnedTo;
        boolean sideways, sound, gadgets, black;

        Case(String name) { this.name = name; }
        Case film(int w, int h) { filmW = w; filmH = h; return this; }
        Case camera(int w, int h) { camW = w; camH = h; return this; }
        Case page(int w, int h) { pageW = w; pageH = h; return this; }
        Case stamp(String s) { stamp = s; return this; }
    }

    private interface Make { FilmPainter of(Surface film, Case k); }

    private FilmPainter old(Surface s, Case k) {
        return new GLWatermarkRenderer(context, s, "portrait", k.sensor, k.screen ? k.filmW : W, k.screen ? k.filmH : H, k.screen);
    }

    private FilmPainter ours(Surface s, Case k) {
        return new TakePainter(context, s, k.sensor, k.screen ? k.filmW : W, k.screen ? k.filmH : H, k.screen);
    }

    /** A painter at work, with a film and a page that can be looked at. */
    private final class Rig implements AutoCloseable {
        final HandlerThread thread = new HandlerThread("painter");
        final Handler handler;
        final ImageReader film, page;
        final Case k;
        FilmPainter painter;
        volatile int came;
        PhoneHold hold;

        Rig(Make make, Case k) throws Exception {
            this.k = k;
            thread.start();
            handler = new Handler(thread.getLooper());
            film = ImageReader.newInstance(k.filmW, k.filmH, PixelFormat.RGBA_8888, 3);
            page = k.pageW > 0 ? ImageReader.newInstance(k.pageW, k.pageH, PixelFormat.RGBA_8888, 3) : null;
            on(() -> {
                painter = make.of(film.getSurface(), k);
                if (k.hold >= 0) {
                    PhoneHold.holdForTest(k.hold);
                    hold = new PhoneHold(context);
                    painter.setHold(hold);
                }
                painter.setStamps(ns -> 5_000_000_000L);
                painter.setFrontVideoMirrorEnabled(k.mirror);
                if (k.gadgets) painter.setGadgetSource((w, h, d) -> glow(w, h, Color.MAGENTA));
                painter.setEncoderDimensions(k.filmW, k.filmH);
                painter.initializeEGL();
                if (k.both != null) painter.initializePiP(k.both);
                if (page != null) painter.setPreviewSurface(page.getSurface());
                painter.setOnFrameAvailableListener(() -> came++);
                if (k.camW > 0) painter.setCameraSize(k.camW, k.camH);
                if (k.camW > 0 && k.both != null) painter.setSecondCameraSize(k.camW, k.camH);
                painter.setShowAll(k.showAll);
                painter.setExposureCompensation(k.stops);
                painter.setCamerasSwapped(k.swapped);
                painter.setPipInRecording(k.secondFilmed);
                if (k.turnedTo != null) painter.setScreenTurned(k.sideways, k.turnedTo[0], k.turnedTo[1]);
                if (k.sound) painter.setVisualizerSource((w, h, d) -> glow(w, h, Color.CYAN), true);
                painter.setWatermarkText(k.stamp);
                return null;
            });
        }

        <T> T on(Callable<T> what) throws Exception {
            FutureTask<T> t = new FutureTask<>(what);
            handler.post(t);
            return t.get(20, TimeUnit.SECONDS);
        }

        /** A camera draws one picture. */
        void feed(int which, int mark) throws Exception {
            int was = came;
            Surface s = on(() -> which == 0 ? painter.getCameraInputSurface() : painter.getSecondaryCameraInputSurface());
            Canvas c = s.lockCanvas(null);
            scene(c, which, mark);
            s.unlockCanvasAndPost(c);
            for (int i = 0; i < 200 && came == was; i++) SystemClock.sleep(10);
            assertTrue(k.name + ": the picture never came", came > was);
        }

        @Override public void close() throws Exception {
            on(() -> { painter.letGoOfThread(); return null; });
            painter.release();
            if (hold != null) hold.disable();
            thread.quitSafely();
            film.close();
            if (page != null) page.close();
        }
    }

    /** Colours that tell every place and every way round apart. */
    private static void scene(Canvas c, int which, int mark) {
        int w = c.getWidth(), h = c.getHeight();
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, w, h, which == 0 ? 0xFF103060 : 0xFF602010, which == 0 ? 0xFFF0C040 : 0xFF40F0C0,
                Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
        int[] corners = {Color.RED, Color.GREEN, Color.BLUE, Color.WHITE};
        for (int i = 0; i < 4; i++) {
            p.setColor(corners[(i + which) % 4]);
            float x = i % 2 == 0 ? 0 : w - 60, y = i < 2 ? 0 : h - 40;
            c.drawRect(x, y, x + 60, y + 40, p);
        }
        p.setColor(Color.BLACK);
        p.setTextSize(h / 4f);
        c.drawText((which == 0 ? "First " : "Second ") + mark, w * 0.15f, h * 0.6f, p);
    }

    private static Bitmap glow(int w, int h, int ink) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(ink);
        p.setAlpha(140);
        new Canvas(b).drawOval(w * 0.2f, 0, w * 0.8f, h, p);
        return b;
    }

    private static final class Seen {
        int[] film, page;
        long at;
    }

    private Seen see(Make make, Case k) throws Exception {
        choose(k.front ? CameraType.FRONT : CameraType.BACK);
        try (Rig r = new Rig(make, k)) {
            r.feed(0, 1);
            if (k.both != null) r.feed(1, 1);
            r.on(() -> { r.painter.renderFrame(true); return null; });
            Seen s = new Seen();
            try (Image i = next(r.film)) {
                assertNotNull(k.name + ": nothing was filmed", i);
                s.film = pixels(i);
                s.at = i.getTimestamp();
            }
            if (r.page != null) {
                try (Image i = next(r.page)) {
                    assertNotNull(k.name + ": nothing on the page", i);
                    s.page = pixels(i);
                }
            }
            if (k.black) {
                r.on(() -> { r.painter.renderBlackFrame(); return null; });
                try (Image i = next(r.film)) {
                    assertNotNull(k.name + ": no black picture", i);
                    for (int p : pixels(i)) assertEquals("black", 0, p & 0xFFFFFF);
                }
            }
            return s;
        }
    }

    private static Image next(ImageReader r) {
        for (int i = 0; i < 100; i++) {
            Image got = r.acquireNextImage();
            if (got != null) return got;
            SystemClock.sleep(20);
        }
        return null;
    }

    private static int[] pixels(Image i) {
        Image.Plane p = i.getPlanes()[0];
        int w = i.getWidth(), h = i.getHeight(), row = p.getRowStride() / 4;
        IntBuffer b = p.getBuffer().asIntBuffer();
        int[] out = new int[w * h];
        for (int y = 0; y < h; y++) {
            b.position(y * row);
            b.get(out, y * w, w);
        }
        return out;         // blue and red changed places: the same for both painters
    }

    /** {how many pixels differ, by how much at most, how many by more than {@code near}} */
    private static int[] apart(int[] a, int[] b, int near) {
        int n = 0, most = 0, far = 0;
        for (int i = 0; i < a.length; i++) {
            if (a[i] == b[i]) continue;
            int d = 0;
            for (int s = 0; s < 24; s += 8) d = Math.max(d, Math.abs((a[i] >> s & 255) - (b[i] >> s & 255)));
            if (d == 0) continue;
            n++;
            most = Math.max(most, d);
            if (d > near) far++;
        }
        return new int[]{n, most, far};
    }

    private final List<String> wrong = new ArrayList<>();

    private void twin(Case k) throws Exception {
        Seen a = see(this::old, k), b = see(this::ours, k);
        assertEquals(k.name + ": the picture's time", a.at, b.at);
        compare(k.name + ", film", a.film, b.film, k.filmW, k.filmH);
        if (a.page != null) compare(k.name + ", page", a.page, b.page, k.pageW, k.pageH);
    }

    private void compare(String what, int[] a, int[] b, int w, int h) throws Exception {
        assertTrue(what + ": all one colour, so it proves nothing", many(a));
        int[] d = apart(a, b, 2);
        Log.i(TAG, what + ": " + d[0] + " pixels differ, by " + d[1] + " at most");
        if (d[2] == 0) return;
        wrong.add(what + ": " + d[2] + " pixels by up to " + d[1]);
        save(what + " old", a, w, h);
        save(what + " ours", b, w, h);
    }

    private static boolean many(int[] a) {
        java.util.HashSet<Integer> s = new java.util.HashSet<>();
        for (int i = 0; i < a.length && s.size() < 50; i += 7) s.add(a[i]);
        return s.size() >= 50;
    }

    private void save(String name, int[] rgba, int w, int h) throws Exception {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        int[] out = new int[rgba.length];
        for (int i = 0; i < out.length; i++) {
            int p = rgba[i];
            out[i] = 0xFF000000 | (p & 0xFF) << 16 | p & 0xFF00 | p >> 16 & 0xFF;
        }
        b.setPixels(out, 0, w, 0, 0, w, h);
        File dir = new File(context.getFilesDir(), "avatar-emu/painter");
        dir.mkdirs();
        try (FileOutputStream f = new FileOutputStream(new File(dir, name.replaceAll("[^a-zA-Z0-9]+", "-") + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
    }

    private void allRight() {
        if (!wrong.isEmpty()) fail(String.join("\n", wrong));
    }

    private static final String STAMP = "Joy Creator - 25/Dec/2026 10:15:33 AM\n52.3702, 4.8952\nA longer line that says where this was";

    /** One camera, every way of holding the phone, films of both shapes, and the page in shapes of its own. */
    @Test public void oneCamera() throws Exception {
        for (int sensor : new int[]{90, 0}) {
            for (int hold = 0; hold < 360; hold += 90) {
                for (int wide = 0; wide < 2; wide++) {
                    Case k = new Case("sensor " + sensor + " held " + hold + (wide == 1 ? " wide" : " upright"))
                            .film(wide == 1 ? W : H, wide == 1 ? H : W).page(450, 610);
                    k.sensor = sensor;
                    k.hold = hold;
                    twin(k);
                }
            }
        }
        twin(new Case("a page as the film").page(H, W));
        twin(new Case("a wide page").page(700, 300));
        Case all = new Case("all the camera sees").film(W, H).camera(640, 480).page(450, 610);
        all.showAll = true;
        twin(all);
        all = new Case("all, upright").camera(640, 480).page(450, 610);
        all.showAll = true;
        all.stamp(STAMP);
        twin(all);
        twin(new Case("a camera of another shape").camera(480, 480).page(450, 610));
        for (float stops : new float[]{-1.5f, 0.7f, 2f, 9f}) {
            Case k = new Case("light " + stops);
            k.stops = stops;
            twin(k);
        }
        for (int f = 0; f < 4; f++) {
            Case k = new Case("front" + (f % 2 == 1 ? " mirrored" : "") + (f > 1 ? " held 90 wide" : ""));
            k.sensor = 270;
            k.front = true;
            k.mirror = f % 2 == 1;
            if (f > 1) {
                k.film(W, H).page(450, 610);
                k.hold = 90;
            }
            twin(k);
        }
        Case black = new Case("no camera");
        black.black = true;
        twin(black);
        allRight();
    }

    /** What is laid over the film. */
    @Test public void stampSoundAndGadgets() throws Exception {
        for (String s : new String[]{"Joy", STAMP, "One line of the usual length, 10:15:33", " \n ", "<ICON> Joy\n\n<FADCAM_ICON>",
                "a very long stamp that runs on and on past the edge of any film that a phone can make, and then some more"}) {
            twin(new Case("stamp " + s.length()).page(450, 610).stamp(s));
        }
        twin(new Case("stamp on a big film").film(1080, 1920).stamp(STAMP));
        twin(new Case("stamp on a square film").film(480, 480).stamp(STAMP));
        Case k = new Case("sound").page(450, 610).stamp(STAMP);
        k.sound = true;
        twin(k);
        k = new Case("gadgets and sound");
        k.sound = k.gadgets = true;
        twin(k);
        // A wide film, so that the old one's boxes lie on a sheet of the film's own shape.
        String boxes = "__DF_OVERLAY__:Cat|0.87|0.4|0.5|0.3|0.4|PET;Car|1|0.8|0.2|0.5|0.3|VEHICLE;|x|0.2|0.2|0.1|0.1|PERSON;bad|1|2";
        twin(new Case("boxes").film(W, H).page(W, H).stamp(boxes + "||wm||Joy"));
        twin(new Case("boxes alone").film(W, H).page(450, 610).stamp(boxes));
        allRight();
    }

    @Test public void theScreen() throws Exception {
        for (int i = 0; i < 6; i++) {
            Case k = new Case("screen " + i).film(i == 5 ? W : H, i == 5 ? H : W).page(300, 500).stamp(STAMP);
            k.screen = true;
            k.sensor = 0;
            if (i == 1) k.turnedTo = new int[]{H, W};
            if (i == 2 || i == 4) k.turnedTo = new int[]{W, H};
            if (i == 3) k.turnedTo = new int[]{H, 800};
            if (i == 4) k.turnedTo = new int[]{800, H};
            k.sideways = i == 2 || i == 4;
            k.sound = i == 0;
            if (i == 5) k.stamp("Joy");
            twin(k);
        }
        allRight();
    }

    @Test public void twoCameras() throws Exception {
        for (DualCameraConfig.PipPosition at : DualCameraConfig.PipPosition.values()) {
            for (DualCameraConfig.PipSize size : DualCameraConfig.PipSize.values()) {
                int n = at.ordinal() * 3 + size.ordinal();
                Case k = new Case("two " + at + " " + size).page(450, 610);
                if (n % 2 == 1) k.film(W, H);
                k.both = new DualCameraConfig.Builder().pipPosition(at).pipSize(size).pipMarginDp(4 * (n % 4))
                        .roundPipCorners(n % 3 != 0).showPipBorder(n % 4 != 1)
                        .primaryCamera(n % 5 == 0 ? DualCameraConfig.PrimaryCamera.FRONT : DualCameraConfig.PrimaryCamera.BACK).build();
                k.swapped = n % 2 == 0;
                k.mirror = n % 3 == 1;
                k.hold = 90 * (n % 4);
                k.secondFilmed = n % 6 != 5;
                if (n % 4 == 2) k.camera(480, 360);
                twin(k);
            }
        }
        allRight();
    }

    // ---- what ours does better

    /** A photo in the middle of a take: a good one, without the stamp, and the film gets every picture with its stamp. */
    @Test public void aPhotoLeavesTheFilmAlone() throws Exception {
        Case plain = new Case("without a stamp"), k = new Case("a take").stamp(STAMP);
        int[] bare = see(this::ours, plain).film, stamped = see(this::ours, k).film;
        try (Rig r = new Rig(this::ours, k)) {
            assertNull("a photo of nothing", r.on(() -> r.painter.photo()));
            r.feed(0, 1);
            Bitmap photo = r.on(() -> r.painter.photo());
            assertNotNull("no photo", photo);
            assertNull("the photo went into the film", r.film.acquireNextImage());
            int[] p = new int[k.filmW * k.filmH];
            photo.getPixels(p, 0, k.filmW, 0, 0, k.filmW, k.filmH);
            for (int i = 0; i < p.length; i++) {
                assertEquals("see-through", 255, p[i] >>> 24);
                p[i] = p[i] & 0xFF00FF00 | (p[i] & 255) << 16 | p[i] >> 16 & 255;
            }
            int[] d = apart(bare, p, 1);
            assertEquals("the photo is not the film's picture (by " + d[1] + ")", 0, d[2]);
            r.on(() -> { r.painter.renderFrame(false); return null; });     // the same picture still counts as new
            try (Image i = next(r.film)) {
                assertNotNull("the picture was lost to the photo", i);
                assertEquals("the stamp is missing", 0, apart(stamped, pixels(i), 1)[2]);
            }
        }
    }

    /** A page that goes away mid-take costs the film nothing, and the next page is drawn on at once. */
    @Test public void aLostPageComesBack() throws Exception {
        Case k = new Case("a page").page(300, 500);
        try (Rig r = new Rig(this::ours, k)) {
            for (int n = 0; n < 3; n++) {
                ImageReader page = ImageReader.newInstance(300, 500 - 60 * n, PixelFormat.RGBA_8888, 3);
                r.on(() -> { r.painter.setPreviewSurface(page.getSurface()); return null; });
                r.feed(0, n);
                r.on(() -> { r.painter.renderFrame(); return null; });
                try (Image i = next(page); Image f = next(r.film)) {
                    assertNotNull("page " + n + " is empty", i);
                    assertNotNull("film", f);
                }
                page.close();                                           // gone, and nobody said so
                for (int i = 0; i < 4; i++) {
                    r.feed(0, 10 * n + i);
                    r.on(() -> { r.painter.renderFrame(); return null; });
                    try (Image f = next(r.film)) {
                        assertNotNull("the film stopped with the page", f);
                    }
                }
            }
        }
    }

    /** Let go of while the drawing thread lives on and is not told: nothing may fall over, however often. */
    @Test public void letGoOfAnyWay() throws Exception {
        for (int n = 0; n < 12; n++) {
            Case k = new Case("take " + n).page(300, 500).stamp(STAMP);
            Rig r = new Rig(this::ours, k);
            r.feed(0, n);
            r.on(() -> { r.painter.renderFrame(); return null; });
            if (n % 3 == 0) {
                r.on(() -> { r.painter.release(); return null; });
            } else {
                CountDownLatch busy = new CountDownLatch(1);
                r.handler.post(() -> {
                    busy.countDown();
                    r.painter.renderFrame(true);
                });
                busy.await(5, TimeUnit.SECONDS);
                r.painter.release();
            }
            r.painter.release();
            assertNull(r.painter.getCameraInputSurface());
            r.on(() -> {                                                // late calls ask nothing of a painter that is gone
                r.painter.renderFrame(true);
                r.painter.renderPreviewOnlyFrame();
                r.painter.renderBlackFrame();
                assertNull(r.painter.photo());
                r.painter.setPreviewSurface(null);
                return null;
            });
            r.thread.quitSafely();
            r.thread.join(5000);
            r.film.close();
            r.page.close();
        }
    }

    /** Boxes on an upright film: as high as they are wide when they should be. The old ones were pulled to three times that. */
    @Test public void boxesKeepTheirShape() {
        Bitmap b = new FoundBoxes(StampDrawing.font(context)).drawn("I|1|0.5|0.6|0.4|0.2|PERSON", 720, 1280);
        assertEquals(720, b.getWidth());
        assertEquals(1280, b.getHeight());
        assertTrue("no box", Color.alpha(b.getPixel(360, Math.round(1280 * 0.5f))) > 200);
        assertEquals("not empty inside", 0, b.getPixel(360, 768));
    }
}
