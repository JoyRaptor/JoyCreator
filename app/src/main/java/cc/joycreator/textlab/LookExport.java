package cc.joycreator.textlab;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.ReadableNames;
import com.fadcam.joyfolder.SheetName;
import com.fadcam.joyfolder.android.JoyFolderHome;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * TextLab's quick export (owner, 2026-11-12): the look on the screen, with its words, straight out as a
 * picture, a video or a moving sheet, at a chosen shape and size, into the Joy Creator folder's exports (where
 * Studio's go). Each export runs on a GL thread of its own with its own renderer, let go when it is done, so the
 * screen's picture and the look previews are never disturbed.
 *
 * <p>The frame: the look is fitted to the chosen shape by widening its margins ({@link LookFrame}), so the
 * look's own stage fills a wide, square or tall frame and the words sit in the middle.</p>
 */
public final class LookExport {

    private static final String TAG = "TextLab";
    /** A picture is the look's moment with the letters in and the look in its stride (as the previews). */
    static final double PICTURE_AT = LookPreview.START;

    public enum Kind { PICTURE, VIDEO, SHEET }

    /** What to make. */
    public static final class Job {
        @NonNull public final JSONObject look;
        @NonNull public final String words;
        @NonNull public final Kind kind;
        /** The frame (a picture or video) or one cell of the sheet, px. */
        public final int w, h;
        /** See-through, no stage (a picture or a sheet; a video always has its stage). */
        public final boolean clear;
        /** A video's length. */
        public final double seconds;

        public Job(@NonNull JSONObject look, @NonNull String words, @NonNull Kind kind, int w, int h, boolean clear,
                   double seconds) {
            this.look = look;
            this.words = words;
            this.kind = kind;
            this.w = w;
            this.h = h;
            this.clear = clear && kind != Kind.VIDEO;
            this.seconds = seconds;
        }
    }

    /** Called on the main thread. */
    public interface Listener {
        void progress(float done);

        /** Where it went (a path in the folder, for the person), or why not; both null when it was stopped. */
        void done(@Nullable String where, @Nullable String problem);
    }

    static final int FPS = 30;

    private final Context app;
    private final Job job;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final HandlerThread thread = new HandlerThread("textlab-export");
    private volatile boolean stop;
    /** HERO-1: a lobby hero clip, written here (beside the hero's still) instead of into the person's exports. */
    @Nullable private File heroOut;

    private EGLDisplay display = EGL14.EGL_NO_DISPLAY;
    private EGLContext context = EGL14.EGL_NO_CONTEXT;
    private EGLSurface idle = EGL14.EGL_NO_SURFACE;
    private EGLConfig config;
    private TextLabRenderer r;

    private LookExport(@NonNull Context c, @NonNull Job job, @NonNull Listener l) {
        app = c.getApplicationContext();
        this.job = job;
        listener = l;
    }

    /** The Export dialog (type, shape, size) for {@code look} with {@code words}, as TextLab's export button opens it. */
    public static void ask(@NonNull android.app.Activity a, @NonNull JSONObject look, @NonNull String words) {
        LookExportDialog.show(a, look, words, () -> { }, () -> { });
    }

    /** Start an export; {@link #stop()} ends it early (nothing is saved). */
    @NonNull
    public static LookExport start(@NonNull Context c, @NonNull Job job, @NonNull Listener l) {
        LookExport e = new LookExport(c, job, l);
        e.thread.start();
        new Handler(e.thread.getLooper()).post(e::run);
        return e;
    }

    public void stop() {
        stop = true;
    }

