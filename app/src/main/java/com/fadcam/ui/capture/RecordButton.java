package com.fadcam.ui.capture;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.content.ContextCompat;

import com.fadcam.R;

/**
 * The big round record button (F2, with the owner's addition 12-10): Joybot punched out of a red disc in black.
 * While recording the colours invert: a black disc with his happy face in red, glowing and pulsing slowly. Paused,
 * his calm face is yellow and blinks, on and off (owner, 12-23: "It's very important that people understand what mode
 * they're on"); a slow swell against a hard blink tells the two apart without the colours too. Shared by the Capture screen and the voice recorder.
 *
 * <p>The cut-out is a {@link PorterDuff.Mode#DST_OUT} on a saved layer over a black disc, so he reads black on any
 * ground. The glow is a blurred copy of his mask made once per size; the pulse only changes its alpha, on one
 * cheap beat that stops when the view cannot be seen.
 */
public class RecordButton extends View {

    // Joybot's body box on his 360x564 canvas, as fractions (JoybotSwitchFace's numbers).
    private static final float BODY_TOP = 0.2074f, BODY_BOT = 0.9663f;
    private static final float BODY_L = 0.0417f, BODY_R = 0.9611f;
    /** How much of the disc his body fills (the smile's sparks ride above it, still inside). */
    private static final float FILL = 0.56f;
    private static final long PULSE_MS = 1400L;
    private static final long STEP_MS = 33L, LONGEST_STEP_MS = PULSE_MS / 2, LATE_MS = 30L;
    /** One blink, and how much of it he is lit. */
    private static final long BLINK_MS = 1000L;
    private static final float LIT = 0.6f, DIM = 0.4f;

    private final Paint disc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint face = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint cut = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final int red, yellow, ink, black;

    @Nullable private Bitmap neutral, smile, glow;
    private int glowOffX, glowOffY;
    private float offX, offY;
    private int builtFor = -1;

    private boolean recording, paused;
    private float pulse = 0f;
    /**
     * How long until the glow's next step, and when that is due. Each step makes the phone draw the whole screen anew. One
     * that is too busy to be in time gets fewer of them, and the film gets the time: on a slow machine it has twice the pictures.
     */
    private long step = STEP_MS, due;
    @Nullable private CharSequence idleLabel, recordingLabel;

    public RecordButton(@NonNull Context c) { this(c, null); }

    public RecordButton(@NonNull Context c, @Nullable AttributeSet attrs) {
        super(c, attrs);
        red = ContextCompat.getColor(c, R.color.s_room_capture);
        yellow = ContextCompat.getColor(c, R.color.s_careful);
        ink = ContextCompat.getColor(c, R.color.s_ink);
        black = ContextCompat.getColor(c, R.color.s_ground);
        ring.setStyle(Paint.Style.STROKE);
        cut.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
        setClickable(true);
        setFocusable(true);
        idleLabel = c.getString(R.string.capture_ui_record_start);
        recordingLabel = c.getString(R.string.capture_ui_record_stop);
        applyLabel();
    }

    /** Recording (the inverted, glowing face) or not. */
    public void setRecording(boolean on) {
        if (on == recording) return;
        recording = on;
        if (!on) paused = false;
        stopPulse();
        applyLabel();
        updatePulse();
        invalidate();
    }

    /** Paused while recording: his calm face in yellow, blinking. */
    public void setPaused(boolean p) {
        if (p == paused) return;
        paused = p;
        stopPulse();
        updatePulse();
        invalidate();
    }

    public boolean isRecording() { return recording; }

    /** The words read out and shown on hover, idle and while recording (the voice recorder sets its own). */
    public void setLabels(@Nullable CharSequence idle, @Nullable CharSequence whileRecording) {
        idleLabel = idle;
        recordingLabel = whileRecording;
        applyLabel();
    }

    private void applyLabel() {
        CharSequence w = recording ? recordingLabel : idleLabel;
        setContentDescription(w);
        TooltipCompat.setTooltipText(this, w);
    }

    @Override
    public CharSequence getAccessibilityClassName() {
        return android.widget.Button.class.getName();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updatePulse();
    }

    @Override
    protected void onDetachedFromWindow() {
        stopPulse();
        super.onDetachedFromWindow();
    }

    /** By the clock, not by an animator: it says what mode the person is in, so it also moves on a phone with animations switched off. */
    private final Runnable beat = new Runnable() {
        @Override public void run() {
            long now = android.os.SystemClock.uptimeMillis();
            float was = pulse;
            if (paused) {
                pulse = now % BLINK_MS / (float) BLINK_MS;
                if ((pulse < LIT) != (was < LIT)) invalidate();
            } else {
                if (due > 0) step = now - due > LATE_MS ? Math.min(LONGEST_STEP_MS, step * 3 / 2 + 10) : Math.max(STEP_MS, step - 10);
                due = now + step;
                float up = now % (2 * PULSE_MS) / (float) PULSE_MS;
                pulse = up <= 1f ? up : 2f - up;
                invalidate();
            }
            postDelayed(this, paused ? 50L : step);
        }
    };

