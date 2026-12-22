package com.fadcam.ui.faditor.tools.sound;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.audio.fx.EqBand;
import com.fadcam.ui.faditor.audio.fx.EqLive;
import com.fadcam.ui.faditor.waveform.Fft;
import com.fadcam.ui.faditor.waveform.TapeWaveformStyle;
import com.fadcam.ui.type.Type;

import java.util.Arrays;
import java.util.Locale;

/**
 * EQ-1: the graph. Pitch runs left to right (20 Hz to 20 kHz), louder is up. Each point wears the tape's colour for its
 * pitch and changes colour as it travels; its own faint hill shows what it does, the bright line what they all do
 * together. Behind them the sound playing now: grey as it came in, coloured as it goes out, with the last moments'
 * peaks fading above. Drag a point; pinch for how wide it is; double-tap a point to lay it flat, empty space for a new one.
 */
@SuppressLint("ViewConstructor")
final class EqGraphView extends View {
    interface Edit {
        @NonNull EqBand[] bands();
        @NonNull EqLive live();
        void begin();
        void set(int i, @NonNull EqBand b);
        void end();
        /** Another point was picked, or a value changed. */
        void changed();
        boolean spectrum();
    }

    private static final int COLS = 128, FFT_N = 4096;
    private static final int[] LINES = {50, 100, 200, 500, 1000, 2000, 5000, 10000};
    private static final String[] NAMES = {"50", "100", "200", "500", "1k", "2k", "5k", "10k"};

    private final Edit edit;
    private final int[] bandColour;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Path clip = new Path(), sum = new Path(), hill = new Path(), spec = new Path();
    private final float[] dryNow = new float[COLS], wetNow = new float[COLS], peak = new float[COLS];
    private final long[] peakAt = new long[COLS];
    private final float[] re = new float[FFT_N], im = new float[FFT_N], window = new float[FFT_N];
    private long specAt;
    private boolean alive;

    private int held = -1;
    private boolean moved, pinching;
    private float grabX, grabY, downX, downY, pinch0;
    private double q0;
    private long tapAt;
    private float tapX, tapY, bubble;

    EqGraphView(@NonNull Context ctx, @NonNull Edit edit) {
        super(ctx);
        this.edit = edit;
        TapeWaveformStyle st = new TapeWaveformStyle();
        st.loadFrom(android.preference.PreferenceManager.getDefaultSharedPreferences(ctx));
        bandColour = st.bandColor.clone();
        for (int i = 0; i < FFT_N; i++) window[i] = (float) (0.5 - 0.5 * Math.cos(2 * Math.PI * i / FFT_N));
        setContentDescription(ctx.getString(R.string.eq1_graph_hover));
    }

    private int colour(double hz) { return EqScale.colour(hz, bandColour); }

