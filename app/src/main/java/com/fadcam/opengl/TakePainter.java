package com.fadcam.opengl;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.opengl.Matrix;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.CameraType;
import com.fadcam.FLog;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.dualcam.DualCameraConfig;
import com.fadcam.fadrec.TurnedScreen;
import com.fadcam.media.FilmTurn;
import com.fadcam.ui.capture.BothRule;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.LongUnaryOperator;

/**
 * Our own painter of a take. Every picture is drawn twice from the same parts: into the film, and onto the page in the
 * page's shape, so what is shown is what is filmed. Trouble with the page never touches the film.
 */
final class TakePainter implements FilmPainter {
    private static final String TAG = "TakePainter";
    private static final float VEIL = 0.75f, SOUND_HIGH = 0.18f;
    /** A page that could not be drawn on is tried again after this long. */
    private static final long PAGE_REST_MS = 200, SLOW_MS = 80, TELL_MS = 3000;
    private static final float[] MIRROR = {-1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 1f, 0f, 0f, 1f};
    private static final FloatBuffer SOUND_AT = GlBits.floats(-1f, -1f, 1f, -1f,
            -1f, -1f + 2f * SOUND_HIGH, 1f, -1f + 2f * SOUND_HIGH);

    private final Context context;
    private final int sensorTurn, w, h;
    private final boolean screen;
    private final float density;

    private final GlDesk desk = new GlDesk();
    /** Held while a film's picture is drawn: an encoder that is full keeps it waiting, and the page must not wait along. */
    private final Object filmLock = new Object();
    private final Object pageLock = new Object();
    private Handler thread;
    private volatile boolean ready, gone;

    private final Surface film;
    private EGLSurface filmWindow = GlDesk.NONE;
    private volatile int filmW, filmH;
    @Nullable private volatile LongUnaryOperator stamps;

    @Nullable private volatile Surface page;
    private EGLSurface pageWindow = GlDesk.NONE;
    private long pageAgainAt, toldSlowAt;
    private volatile boolean showAll;
    private final TurnedSheet turned = new TurnedSheet();

    private CameraPictures pictures;
    private volatile CameraInlet first, second;
    @Nullable private volatile OnFrameAvailableListener listener;
    @Nullable private volatile PhoneHold hold;
    private volatile boolean mirror, wantSwapped, secondInFilm = true, onlyOne;
    private volatile float light = 1f;
    private boolean swapped, firstIsFront;
    private volatile DualCameraConfig both;

    private volatile float[] screenTurn;
    private volatile boolean sideways;

    private StampDrawing stamp;
    private FoundBoxes boxes;
    private LaidOver stampSheet, boxSheet, soundSheet;
    private LaidOver.Paste paste;
    private volatile String words = "", found = "";
    private String foundDrawn = "";
    private boolean asPhoto;
    private final GadgetLayerGl gadgets = new GadgetLayerGl();
    @Nullable private volatile OverlayFrameSource sound;

    TakePainter(Context context, Surface film, int sensorTurn, int w, int h, boolean screen) {
        this.context = context;
        this.film = film;
        this.sensorTurn = sensorTurn;
        this.w = w;
        this.h = h;
        this.screen = screen;
        filmW = w;
        filmH = h;
        density = context.getResources().getDisplayMetrics().density;
    }

    // ---- setting up and letting go

    @Override public void initializeEGL() {
        desk.open();
        filmWindow = desk.window(film);
        if (!desk.drawInto(filmWindow)) throw new IllegalStateException("the film cannot be drawn into");
        thread = new Handler(Looper.myLooper());
        pictures = new CameraPictures();
        paste = new LaidOver.Paste();
        Typeface font = StampDrawing.font(context);
        stamp = new StampDrawing(font);
        boxes = new FoundBoxes(font);
        stampSheet = new LaidOver(paste);
        boxSheet = new LaidOver(paste);
        soundSheet = new LaidOver(paste);
        gadgets.init();
        first = inlet(w, h);
        ready = true;
    }

    private CameraInlet inlet(int w, int h) {
        return new CameraInlet(w, h, thread, () -> {
            OnFrameAvailableListener l = listener;
            if (l != null) l.onFrameAvailable();
        });
    }