    /**
     * HERO-1: the lobby hero's clip for a look, made by this same renderer and encoder at the hero card's size
     * ({@code w} x {@code h}), {@code seconds} long, from the look's moment in its stride (as its previews), and
     * written to {@code out} (a {@code .hero.mp4} beside the hero's still). Never into the person's exports.
     * {@code done} runs on the main thread: the path, or null when it was not made (always null on a phone with no
     * hardware H.264 encoder: {@link com.fadcam.ui.lobby.hero.HeroEncoderRule}).
     */
    public static void heroClip(@NonNull Context c, @NonNull JSONObject look, @NonNull String words, int w, int h,
                                double seconds, @NonNull File out, @NonNull java.util.function.Consumer<String> done) {
        // The other rooms' rule for a lobby clip: a phone with only a software encoder makes none. It took the
        // processor for the whole three seconds and held a slow phone up, for a picture nobody had asked for.
        // Asked before anything is set up, so the answer comes at once. An export the person asks for is not held to it.
        if (com.fadcam.ui.lobby.hero.HeroClipRing.hardwareEncoder(w, h) == null) {
            Log.i(TAG, "no lobby clip: no hardware H.264 encoder: a software one would slow the room");
            new Handler(Looper.getMainLooper()).post(() -> done.accept(null));
            return;
        }
        Job job = new Job(look, words, Kind.VIDEO, w, h, false, seconds);
        LookExport e = new LookExport(c, job, new Listener() {
            @Override public void progress(float f) { }
            @Override public void done(@Nullable String where, @Nullable String problem) { done.accept(where); }
        });
        e.heroOut = out;
        e.thread.start();
        new Handler(e.thread.getLooper()).post(e::run);
    }

    /** The file's name: the words, then the look ("HELLO - Dark Steel.mp4"). */
    @NonNull
    static String baseName(@NonNull String words, @NonNull JSONObject look) {
        String w = ReadableNames.shortened(ReadableNames.sanitize(words.replace('\n', ' ')).trim(), 40, 100);
        String l = ReadableNames.shortened(ReadableNames.sanitize(look.optString("name", look.optString("id", ""))).trim(), 60, 100);
        if (w.equals("Untitled")) w = "";                  // "." or "?": no name, so the look's alone
        String b = w.isEmpty() ? l : l.isEmpty() ? w : w + " - " + l;
        return b.isEmpty() ? "Text look" : b;
    }

    // ---- the export thread ----------------------------------------------------------------------

    private void run() {
        File tmp = null;
        try {
            setupEgl();
            r = new TextLabRenderer(TextLabRenderer.Assets.load(app.getAssets()), app);
            r.output = job.clear ? TextLabRenderer.CLEAR : TextLabRenderer.FOR_SCREEN;
            Bitmap ph = TlPhoto.waitFor(app, job.look);   // the look's own picture behind the words (LAB-03)
            if (ph != null) {
                r.setPhoto(ph);
                ph.recycle();
            }
            String inkRel = job.look.optString(TlInk.KEY, "");   // TX-k: the look's drawing as the letters
            Bitmap ink = inkRel.isEmpty() ? null : TlPhoto.load(app, inkRel);
            if (ink != null) {
                r.setInk(ink);
                ink.recycle();
            }
            String matRel = job.look.optString(TlMatcap.KEY, "");   // P046: the material from a photo of a shiny ball
            Bitmap mat = matRel.isEmpty() ? null : TlPhoto.load(app, matRel);
            if (mat != null) {
                r.setMaterial(mat);
                mat.recycle();
            }
            fit(job.w, job.h);
            String base = baseName(job.words, job.look);
            File dir = new File(app.getCacheDir(), "textlab/export");
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
            String name;
            long t0 = System.nanoTime();
            // a file of this export's own (LAB-05): a stopped export still finishing never shares one with the next
            switch (job.kind) {
                case VIDEO:
                    name = base + ".mp4";
                    if (heroOut != null) {
                        // the hero's clip is made beside its still under a temporary name, then put in place whole
                        tmp = com.fadcam.ui.lobby.hero.HeroFiles.partFor(heroOut);
                        heroVideo(tmp);
                    } else {
                        tmp = File.createTempFile("export-", ".mp4", dir);
                        video(tmp);
                    }
                    break;
                case SHEET:
                    name = SheetName.of(base, LookPreview.COLS, LookPreview.ROWS);
                    tmp = File.createTempFile("export-", ".sprite.png", dir);
                    writePng(sheet(), tmp);
                    break;
                default:
                    name = base + ".png";
                    tmp = File.createTempFile("export-", ".png", dir);
                    writePng(picture(), tmp);
            }
            Log.i(TAG, "export " + job.kind + " " + job.w + "x" + job.h + " made in "
                    + (System.nanoTime() - t0) / 1_000_000 + " ms");
            checkStop();   // LAB-04: stopped while it was being made: nothing goes into the folder
            if (heroOut != null) {
                File clip = com.fadcam.ui.lobby.hero.HeroFiles.clipFor(heroOut);
                String made = com.fadcam.ui.lobby.hero.HeroFiles.publish(tmp, clip) ? clip.getPath() : null;
                main.post(() -> listener.done(made, null));
                return;
            }
            String where = place(tmp, name);
            main.post(() -> listener.done(where, null));
        } catch (ExportStopped s) {
            main.post(() -> listener.done(null, null));
        } catch (OutOfMemoryError e) {
            Log.w(TAG, "export too big", e);
            main.post(() -> listener.done(null, app.getString(com.fadcam.R.string.textlab_export_too_big)));
        } catch (Throwable e) {
            Log.w(TAG, "export failed", e);
            String why = e.getMessage() != null && e.getMessage().startsWith("This phone") ? e.getMessage()
                    : app.getString(com.fadcam.R.string.textlab_export_went_wrong);
            main.post(() -> listener.done(null, why));
        } finally {
            if (tmp != null) //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            release();
            thread.quitSafely();
        }
    }