    @Override protected void onMeasure(int w, int h) { setMeasuredDimension(MeasureSpec.getSize(w), Math.round(dp(196))); }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        box.set(0, 0, w, h);
        clip.reset();
        clip.addRoundRect(box, dp(12), dp(12), Path.Direction.CW);
    }

    // The plot leaves room under it for the pitch names.
    private float px(double hz) { return dp(10) + EqScale.x(hz) * (getWidth() - dp(20)); }
    private float py(double db) { return dp(6) + EqScale.y(db) * plotH(); }
    private float plotH() { return getHeight() - dp(24); }
    private float ux(float x) { return (x - dp(10)) / Math.max(1, getWidth() - dp(20)); }
    private float uy(float y) { return (y - dp(6)) / Math.max(1, plotH()); }

    @Override protected void onDraw(@NonNull Canvas c) {
        float w = getWidth(), h = getHeight(), base = dp(6) + plotH();
        if (w < 1) return;
        EqLive live = edit.live();
        live.beat();
        EqBand[] b = edit.bands();
        c.save();
        c.clipPath(clip);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(0, 0, 0, h, Studio.SUNK, Studio.GROUND, Shader.TileMode.CLAMP));
        c.drawRect(box, paint);
        paint.setShader(null);
        grid(c, w, base);
        if (edit.spectrum()) spectrum(c, live, base);
        else alive = false;
        curves(c, b, live);
        points(c, b, live);
        c.restore();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, dp(1)));
        paint.setColor(Studio.LINE);
        c.drawPath(clip, paint);
        bubble(c, b, live, w);
        // awake only while something moves: sound going through, a spectrum still falling, a finger down
        if (alive || held >= 0 || bubble > 0.01f || live.flowing()) postInvalidateOnAnimation();
        else postInvalidateDelayed(200);
    }

    private void grid(Canvas c, float w, float base) {
        paint.setStrokeWidth(Math.max(1f, dp(0.75f)));
        paint.setStyle(Paint.Style.STROKE);
        for (int hz : LINES) {
            boolean named = hz == 100 || hz == 1000 || hz == 10000;
            paint.setColor(Studio.alpha(Studio.INK, named ? 0x1C : 0x0D));
            c.drawLine(px(hz), 0, px(hz), base, paint);
        }
        for (int db = -12; db <= 12; db += 6) {
            paint.setColor(Studio.alpha(Studio.INK, db == 0 ? 0x33 : 0x0D));
            c.drawLine(0, py(db), w, py(db), paint);
        }
        paint.setStyle(Paint.Style.FILL);
        text(8.5f, false);
        paint.setColor(Studio.INK_FAINT);
        paint.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < LINES.length; i++) c.drawText(NAMES[i], px(LINES[i]), getHeight() - dp(6), paint);
        paint.setTextAlign(Paint.Align.LEFT);
        c.drawText("+12", dp(4), py(12) - dp(2), paint);
        c.drawText("−12", dp(4), py(-12) - dp(2), paint);
    }

    // ── the sound playing now ──

    private void spectrum(Canvas c, EqLive live, float base) {
        long now = SystemClock.uptimeMillis();
        if (now - specAt >= 33) {
            float dt = Math.min(0.2f, (now - specAt) / 1000f);
            specAt = now;
            boolean on = live.flowing();
            take(live, false, dryNow, on, dt);
            take(live, true, wetNow, on, dt);
            alive = false;
            for (int i = 0; i < COLS; i++) {
                if (wetNow[i] >= peak[i]) { peak[i] = wetNow[i]; peakAt[i] = now; }
                else if (now - peakAt[i] > 700) peak[i] = Math.max(wetNow[i], peak[i] - dt * 0.75f);
                alive |= wetNow[i] > 0.004f || peak[i] > 0.004f;
            }
        }
        float top = dp(14);
        shape(dryNow, base, top, true);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Studio.alpha(Studio.INK, 0x16));
        c.drawPath(spec, paint);
        shape(peak, base, top, false);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1));
        paint.setColor(Studio.alpha(Studio.INK, 0x2E));
        c.drawPath(spec, paint);
        shape(wetNow, base, top, true);
        paint.setStyle(Paint.Style.FILL);
        // full colour at the top of the sound, sinking into the dark below it
        paint.setShader(across(0xB0));
        c.drawPath(spec, paint);
        paint.setShader(new LinearGradient(0, top, 0, base, Studio.alpha(Studio.GROUND, 0x18), Studio.alpha(Studio.GROUND, 0xE0), Shader.TileMode.CLAMP));
        c.drawPath(spec, paint);
        shape(wetNow, base, top, false);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(4.5f));
        paint.setShader(across(0x30));
        c.drawPath(spec, paint);
        paint.setStrokeWidth(dp(1.5f));
        paint.setShader(across(0xF0));
        c.drawPath(spec, paint);
        paint.setShader(null);
    }

    /** The tape's colours laid along the pitch. */
    private Shader across(int alpha) {
        int[] col = new int[9];
        for (int i = 0; i < col.length; i++) col[i] = Studio.alpha(colour(EqScale.hz(i / 8f)), alpha);
        return new LinearGradient(dp(10), 0, getWidth() - dp(10), 0, col, null, Shader.TileMode.CLAMP);
    }

    private void shape(float[] v, float base, float top, boolean closed) {
        spec.reset();
        float w = getWidth() - dp(20), x0 = dp(10), lx = 0, ly = 0;
        for (int i = 0; i < COLS; i++) {
            float x = x0 + w * i / (COLS - 1), y = base - v[i] * (base - top);
            if (i == 0) {
                if (closed) { spec.moveTo(x, base); spec.lineTo(x, y); } else spec.moveTo(x, y);
            } else spec.quadTo(lx, ly, (lx + x) / 2, (ly + y) / 2);
            lx = x;
            ly = y;
        }
        if (closed) { spec.lineTo(x0 + w, base); spec.close(); }
    }

    private void take(EqLive live, boolean wet, float[] into, boolean on, float dt) {
        if (on) {
            live.latest(wet, re);
            Arrays.fill(im, 0);
            for (int i = 0; i < FFT_N; i++) re[i] *= window[i];
            Fft.transform(re, im);
        }
        double perBin = live.rate() / (double) FFT_N;
        for (int i = 0; i < COLS; i++) {
            float v = 0;
            if (on) {
                double lo = EqScale.hz((i - 0.6f) / (COLS - 1)), hi = EqScale.hz((i + 0.6f) / (COLS - 1));
                int a = (int) Math.max(1, Math.floor(lo / perBin)), z = (int) Math.min(FFT_N / 2 - 1, Math.ceil(hi / perBin));
                double p = 0;
                for (int k = a; k <= z; k++) p = Math.max(p, re[k] * re[k] + im[k] * im[k]);
                // a full-scale tone reads 0 dB; tilted 3 dB an octave, the way music and voices fall away
                double db = 10 * Math.log10(p / (FFT_N * (double) FFT_N / 16) + 1e-12) + 3 * Math.log(Math.sqrt(lo * hi) / 1000) / Math.log(2);
                v = EqScale.clamp((float) ((db + 78) / 72), 0, 1);
            }
            float k = v > into[i] ? 1 - (float) Math.exp(-dt / 0.03) : 1 - (float) Math.exp(-dt / 0.22);
            into[i] += (v - into[i]) * k;
        }
    }

    // ── the curve ──

    private void curves(Canvas c, EqBand[] b, EqLive live) {
        int n = 160;
        double rate = Math.max(44100, live.rate());
        float zero = py(0);
        for (int i = 0; i < b.length; i++) {
            if (b[i].flat()) continue;
            hill.reset();
            for (int k = 0; k <= n; k++) {
                double hz = EqScale.hz(k / (float) n);
                float x = px(hz), y = py(Math.max(-60, b[i].db(hz, rate)));
                if (k == 0) hill.moveTo(x, zero);
                hill.lineTo(x, y);
            }
            hill.lineTo(px(EqBand.MAX_HZ), zero);
            hill.close();
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Studio.alpha(colour(b[i].hz), i == live.selected ? 0x40 : 0x1A));
            c.drawPath(hill, paint);
        }
        sum.reset();
        for (int k = 0; k <= n; k++) {
            double hz = EqScale.hz(k / (float) n);
            float x = px(hz), y = py(EqScale.clamp((float) EqBand.sumDb(b, hz, rate), -60, 40));
            if (k == 0) sum.moveTo(x, y); else sum.lineTo(x, y);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setShader(across(live.before ? 0x14 : 0x40));
        paint.setStrokeWidth(dp(7));
        c.drawPath(sum, paint);
        paint.setShader(null);
        paint.setColor(live.before ? Studio.alpha(Studio.INK, 0x59) : Studio.INK);
        paint.setStrokeWidth(dp(2));
        c.drawPath(sum, paint);
    }

    private void points(Canvas c, EqBand[] b, EqLive live) {
        paint.setTextAlign(Paint.Align.CENTER);
        for (int pass = 0; pass < 2; pass++) for (int i = 0; i < b.length; i++) {
            boolean sel = i == live.selected;
            if (!b[i].on || sel != (pass == 1)) continue;
            float x = px(b[i].hz), y = py(EqScale.height(b[i])), r = dp(sel ? 10.5f : 8.5f);
            int col = colour(b[i].hz);
            paint.setStyle(Paint.Style.FILL);
            if (sel) {
                paint.setShader(new RadialGradient(x, y, r * 2.6f, Studio.alpha(col, 0x80), Studio.alpha(col, 0), Shader.TileMode.CLAMP));
                c.drawCircle(x, y, r * 2.6f, paint);
                paint.setShader(null);
            }
            paint.setColor(sel ? col : Studio.SUNK);
            c.drawCircle(x, y, r, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1.75f));
            paint.setColor(sel ? Studio.INK : col);
            c.drawCircle(x, y, r, paint);
            paint.setStyle(Paint.Style.FILL);
            text(sel ? 11 : 9.5f, true);
            paint.setColor(sel ? Studio.ON_GO : col);
            c.drawText(String.valueOf(i + 1), x, y - (paint.ascent() + paint.descent()) / 2, paint);
        }
    }

    /** What the finger is doing, above the finger. */
    private void bubble(Canvas c, EqBand[] b, EqLive live, float w) {
        bubble += ((held >= 0 ? 1f : 0f) - bubble) * 0.3f;
        if (bubble < 0.02f || live.selected < 0 || live.selected >= b.length) return;
        EqBand e = b[live.selected];
        String big = hz(e.hz);
        String small = (EqBand.isCut(e.type) ? "" : db(e.gainDb) + "   ") + "Q " + String.format(Locale.US, "%.1f", e.q);
        text(13, true);
        float wide = paint.measureText(big);
        text(10.5f, false);
        wide = Math.max(wide, paint.measureText(small)) + dp(22);
        float hx = px(e.hz), hy = py(EqScale.height(e)), tall = dp(38), y = hy - dp(64);
        float x = EqScale.clamp(hx - wide / 2, dp(6), w - wide - dp(6));
        if (y < dp(4)) {   // no room above: beside the finger
            y = dp(4);
            x = hx < w / 2 ? Math.min(hx + dp(44), w - wide - dp(6)) : Math.max(dp(6), hx - dp(44) - wide);
        }
        int a = Math.round(255 * bubble);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Studio.alpha(Studio.RAISED, Math.round(0xF0 * bubble)));
        c.drawRoundRect(x, y, x + wide, y + tall, dp(10), dp(10), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1));
        paint.setColor(Studio.alpha(colour(e.hz), a));
        c.drawRoundRect(x, y, x + wide, y + tall, dp(10), dp(10), paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.CENTER);
        text(13, true);
        paint.setColor(Studio.alpha(Studio.INK, a));
        c.drawText(big, x + wide / 2, y + dp(16), paint);
        text(10.5f, false);
        paint.setColor(Studio.alpha(Studio.LABEL, a));
        c.drawText(small, x + wide / 2, y + dp(31), paint);
    }

    static String hz(double hz) {
        return hz < 1000 ? Math.round(hz) + " Hz" : String.format(Locale.US, hz < 10000 ? "%.2f kHz" : "%.1f kHz", hz / 1000);
    }

    static String db(double db) { return String.format(Locale.US, "%+.1f dB", Math.abs(db) < 0.05 ? 0.0 : db).replace('-', '−'); }

    // ── fingers ──

    private int nearest(float x, float y) {
        EqBand[] b = edit.bands();
        int best = -1;
        float at = dp(30) * dp(30);
        for (int i = 0; i < b.length; i++) {
            if (!b[i].on) continue;
            float dx = x - px(b[i].hz), dy = y - py(EqScale.height(b[i])), d = dx * dx + dy * dy;
            if (d < at) { at = d; best = i; }
        }
        return best;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        EqLive live = edit.live();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                downX = e.getX();
                downY = e.getY();
                moved = pinching = false;
                int i = nearest(downX, downY);
                if (i >= 0) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                    hold(i);
                    EqBand b = edit.bands()[i];
                    grabX = px(b.hz) - downX;
                    grabY = py(EqScale.height(b)) - downY;
                    if (live.selected != i) { live.selected = i; edit.changed(); }
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_POINTER_DOWN: {
                if (e.getPointerCount() != 2 || live.selected < 0 || !edit.bands()[live.selected].on) return true;
                getParent().requestDisallowInterceptTouchEvent(true);
                if (held < 0) hold(live.selected);
                pinching = moved = true;
                pinch0 = Math.max(dp(20), apart(e));
                q0 = edit.bands()[held].q;
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (held < 0) return true;
                EqBand b = edit.bands()[held].copy();
                if (pinching) {
                    if (e.getPointerCount() < 2) return true;
                    // fingers apart = a wider hill
                    b.q = Math.max(EqBand.MIN_Q, Math.min(EqBand.MAX_Q, q0 * Math.pow(pinch0 / Math.max(dp(20), apart(e)), 1.4)));
                } else {
                    if (!moved && Math.hypot(e.getX() - downX, e.getY() - downY) < dp(5)) return true;
                    moved = true;
                    double was = b.gainDb;
                    EqScale.place(b, ux(e.getX() + grabX), uy(e.getY() + grabY));
                    if (b.gainDb == 0 && was != 0 && !EqBand.isCut(b.type)) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
                edit.set(held, b);
                edit.changed();
                return true;
            }
            case MotionEvent.ACTION_UP: {
                boolean onPoint = held >= 0;
                let();
                if (!moved && Math.hypot(e.getX() - downX, e.getY() - downY) < dp(8)) tap(e.getX(), e.getY(), onPoint);
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                let();
                invalidate();
                return true;
            default:
                return true;
        }
    }

    private void hold(int i) {
        held = i;
        edit.begin();
    }

    private void let() {
        if (held < 0) return;
        held = -1;
        edit.end();
    }

    private void tap(float x, float y, boolean onPoint) {
        long now = SystemClock.uptimeMillis();
        boolean twice = now - tapAt < 320 && Math.hypot(x - tapX, y - tapY) < dp(26);
        tapAt = twice ? 0 : now;
        tapX = x;
        tapY = y;
        if (!twice) return;
        if (onPoint) {   // lay it flat
            int i = edit.live().selected;
            EqBand f = edit.bands()[i].copy();
            f.gainDb = 0;
            if (EqBand.isCut(f.type)) f.q = 0.707;
            put(i, f);
        } else add(ux(x), uy(y));
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
    }

    /** A new point at a spot on the graph; false when all eight are used. */
    boolean add(float x, float y) {
        EqBand[] b = edit.bands();
        for (int i = 0; i < b.length; i++) {
            if (b[i].on) continue;
            EqBand n = new EqBand(EqBand.PEAK, true, 1000, 0, 1);
            EqScale.place(n, x, y);
            edit.live().selected = i;
            put(i, n);
            return true;
        }
        com.fadcam.ui.dialogkit.JoyToast.makeText(getContext(), R.string.eq1_full, android.widget.Toast.LENGTH_SHORT).show();
        return false;
    }

    private void put(int i, EqBand b) {
        edit.begin();
        edit.set(i, b);
        edit.end();
        edit.changed();
    }

    private static float apart(MotionEvent e) { return (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1)); }

    private void text(float sp, boolean bold) {
        paint.setTypeface(Type.body(getContext(), bold ? Type.BOLD : Type.SEMIBOLD));
        paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, getResources().getDisplayMetrics()));
    }

    private float dp(float v) { return v * getResources().getDisplayMetrics().density; }
}