    @Override public void initializePiP(@NonNull DualCameraConfig config) {
        if (!ready) throw new IllegalStateException("not set up");
        both = config;
        firstIsFront = config.getPrimaryCamera() == DualCameraConfig.PrimaryCamera.FRONT;
        second = inlet(w, h);
    }

    @Override public void letGoOfThread() {
        synchronized (filmLock) {
            desk.stepAway();
        }
    }

    @Override public void release() {
        askThreadToLetGo();
        synchronized (filmLock) {
            if (gone) return;
            gone = true;
            ready = false;
            sound = null;
            gadgets.setSource(null);
            synchronized (pageLock) {
                desk.shut(pageWindow);
                pageWindow = GlDesk.NONE;
                page = null;
            }
            desk.shut(filmWindow);
            filmWindow = GlDesk.NONE;
            desk.close();       // and all that was made for drawing goes with it
            // The first camera may still be drawing: its surface is only let go of, never taken away under it.
            if (first != null) first.hush();
            if (second != null) {
                second.hush();
                second.release();
            }
            first = second = null;
        }
    }

    /** The context must not be destroyed while the drawing thread still has it as its own. It is given a moment. */
    private void askThreadToLetGo() {
        Handler t = thread;
        if (gone || t == null || t.getLooper() == Looper.myLooper()) return;
        CountDownLatch done = new CountDownLatch(1);
        if (!t.postAtFrontOfQueue(() -> {
            letGoOfThread();
            done.countDown();
        })) return;             // it has ended
        try {
            done.await(300, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // ---- the film

    @Override public void renderFrame(boolean again) {
        long t = SystemClock.elapsedRealtime();
        try {
            drawFilm(again);
        } catch (RuntimeException e) {
            FLog.e(TAG, "a picture did not get into the film", e);
        }
        t = slow("film", t);
        try {
            drawPage();
        } catch (RuntimeException e) {
            FLog.w(TAG, "the page was not drawn", e);
        }
        slow("page", t);
    }

    private long slow(String what, long since) {
        long now = SystemClock.elapsedRealtime();
        if (now - since > SLOW_MS && now - toldSlowAt > TELL_MS) {
            toldSlowAt = now;
            FLog.w(TAG, "slow " + what + ": " + (now - since) + " ms");
        }
        return now;
    }

    /** The film's window is this thread's to draw into, opened anew when it was lost. */
    private boolean openFilm() {
        if (!ready) return false;
        if (filmWindow != GlDesk.NONE && desk.drawInto(filmWindow)) return true;
        loseFilm();
        filmWindow = desk.window(film);
        return desk.drawInto(filmWindow);
    }

    private void loseFilm() {
        desk.shut(filmWindow);
        filmWindow = GlDesk.NONE;
    }

    private void drawFilm(boolean again) {
        synchronized (filmLock) {
            if (!openFilm()) { cc.joycreator.record.TakeTimes.mark("not drawn: the film's window is not open"); return; }
            if (!first.take() && !(again && first.hasPicture())) { cc.joycreator.record.TakeTimes.mark("not drawn: no new picture to take"); return; }
            long at = first.taken();
            LongUnaryOperator s = stamps;
            if (s != null && (at = s.applyAsLong(at)) < 0) { cc.joycreator.record.TakeTimes.mark("not drawn: its time is not in the take"); return; }
            desk.time(filmWindow, at);
            drawTake();
            if (!desk.handOver(filmWindow)) loseFilm();
            else cc.joycreator.record.TakeTimes.mark("first picture drawn into the film");
        }
    }

    /** All of a film's picture, into the window that is open. */
    private void drawTake() {
        GLES20.glViewport(0, 0, filmW, filmH);
        GLES20.glClearColor(0f, 0f, 0f, 1f);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        takeSecond();
        drawBig(false);
        if (secondInFilm) drawSmall();
        layOver(filmW, filmH, false);
    }

    @Override public void renderBlackFrame() {
        synchronized (filmLock) {
            if (!openFilm()) return;
            LongUnaryOperator s = stamps;
            long at = System.nanoTime();
            if (s != null && (at = s.applyAsLong(at)) < 0) return;
            GLES20.glClearColor(0f, 0f, 0f, 1f);
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
            desk.time(filmWindow, at);
            if (!desk.handOver(filmWindow)) loseFilm();
        }
    }

    /** Drawn where the film's next picture will be and read back, but never handed over: the film knows nothing of it. */
    @Nullable @Override public Bitmap photo() {
        synchronized (filmLock) {
            if (!openFilm()) return null;
            boolean fresh = first.take();
            if (!first.hasPicture()) return null;
            asPhoto = true;
            try {
                drawTake();
            } finally {
                asPhoto = false;
            }
            Bitmap b = read(filmW, filmH);
            if (fresh) first.keep();
            return b;
        }
    }

    private static Bitmap read(int w, int h) {
        ByteBuffer up = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder());
        GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, up);
        int[] rows = new int[w * h], row = new int[w];
        up.asIntBuffer().get(rows);
        for (int y = 0; y < (h + 1) / 2; y++) {                 // the first row read is the lowest
            int a = y * w, b = (h - 1 - y) * w;
            System.arraycopy(rows, a, row, 0, w);
            for (int x = 0; x < w; x++) {
                rows[a + x] = rows[b + x] | 0xFF000000;         // R G B A in memory: the last byte is how solid it is
                rows[b + x] = row[x] | 0xFF000000;
            }
        }
        up.clear();
        up.asIntBuffer().put(rows);
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        out.copyPixelsFromBuffer(up);
        return out;
    }

    // ---- the page

    @Override public void renderPreviewOnlyFrame() {
        synchronized (filmLock) {
            if (!openFilm()) return;
            CameraInlet b = second;
            boolean came = first.take();
            if (b != null && b.take()) came = true;
            if (!came) return;
        }
        drawPage();
    }

    @Override public void setPreviewSurface(@Nullable Surface to) {
        synchronized (pageLock) {
            if (page == to) return;
            losePage();
            page = to;
            pageAgainAt = 0;
        }
    }

    @Override public void releasePreviewEGL() {
        setPreviewSurface(null);
    }

    /** The surface stays the page's own: it is tried again. */
    private void losePage() {
        if (pageWindow == GlDesk.NONE) return;
        if (desk.isThisThreads()) desk.drawInto(filmWindow);    // a window still drawn into would not go away
        desk.shut(pageWindow);
        pageWindow = GlDesk.NONE;
    }

    private boolean openPage() {
        Surface to = page;
        if (!ready || to == null || !to.isValid()) return false;
        long now = SystemClock.elapsedRealtime();
        if (now < pageAgainAt) return false;
        if (pageWindow == GlDesk.NONE) pageWindow = desk.window(to);
        if (desk.drawInto(pageWindow)) return true;
        losePage();
        pageAgainAt = now + PAGE_REST_MS;
        return false;
    }

    private void drawPage() {
        synchronized (pageLock) {
            if (page == null || !ready) return;
            if (!first.hasPicture() && (second == null || !second.hasPicture())) return;
            if (!openPage()) return;
            try {
                int[] size = desk.size(pageWindow);
                if (size[0] > 0 && size[1] > 0) drawPage(size[0], size[1]);
            } finally {
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);     // whatever happened, the film is not drawn on a sheet
                if (!desk.handOver(pageWindow)) losePage();
                desk.drawInto(filmWindow);
            }
        }
    }