    private void progress(float f) {
        main.post(() -> listener.progress(f));
    }

    private void checkStop() {
        if (stop) throw new ExportStopped();
    }

    /** Lay the look out once, then widen its margins to the frame's shape. */
    private void fit(int w, int h) throws Exception {
        r.setLook(job.look);
        r.setText(job.words);
        r.setSize(w, h);
        r.frame(1000);
        r.setLook(LookFrame.framed(job.look, r.fieldEm(), (double) w / h, r.knob("floorLine")));
        r.setSize(w, h);
    }

    @NonNull
    private Bitmap picture() {
        r.still(PICTURE_AT);
        checkStop();
        progress(0.7f);
        Bitmap b = exact(r.readBitmap(), job.w, job.h);
        if (stop) {
            b.recycle();
            throw new ExportStopped();
        }
        return b;
    }

    /** The look's two seconds as a 5 x 4 sheet, from the same moment as the previews, at 10 frames a second. */
    @NonNull
    private Bitmap sheet() {
        int cw = job.w, ch = job.h, n = LookPreview.COLS * LookPreview.ROWS;
        Bitmap sheet = Bitmap.createBitmap(LookPreview.COLS * cw, LookPreview.ROWS * ch, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(sheet);
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        r.still(PICTURE_AT);
        int ticksPerFrame = 60 / SheetName.FPS, tick = 0;
        for (int i = 0; i < n; i++) {
            checkStop();
            if (i > 0) {
                for (int k = 0; k < ticksPerFrame; k++) r.frame(1000 + ++tick / 60.0);
            }
            Bitmap f = r.readBitmap();
            int x = (i % LookPreview.COLS) * cw, y = (i / LookPreview.COLS) * ch;
            c.drawBitmap(f, null, new Rect(x, y, x + cw, y + ch), p);
            f.recycle();
            progress((i + 1f) / n);
        }
        return sheet;
    }

    /** From the start, so the letters arrive, for the chosen length. */
    private void video(@NonNull File out) throws Exception {
        String no = LookVideo.refuses(job.w, job.h, FPS);
        if (no != null) throw new IllegalStateException(no);
        int count = Math.max(1, (int) Math.round(job.seconds * FPS));
        LookVideo.encode(display, config, context, idle, job.w, job.h, FPS, count, out, (i, w, h) -> {
            if (i == 0) r.still(0);
            else r.frame(1000 + i / (double) FPS);
            LookVideo.blit(r.outputFramebuffer(), r.width(), r.height(), w, h);
        }, () -> stop, this::progress);
    }

    /** HERO-1: the look in its stride, from the previews' moment, so the hero loop never shows letters arriving. */
    private void heroVideo(@NonNull File out) throws Exception {
        String no = LookVideo.refuses(job.w, job.h, FPS);
        if (no != null) throw new IllegalStateException(no);
        int count = Math.max(1, (int) Math.round(job.seconds * FPS));
        LookVideo.encode(display, config, context, idle, job.w, job.h, FPS, count, out, (i, w, h) -> {
            if (i == 0) r.still(PICTURE_AT);
            else r.frame(1000 + i / (double) FPS);
            LookVideo.blit(r.outputFramebuffer(), r.width(), r.height(), w, h);
        }, () -> stop, f -> { });
    }

    /** The picture at exactly w x h (the fitted look can be a pixel off from rounding). */
    @NonNull
    private static Bitmap exact(@NonNull Bitmap b, int w, int h) {
        if (b.getWidth() == w && b.getHeight() == h) return b;
        Bitmap o = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        new Canvas(o).drawBitmap(b, null, new Rect(0, 0, w, h), new Paint(Paint.FILTER_BITMAP_FLAG));
        b.recycle();
        return o;
    }

    private static void writePng(@NonNull Bitmap b, @NonNull File f) throws Exception {
        try (FileOutputStream os = new FileOutputStream(f)) {
            if (!b.compress(Bitmap.CompressFormat.PNG, 100, os)) throw new IllegalStateException("PNG not written");
        } finally {
            b.recycle();
        }
    }

    /** Into the folder's exports (beside Studio's), on the folder's own thread; the app's own folder without one. */
    @NonNull
    private String place(@NonNull File tmp, @NonNull String name) throws Exception {
        try {
            return JoyFolderHome.io().submit(() -> placeNow(tmp, name)).get();
        } catch (java.util.concurrent.ExecutionException e) {
            // Stop pressed during the copy: "stopped", not "went wrong"
            if (e.getCause() instanceof ExportStopped) throw (ExportStopped) e.getCause();
            throw e;
        }
    }

    /**
     * Folder thread. The copy reads through a {@link StopStream}: Stop pressed part way ends it and the half-made file
     * is taken away again ({@link JoyFolder#addFile} does, or this), so a stopped export never lands in the folder.
     */
    @NonNull
    private String placeNow(@NonNull File tmp, @NonNull String name) throws Exception {
        checkStop();
        JoyFolder jf = JoyFolderHome.open(app);
        if (jf == null) {
            File dir = new File(app.getExternalFilesDir(null), "TextLab exports");
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
            File f = new File(dir, name);
            for (int n = 2; f.exists(); n++) f = new File(dir, numbered(name, n));
            try (InputStream in = new StopStream(new FileInputStream(tmp), () -> stop);
                 FileOutputStream os = new FileOutputStream(f)) {
                byte[] buf = new byte[256 * 1024];
                int k;
                while ((k = in.read(buf)) > 0) os.write(buf, 0, k);
            } catch (Exception | Error e) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
                throw e;
            }
            Log.w(TAG, "Joy Creator folder unreachable; export kept in " + f);
            return app.getString(com.fadcam.R.string.textlab_export_own_folder);
        }
        String dir = jf.prepareDir(Placement.What.EXPORT, null, null, null);
        String rel;
        try (InputStream in = new StopStream(new FileInputStream(tmp), () -> stop)) {
            rel = jf.addFile(dir, name, in, "export");
        }
        jf.saveIndex();
        Log.i(TAG, "exported " + rel);
        return rel;
    }

