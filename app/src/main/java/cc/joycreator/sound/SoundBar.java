package cc.joycreator.sound;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.net.Uri;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.fadcam.FLog;
import com.fadcam.R;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** A player's bar: the shape of the whole film's sound, grey, and in the playhead's colour as far as it has played. */
public final class SoundBar extends View {
    private static final String TAG = "SoundBar";
    private static final int BARS = 128;
    private static final float WIDE_DP = 3, APART_DP = 3.5f, EDGE_DP = 6, LEAST = 0.02f, LOUDEST = 0.95f;

    private static final ExecutorService READER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "sound-bar");
        t.setDaemon(true);
        return t;
    });

    private final Paint ahead = new Paint(Paint.ANTI_ALIAS_FLAG), aheadLow = new Paint(Paint.ANTI_ALIAS_FLAG),
            played = new Paint(Paint.ANTI_ALIAS_FLAG), playedLow = new Paint(Paint.ANTI_ALIAS_FLAG), middle = new Paint();
    private final float dp = getResources().getDisplayMetrics().density;
    /** 0..1 along the film; null: nothing to show yet. */
    @Nullable private float[] bars;
    private float progress;
    private boolean plain;
    /** The film whose sound is shown; another one, or none, ends the listening to it. */
    @Nullable private volatile Uri film;

    public SoundBar(@NonNull Context c) { this(c, null); }

    public SoundBar(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        int grey = ContextCompat.getColor(c, R.color.s_ink_faint), live = ContextCompat.getColor(c, R.color.s_live);
        ahead.setColor(grey);
        aheadLow.setColor(ColorUtils.setAlphaComponent(grey, 0x40));
        played.setColor(live);
        playedLow.setColor(ColorUtils.setAlphaComponent(live, 0x60));
        middle.setColor(ContextCompat.getColor(c, R.color.s_line));
    }

    /** This film's sound. It comes in by itself, a rough shape first; the same film again changes nothing. */
    public void show(@Nullable Uri link) {
        if (plain || link == null || link.equals(film)) return;
        film = link;
        bars = new float[BARS];
        invalidate();
        Context app = getContext().getApplicationContext();
        READER.execute(() -> {
            if (!link.equals(film)) return;
            long began = System.nanoTime();
            try {
                SoundGlimpse.look(app, link, BARS, now -> {
                    float[] shown = loudestFills(now);
                    post(() -> {
                        if (!link.equals(film)) return;
                        bars = shown;
                        invalidate();
                    });
                    return link.equals(film);
                });
                FLog.i(TAG, "the film's sound took " + (System.nanoTime() - began) / 1_000_000 + " ms");
            } catch (IOException | RuntimeException e) {
                FLog.w(TAG, "a film's sound cannot be shown", e);
            }
        });
    }

    /** A quiet film has a shape too. */
    private static float[] loudestFills(float[] now) {
        float most = 0;
        for (float v : now) most = Math.max(most, v);
        if (most > 1e-3f) for (int i = 0; i < now.length; i++) now[i] *= LOUDEST / most;
        return now;
    }

    /** Bars the caller measured, 0..1 each. */
    public void setLevels(@NonNull float[] levels) {
        film = null;
        bars = levels.clone();
        invalidate();
    }

    /** How far it has played, 0..1. */
    public void setProgress(float to) {
        progress = Math.max(0, Math.min(1, to));
        invalidate();
    }

    /** A plain line instead of the shape of the sound (Settings, Video player): then no film is listened to. */
    public void setPlain(boolean on) {
        plain = on;
        if (on) film = null;
        invalidate();
    }

    public boolean isPlain() { return plain; }

    /** What the drawing leaves free at each end, for what must line up with it. */
    public float barPaddingPx() { return EDGE_DP * dp; }

    /** Its screen is gone. */
    public void close() { film = null; }

    @Override protected void onDraw(@NonNull Canvas c) {
        float from = barPaddingPx(), wide = getWidth() - 2 * from, y = getHeight() / 2f, to = from + wide * progress;
        if (wide <= 0) return;
        if (plain) {
            float h = 2 * dp;
            c.drawRoundRect(from, y - h, from + wide, y + h, h, h, ahead);
            c.drawRoundRect(from, y - h, to, y + h, h, h, played);
            c.drawCircle(to, y, 6 * dp, played);
            return;
        }
        float[] have = bars;
        if (have == null || have.length == 0) return;
        c.drawRect(from, y - dp / 2, from + wide, y + dp / 2, middle);
        int n = Math.max(1, (int) (wide / (APART_DP * dp)));
        float each = wide / n, bar = WIDE_DP * dp, round = bar * 0.4f, high = y - dp;
        for (int i = 0; i < n; i++) {
            float place = Math.max(0, Math.min(have.length - 1, (i + 0.5f) * have.length / n - 0.5f));
            int a = (int) place, b = Math.min(have.length - 1, a + 1);
            double loud = Math.max(LEAST, Math.min(1, have[a] + (have[b] - have[a]) * (place - a)));
            float up = Math.max(dp, (float) Math.pow(loud, 0.7) * high), x = from + i * each;
            boolean was = x + bar / 2 <= to;
            c.drawRoundRect(x, y - up, x + bar, y, round, round, was ? played : ahead);
            c.drawRoundRect(x, y, x + bar, y + Math.max(dp, up * 0.85f), round, round, was ? playedLow : aheadLow);
        }
    }
}
