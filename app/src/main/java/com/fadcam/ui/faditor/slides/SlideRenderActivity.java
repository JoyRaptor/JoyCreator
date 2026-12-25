package com.fadcam.ui.faditor.slides;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * Headless activity that hosts a real WebView, drives a GSAP timeline frame by
 * frame via {@code Faditor.seek(ms)}, and captures each frame to a PNG sequence.
 *
 * <p>Android WebViews render unreliably when never attached to a real window, so
 * this hosts the WebView in a real (invisible) window and finishes itself when
 * capture completes — mirroring the headless-activity pattern used elsewhere in
 * this codebase. Communication with the caller is one-directional (Java drives
 * JS); completion is reported back through {@link SlideCaptureEngine}.</p>
 *
 * <p>It is also directly ADB-triggerable for Phase 0 capture-pipeline testing:</p>
 * <pre>
 * adb shell am start \
 *   -n com.fadcam.beta/com.fadcam.ui.faditor.slides.SlideRenderActivity \
 *   --es out_dir /sdcard/Download/slide_frames \
 *   --ei width 1080 --ei height 1920 --ei fps 30 --el duration_ms 2900
 * </pre>
 */
public class SlideRenderActivity extends Activity {

    private static final String TAG = "SlideRender";

    public static final String EXTRA_REQUEST_ID = "request_id";
    public static final String EXTRA_HTML_PATH = "html_path";
    public static final String EXTRA_OUT_DIR = "out_dir";
    public static final String EXTRA_WIDTH = "width";
    public static final String EXTRA_HEIGHT = "height";
    public static final String EXTRA_FPS = "fps";
    public static final String EXTRA_DURATION_MS = "duration_ms";
    /** Total capture window (clip source time). Defaults to duration_ms. */
    public static final String EXTRA_TOTAL_MS = "total_ms";
    /** Source-time ms where the (stretched) animation starts. Default 0. */
    public static final String EXTRA_ANIM_START_MS = "anim_start_ms";
    /** Source-time ms where the animation ends. Default duration_ms. */
    public static final String EXTRA_ANIM_END_MS = "anim_end_ms";
    /** When true (or no html_path given), renders the bundled sample slide. */
    public static final String EXTRA_USE_SAMPLE = "use_sample";
    /**
     * Optional (ADB/Phase-0 testing): also encode the captured frames to an MP4 at
     * this path, completing the spec's capture-pipeline proof (frames → MP4) in
     * one headless invocation. The in-app pre-pass encodes via SlideRenderer
     * instead and never sets this.
     */
    public static final String EXTRA_ENCODE_MP4 = "encode_mp4";

    /** Base URL so relative <script src="gsap.min.js"> resolves against assets. */
    private static final String ASSET_BASE = "file:///android_asset/faditor/";
    private static final String READY_TITLE = "FADITOR_READY";

    /** Longer waits, only for a card that uses the web: for the page to come up, then for its pictures to arrive. */
    static final long WEB_READY_MS = 30_000;
    static final long WEB_ARRIVE_MS = 25_000;

    private WebView webView;
    private SlideOfflineClient web;
    @Nullable private File page;
    private final Handler handler = new Handler(Looper.getMainLooper());

    @Nullable private String requestId;
    private File outDir;
    private int width;
    private int height;
    private int fps;
    private long durationMs;
    private long totalMs;
    private long animStartMs;
    private long animEndMs;

    private int frameCount;
    private int currentFrame;
    private boolean started;
    private boolean finishedReported;
    private boolean awaitingPaint;
    private static final int SHEETS = 2;
    /** Free sheets to draw on; full ones are with {@link #saver}. */
    private final java.util.ArrayDeque<Bitmap> sheets = new java.util.ArrayDeque<>();
    private final java.util.concurrent.ExecutorService saver = java.util.concurrent.Executors.newSingleThreadExecutor();
    private FrameTurns turns;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Chromium pauses rendering while the hosting activity is stopped — behind
        // a locked keyguard webView.draw() yields blank frames even though the
        // page's JS ran. Let the (invisible, 1px) render window sit above the
        // keyguard so background renders and export pre-passes work on a locked
        // device.
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        makeWindowInvisible();

