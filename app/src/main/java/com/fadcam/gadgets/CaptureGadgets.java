package com.fadcam.gadgets;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.opengl.GLWatermarkRenderer;

/**
 * The capture gadgets (P090: compass, sound meter, level, metal finder) as one picture laid over
 * the camera. It is a {@link GLWatermarkRenderer.OverlayFrameSource}, the same door the screen
 * recorder's live visualiser uses, and the renderer draws it in the same pass for the preview AND
 * the encoder, so what is seen is what is recorded.
 *
 * <p>The compositing thread has a few milliseconds a frame, so nothing is drawn there. The
 * gadgets draw on their own thread a few times a second into one of two pictures; the compositing
 * thread swaps them in {@link #renderFrame} and gets the finished one (as {@code RecorderLook}).</p>
 *
 * <p>Sensors, the drawing thread and (with no recording) the noise monitor run only between
 * {@link #start} and {@link #stop}, and only while at least one gadget is on.</p>
 */
public final class CaptureGadgets implements GLWatermarkRenderer.OverlayFrameSource,
        SharedPreferences.OnSharedPreferenceChangeListener {

    private static final String TAG = "CaptureGadgets";
    /** Redraws a second: smooth enough for a needle, cheap enough to be free. */
    private static final long TICK_MS = 100;
    /** The picture's width in pixels; its height follows the band's shape. The GPU stretches it. */
    private static final int DRAW_W = 640;

    private final Context app;
    private final SharedPreferences prefs;
    private final SoundMeterSource meter = new SoundMeterSource();
    private final CompassGadget compass = new CompassGadget();
    private final LevelGadget level = new LevelGadget();
    private final SoundMeterGadget sound = new SoundMeterGadget();
    private final MetalGadget metal = new MetalGadget();
    private final String noSensor, noMic, flatWord, tiltFmt, dbFmt, utFmt;

    // guarded by this
    private boolean started, recording;
    @Nullable private HandlerThread thread;
    @Nullable private Handler handler;
    @Nullable private GadgetSensors sensors;
    @Nullable private GadgetPainter painter;

    private volatile boolean anyOn;
    private volatile boolean meterOn;
    private volatile boolean[] on = new boolean[GadgetPrefs.ALL.length];
    private volatile int bandW, bandH;

    // The two pictures, guarded by swapLock.
    private final Object swapLock = new Object();
    @Nullable private Bitmap shown, drawing;
    private boolean fresh;
    private long lastTickMs;

    public CaptureGadgets(@NonNull Context c) {
        app = c.getApplicationContext();
        prefs = GadgetPrefs.prefs(app);
        noSensor = app.getString(R.string.gadget_overlay_no_sensor);
        noMic = app.getString(R.string.gadget_overlay_no_mic);
        flatWord = app.getString(R.string.gadget_overlay_flat);
        tiltFmt = app.getString(R.string.gadget_overlay_tilt);
        dbFmt = app.getString(R.string.gadget_overlay_db);
        utFmt = app.getString(R.string.gadget_overlay_ut);
        readPrefs();
    }

    /** The camera picture is being drawn (preview only, or recording). Idempotent. */
    public synchronized void start(boolean recording) {
        if (started && this.recording == recording) return;
        if (started) stopInner();
        started = true;
        this.recording = recording;
        prefs.registerOnSharedPreferenceChangeListener(this);
        readPrefs();
        apply();
    }

    /** The picture stopped (left the screen, or the recording ended). Lets go of everything. */
    public synchronized void stop() {
        if (!started) return;
        stopInner();
    }

    private void stopInner() {
        started = false;
        prefs.unregisterOnSharedPreferenceChangeListener(this);
        shutDown();
    }

    /** True while the sound meter wants the recorder's microphone reads (the audio thread asks each read). */
    public boolean wantsPcm() {
        return meterOn && anyOn;
    }

    /** Audio thread: one read of the recorder's own microphone (16-bit PCM). */
    public void onPcm(byte[] pcm, int length) {
        if (meterOn) meter.onPcm(pcm, length);
    }

    @Override
    public synchronized void onSharedPreferenceChanged(SharedPreferences p, @Nullable String key) {
        readPrefs();
        if (started) apply();
    }

    private void readPrefs() {
        boolean[] next = new boolean[GadgetPrefs.ALL.length];
        boolean any = false;
        for (int i = 0; i < next.length; i++) {
            next[i] = prefs.getBoolean(GadgetPrefs.key(GadgetPrefs.ALL[i]), false);
            any |= next[i];
        }
        on = next;
        anyOn = any;
        meterOn = next[indexOf(GadgetPrefs.SOUND_METER)];
    }

    private static int indexOf(String id) {
        for (int i = 0; i < GadgetPrefs.ALL.length; i++) if (GadgetPrefs.ALL[i].equals(id)) return i;
        return -1;
    }

    /** Starts or stops the thread, sensors and meter to match what is on. Holds this. */
    private void apply() {
        if (!anyOn) {
            shutDown();
            return;
        }
        if (thread == null) {
            thread = new HandlerThread("CaptureGadgets");
            thread.start();
            handler = new Handler(thread.getLooper());
            sensors = new GadgetSensors(app);
            painter = new GadgetPainter(app);
            handler.post(tick);
            FLog.d(TAG, "gadgets on (recording=" + recording + ")");
        }
        boolean[] o = on;
        sensors.want(o[indexOf(GadgetPrefs.COMPASS)], o[indexOf(GadgetPrefs.LEVEL)],
                o[indexOf(GadgetPrefs.METAL)], handler);
        if (meterOn) meter.start(app, recording);
        else meter.stop(app);
    }

    private void shutDown() {
        meter.stop(app);
        if (sensors != null) sensors.stop();
        if (thread != null) {
            handler.removeCallbacksAndMessages(null);
            thread.quitSafely();
            FLog.d(TAG, "gadgets off");
        }
        thread = null;
        handler = null;
        sensors = null;
        compass.reset();
        level.reset();
        sound.reset();
        metal.reset();
        synchronized (swapLock) {
            fresh = false;
            shown = null;   // the renderer's upload of the old picture is already done; let GC have it
            drawing = null;
        }
    }

    // ── Compositing thread ──────────────────────────────────────────────────

    @Nullable
    @Override
    public Bitmap renderFrame(int w, int h, float density) {
        if (!anyOn || w <= 0 || h <= 0) return null;
        int bh = Math.max(16, Math.round(DRAW_W * (float) h / w));
        if (Math.abs(bh - bandH) > 2) bandH = bh;   // preview and encoder agree to a pixel or two
        bandW = DRAW_W;
        synchronized (swapLock) {
            if (fresh) {
                Bitmap t = shown;
                shown = drawing;
                drawing = t;
                fresh = false;
            }
            return shown;
        }
    }

    // ── Gadget thread ───────────────────────────────────────────────────────

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            Handler hd = handler;
            if (hd == null) return;
            try {
                drawOnce();
            } catch (Throwable t) {
                FLog.w(TAG, "gadget draw failed", t);
            }
            hd.postDelayed(this, TICK_MS);
        }
    };

    private void drawOnce() {
        int w = bandW, h = bandH;
        GadgetPainter p = painter;
        GadgetSensors sn = sensors;
        if (w <= 0 || h <= 0 || p == null || sn == null) return;
        Bitmap target;
        synchronized (swapLock) {
            if (fresh) return;   // the last one is not shown yet
            target = drawing;
            if (target == null || target.getWidth() != w || target.getHeight() != h) {
                target = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                drawing = target;
            }
        }
        long now = SystemClock.uptimeMillis();
        float dt = lastTickMs == 0L ? 0.1f : Math.min(1f, (now - lastTickMs) / 1000f);
        lastTickMs = now;

        Canvas c = new Canvas(target);
        c.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);
        boolean[] o = on;
        int count = 0;
        for (boolean b : o) if (b) count++;
        if (count == 0) return;
        float slotW = (float) w / count;
        p.scaleTo(h);
        int k = 0;
        for (int i = 0; i < o.length; i++) {
            if (!o[i]) continue;
            RectF slot = new RectF(k * slotW, 0, (k + 1) * slotW, h);
            k++;
            switch (GadgetPrefs.ALL[i]) {
                case GadgetPrefs.COMPASS:
                    compass.draw(c, slot, p, sn.headingRaw, sn.hasCompass(), noSensor);
                    break;
                case GadgetPrefs.LEVEL:
                    level.draw(c, slot, p, sn.gx, sn.gy, sn.gz, sn.hasGravity, sn.hasLevel(), noSensor, flatWord, tiltFmt);
                    break;
                case GadgetPrefs.SOUND_METER:
                    sound.draw(c, slot, p, meter.shownDb(), dt, now, noMic, dbFmt);
                    break;
                case GadgetPrefs.METAL:
                    metal.draw(c, slot, p, sn.fieldUt, sn.hasField(), noSensor, utFmt);
                    break;
                default:
                    break;
            }
        }
        synchronized (swapLock) {
            if (drawing == target) fresh = true;
        }
    }
}
