package com.fadcam.fadrec.ui.fan;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.CornerPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.fadcam.R;

/**
 * The tab the fan opens from (owner's pick, 12-23): a rounded black sliver with only an arrow, in the magenta gradient, or
 * Joybot peeking out. Recording: the arrow (or Joybot) swells slowly in red. Paused: the whole tab is yellow and blinks.
 * Drawing: a cyan brush, because the app below gets no touches then.
 *
 * <p>It is in the film, so it moves as little as it can: ten steps a second while a take runs, none otherwise.</p>
 */
final class FanTab extends View {

    private static final int STEP_MS = 100;
    private static final long SWELL_MS = 2800, BLINK_MS = 1000;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path body = new Path();
    private final RectF face = new RectF();
    private final float d;
    private final int black, line, red, yellow, cyan, hot, violet;
    private final boolean joybot;
    @Nullable private final Bitmap head;
    private FanEdge edge = FanEdge.RIGHT;
    private boolean open, taking, paused, drawing, onTheLeft;

    private final Runnable step = new Runnable() {
        @Override public void run() {
            invalidate();
            postDelayed(this, STEP_MS);
        }
    };

    FanTab(@NonNull Context c, boolean joybot) {
        super(c);
        this.joybot = joybot;
        d = getResources().getDisplayMetrics().density;
        black = ContextCompat.getColor(c, R.color.s_ground);
        line = ContextCompat.getColor(c, R.color.s_ink_off);
        red = ContextCompat.getColor(c, R.color.s_danger);
        yellow = ContextCompat.getColor(c, R.color.s_careful);
        cyan = ContextCompat.getColor(c, R.color.s_armed);
        hot = ContextCompat.getColor(c, R.color.s_room_sprite);
        violet = ContextCompat.getColor(c, R.color.s_room_avatar);
        head = joybot ? head(c) : null;
    }

    /** His own picture, as a shape to fill. */
    @Nullable private static Bitmap head(Context c) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inScaled = false;
        o.inSampleSize = 4;
        Bitmap b = BitmapFactory.decodeResource(c.getResources(), R.drawable.joybot_neutral, o);
        return b == null ? null : b.extractAlpha();
    }

    /** How far it stands out from the edge, and how long it is along it, in dp. */
    static int thick(boolean joybot, FanEdge e) { return e == FanEdge.MIDDLE ? joybot ? 44 : 24 : joybot ? 26 : 16; }
    static int length(boolean joybot) { return joybot ? 44 : 48; }

    void at(FanEdge e, boolean left) {
        edge = e;
        onTheLeft = left;
        invalidate();
    }

    void state(boolean open, boolean taking, boolean paused, boolean drawing) {
        this.open = open;
        this.taking = taking;
        this.paused = paused;
        this.drawing = drawing;
        moveOrRest();
        invalidate();
    }

    private void moveOrRest() {
        removeCallbacks(step);
        if (taking && isAttachedToWindow() && ValueAnimator.areAnimatorsEnabled()) postDelayed(step, STEP_MS);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        moveOrRest();
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(step);
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(@NonNull Canvas c) {
        long now = SystemClock.uptimeMillis();
        boolean still = !ValueAnimator.areAnimatorsEnabled();
        boolean lit = still || now % BLINK_MS < BLINK_MS * 6 / 10;
        float swell = still ? 1f : 0.5f - 0.5f * (float) Math.cos(2 * Math.PI * (now % SWELL_MS) / SWELL_MS);

        // Drawn as if it were on the right edge, then turned.
        boolean lies = edge.lies();
        float w = lies ? getHeight() : getWidth(), h = lies ? getWidth() : getHeight();
        int turn = edge == FanEdge.LEFT || edge == FanEdge.MIDDLE && onTheLeft ? 180
                : edge == FanEdge.TOP ? -90 : edge == FanEdge.BOTTOM ? 90 : 0;
        c.save();
        c.translate(getWidth() / 2f, getHeight() / 2f);
        c.rotate(turn);
        c.translate(-w / 2f, -h / 2f);

        boolean filled = taking && paused && lit && !joybot;
        shape(w, h);
        if (!joybot) p.setPathEffect(new CornerPathEffect(10 * d));
        if (joybot && !taking && !drawing) p.setShader(new LinearGradient(0, 0, w, h, hot, violet, Shader.TileMode.CLAMP));
        p.setColor(filled ? yellow : black);
        c.drawPath(body, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(d);
        p.setColor(taking && paused ? yellow : line);
        c.drawPath(body, p);
        p.setPathEffect(null);
        p.setStyle(Paint.Style.FILL);

        int mark = 0;       // 0 = at rest: the magenta gradient
        if (taking && paused) mark = filled ? black : joybot && !lit ? ColorUtils.blendARGB(black, yellow, 0.25f) : yellow;
        else if (taking) mark = ColorUtils.blendARGB(black, red, 0.45f + 0.55f * swell);
        else if (drawing) mark = cyan;
        if (joybot) peek(c, w, h, turn, mark == 0 ? black : mark);
        else glyph(c, w, h, turn, mark);
        c.restore();
    }

    private void shape(float w, float h) {
        body.reset();
        float e = 0.5f * d;
        if (edge == FanEdge.MIDDLE) {
            float r = Math.min(w, h) / 2f;
            body.addRoundRect(new RectF(e, e, w - e, h - e), r, r, Path.Direction.CW);
        } else if (joybot) {
            float r = h / 2f - e;
            body.addRoundRect(new RectF(e, e, w + r, h - e), r, r, Path.Direction.CW);
        } else {
            // the slant, its far corners past the screen's edge, so only the round inner end shows
            body.moveTo(w + 12 * d, -6 * d);
            body.lineTo(e, 9 * d);
            body.lineTo(e, h - 9 * d);
            body.lineTo(w + 12 * d, h + 6 * d);
            body.close();
        }
    }

    private void glyph(Canvas c, float w, float h, int turn, int colour) {
        boolean brush = drawing && !open;
        float s = (brush ? 13f : 14f) * d / 24f;
        c.save();
        c.translate(w / 2f, h / 2f);
        // the arrow points into the screen, and back at the edge while the fan is open; the brush stands up at every edge
        c.rotate(brush ? -turn : open ? 180 : 0);
        c.scale(s, s);
        c.translate(-12, -12);
        if (colour == 0) p.setShader(new LinearGradient(6, 2, 18, 22, hot, violet, Shader.TileMode.CLAMP));
        p.setColor(colour == 0 ? black : colour);
        c.drawPath((brush ? FanIcon.BRUSH : FanIcon.CARET).path(), p);
        p.setShader(null);
        c.restore();
    }

    /** Joybot, upright whatever the edge, a little of him behind it. */
    private void peek(Canvas c, float w, float h, int turn, int colour) {
        if (head == null) return;
        float tall = 50 * d, wide = tall * head.getWidth() / head.getHeight();
        c.save();
        c.clipPath(body);
        c.translate(w / 2f + (edge == FanEdge.MIDDLE ? 0 : 4 * d), h / 2f);
        c.rotate(-turn);
        // his body is the lower four fifths of his picture (RecordButton's numbers), so his middle is a little under half way
        face.set(-wide / 2f, -tall * 0.587f, wide / 2f, tall * 0.413f);
        p.setColor(colour);
        c.drawBitmap(head, null, face, p);
        c.restore();
    }
}
