package com.fadcam.ui.faditor.tools.sound;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.tools.ObjectDrawer;
import com.fadcam.ui.type.Type;
import com.fadcam.ui.faditor.waveform.TapeWaveformRenderer;
import com.fadcam.ui.faditor.waveform.TapeWaveformStyle;

/**
 * VOX-3c: the preview's sound in the timeline's own 4-band tape. One waveform, named for what is playing; switching
 * melts it from Before to After on one shared scale, so the noise is seen to go. A light follows the loop; a finger on
 * it moves to that moment. While the preview renders the same well fills with light.
 */
@SuppressLint("ViewConstructor")
final class PreviewTapeView extends View {
    /** What the view asks its preview. */
    interface Source {
        /** 0..1 while rendering, -1 when ready. */
        float rendering();
        @Nullable PreviewTape tape();
        /** 0..1 through the loop. */
        float position();
        void seek(float at);
        /** Called every frame: the preview steps aside while the timeline plays. */
        void tick();
        @NonNull String label();
        boolean hearAfter();
    }

    private final Source src;
    private final TapeWaveformStyle style = new TapeWaveformStyle();
    private final TapeWaveformRenderer renderer;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Path clip = new Path();
    private Bitmap still;
    private boolean stale = true;
    private float mix, rise, fill, touch = -1;
    private ValueAnimator morph;
    private boolean shown;

    PreviewTapeView(@NonNull Context ctx, @NonNull Source src) {
        super(ctx);
        this.src = src;
        this.mix = src.hearAfter() ? 1f : 0f;
        renderer = new TapeWaveformRenderer(getResources().getDisplayMetrics().density);
        style.loadFrom(android.preference.PreferenceManager.getDefaultSharedPreferences(ctx));
    }

    /** Melt to what is heard now. */
    void follow() { run(mix, src.hearAfter() ? 1f : 0f, rise, 1f, 320); }

    private void run(float m0, float m1, float r0, float r1, long ms) {
        if (morph != null) morph.cancel();
        morph = ValueAnimator.ofFloat(0f, 1f).setDuration(ms);
        morph.setInterpolator(new android.view.animation.PathInterpolator(0.25f, 0f, 0.1f, 1f));
        morph.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            mix = m0 + (m1 - m0) * t;
            rise = r0 + (r1 - r0) * t;
            stale = true;
            invalidate();
        });
        morph.start();
    }

    @Override protected void onMeasure(int w, int h) { setMeasuredDimension(MeasureSpec.getSize(w), Math.round(dp(92))); }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        box.set(0, 0, w, h);
        clip.reset();
        clip.addRoundRect(box, dp(12), dp(12), Path.Direction.CW);
        still = null;
        stale = true;
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (morph != null) morph.cancel();
        still = null;
    }

    @Override protected void onDraw(@NonNull Canvas c) {
        float w = getWidth(), h = getHeight(), top = dp(20);
        if (w < 1) return;
        src.tick();
        c.save();
        c.clipPath(clip);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(0, 0, 0, h, Studio.SUNK, Studio.GROUND, Shader.TileMode.CLAMP));
        c.drawRect(box, paint);
        paint.setShader(null);
        float r = src.rendering();
        PreviewTape tape = src.tape();
        if (r >= 0) drawRendering(c, w, h, r);
        else if (tape != null) {
            if (!shown) {
                shown = true;
                run(mix, mix, 0f, 1f, 420);   // the tape rises out of its baseline
            }
            drawTape(c, tape, w, h, top);
        }
        label(c, r >= 0 ? null : src.label());
        c.restore();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, dp(1)));
        paint.setColor(Studio.LINE);
        c.drawPath(clip, paint);
        postInvalidateOnAnimation();
    }

    private void drawTape(Canvas c, PreviewTape tape, float w, float h, float top) {
        if (still == null || stale) {
            if (still == null) still = Bitmap.createBitmap((int) w, (int) h, Bitmap.Config.ARGB_8888);
            still.eraseColor(0);
            renderer.draw(new Canvas(still), new RectF(0, top, w, h - dp(4)), tape.raw, tape.at(mix, rise), style, 0,
                    tape.lengthMs);
            stale = false;
        }
        c.drawBitmap(still, 0, 0, null);
        float x = (touch >= 0 ? touch : src.position()) * w;
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(x - dp(26), 0, x, 0, 0x00FFFFFF, 0x2EFFFFFF, Shader.TileMode.CLAMP));
        c.drawRect(x - dp(26), 0, x, h, paint);
        paint.setShader(null);
        paint.setColor(Studio.INK);
        c.drawRoundRect(x - dp(0.75f), top - dp(4), x + dp(0.75f), h - dp(4), dp(1), dp(1), paint);
        c.drawCircle(x, top - dp(4), dp(3), paint);
    }

    /** The well fills left to right in the tape's own colours, with a soft light at the front. */
    private void drawRendering(Canvas c, float w, float h, float r) {
        fill += (r - fill) * 0.12f;
        float mid = h * 0.6f, x = w * Math.max(0.02f, fill), t = android.os.SystemClock.uptimeMillis() / 1000f;
        int[] col = {style.bandColor[1], style.bandColor[2], style.bandColor[3], style.bandColor[0]};
        paint.setStyle(Paint.Style.FILL);
        for (float px = dp(6); px < w - dp(4); px += dp(5)) {
            float u = px / w, lit = Math.max(0f, Math.min(1f, (x - px) / dp(24)));
            float s = (float) (0.35 + 0.3 * Math.sin(u * 21 + t * 2.1) + 0.25 * Math.sin(u * 47 - t * 1.3));
            float tall = dp(3) + lit * Math.max(0.06f, s) * h * 0.34f;
            float ci = u * (col.length - 1);
            int k = Math.min(col.length - 2, (int) ci);
            paint.setColor(PairSwitch.mix(Studio.OFF, PairSwitch.mix(col[k], col[k + 1], ci - k), lit));
            c.drawRoundRect(px - dp(1.25f), mid - tall, px + dp(1.25f), mid + tall * 0.6f, dp(1.25f), dp(1.25f), paint);
        }
    }

    private void label(Canvas c, @Nullable String s) {
        if (s == null) return;
        paint.setTypeface(Type.body(getContext(), Type.BOLD));
        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTextSize(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 10,
                getResources().getDisplayMetrics()));
        paint.setColor(PairSwitch.mix(Studio.DRAWER_LABEL, ObjectDrawer.Kit.accent(), mix));
        c.drawText(s, dp(10), dp(14), paint);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (src.tape() == null) return false;
        float at = Math.max(0f, Math.min(0.999f, e.getX() / Math.max(1, getWidth())));
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                touch = at;
                return true;
            case MotionEvent.ACTION_MOVE:
                touch = at;
                return true;
            case MotionEvent.ACTION_UP:
                src.seek(at);
                touch = -1;
                return true;
            default:
                touch = -1;
                return true;
        }
    }

    private float dp(float v) { return v * getResources().getDisplayMetrics().density; }
}
