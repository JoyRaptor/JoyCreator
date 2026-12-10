package com.fadcam.ui.capture.voice;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;

/**
 * A small zinc reel-to-reel drawn with Canvas. The reels turn slowly only while recording
 * ({@link VoiceReel} decides how fast); tape winds from left to right as the session runs. It
 * redraws only while turning, so standing still costs nothing.
 */
final class VoiceReelView extends View {
    interface Level {
        float now();
    }

    private static final int TAPE = 0xFF2A2A31, SPOKE_HOLE = 0xFF0B0B0D;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF head = new RectF();
    private boolean turning;
    private float angle;
    private long lastFrame;
    private long elapsedMs;
    private Level level = () -> 0f;

    VoiceReelView(Context c) {
        super(c);
        stroke.setStyle(Paint.Style.STROKE);
        setContentDescription(c.getString(R.string.voice_reels));
    }

    void setLevel(Level l) { level = l; }

    void setTurning(boolean on) {
        if (turning == on) return;
        turning = on;
        lastFrame = SystemClock.uptimeMillis();
        invalidate();
    }

    /** The session's recorded time: how much tape has wound across. */
    void setElapsed(long ms) {
        if (!turning && ms != elapsedMs) invalidate();
        elapsedMs = ms;
    }

    @Override
    protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        angle = VoiceReel.advance(angle, now - lastFrame, turning, level.now());
        lastFrame = now;

        float w = getWidth(), h = getHeight();
        float r = Math.min(w * 0.17f, h * 0.30f);
        if (r <= 0) return;
        float cy = h * 0.42f, lx = w * 0.5f - r * 1.35f, rx = w * 0.5f + r * 1.35f;
        float hub = r * 0.28f, share = VoiceReel.tapeShare(elapsedMs);
        float leftPack = hub + (r * 0.92f - hub) * (1f - share);
        float rightPack = hub + (r * 0.92f - hub) * share;

        // the tape path: under both packs, round the head
        float headY = cy + r * 1.25f;
        stroke.setColor(TAPE);
        stroke.setStrokeWidth(Math.max(2f, r * 0.05f));
        c.drawLine(lx, cy + leftPack, w * 0.5f, headY, stroke);
        c.drawLine(w * 0.5f, headY, rx, cy + rightPack, stroke);

        drawReel(c, lx, cy, r, hub, leftPack, angle);
        drawReel(c, rx, cy, r, hub, rightPack, angle);

        // the head, with a magenta lamp while recording
        float hw = r * 0.42f, hh = r * 0.22f;
        head.set(w * 0.5f - hw, headY - hh * 0.2f, w * 0.5f + hw, headY + hh);
        fill.setColor(Studio.RAISED);
        c.drawRoundRect(head, hh * 0.3f, hh * 0.3f, fill);
        fill.setColor(turning ? Studio.LIVE : Studio.OFF);
        c.drawCircle(head.right - hh * 0.5f, head.centerY(), hh * 0.18f, fill);

        if (turning) postInvalidateOnAnimation();
    }

    private void drawReel(Canvas c, float x, float y, float r, float hub, float pack, float deg) {
        fill.setColor(TAPE);
        c.drawCircle(x, y, pack, fill);
        stroke.setColor(Studio.INK_FAINT);
        stroke.setStrokeWidth(Math.max(1.5f, r * 0.035f));
        c.drawCircle(x, y, r, stroke);
        fill.setColor(Studio.LINE);
        c.drawCircle(x, y, hub, fill);
        // three windows in the flange, turning with the reel
        fill.setColor(SPOKE_HOLE);
        double a0 = Math.toRadians(deg);
        float d = (hub + r) * 0.5f;
        for (int i = 0; i < 3; i++) {
            double a = a0 + i * (Math.PI * 2 / 3);
            c.drawCircle(x + (float) Math.cos(a) * d, y + (float) Math.sin(a) * d, r * 0.16f, fill);
        }
        fill.setColor(Studio.INK_DIM);
        c.drawCircle(x, y, hub * 0.35f, fill);
    }
}