    /** A phone held on its side while the screen stays upright: all of it is drawn on a sheet that is laid down turned. */
    private void drawPage(int pageW, int pageH) {
        int turn = pageTurn(), pw = turn % 180 == 0 ? pageW : pageH, ph = turn % 180 == 0 ? pageH : pageW;
        if (turn != 0 && !turned.begin(pw, ph)) {
            turn = 0;
            pw = pageW;
            ph = pageH;
        }
        takeSecond();
        GLES20.glViewport(0, 0, pw, ph);
        GLES20.glClearColor(0f, 0f, 0f, 1f);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        int[] at;
        if (showAll && second == null && !screen) {
            PhoneHold k = hold;
            boolean wide = sensorTurn % 180 == 0;
            int held = k == null ? 0 : k.now();
            float drawn = first.shape(ownShape());
            at = PageFit.whole(FilmTurn.level(drawn, wide, filmShape(), held), pw, ph);
            GLES20.glViewport(at[0], at[1], at[2], at[3]);
            drawBig(true);
            float[] kept = FilmTurn.keeps(drawn, wide, filmShape(), held);
            at = PageFit.middle(Math.round(at[2] * kept[0]), Math.round(at[3] * kept[1]), pw, ph);
        } else if (PageFit.same(filmShape(), pw, ph)) {
            at = new int[]{0, 0, pw, ph};
            drawBig(false);
        } else {                        // beside the film: the film once more, large and dark
            at = PageFit.cover(filmShape(), pw, ph);
            GLES20.glViewport(at[0], at[1], at[2], at[3]);
            drawBig(false);
            pictures.veil(VEIL);
            at = PageFit.whole(filmShape(), pw, ph);
            GLES20.glViewport(at[0], at[1], at[2], at[3]);
            drawBig(false);
        }
        GLES20.glViewport(at[0], at[1], at[2], at[3]);
        drawSmall();
        layOver(at[2], at[3], true);
        if (turn != 0) turned.lay(pageW, pageH, turn);
    }

