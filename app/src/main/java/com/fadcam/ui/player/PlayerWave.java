package com.fadcam.ui.player;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.model.BandedWaveformData;
import com.fadcam.ui.faditor.waveform.BandEnvelopeShaper;
import com.fadcam.ui.faditor.waveform.BandWaveformExtractor;
import com.fadcam.ui.faditor.waveform.ShapedTape;
import com.fadcam.ui.faditor.waveform.SparseTape;
import com.fadcam.ui.faditor.waveform.TapeWaveformRenderer;
import com.fadcam.ui.faditor.waveform.TapeWaveformStyle;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The player's bar as Studio's four-band sound wave (PLAY-g4, owner 12-29), in the colours set in Studio: what has
 * played is in colour, the rest waits in grey. A short film is read as Studio reads it (and kept with it); a long one
 * by {@link SparseTape}. Until it is read, and for a film without sound, a plain line shows the place.
 */
public final class PlayerWave extends View {

    private static final long LONG_MS = 180_000L, LET_IT_START_MS = 900L;

    private final TapeWaveformStyle style = new TapeWaveformStyle();
    private final TapeWaveformRenderer renderer;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), colour = new Paint(), grey = new Paint();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final float d;
    private ExecutorService reader;
    @Nullable private BandWaveformExtractor full;
    @Nullable private Uri uri;
    @Nullable private BandedWaveformData raw;
    @Nullable private ShapedTape tape;
    @Nullable private Bitmap drawn;
    private long lengthMs, fromMs, drawMs;
    private boolean sampled;
    private float progress, rise;
    private int asked;
    private boolean plain;

    public PlayerWave(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        d = c.getResources().getDisplayMetrics().density;
        renderer = new TapeWaveformRenderer(d);
        style.loadFrom(android.preference.PreferenceManager.getDefaultSharedPreferences(c));
        ColorMatrix m = new ColorMatrix();
        m.setSaturation(0f);
        grey.setColorFilter(new ColorMatrixColorFilter(m));
        grey.setAlpha(150);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** The film whose sound this is, and which part of it plays ({@code lengthMs} of it from {@code fromMs}). */
    void read(@NonNull Uri film, long fromMs, long lengthMs) {
        if (lengthMs <= 0 || (film.equals(uri) && this.fromMs == fromMs && Math.abs(this.lengthMs - lengthMs) < 500)) return;
        stop();
        uri = film;
        this.fromMs = fromMs;
        this.lengthMs = lengthMs;
        raw = null;
        tape = null;
        drawn = null;
        rise = 0f;
        invalidate();
        final int mine = asked;
        // the film starts first
        main.postDelayed(() -> { if (mine == asked) start(film, mine); }, LET_IT_START_MS);
    }

    private void start(Uri film, int mine) {
        if (lengthMs > LONG_MS) {
            final long from = fromMs, length = lengthMs;
            reader = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(() -> { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND); r.run(); }, "player-wave");
                t.setDaemon(true);
                return t;
            });
            reader.execute(() -> {
                try {
                    got(SparseTape.read(getContext(), film, from, length, style), mine, true);
                } catch (Exception e) {
                    FLog.i("PlayerWave", "no wave: " + e.getMessage());
                }
            });
            return;
        }
        full = new BandWaveformExtractor(getContext());
        full.extractAsync(film, 0, BandWaveformExtractor.FULL_END, style.lowHz, style.presHz, style.highHz, style.presenceOn, new BandWaveformExtractor.Callback() {
            @Override public void onReady(@NonNull BandedWaveformData data) { got(data, mine, false); }
            @Override public void onError(@NonNull String message) { FLog.i("PlayerWave", "no wave: " + message); }
        });
    }

    private void got(@NonNull BandedWaveformData data, int mine, boolean sparse) {
        if (data.frameCount() == 0) return;
        ShapedTape t = BandEnvelopeShaper.shapeToTape(data, style.smooth, style.contrast, style.perBandNormalize);
        main.post(() -> {
            if (mine != asked) return;
            raw = data;
            tape = t;
            sampled = sparse;
            drawMs = sparse ? SparseTape.lengthMs(data) : lengthMs;
            drawn = null;
            FLog.i("PlayerWave", "wave ready" + (sparse ? " (sampled)" : ""));
            invalidate();
        });
    }

    /** A wave that is already there (the settings page's film). */
    public void show(@NonNull BandedWaveformData data, long lengthMs) {
        stop();
        this.lengthMs = lengthMs;
        got(data, asked, false);
    }

    /** Only the line, no wave (Settings, Video player). */
    public void setPlain(boolean on) {
        plain = on;
        invalidate();
    }

    /** True once the film's own wave shows. */
    boolean isRead() { return tape != null; }

    public void setProgress(float p) {
        if (p == progress) return;
        progress = p;
        invalidate();
    }

    /** Lets go of what it was reading. */
    void stop() {
        asked++;
        uri = null;
        if (reader != null) reader.shutdownNow();
        if (full != null) full.shutdown();
        reader = null;
        full = null;
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { drawn = null; }

    @Override protected void onDraw(@NonNull Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w < 2 || h < 2) return;
        float x = progress * w, line = h * 0.6f;
        if (plain || tape == null || raw == null) {
            paint.setColor(Studio.alpha(Studio.INK, 0x55));
            c.drawRoundRect(0, line - 1.5f * d, w, line + 1.5f * d, 2 * d, 2 * d, paint);
            paint.setColor(Studio.LIVE);
            c.drawRoundRect(0, line - 1.5f * d, x, line + 1.5f * d, 2 * d, 2 * d, paint);
        } else {
            if (drawn == null) {
                drawn = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                renderer.draw(new Canvas(drawn), new RectF(0, 0, w, h), raw, tape, style, sampled ? 0 : fromMs, drawMs);
            }
            if (rise < 1f) {                                           // it grows out of its line
                rise = Math.min(1f, rise + 0.07f);
                postInvalidateOnAnimation();
            }
            float up = 1f - (1f - rise) * (1f - rise);
            c.save();
            c.scale(1f, up, 0, line);
            c.save();
            c.clipRect(x, -h, w, 2 * h);
            c.drawBitmap(drawn, 0, 0, grey);
            c.restore();
            c.clipRect(0, -h, x, 2 * h);
            c.drawBitmap(drawn, 0, 0, colour);
            c.restore();
        }
        float at = Math.max(1.5f * d, Math.min(w - 1.5f * d, x));
        paint.setColor(0x73000000);
        c.drawRoundRect(at - 2.5f * d, 0, at + 2.5f * d, h, 2.5f * d, 2.5f * d, paint);
        paint.setColor(0xFFFFFFFF);
        c.drawRoundRect(at - 1.25f * d, d, at + 1.25f * d, h - d, 1.25f * d, 1.25f * d, paint);
    }
}