    private void updatePulse() {
        stopPulse();
        if (recording && isAttachedToWindow() && getWindowVisibility() == VISIBLE && isShown()) beat.run();
    }

    private void stopPulse() {
        removeCallbacks(beat);
        pulse = 0f;
        due = 0;
    }

    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        updatePulse();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        build(Math.min(w, h));
    }

    private void build(int d) {
        if (d <= 0 || d == builtFor) return;
        builtFor = d;
        Resources r = getResources();
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        o.inScaled = false;
        BitmapFactory.decodeResource(r, R.drawable.joybot_neutral, o);
        if (o.outHeight <= 0) return;
        int bodyPx = Math.max(1, Math.round(d * FILL));
        int canvasH = Math.max(1, Math.round(bodyPx / (BODY_BOT - BODY_TOP)));
        neutral = mask(r, R.drawable.joybot_neutral, canvasH);
        smile = mask(r, R.drawable.joybot_smile, canvasH);
        if (neutral == null) return;
        float s = neutral.getHeight() / (float) o.outHeight;
        float bodyW = o.outWidth * (BODY_R - BODY_L) * s;
        float bodyH = o.outHeight * (BODY_BOT - BODY_TOP) * s;
        float left = (getWidth() - d) / 2f, top = (getHeight() - d) / 2f;
        offX = Math.round(left + (d - bodyW) / 2f - o.outWidth * BODY_L * s);
        offY = Math.round(top + (d - bodyH) / 2f - o.outHeight * BODY_TOP * s);
        glow = null;
        if (smile != null) {
            Paint blur = new Paint();
            blur.setMaskFilter(new BlurMaskFilter(Math.max(2f, d * 0.08f), BlurMaskFilter.Blur.NORMAL));
            int[] at = new int[2];
            try {
                glow = smile.extractAlpha(blur, at);
                glowOffX = at[0];
                glowOffY = at[1];
            } catch (OutOfMemoryError ignored) {
                glow = null;
            }
        }
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        int w = getWidth(), h = getHeight();
        float cx = w / 2f, cy = h / 2f;
        float d = Math.min(w, h);
        float stroke = Math.max(2f, d * 0.045f);
        float outer = d / 2f - stroke / 2f;
        float inner = d / 2f - stroke * 1.6f;

        // The black disc everything sits on: the cut-out shows it, and while recording it is the face's ground.
        disc.setColor(black);
        canvas.drawCircle(cx, cy, d / 2f, disc);

        if (!recording) {
            // Idle: a red disc with Joybot punched out of it (DST_OUT on its own layer, so only the red is cut).
            int save = canvas.saveLayer(0, 0, w, h, null);
            disc.setColor(red);
            canvas.drawCircle(cx, cy, inner, disc);
            if (neutral != null) canvas.drawBitmap(neutral, offX, offY, cut);
            canvas.restoreToCount(save);
            ring.setColor(ink);
            ring.setStrokeWidth(stroke);
            canvas.drawCircle(cx, cy, outer, ring);
            return;
        }

        if (paused) {
            int lit = Math.round(255 * (pulse < LIT ? 1f : DIM));
            face.setColor(yellow);
            face.setAlpha(lit);
            if (neutral != null) canvas.drawBitmap(neutral, offX, offY, face);
            ring.setColor(yellow);                     // it stays lit: resting is not switched off
            ring.setStrokeWidth(stroke);
            canvas.drawCircle(cx, cy, outer, ring);
            return;
        }

        // Recording: colours inverted. A red glow pulsing behind his happy face, in red, on black.
        Bitmap f = smile;
        if (glow != null) {
            face.setColor(red);
            face.setAlpha(Math.round(255 * (0.35f + 0.65f * pulse)));
            canvas.drawBitmap(glow, offX + glowOffX, offY + glowOffY, face);
        }
        if (f != null) {
            face.setColor(red);
            face.setAlpha(255);
            canvas.drawBitmap(f, offX, offY, face);
        }
        ring.setColor(red);
        ring.setAlpha(Math.round(255 * (0.6f + 0.4f * pulse)));
        ring.setStrokeWidth(stroke);
        canvas.drawCircle(cx, cy, outer, ring);
    }

    /** His frame as an ALPHA_8 mask at {@code targetH}, halved step by step so the shrink stays clean. */
    @Nullable
    private static Bitmap mask(Resources r, int res, int targetH) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inScaled = false;
        Bitmap b;
        try {
            b = BitmapFactory.decodeResource(r, res, o);
        } catch (OutOfMemoryError e) {
            return null;
        }
        if (b == null) return null;
        while (b.getHeight() / 2 >= targetH && b.getWidth() / 2 > 0) {
            Bitmap half = Bitmap.createScaledBitmap(b, b.getWidth() / 2, b.getHeight() / 2, true);
            if (half != b) b.recycle();
            b = half;
        }
        int w = Math.max(1, Math.round(b.getWidth() * targetH / (float) b.getHeight()));
        Bitmap exact = Bitmap.createScaledBitmap(b, w, targetH, true);
        if (exact != b) b.recycle();
        Bitmap alpha = exact.extractAlpha();
        if (alpha != exact) exact.recycle();
        return alpha;
    }
}