    /** How far the page's picture is turned for the person holding the phone to see it level. */
    private int pageTurn() {
        PhoneHold k = hold;
        return k == null || screen ? 0 : FilmTurn.shown(sensorTurn % 180 == 0, filmW > filmH, k.now(), k.screen());
    }

    // ---- the cameras' pictures

    private float filmShape() {
        return filmW / (float) filmH;
    }

    private float ownShape() {
        return Math.max(w, h) / (float) Math.min(w, h);
    }

    private void takeSecond() {
        CameraInlet b = second;
        if (b == null) return;
        swapped = wantSwapped;
        b.take();
    }

    /** Whether the big picture is a front camera's. */
    private boolean bigIsFront() {
        if (second != null) return firstIsFront != swapped;
        SharedPreferencesManager p = SharedPreferencesManager.getInstance(context);
        CameraType c = p.getCameraSelection();
        return c != null && c.isDual() ? p.isDualFrontMain() : c == CameraType.FRONT;
    }

    private void drawBig(boolean all) {
        CameraInlet of = second != null && swapped ? second : first;
        if (of.hasPicture()) pictures.big(of.texture, lay(of, !screen && bigIsFront(), all), light);
    }

    private void drawSmall() {
        DualCameraConfig k = both;
        CameraInlet of = swapped ? first : second;
        if (second == null || onlyOne || k == null || !of.hasPicture()) return;
        int fw = filmW, fh = filmH;
        float[] at = BothRule.seat(fw, fh, fw, fh, k.getPipPosition(), k.getPipSize(), k.getPipMarginDp() * density);
        float l = at[0] / fw * 2f - 1f, t = 1f - at[1] / fh * 2f, r = at[2] / fw * 2f - 1f, b = 1f - at[3] / fh * 2f;
        pictures.small(of.texture, lay(of, !bigIsFront(), false), GlBits.floats(l, b, r, b, l, t, r, t), filmShape(),
                k.isRoundPipCorners(), k.isShowPipBorder());
    }

    /** From a place in the film to the place in the camera's texture seen there: level, never squashed ({@link FilmTurn}). */
    private float[] lay(CameraInlet of, boolean front, boolean all) {
        if (screen) return screenTurn == null ? of.lie : times(of.lie, screenTurn);
        PhoneHold k = hold;
        float[] out = times(of.lie, FilmTurn.matrix(of.shape(ownShape()), sensorTurn % 180 == 0, filmShape(),
                k == null ? 0 : k.now(), front && !FilmTurn.mirrors(of.lie), all));
        return front && mirror ? times(out, MIRROR) : out;
    }

    private static float[] times(float[] a, float[] b) {
        float[] out = new float[16];
        Matrix.multiplyMM(out, 0, a, 0, b, 0);
        return out;
    }

    // ---- what is laid over them

    /** Trouble with any of these costs the film nothing but them. */
    private void layOver(int w, int h, boolean onPage) {
        try {
            layAll(w, h, onPage);
        } catch (RuntimeException e) {
            GlBits.blend(false);
            FLog.w(TAG, "not laid over the picture", e);
        }
    }