    /** "a.mp4" → "a 2.mp4"; "a.5x4.sprite.png" → "a 2.5x4.sprite.png". */
    @NonNull
    private static String numbered(@NonNull String name, int n) {
        int dot = name.indexOf('.');
        return dot < 0 ? name + " " + n : name.substring(0, dot) + " " + n + name.substring(dot);
    }

    private void setupEgl() {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        int[] v = new int[2];
        if (!EGL14.eglInitialize(display, v, 0, v, 1)) throw new IllegalStateException("eglInitialize");
        int[] attr = {
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT | EGL14.EGL_WINDOW_BIT,
                LookVideo.EGL_RECORDABLE_ANDROID, 1,
                EGL14.EGL_NONE
        };
        EGLConfig[] cfg = new EGLConfig[1];
        int[] num = new int[1];
        if (!EGL14.eglChooseConfig(display, attr, 0, cfg, 0, 1, num, 0) || num[0] == 0) {
            throw new IllegalStateException("no ES3 config for exports");
        }
        config = cfg[0];
        context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT,
                new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE}, 0);
        if (context == EGL14.EGL_NO_CONTEXT) throw new IllegalStateException("no ES3 context");
        idle = EGL14.eglCreatePbufferSurface(display, config, new int[]{EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE}, 0);
        if (!EGL14.eglMakeCurrent(display, idle, idle, context)) throw new IllegalStateException("eglMakeCurrent");
    }

    private void release() {
        try {
            if (r != null) r.release();
        } catch (RuntimeException e) {
            Log.w(TAG, "export renderer not released cleanly", e);
        }
        r = null;
        if (display != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
            if (idle != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, idle);
            if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context);
            // the display is shared with every other GL user in the app: never terminated here
        }
    }
}