        requestId = getIntent().getStringExtra(EXTRA_REQUEST_ID);
        width = Math.max(2, getIntent().getIntExtra(EXTRA_WIDTH, 1080));
        height = Math.max(2, getIntent().getIntExtra(EXTRA_HEIGHT, 1920));
        fps = Math.max(1, getIntent().getIntExtra(EXTRA_FPS, 30));
        durationMs = Math.max(100, getIntent().getLongExtra(EXTRA_DURATION_MS, 2900));
        totalMs = Math.max(100, getIntent().getLongExtra(EXTRA_TOTAL_MS, durationMs));
        animStartMs = Math.max(0, getIntent().getLongExtra(EXTRA_ANIM_START_MS, 0));
        animEndMs = getIntent().getLongExtra(EXTRA_ANIM_END_MS, totalMs);

        String outPath = getIntent().getStringExtra(EXTRA_OUT_DIR);
        if (outPath == null || outPath.isEmpty()) {
            outDir = new File(getExternalFilesDir(null), "slide_frames");
        } else {
            outDir = new File(outPath);
        }
        if (!outDir.exists() && !outDir.mkdirs()) {
            failAndFinish("Could not create out dir: " + outDir);
            return;
        }

        // Authored slides load via file:// from their own directory so relative
        // image refs resolve; the bundled sample keeps the asset-base data load.
        boolean useSample = getIntent().getBooleanExtra(EXTRA_USE_SAMPLE, false);
        String htmlPath = getIntent().getStringExtra(EXTRA_HTML_PATH);
        File htmlFile = (!useSample && htmlPath != null && !htmlPath.isEmpty())
                ? new File(htmlPath) : null;
        String html = null;
        if (htmlFile != null) {
            if (!htmlFile.isFile()) {
                failAndFinish("html_path not found: " + htmlPath);
                return;
            }
            File dir = htmlFile.getParentFile();
            if (dir != null) SlideFiles.ensureRuntimeIn(this, dir);
        } else {
            html = loadHtml();
            if (html == null) {
                failAndFinish("No HTML to render");
                return;
            }
        }

        // Total number of frames including the final frame at totalMs.
        frameCount = (int) Math.max(1, Math.round((totalMs / 1000.0) * fps));

