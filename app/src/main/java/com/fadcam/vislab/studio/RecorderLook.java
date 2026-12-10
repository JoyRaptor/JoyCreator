package com.fadcam.vislab.studio;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.opengl.GLWatermarkRenderer;
import com.fadcam.vislab.VisLab;
import com.fadcam.vislab.audio.Features;
import com.fadcam.vislab.audio.LiveAnalyzer;
import com.fadcam.vislab.audio.PcmRing;
import com.fadcam.vislab.gl.VisRenderer;
import com.fadcam.vislab.model.VisScene;
import com.fadcam.vislab.room.VisLabSession;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;

/**
 * A VisLab look as the screen recorder's burned-in visualiser (W1-P042): one style library for
 * VisLab, Studio and the recorder. The recorder's own classic styles stay selectable beside it.
 *
 * <p>The recording's compositing thread has a few milliseconds per frame, so the look never draws
 * there: it draws on VisLab's own GL thread ({@link OffscreenGl}) and {@link #renderFrame} hands
 * back the last finished picture. Two pictures take turns, and the swap happens on the compositing
 * thread, so the picture it is uploading is never the one being drawn into. The sound is the
 * recording's own (the same PCM the classic visualiser hears), through VisLab's live analysis.</p>
 *
 * <p>Nobody tells a frame source that the recording ended, so it lets go of its GL thread by itself
 * once no frame has been asked for a few seconds.</p>
 */
public final class RecorderLook implements GLWatermarkRenderer.OverlayFrameSource {

    private static final String TAG = "RecorderLook";
    /** Pref value prefix that picks a VisLab look instead of a classic style. */
    public static final String PREFIX = "vislab:";
    /** Drawn at half size each way; the strip is soft, a 2x stretch is free (as LiveVisualizer). */
    private static final int SCALE = 2;
    private static final long IDLE_MS = 4_000;

    private final Context app;
    private final String lookId;
    private final PcmRing ring;
    private final LiveAnalyzer analyzer;
    private final OffscreenGl gl = new OffscreenGl();
    private short[] scratch = new short[4096];

    // GL thread only
    @Nullable private VisRenderer renderer;
    @Nullable private String drawnJson;
    private long lastDrawMs;
    private boolean broken;

    // guarded by this
    @Nullable private Bitmap shown, drawing;
    private boolean fresh, busy, quit;
    private volatile long askedAtMs;

    public RecorderLook(@NonNull Context c, @NonNull String lookId, int sampleRate) {
        this.app = c.getApplicationContext();
        this.lookId = lookId;
        this.ring = new PcmRing(Math.max(8192, sampleRate * 2), sampleRate);
        this.analyzer = new LiveAnalyzer(ring);
        VisLabSession.get(app);   // starts reading the person's looks now, so the first frame finds them
    }

    /** The look id in a recorder style pref ("vislab:&lt;id&gt;"), or null for a classic style. */
    @Nullable
    public static String lookIdOf(@Nullable String styleId) {
        return styleId != null && styleId.startsWith(PREFIX) && styleId.length() > PREFIX.length()
                ? styleId.substring(PREFIX.length()) : null;
    }

    /** Audio thread: the recording's 16-bit mono PCM, as the classic visualiser's tap gets it. */
    public void onPcm(@NonNull ByteBuffer pcm, int size) {
        int n = size / 2;
        if (n <= 0) return;
        short[] s = scratch;
        if (s.length < n) scratch = s = new short[n];
        ShortBuffer sb = pcm.duplicate().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
        n = Math.min(n, sb.remaining());
        sb.get(s, 0, n);
        ring.write16(s, 0, n, 1);
    }

    @Override
    @Nullable
    public Bitmap renderFrame(int w, int h, float density) {
        if (w <= 0 || h <= 0) return null;
        askedAtMs = SystemClock.uptimeMillis();
        final int rw = Math.max(1, w / SCALE), rh = Math.max(1, h / SCALE);
        Bitmap out;
        boolean post = false;
        synchronized (this) {
            if (quit) return null;
            if (fresh) {                       // the finished picture becomes the one shown
                Bitmap t = shown;
                shown = drawing;
                drawing = t;
                fresh = false;
            }
            if (!busy) {
                busy = true;
                post = true;
            }
            out = shown;
        }
        if (post && !gl.handler().post(() -> draw(rw, rh))) {
            synchronized (this) { busy = false; }
        }
        return out;
    }

    /** GL thread: one frame of the look into the picture not being shown. */
    private void draw(int w, int h) {
        Bitmap into;
        synchronized (this) {
            if (quit) { busy = false; return; }
            into = drawing;
        }
        boolean done = false;
        try {
            if (!broken && gl.ready()) {
                VisLabSession session = VisLabSession.get(app);
                String json = session.isLoaded() ? session.lookJson(lookId) : null;
                if (json != null) {
                    if (renderer == null) {
                        renderer = VisLab.get(app).newRenderer();
                        renderer.init();
                        renderer.setTransparent(true);   // sits on the recording, like the classic strip
                        renderer.setForceFrame(1);       // soft edges, never a hard seam on the strip
                        renderer.setBrandPalette(session.brand());
                        renderer.setSpriteSource(new com.fadcam.vislab.room.Sprites(app));
                    }
                    if (!json.equals(drawnJson)) {
                        renderer.setScene(VisScene.parse(json));
                        drawnJson = json;
                    }
                    long now = SystemClock.uptimeMillis();
                    double dt = lastDrawMs == 0 ? 1.0 / 30 : Math.max(0, Math.min(0.1, (now - lastDrawMs) / 1000.0));
                    lastDrawMs = now;
                    Features f = analyzer.step(dt);
                    int fbo = gl.framebuffer(w, h);
                    renderer.render(f, now / 1000.0, dt, fbo, w, h);
                    if (into == null || into.isRecycled() || into.getWidth() != w || into.getHeight() != h) {
                        into = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                    }
                    gl.readInto(into);
                    done = true;
                }
            }
        } catch (RuntimeException | OutOfMemoryError e) {
            Log.w(TAG, "VisLab look " + lookId + " stopped drawing on the recording", e);
            broken = true;   // the recording carries on without its visualiser, never stops
        }
        synchronized (this) {
            if (done) {
                drawing = into;
                fresh = true;
            }
            busy = false;
        }
        idleCheckLater();
    }

    private boolean idleCheckPosted;

    /** GL thread: let go of everything once the recording stopped asking for frames. */
    private void idleCheckLater() {
        if (idleCheckPosted) return;
        idleCheckPosted = true;
        gl.handler().postDelayed(() -> {
            idleCheckPosted = false;
            if (SystemClock.uptimeMillis() - askedAtMs < IDLE_MS) { idleCheckLater(); return; }
            release();
        }, IDLE_MS);
    }

    /** Let go of the GL thread and pictures (also called by the idle check). Any thread. */
    public void release() {
        synchronized (this) {
            if (quit) return;
            quit = true;
        }
        gl.handler().post(() -> {
            if (renderer != null) {
                try { renderer.release(); } catch (RuntimeException ignored) { }
                renderer = null;
            }
            synchronized (RecorderLook.this) {
                shown = null;      // the compositor may still hold the last one: never recycled here
                drawing = null;
            }
        });
        gl.quit();
    }
}