    private void layAll(int w, int h, boolean onPage) {
        String say = words;
        if (!asPhoto && !say.trim().isEmpty()) {
            Bitmap b = stamp.drawn(say, sideways ? filmH : filmW);
            if (b != null) stampSheet.picture(b);
            stampSheet.draw(GlBits.floats(stamp.corners(w, h, filmH >= filmW, screen, sideways)));
        }
        String boxed = found;
        if (onPage && !boxed.isEmpty()) {
            String now = boxed + filmW + 'x' + filmH;
            if (!now.equals(foundDrawn)) boxSheet.picture(boxes.drawn(boxed, filmW, filmH));
            foundDrawn = now;
            boxSheet.draw(GlBits.WHOLE);
        }
        OverlayFrameSource s = sound;
        Bitmap heard = s == null ? null : s.renderFrame(w, Math.max(1, Math.round(h * SOUND_HIGH)), density);
        if (heard != null && !heard.isRecycled()) {
            soundSheet.picture(heard);
            soundSheet.draw(SOUND_AT);
        }
        gadgets.draw(paste.program, paste.corner, paste.place, paste.sheet);
    }

    @Override public void setWatermarkText(@Nullable String text) {
        String t = text == null ? "" : text, boxed = "";
        if (t.startsWith(FoundBoxes.BEGIN)) {
            boxed = t.substring(FoundBoxes.BEGIN.length());
            int cut = boxed.indexOf(FoundBoxes.STAMP);
            t = cut < 0 ? "" : boxed.substring(cut + FoundBoxes.STAMP.length());
            if (cut >= 0) boxed = boxed.substring(0, cut);
        }
        words = t;
        found = boxed;
    }

    @Override public void setVisualizerSource(@Nullable OverlayFrameSource source, boolean on) {
        sound = on ? source : null;
    }

    @Override public void setGadgetSource(@Nullable OverlayFrameSource source) {
        gadgets.setSource(source);
    }

    // ---- what the recorder says

    @Nullable @Override public Surface getCameraInputSurface() {
        CameraInlet a = first;
        return a == null ? null : a.into;
    }

    @Nullable @Override public Surface getSecondaryCameraInputSurface() {
        CameraInlet b = second;
        return b == null ? null : b.into;
    }

    @Override public void setStamps(@Nullable LongUnaryOperator s) {
        stamps = s;
    }

    @Override public void setOnFrameAvailableListener(@Nullable OnFrameAvailableListener l) {
        listener = l;
    }

    @Override public void setEncoderDimensions(int w, int h) {
        if (w <= 0 || h <= 0) return;
        filmW = w;
        filmH = h;
    }

    @Override public void setCameraSize(int w, int h) {
        CameraInlet a = first;
        if (a != null && w > 0 && h > 0) a.size(w, h);
    }

    @Override public void setSecondCameraSize(int w, int h) {
        CameraInlet b = second;
        if (b != null && w > 0 && h > 0) b.size(w, h);
    }

    @Override public void setShowAll(boolean all) {
        showAll = all;
    }

    @Override public void setHold(@Nullable PhoneHold k) {
        hold = k;
    }

    @Override public void setExposureCompensation(float stops) {
        light = (float) Math.pow(2, Math.max(-4f, Math.min(4f, stops)));
    }

    @Override public void setFrontVideoMirrorEnabled(boolean on) {
        mirror = on;
    }

    @Override public void setCamerasSwapped(boolean s) {
        wantSwapped = s;
    }

    @Override public void setPipInRecording(boolean in) {
        secondInFilm = in;
    }

    @Override public void setOnlyOne() {
        onlyOne = true;
    }

    @Override public void updatePipConfig(@NonNull DualCameraConfig config) {
        if (second != null) both = config;
    }

    // ---- a turning screen

    @Override public void setScreenTurned(boolean lie, int captureW, int captureH) {
        if (!screen || first == null || captureW <= 0 || captureH <= 0) return;
        first.buffer(captureW, captureH);
        screenTurn = TurnedScreen.filmTurn(w, h, new int[]{captureW, captureH}, lie);
        sideways = lie;
    }

    @Nullable @Override public Surface freshInput(int w, int h) {
        if (!screen || !ready) return null;
        CameraInlet old = first;
        old.hush();
        desk.drawInto(filmWindow);
        first = inlet(w, h);
        // The system may still be drawing its last picture into the old one.
        thread.postDelayed(() -> {
            old.release();
            if (desk.isThisThreads()) GLES20.glDeleteTextures(1, new int[]{old.texture}, 0);
        }, 1000);
        return first.into;
    }
}