        setupWebView(html, htmlFile);
    }

    /**
     * Shrink the window to a single off-screen pixel and make it non-interactive
     * so the headless render never visibly flashes over the editor. The WebView is
     * still measured/laid out to the full capture size manually (see
     * {@link #forceLayout()}), so frame capture is unaffected.
     */
    private void makeWindowInvisible() {
        try {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.width = 1;
            lp.height = 1;
            lp.gravity = Gravity.START | Gravity.TOP;
            lp.x = 0;
            lp.y = 0;
            lp.dimAmount = 0f;
            lp.alpha = 0f;
            getWindow().setAttributes(lp);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        } catch (Exception e) {
            FLog.w(TAG, "Could not shrink render window", e);
        }
    }

    @Nullable
    private String loadHtml() {
        boolean useSample = getIntent().getBooleanExtra(EXTRA_USE_SAMPLE, false);
        String htmlPath = getIntent().getStringExtra(EXTRA_HTML_PATH);
        if (!useSample && htmlPath != null && !htmlPath.isEmpty()) {
            try (InputStream is = new FileInputStream(new File(htmlPath))) {
                return readStream(is);
            } catch (Exception e) {
                FLog.e(TAG, "Failed to read html_path: " + htmlPath, e);
                return null;
            }
        }
        // Fallback: bundled sample slide (Phase 0 / hard fallback).
        try (InputStream is = getAssets().open("faditor/sample_slide.html")) {
            return readStream(is);
        } catch (Exception e) {
            FLog.e(TAG, "Failed to read bundled sample slide", e);
            return null;
        }
    }

    @NonNull
    private static String readStream(@NonNull InputStream is) throws Exception {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
        return bos.toString("UTF-8");
    }

    @SuppressWarnings({"SetJavaScriptEnabled"})
    private void setupWebView(@Nullable String html, @Nullable File htmlFile) {
        webView = new WebView(this);
        // Hardware-accelerated WebViews don't reliably hand pixels to draw().
        webView.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        webView.setBackgroundColor(Color.TRANSPARENT);
        // A slide overflowing its stage by a pixel must not paint scrollbars
        // into captured video frames.
        webView.setVerticalScrollBarEnabled(false);
        webView.setHorizontalScrollBarEnabled(false);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setUseWideViewPort(false);
        settings.setLoadWithOverviewMode(false);
        settings.setMediaPlaybackRequiresUserGesture(true);
        // Map CSS px 1:1 to layout px regardless of device density.
        webView.setInitialScale(100);

        web = SlideOfflineClient.guard(webView);
        page = htmlFile;
        webView.setWebChromeClient(new SlideChrome() {
            @Override
            public void onReceivedTitle(WebView view, String title) {
                super.onReceivedTitle(view, title);
                if (READY_TITLE.equals(title) && !started) {
                    started = true;
                    handler.post(() -> whenArrived(System.currentTimeMillis() + WEB_ARRIVE_MS));
                }
            }
        });

        FrameLayout root = new FrameLayout(this);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(width, height);
        root.addView(webView, lp);
        setContentView(root,
                new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));

        // Belt-and-braces against Chromium's visibility gating: explicitly resume
        // the renderer even if the activity never reaches a normal resumed state.
        webView.onResume();
        webView.resumeTimers();

        if (htmlFile != null) {
            webView.loadUrl(android.net.Uri.fromFile(htmlFile).toString());
        } else {
            webView.loadDataWithBaseURL(ASSET_BASE, html, "text/html", "utf-8", null);
        }

        // Safety: if the page never signals ready, bail after a timeout.
        final Runnable giveUp = () -> {
            if (!started) failAndFinish("Timed out waiting for FADITOR_READY");
        };
        handler.postDelayed(() -> {
            if (!started && web.usesWeb()) handler.postDelayed(giveUp, WEB_READY_MS); else giveUp.run();
        }, 15000);
    }

    /** A card that uses the web isn't filmed before its pictures, styles and fonts are in (or known to be missing). */
    private void whenArrived(long until) { whenArrived(until, 0); }

    private void whenArrived(long until, int quiet) {
        if (webView == null) return;
        if (!web.usesWeb() || System.currentTimeMillis() > until) {
            web.waitIsOver();
            beginCapture();
            return;
        }
        webView.evaluateJavascript("document.readyState==='complete'&&(!document.fonts||document.fonts.status==='loaded')", in -> {
            // Quiet three times running: what a script does with its data may ask for something more.
            int now = "true".equals(in) && !web.waiting() ? quiet + 1 : 0;
            if (now >= 3) beginCapture();
            else handler.postDelayed(() -> whenArrived(until, now), 150);
        });
    }

    private void forceLayout() {
        webView.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        webView.layout(0, 0, width, height);
    }

    private void beginCapture() {
        currentFrame = 0;
        turns = new FrameTurns(frameCount, SHEETS);
        forceLayout();
        captureNextFrame();
    }

    private void captureNextFrame() {
        int turn = turns.next();
        if (turn < 0) return;   // the last frames are being saved, or every sheet is: frameSaved goes on from there
        currentFrame = turn;
        long ms = Math.round((currentFrame * 1000.0) / fps);
        if (ms > totalMs) ms = totalMs;
        // Stretch/freeze mapping (JoyRaptor 2026-07-16): hold the first authored
        // frame until animStartMs, stretch the authored timeline linearly
        // across animStart..animEnd, hold the last frame after.
        final long seekMs;
        if (animEndMs <= animStartMs) {
            seekMs = ms < animEndMs ? 0 : durationMs;
        } else if (ms <= animStartMs) {
            seekMs = 0;
        } else if (ms >= animEndMs) {
            seekMs = durationMs;
        } else {
            seekMs = Math.round((double) durationMs * (ms - animStartMs)
                    / (animEndMs - animStartMs));
        }
        webView.evaluateJavascript("Faditor.seek(" + seekMs + ");", value -> {
            // The eval callback fires when the JS ran, not when the new state has
            // been DRAWN. postVisualStateCallback is the WebView API for exactly
            // that ("the DOM state you set is now visible"); invalidate first so
            // the software layer repaints. A 250ms delayed advance races it as a
            // safety net (a gated renderer might never deliver the callback);
            // whichever fires first wins, the other is a no-op. All on the main
            // thread, so no synchronization needed.
            handler.post(() -> {
                webView.invalidate();
                awaitingPaint = true;
                final int mine = currentFrame;   // the 250 ms one of an earlier frame must not hurry this one
                Runnable advance = () -> {
                    if (!awaitingPaint || mine != currentFrame) return;
                    awaitingPaint = false;
                    captureCurrentFrameAndAdvance();
                };
                try {
                    webView.postVisualStateCallback(currentFrame,
                            new android.webkit.WebView.VisualStateCallback() {
                                @Override
                                public void onComplete(long requestId) {
                                    handler.post(advance);
                                }
                            });
                } catch (Throwable t) {
                    // Renderer gone/unattached — the delayed advance still runs.
                }
                // The very first picture of a page takes longer to paint: hurried, the film began with an empty frame.
                handler.postDelayed(advance, mine == 0 ? 3000 : 250);
            });
        });
    }

    /** Time spent drawing on the screen's thread, and packing beside it. */
    private long drawingMs, packingMs;

    private void captureCurrentFrameAndAdvance() {
        if (webView == null || finishedReported) return;
        final int frame = currentFrame;
        final Bitmap bmp;
        try {
            Bitmap free = sheets.poll();
            bmp = free != null ? free : Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            bmp.eraseColor(Color.TRANSPARENT);
            Canvas canvas = new Canvas(bmp);
            long from = android.os.SystemClock.uptimeMillis();
            webView.draw(canvas);
            drawingMs += android.os.SystemClock.uptimeMillis() - from;
        } catch (Throwable t) {
            FLog.e(TAG, "Frame capture failed at " + frame, t);
            failAndFinish("Frame capture failed: " + t.getMessage());
            return;
        }
        // Packing a full-size picture takes far longer than drawing it: not here, or the editor stands still.
        saver.execute(() -> {
            File out = new File(outDir, String.format(java.util.Locale.US, "frame%04d.png", frame));
            String wrong = null;
            final long from = android.os.SystemClock.uptimeMillis();
            try (FileOutputStream fos = new FileOutputStream(out)) {
                if (!bmp.compress(Bitmap.CompressFormat.PNG, 100, fos)) wrong = "not packed";
            } catch (Throwable t) {
                FLog.e(TAG, "Frame not saved: " + frame, t);
                wrong = String.valueOf(t.getMessage());
            }
            final String failed = wrong;
            final long took = android.os.SystemClock.uptimeMillis() - from;
            handler.post(() -> {
                packingMs += took;
                frameSaved(bmp, failed);
            });
        });
        turns.drew();
        captureNextFrame();
    }

    private void frameSaved(@NonNull Bitmap sheet, @Nullable String failed) {
        if (finishedReported) return;
        if (failed != null) {
            failAndFinish("Frame capture failed: " + failed);
            return;
        }
        sheets.add(sheet);
        boolean waited = turns.savedOne();
        if (turns.done()) successAndFinish();
        else if (waited) captureNextFrame();
    }

    private void successAndFinish() {
        if (finishedReported) return;
        finishedReported = true;
        FLog.i(TAG, "Captured " + frameCount + " frames to " + outDir + ", drawing " + drawingMs + " ms, packing " + packingMs + " ms");
        if (page != null) SlideWeb.drewWithout(page, web.without());
        String encodePath = getIntent().getStringExtra(EXTRA_ENCODE_MP4);
        if (encodePath != null && !encodePath.isEmpty()) {
            // FFmpeg blocks for seconds — keep it off the main thread.
            final int encFps = fps;
            new Thread(() -> {
                boolean ok = new SlideEncoder().encodePngSequenceToMp4(
                        outDir, new File(encodePath), encFps);
                FLog.i(TAG, "Debug encode " + (ok ? "OK" : "FAILED") + ": " + encodePath);
                handler.post(() -> {
                    SlideCaptureEngine.publishResult(requestId, true, null, frameCount);
                    cleanupAndFinish();
                });
            }, "slide-debug-encode").start();
            return;
        }
        SlideCaptureEngine.publishResult(requestId, true, null, frameCount);
        cleanupAndFinish();
    }

    private void failAndFinish(@NonNull String message) {
        if (finishedReported) return;
        finishedReported = true;
        FLog.e(TAG, "SlideRender failed: " + message);
        SlideCaptureEngine.publishResult(requestId, false, message, currentFrame);
        cleanupAndFinish();
    }

    private void cleanupAndFinish() {
        saver.shutdownNow();
        handler.removeCallbacksAndMessages(null);
        if (webView != null) {
            try {
                webView.stopLoading();
                webView.destroy();
            } catch (Exception ignored) { }
            webView = null;
        }
        finish();
    }

    @Override
    protected void onDestroy() {
        if (!finishedReported && requestId != null) {
            SlideCaptureEngine.publishResult(requestId, false, "Activity destroyed", currentFrame);
            finishedReported = true;
            saver.shutdownNow();
        }
        super.onDestroy();
    }
}
