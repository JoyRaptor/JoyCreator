package com.fadcam.ui.faditor.export;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaMuxer;
import android.net.Uri;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.Surface;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.fadcam.ui.faditor.compositor.MeshStampGl;
import com.fadcam.ui.faditor.compositor.OesFrameCopy;
import com.fadcam.ui.faditor.compositor.OverlayVideoPreviewView;
import com.fadcam.ui.faditor.compositor.PipBend;
import com.fadcam.ui.faditor.compositor.lane.StudioLayerOrder;
import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.PipPlacement;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.transform.mesh.LatticeTopology;
import com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * DEBUG ONLY. P010 device check (tools/phone-queue/entries/pip-bend-preview-vs-export.ps1): a BENT video PiP drawn by
 * the preview's stamp and by the real export must look the same. No hand editing:
 * <ol>
 *   <li>Makes two short test videos in the app's own files (a static colour grid as the main clip, a 4 x 3 block
 *       picture with a white bar as the PiP), H.264 through the encoder's own surface.</li>
 *   <li>Makes a Studio project "TEST bent PiP (agent)" through {@link StudioLayerOrder#newProject}: the main clip,
 *       the PiP on the editor's first video lane ("video") with a placement keyframe and a 3 x 3 bend on its
 *       {@link Clip#setMesh mesh}, which is what the bend tool writes. The project is left in place.</li>
 *   <li>EXPORT: the real {@link ExportService} (a snapshot file and a 0..2 s range, as {@code ExportDebugActivity}
 *       starts it), then the frame at 1.0 s of the exported file ({@link MediaMetadataRetriever}).</li>
 *   <li>PREVIEW: the live preview ({@code FxPreviewTextureView}) needs the editor's views and player, so it is not
 *       reachable headless. The closest path is used: the PiP frame decoded into an OES texture, copied by
 *       {@link OesFrameCopy} and stamped by {@link MeshStampGl#renderTextureToStamp} with the placement
 *       {@code OverlayVideoPreviewView.pipFor} computes (fit box at scale 1 times the PiP's scale, over the canvas),
 *       then laid over the main clip's frame at 1.0 s the way the stamp composite does (premultiplied over).</li>
 *   <li>CONTROL: the same preview with the bend's centre pulled the opposite way. It must differ from the export
 *       by far more than the allowance, which proves the comparison can see a wrong bend.</li>
 * </ol>
 * PNGs go to the app's external files ({@code bench/pip_preview_1s.png}, {@code pip_export_1s.png},
 * {@code pip_control_1s.png}). Logs to tag {@code PipBendBench}: "result ..." lines, then "done".
 * <pre>adb shell am start -n com.fadcam.beta/com.fadcam.ui.faditor.export.PipBendBenchActivity</pre>
 */
public class PipBendBenchActivity extends Activity {

    private static final String TAG = "PipBendBench";
    private static final int FPS = 30, SECONDS = 3;
    private static final long AT_MS = 1_000L;
    private static final long EXPORT_TIMEOUT_MIN = 10;

    /** The PiP's placement keyframe (canvas fractions, top-left origin; degrees clockwise). */
    private static final float PIP_X = 0.55f, PIP_Y = 0.48f, PIP_SCALE = 0.6f, PIP_ROT = 12f;
    /** The bend: centre dot pulled right and down, two corners pulled in. */
    private static final float BEND_U = 0.20f, BEND_V = 0.14f;

    private final CountDownLatch exportEnded = new CountDownLatch(1);
    private volatile String exportPath;
    private volatile String exportError;

    private final BroadcastReceiver exportRx = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (ExportService.ACTION_EXPORT_COMPLETED.equals(a)) {
                exportPath = i.getStringExtra(ExportService.EXTRA_OUTPUT_PATH);
                exportEnded.countDown();
            } else if (ExportService.ACTION_EXPORT_ERROR.equals(a)) {
                exportError = i.getStringExtra(ExportService.EXTRA_ERROR_MESSAGE);
                exportEnded.countDown();
            } else if (ExportService.ACTION_EXPORT_CANCELLED.equals(a)) {
                exportError = "cancelled";
                exportEnded.countDown();
            }
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        // Samsung moves a screen-off export to the little cores: hold the screen on, dimmed, until the end.
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = 0.05f;
        getWindow().setAttributes(lp);
        IntentFilter f = new IntentFilter();
        f.addAction(ExportService.ACTION_EXPORT_COMPLETED);
        f.addAction(ExportService.ACTION_EXPORT_ERROR);
        f.addAction(ExportService.ACTION_EXPORT_CANCELLED);
        ContextCompat.registerReceiver(this, exportRx, f, ContextCompat.RECEIVER_NOT_EXPORTED);
        new Thread(this::run, "PipBendBench").start();
    }

    @Override
    protected void onDestroy() {
        try { unregisterReceiver(exportRx); } catch (Exception ignored) { }
        super.onDestroy();
    }

    private void run() {
        try {
            bench();
        } catch (Throwable t) {
            Log.e(TAG, "failed", t);
        }
        Log.i(TAG, "done");
        runOnUiThread(this::finish);
    }

    private void bench() throws Exception {
        Context app = getApplicationContext();
        File media = new File(getFilesDir(), "pip-bend-bench");
        //noinspection ResultOfMethodCallIgnored
        media.mkdirs();
        File mainFile = new File(media, "main_grid.mp4");
        File pipFile = new File(media, "pip_blocks.mp4");
        if (durationMs(mainFile) < 2_100L) makeVideo(mainFile, 1280, 720, false);
        if (durationMs(pipFile) < 2_100L) makeVideo(pipFile, 640, 360, true);
        Log.i(TAG, "videos main=" + mainFile.length() + " pip=" + pipFile.length() + " bytes");

        // The project, through the normal model and storage.
        ProjectStorage storage = new ProjectStorage(app);
        FaditorProject p = StudioLayerOrder.newProject(app, storage.uniqueName("TEST bent PiP (agent)"));
        p.setCanvasPreset("16_9");
        long mainMs = durationMs(mainFile);
        long pipMs = durationMs(pipFile);
        if (mainMs < 2_100L || pipMs < 2_100L) {
            throw new IllegalStateException("test videos too short: main=" + mainMs + " pip=" + pipMs + " ms");
        }
        Clip main = new Clip(Uri.fromFile(mainFile), mainMs);
        main.setAudioMuted(true);
        p.getTimeline().addClip(main);
        Clip pip = new Clip(Uri.fromFile(pipFile), pipMs);
        pip.setLayerId("video");   // the editor's first PiP lane (assignOverlayClipToFreeLane)
        pip.setOverlayStartMs(0L);
        pip.setAudioMuted(true);
        pip.setOverlayAudioEnabled(false);
        KeyframeSet kf = new KeyframeSet();
        kf.getOrCreate(KeyframeSet.X).put(0L, PIP_X, Easing.LINEAR);
        kf.getOrCreate(KeyframeSet.Y).put(0L, PIP_Y, Easing.LINEAR);
        kf.getOrCreate(KeyframeSet.SCALE).put(0L, PIP_SCALE, Easing.LINEAR);
        kf.getOrCreate(KeyframeSet.ROTATION).put(0L, PIP_ROT, Easing.LINEAR);
        pip.setOverlayTransform(kf);
        pip.setMesh(bend(BEND_U, BEND_V));
        p.getTimeline().addOverlayClip(pip);
        if (!storage.save(p)) throw new IllegalStateException("project not saved");
        Log.i(TAG, "project " + p.getId() + " \"" + p.getName() + "\" bends=" + PipBend.bends(pip));

        // EXPORT (the real exporter), then its frame at 1.0 s.
        FaditorProject saved = storage.load(p.getId());
        if (saved == null) throw new IllegalStateException("project did not load back");
        Clip savedPip = saved.getTimeline().getOverlayClips().isEmpty() ? null
                : saved.getTimeline().getOverlayClips().get(0);
        if (savedPip == null || !PipBend.bends(savedPip)) {
            Log.w(TAG, "result save: the bend did not survive the save (bends="
                    + (savedPip != null && PipBend.bends(savedPip)) + ")");
        }
        long t0 = System.currentTimeMillis();
        startExport(saved);
        boolean ended = exportEnded.await(EXPORT_TIMEOUT_MIN, TimeUnit.MINUTES);
        long exportMs = System.currentTimeMillis() - t0;
        if (!ended || exportPath == null) {
            Log.w(TAG, "result export=failed ended=" + ended + " error=" + exportError + " ms=" + exportMs);
            return;
        }
        Log.i(TAG, "result export=ok ms=" + exportMs + " path=" + exportPath);
        File local = localCopyOfExport(app, exportPath, saved.getId());
        Bitmap exp = local == null ? null : frameAt(app, local.getAbsolutePath(), AT_MS);
        if (exp == null) {
            Log.w(TAG, "result export=noframe (read from " + local + ")");
            return;
        }
        int w = exp.getWidth(), h = exp.getHeight();
        Bitmap base = frameAt(app, mainFile.getAbsolutePath(), AT_MS);
        if (base == null) throw new IllegalStateException("main clip frame unreadable");
        Bitmap baseScaled = Bitmap.createScaledBitmap(base, w, h, true);

        // PREVIEW side (and the control) on one GL context.
        Clip clip = savedPip != null ? savedPip : pip;
        int[] area = new int[1];
        Bitmap prev = previewFrame(app, clip, PipBend.frameSpec(clip), baseScaled, w, h, area);
        Bitmap control = previewFrame(app, clip, bend(-BEND_U, -BEND_V), baseScaled, w, h, null);
        if (prev == null || control == null) {
            Log.w(TAG, "result preview=failed (the stamp did not run)");
            return;
        }

        File out = new File(getExternalFilesDir(null), "bench");
        //noinspection ResultOfMethodCallIgnored
        out.mkdirs();
        save(prev, new File(out, "pip_preview_1s.png"));
        save(exp, new File(out, "pip_export_1s.png"));
        save(control, new File(out, "pip_control_1s.png"));

        double[] d = diff(prev, exp);
        double[] c = diff(control, exp);
        Log.i(TAG, String.format(Locale.ROOT,
                "result compare size=%dx%d area=%d mean=%.2f over64=%d control_mean=%.2f control_over64=%d",
                w, h, area[0], d[0], (long) d[1], c[0], (long) c[1]));
    }

    /** A 3x3 bend (the bend tool's lattice): centre dot pulled by (du, dv), top-left and bottom-right corners in. */
    @NonNull
    private static MeshWarpSpec bend(float du, float dv) {
        MeshWarpSpec s = MeshWarpSpec.lattice(LatticeTopology.L2);
        float[] h = s.handles();
        h[4 * 2] = du;
        h[4 * 2 + 1] = dv;
        h[0] = 0.08f;
        h[1] = 0.06f;
        h[8 * 2] = -0.06f;
        h[8 * 2 + 1] = -0.05f;
        return s;
    }

    private void startExport(@NonNull FaditorProject project) throws Exception {
        File dir = new File(getFilesDir(), "faditor");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        File snap = new File(dir, "export_snapshot_" + System.currentTimeMillis() + ".json");
        try (FileOutputStream fos = new FileOutputStream(snap)) {
            fos.write(new ProjectStorage(this).toJson(project).getBytes(StandardCharsets.UTF_8));
        }
        Intent si = new Intent(this, ExportService.class);
        si.setAction(ExportService.ACTION_START_EXPORT);
        si.putExtra(ExportService.EXTRA_PROJECT_SNAPSHOT_PATH, snap.getAbsolutePath());
        si.putExtra(ExportService.EXTRA_AUDIO_ONLY, false);
        si.putExtra(ExportService.EXTRA_RANGE_START_MS, 0L);
        si.putExtra(ExportService.EXTRA_RANGE_END_MS, 2_000L);
        si.putExtra("extra_loudness_target", "OFF");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(si);
        else startService(si);
        Log.i(TAG, "export started for " + project.getId());
    }

    /**
     * The exported file as a plain file this bench can read. The completed broadcast's "path" is a file path, a
     * content URI (a picked folder), or, for the Joy Creator folder, only the file's NAME: ExportManager's
     * {@code copyTempToJoyFolder} puts it in the folder {@code prepareDir(EXPORT, StudioMirror.folderPathOf(id))}
     * picks and deletes the temporary file. The same lookup finds it; it is copied into the bench's cache.
     */
    @Nullable
    private static File localCopyOfExport(@NonNull Context app, @NonNull String path, @NonNull String projectId) {
        try {
            File f = new File(path.startsWith("file://") ? Uri.parse(path).getPath() : path);
            if (f.isAbsolute() && f.isFile()) {
                Log.i(TAG, "export read as a file: " + f);
                return f;
            }
            java.io.InputStream in;
            if (path.startsWith("content://")) {
                in = app.getContentResolver().openInputStream(Uri.parse(path));
                Log.i(TAG, "export read through its content URI");
            } else {
                com.fadcam.joyfolder.JoyFolder jf = com.fadcam.joyfolder.android.JoyFolderHome.open(app);
                if (jf == null) {
                    Log.w(TAG, "export path is a bare name and the Joy Creator folder is out of reach: " + path);
                    return null;
                }
                String workRel = com.fadcam.joyfolder.studio.StudioMirror.folderPathOf(app, projectId);
                String dir = jf.prepareDir(com.fadcam.joyfolder.Placement.What.EXPORT, workRel, null, null);
                String rel = com.fadcam.joyfolder.Placement.join(dir, path);
                in = jf.fs.open(rel);
                Log.i(TAG, "export read from the Joy Creator folder: " + rel);
            }
            if (in == null) return null;
            File out = new File(app.getCacheDir(), "pip_bend_export.mp4");
            try (java.io.InputStream s = in; FileOutputStream o = new FileOutputStream(out)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = s.read(buf)) > 0) o.write(buf, 0, n);
            }
            return out;
        } catch (Exception e) {
            Log.w(TAG, "the exported file could not be opened: " + path, e);
            return null;
        }
    }

    @Nullable
    private static Bitmap frameAt(@NonNull Context c, @NonNull String path, long ms) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            if (path.startsWith("content://")) r.setDataSource(c, Uri.parse(path));
            else if (path.startsWith("file://")) r.setDataSource(Uri.parse(path).getPath());
            else r.setDataSource(path);
            Bitmap b = r.getFrameAtTime(ms * 1000L, MediaMetadataRetriever.OPTION_CLOSEST);
            if (b == null) b = r.getFrameAtTime(ms * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            if (b == null) return null;
            return b.getConfig() == Bitmap.Config.ARGB_8888 ? b : b.copy(Bitmap.Config.ARGB_8888, false);
        } catch (Exception e) {
            Log.w(TAG, "no frame from " + path, e);
            return null;
        } finally {
            try { r.release(); } catch (Exception ignored) { }
        }
    }

    /**
     * The preview's bent-PiP draw, headless: decode into OES, {@link OesFrameCopy}, {@link MeshStampGl}, placement as
     * {@code OverlayVideoPreviewView.pipFor} builds its {@code MeshInputs}, then the stamp over the base frame.
     */
    @Nullable
    private static Bitmap previewFrame(@NonNull Context app, @NonNull Clip clip, @Nullable MeshWarpSpec spec,
                                       @NonNull Bitmap base, int w, int h, @Nullable int[] areaOut) {
        if (spec == null) {
            Log.w(TAG, "no bend on the PiP");
            return null;
        }
        EGLDisplay display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        int[] version = new int[2];
        EGL14.eglInitialize(display, version, 0, version, 1);
        int[] attrs = {EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_NONE};
        EGLConfig[] configs = new EGLConfig[1];
        int[] n = new int[1];
        if (!EGL14.eglChooseConfig(display, attrs, 0, configs, 0, 1, n, 0) || n[0] == 0) return null;
        EGLContext ctx = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT,
                new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
        EGLSurface surf = EGL14.eglCreatePbufferSurface(display, configs[0],
                new int[]{EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE}, 0);
        EGL14.eglMakeCurrent(display, surf, surf, ctx);
        SurfaceFrameReader reader = new SurfaceFrameReader(app, clip.getSourceUri());
        OesFrameCopy copy = new OesFrameCopy();
        MeshStampGl stamp = new MeshStampGl();
        int[] fbo = new int[1];
        try {
            long localMs = PipBend.localMs(clip, AT_MS);
            if (!reader.updateTo((clip.getInPointMs() + localMs) * 1000L)) {
                Log.w(TAG, "the PiP decoder gave no frame");
                return null;
            }
            int srcW = reader.getDisplayWidth(), srcH = reader.getDisplayHeight();
            KeyframeSet kf = clip.getOverlayTransform();
            float x = kf == null ? OverlayVideoPreviewView.DEFAULT_X : kf.valueAt(KeyframeSet.X, AT_MS, OverlayVideoPreviewView.DEFAULT_X);
            float y = kf == null ? OverlayVideoPreviewView.DEFAULT_Y : kf.valueAt(KeyframeSet.Y, AT_MS, OverlayVideoPreviewView.DEFAULT_Y);
            float scale = kf == null ? OverlayVideoPreviewView.DEFAULT_SCALE : kf.valueAt(KeyframeSet.SCALE, AT_MS, OverlayVideoPreviewView.DEFAULT_SCALE);
            float rot = kf == null ? 0f : kf.valueAt(KeyframeSet.ROTATION, AT_MS, 0f);
            // pipFor: the base fit box at scale 1 inside the canvas rect, times the PiP's scale, over the rect.
            float[] fit = PipPlacement.fitSize(w, h, srcW, srcH, 1f);
            float wn = fit[0] * scale / w, hn = fit[1] * scale / h;
            int[] size = OesFrameCopy.sizeFor(wn, hn, w, h);
            float[] m = new float[16];
            reader.getTransformMatrix(m);
            int frameTex = copy.copy(reader.getOesTextureId(), m, size[0], size[1]);
            if (frameTex == 0) return null;
            stamp.configure(w, h);
            int stampTex = stamp.renderTextureToStamp(frameTex, spec, localMs, x, y, wn, hn, rot, 1f, 1f, 1f);
            if (stampTex == 0) return null;
            GLES20.glGenFramebuffers(1, fbo, 0);
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo[0]);
            GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0,
                    GLES20.GL_TEXTURE_2D, stampTex, 0);
            ByteBuffer buf = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder());
            GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf);
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
            // The stamp is premultiplied (drawn with SRC_ALPHA over clear) and stored bottom-up.
            int[] px = new int[w * h];
            base.getPixels(px, 0, w, 0, 0, w, h);
            int covered = 0;
            for (int row = 0; row < h; row++) {
                int src = (h - 1 - row) * w * 4;
                for (int col = 0; col < w; col++) {
                    int i = src + col * 4;
                    int sr = buf.get(i) & 0xFF, sg = buf.get(i + 1) & 0xFF, sb = buf.get(i + 2) & 0xFF;
                    int sa = buf.get(i + 3) & 0xFF;
                    if (sa == 0) continue;
                    if (sa > 128) covered++;
                    int o = row * w + col;
                    int bp = px[o];
                    float k = 1f - sa / 255f;
                    int r = Math.min(255, Math.round(sr + Color.red(bp) * k));
                    int g = Math.min(255, Math.round(sg + Color.green(bp) * k));
                    int bl = Math.min(255, Math.round(sb + Color.blue(bp) * k));
                    px[o] = 0xFF000000 | (r << 16) | (g << 8) | bl;
                }
            }
            if (areaOut != null) areaOut[0] = covered;
            Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            out.setPixels(px, 0, w, 0, 0, w, h);
            return out;
        } finally {
            if (fbo[0] != 0) GLES20.glDeleteFramebuffers(1, fbo, 0);
            reader.release();
            copy.release();
            stamp.release();
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
            EGL14.eglDestroySurface(display, surf);
            EGL14.eglDestroyContext(display, ctx);
        }
    }

    /** {mean absolute RGB difference over the frame, pixels whose largest channel difference is over 64}. */
    @NonNull
    private static double[] diff(@NonNull Bitmap a, @NonNull Bitmap b) {
        int w = a.getWidth(), h = a.getHeight();
        int[] pa = new int[w * h], pb = new int[w * h];
        a.getPixels(pa, 0, w, 0, 0, w, h);
        b.getPixels(pb, 0, w, 0, 0, w, h);
        long sum = 0, over = 0;
        for (int i = 0; i < pa.length; i++) {
            int dr = Math.abs(Color.red(pa[i]) - Color.red(pb[i]));
            int dg = Math.abs(Color.green(pa[i]) - Color.green(pb[i]));
            int db = Math.abs(Color.blue(pa[i]) - Color.blue(pb[i]));
            sum += dr + dg + db;
            if (Math.max(dr, Math.max(dg, db)) > 64) over++;
        }
        return new double[]{sum / (3.0 * pa.length), over};
    }

    private static long durationMs(@NonNull File f) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(f.getAbsolutePath());
            String d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            return d == null ? -1 : Long.parseLong(d);
        } catch (Exception e) {
            return -1;
        } finally {
            try { r.release(); } catch (Exception ignored) { }
        }
    }

    private static void save(@NonNull Bitmap b, @NonNull File f) throws Exception {
        try (FileOutputStream o = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    /**
     * A still test video, H.264 through the encoder's own surface. The main clip is a soft grey grid; the PiP is a
     * 4 x 3 block picture with a white bar top left, so a flip, a mirror or a wrong bend moves whole blocks.
     */
    private static void makeVideo(@NonNull File out, int w, int h, boolean blocks) throws Exception {
        MediaFormat fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h);
        fmt.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        fmt.setInteger(MediaFormat.KEY_BIT_RATE, 6_000_000);
        fmt.setInteger(MediaFormat.KEY_FRAME_RATE, FPS);
        fmt.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
        MediaCodec enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
        enc.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        Surface in = enc.createInputSurface();
        enc.start();
        MediaMuxer mux = new MediaMuxer(out.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        Paint p = new Paint();
        int track = -1;
        boolean started = false;
        int written = 0;
        int total = SECONDS * FPS;
        int[] colours = {0xFFE53935, 0xFFFDD835, 0xFF43A047, 0xFF1E88E5,
                0xFF8E24AA, 0xFFFB8C00, 0xFF00ACC1, 0xFFD81B60,
                0xFF3949AB, 0xFF7CB342, 0xFF6D4C41, 0xFF212121};
        for (int i = 0; i <= total; i++) {
            if (i < total) {
                Canvas c = in.lockHardwareCanvas();
                if (blocks) {
                    float bw = w / 4f, bh = h / 3f;
                    for (int r = 0; r < 3; r++) {
                        for (int k = 0; k < 4; k++) {
                            p.setColor(colours[r * 4 + k]);
                            c.drawRect(k * bw, r * bh, (k + 1) * bw, (r + 1) * bh, p);
                        }
                    }
                    p.setColor(Color.WHITE);
                    c.drawRect(w * 0.04f, h * 0.06f, w * 0.35f, h * 0.16f, p);
                } else {
                    c.drawColor(0xFF505860);
                    p.setColor(0xFF6A747E);
                    for (int gx = 0; gx < w; gx += 160) c.drawRect(gx, 0, gx + 80, h, p);
                    p.setColor(0xFF3A4048);
                    for (int gy = 0; gy < h; gy += 180) c.drawRect(0, gy, w, gy + 60, p);
                }
                in.unlockCanvasAndPost(c);
            } else {
                enc.signalEndOfInputStream();
            }
            while (true) {
                int idx = enc.dequeueOutputBuffer(info, i < total ? 0 : 10_000);
                if (idx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (i < total) break;
                    continue;
                }
                if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = mux.addTrack(enc.getOutputFormat());
                    mux.start();
                    started = true;
                    continue;
                }
                if (idx < 0) continue;
                ByteBuffer buf = enc.getOutputBuffer(idx);
                if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) info.size = 0;
                if (info.size > 0 && started && buf != null) {
                    info.presentationTimeUs = (long) written++ * 1_000_000L / FPS;   // surface stamps are wall time
                    mux.writeSampleData(track, buf, info);
                }
                enc.releaseOutputBuffer(idx, false);
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    enc.stop();
                    enc.release();
                    in.release();
                    if (started) mux.stop();
                    mux.release();
                    return;
                }
            }
            Thread.sleep(5);
        }
    }
}
