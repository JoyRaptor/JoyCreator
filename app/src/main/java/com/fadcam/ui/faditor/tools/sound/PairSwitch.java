package com.fadcam.ui.faditor.tools.sound;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.tools.ObjectDrawer;
import com.fadcam.ui.type.Type;

/** A sliding switch between two equal choices (house rule): the lit pill glides under the chosen word. */
@SuppressLint("ViewConstructor")
final class PairSwitch extends View {
    interface Picked { void on(boolean right); }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String left, right;
    private final Picked picked;
    /** The drawer's own colour, as its other lit controls wear. */
    private final int accent = ObjectDrawer.Kit.onFill(ObjectDrawer.Kit.accent()), ink = ObjectDrawer.Kit.inkOn(ObjectDrawer.Kit.accent());
    private boolean on;
    private float at;
    private ValueAnimator glide;

    PairSwitch(@NonNull Context ctx, @NonNull String left, @NonNull String right, boolean on, @NonNull Picked picked) {
        super(ctx);
        this.left = left;
        this.right = right;
        this.on = on;
        this.at = on ? 1f : 0f;
        this.picked = picked;
        paint.setTextAlign(Paint.Align.CENTER);
        setClickable(true);
        setFocusable(true);
        describe();
    }

    private void describe() {
        setContentDescription(on ? right : left);
        setStateDescriptionCompat();
    }

    private void setStateDescriptionCompat() {
        if (android.os.Build.VERSION.SDK_INT >= 30) setStateDescription(on ? right : left);
    }

    void set(boolean v) {
        if (v == on) return;
        on = v;
        describe();
        if (glide != null) glide.cancel();
        glide = ValueAnimator.ofFloat(at, on ? 1f : 0f).setDuration(220);
        glide.setInterpolator(new android.view.animation.PathInterpolator(0.3f, 0f, 0.1f, 1f));
        glide.addUpdateListener(a -> { at = (float) a.getAnimatedValue(); invalidate(); });
        glide.start();
        performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
        picked.on(on);
    }

    /** A finger picks the side it lands on; a keyboard or TalkBack click takes the other one. */
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_UP && e.getX() >= 0 && e.getX() <= getWidth()
                && e.getY() >= 0 && e.getY() <= getHeight()) {
            set(e.getX() > getWidth() / 2f);
            playSoundEffect(android.view.SoundEffectConstants.CLICK);
        }
        return true;
    }

    @Override public boolean performClick() {
        super.performClick();
        set(!on);
        return true;
    }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), Math.round(dp(40)));
    }

    @Override protected void onDraw(@NonNull Canvas c) {
        float w = getWidth(), t = dp(4), b = getHeight() - dp(4), r = (b - t) / 2f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Studio.SUNK);
        c.drawRoundRect(0, t, w, b, r, r, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, dp(1)));
        paint.setColor(Studio.LINE);
        c.drawRoundRect(dp(0.5f), t, w - dp(0.5f), b, r, r, paint);
        paint.setStyle(Paint.Style.FILL);
        float in = dp(2), x = in + at * (w / 2f - in);
        paint.setColor(accent);
        c.drawRoundRect(x, t + in, x + w / 2f - in, b - in, r - in, r - in, paint);
        word(c, left, w * 0.25f, 1f - at);
        word(c, right, w * 0.75f, at);
    }

    private void word(Canvas c, String s, float x, float lit) {
        paint.setTypeface(Type.body(getContext(), lit > 0.5f ? Type.BOLD : Type.SEMIBOLD));
        paint.setTextSize(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 12,
                getResources().getDisplayMetrics()));
        paint.setColor(mix(Studio.DRAWER_DIM, ink, lit));
        c.drawText(s, x, getHeight() / 2f - (paint.ascent() + paint.descent()) / 2f, paint);
    }

    static int mix(int a, int b, float t) {
        int out = 0;
        for (int sh = 0; sh <= 24; sh += 8) {
            int p = (a >>> sh) & 255, q = (b >>> sh) & 255;
            out |= Math.round(p + (q - p) * t) << sh;
        }
        return out;
    }

    private float dp(float v) { return v * getResources().getDisplayMetrics().density; }
}
