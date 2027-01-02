package com.fadcam.ui.capture.voice;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import com.fadcam.R;

/**
 * The tape recorder, in the glass of Portal's controllers (the owner, 1-2: "semi-translucent with the outline"): a thin
 * lit edge, a see-through body, a fainter line outside it, the wall showing through. Every part says something:
 * the tape winds from the left reel onto the right one as the recording runs, the ring round the left reel is the
 * recording time left (a mark is a minute, a whole ring an hour or more), the ring round the right one is how loud it is,
 * and the head lights red while sound goes onto the tape. The sound itself lies on the tape: {@link VoiceBarsLook}.
 *
 * <p>Standing still it is dim and costs nothing; it redraws only while turning or while its light comes and goes.
 */
final class VoiceReelView extends View {
    interface Level {
        float now();
    }

    static final int PINK = 0xFFFF4F9A, VIOLET = 0xFFB14DFF, CYAN = 0xFF38C8FF;
    private static final int FAINT = 0xFFCFC8FF, RED = 0xFFFF3B5C, RED_EDGE = 0xFFFF6C85;
    private static final int MARKS = 60;
    /** The light comes up and goes down in this time. */
    private static final float LIGHT_MS = 450f;
    private static final float LEAST = 0.40f, MOST = 0.80f;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG),
            flat = new Paint(Paint.ANTI_ALIAS_FLAG), wheelFill = new Paint(Paint.ANTI_ALIAS_FLAG),
            wheelLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wheel = new Path(), tape = new Path();
    private final Matrix back = new Matrix();
    private final float[] lit = new float[MARKS * 4], unlit = new float[MARKS * 4];
    private VoiceDeck deck = VoiceDeck.of(0, 0);
    private Shader wheelShader;
    private boolean turning;
    private float leftAngle = 20f, rightAngle = 63f, light, loud, minutesLeft = MARKS;
    private long lastFrame, elapsedMs;
    private Level level = () -> 0f;

    VoiceReelView(Context c) {
        super(c);
        for (Paint p : new Paint[]{line, wheelLine}) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        }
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

    /** The recording time the phone still has room for; below zero: not known, the ring stays whole. */
    void setSecondsLeft(long s) {
        float m = s < 0 ? MARKS : Math.min(MARKS, s / 60f);
        if (m == minutesLeft) return;
        minutesLeft = m;
        if (!turning) invalidate();
    }

    /** The three colours across a view, as on the drawing: the same on the reels and on the sound. */
    static Shader colours(float w, float h) {
        return new LinearGradient(0, h * 0.25f, w, h * 0.6f, new int[]{PINK, VIOLET, CYAN}, null, Shader.TileMode.CLAMP);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        deck = VoiceDeck.of(w, h);
        Shader s = colours(w, h);
        fill.setShader(s);
        line.setShader(s);
        wheelShader = colours(w, h);
        wheelFill.setShader(wheelShader);
        wheelLine.setShader(wheelShader);
        float r = deck.r;
        wheel.reset();
        wheel.setFillType(Path.FillType.EVEN_ODD);
        if (r <= 0) return;
        wheel.addCircle(0, 0, r, Path.Direction.CW);
        wheel.addCircle(0, 0, r * 0.10f, Path.Direction.CW);
        for (int i = 0; i < 3; i++) window(wheel, r * 0.36f, r * 0.84f, i * Math.PI * 2 / 3, 0.52, 0.80, r * 0.075f);
    }

    /** One of a reel's three windows, its corners rounded. */
    private static void window(Path p, float in, float out, double mid, double atIn, double atOut, float c) {
        float[] a = at(in, mid - atIn), b = at(out, mid - atOut), d = at(out, mid + atOut), e = at(in, mid + atIn);
        float[] q = toward(a, b, c);
        p.moveTo(q[0], q[1]);
        q = toward(b, a, c);
        p.lineTo(q[0], q[1]);
        q = at(out, mid - atOut + c / out);
        p.quadTo(b[0], b[1], q[0], q[1]);
        double from = mid - atOut + c / out, sweep = 2 * (atOut - c / out);
        p.arcTo(-out, -out, out, out, (float) Math.toDegrees(from), (float) Math.toDegrees(sweep), false);
        q = toward(d, e, c);
        p.quadTo(d[0], d[1], q[0], q[1]);
        q = toward(e, d, c);
        p.lineTo(q[0], q[1]);
        double less = c * 0.7 / in;
        q = at(in, mid + atIn - less);
        p.quadTo(e[0], e[1], q[0], q[1]);
        p.arcTo(-in, -in, in, in, (float) Math.toDegrees(mid + atIn - less), (float) Math.toDegrees(-2 * (atIn - less)), false);
        q = toward(a, b, c);
        p.quadTo(a[0], a[1], q[0], q[1]);
        p.close();
    }

    private static float[] at(float r, double a) { return new float[]{(float) (r * Math.cos(a)), (float) (r * Math.sin(a))}; }

    private static float[] toward(float[] from, float[] to, float by) {
        float dx = to[0] - from[0], dy = to[1] - from[1], l = Math.max(1e-3f, (float) Math.hypot(dx, dy));
        return new float[]{from[0] + dx * by / l, from[1] + dy * by / l};
    }

    @Override
    protected void onDraw(Canvas c) {
        VoiceDeck d = deck;
        if (d.u <= 0) return;
        long now = SystemClock.uptimeMillis();
        long dt = Math.min(VoiceReel.MAX_STEP_MS, Math.max(0, now - lastFrame));
        lastFrame = now;
        light = turning ? Math.min(1f, light + dt / LIGHT_MS) : Math.max(0f, light - dt / LIGHT_MS);
        float heard = turning ? Math.max(0f, Math.min(1f, level.now())) : 0f;
        loud += (heard - loud) * Math.min(1f, dt / (heard > loud ? 40f : 220f));

        float u = d.u, share = VoiceReel.tapeShare(elapsedMs);
        float packL = d.r * (MOST - (MOST - LEAST) * share), packR = d.r * (LEAST + (MOST - LEAST) * share);
        float step = VoiceReel.advance(0f, dt, turning, loud);
        leftAngle = (leftAngle + step * 0.6f * d.r / packL) % 360f;      // the fuller reel is the slower one
        rightAngle = (rightAngle + step * 0.6f * d.r / packR) % 360f;

        // the tape: off the left reel's own edge, round the rollers, onto the right one
        float roll = 10f * u, ry = d.tapeY - roll;
        float[] a = VoiceDeck.along(d.lx, d.cy, packL, d.rollL, ry, roll, 1), b = VoiceDeck.along(d.rx, d.cy, packR, d.rollR, ry, roll, -1);
        tape.rewind();
        tape.moveTo(a[0], a[1]);
        tape.lineTo(a[2], a[3]);
        tape.quadTo(d.rollL - roll, d.tapeY, d.rollL, d.tapeY);
        tape.lineTo(d.rollR, d.tapeY);
        tape.quadTo(d.rollR + roll, d.tapeY, b[2], b[3]);
        tape.lineTo(b[0], b[1]);
        stroke(line, 5f * u, 0.16f, 0.24f);
        c.drawPath(tape, line);
        stroke(line, 1.2f * u, 0.55f, 0.9f);
        c.drawPath(tape, line);

        reel(c, d.lx, packL, leftAngle);
        reel(c, d.rx, packR, rightAngle);
        ring(c, d.lx, true);
        ring(c, d.rx, false);

        for (float x : new float[]{d.rollL, d.rollR}) {
            flat.setStyle(Paint.Style.FILL);
            flat.setColor(0xFF0A0714);
            c.drawCircle(x, ry, 8f * u, flat);
            stroke(line, 1.3f * u, 0.6f, 1f);
            c.drawCircle(x, ry, 8f * u, line);
            fill.setAlpha(alpha(0.6f, 1f));
            c.drawCircle(x, ry, 2.2f * u, fill);
        }

        // the head: clear glass, red while sound goes onto the tape
        float hw = 6f * u, hh = Math.min(34f * u, d.bar);
        flat.setStyle(Paint.Style.FILL);
        for (int i = 3; i > 0 && light > 0; i--) {
            flat.setColor(tone(RED, 0.10f * light));
            c.drawRoundRect(d.headX - hw - i * 3f * u, d.tapeY - hh - i * 3f * u, d.headX + hw + i * 3f * u, d.tapeY + hh + i * 3f * u, 20f * u, 20f * u, flat);
        }
        flat.setColor(tone(FAINT, 0.12f * (1 - light)));
        c.drawRoundRect(d.headX - hw, d.tapeY - hh, d.headX + hw, d.tapeY + hh, hw, hw, flat);
        flat.setColor(tone(RED, 0.5f * light));
        c.drawRoundRect(d.headX - hw, d.tapeY - hh, d.headX + hw, d.tapeY + hh, hw, hw, flat);
        flat.setStyle(Paint.Style.STROKE);
        flat.setStrokeWidth(1.4f * u);
        flat.setColor(light > 0.5f ? tone(RED_EDGE, light) : tone(FAINT, 1f - light));
        c.drawRoundRect(d.headX - hw, d.tapeY - hh, d.headX + hw, d.tapeY + hh, hw, hw, flat);

        if (turning || light > 0f || loud > 0.01f) postInvalidateOnAnimation();
    }

    /** A wheel with its tape, turned by {@code deg}. The colours stay where they are on the screen while it turns. */
    private void reel(Canvas c, float x, float pack, float deg) {
        float u = deck.u, r = deck.r, y = deck.cy, hub = r * 0.27f;
        stroke(line, pack - hub, 0.18f, 0.30f);
        c.drawCircle(x, y, (pack + hub) / 2f, line);
        stroke(line, Math.max(1f, 0.8f * u), 0.22f, 0.34f);
        for (float g = r * 0.33f; g < pack - 3f * u; g += r * 0.052f) c.drawCircle(x, y, g, line);
        stroke(line, 1.5f * u, 0.65f, 0.95f);
        c.drawCircle(x, y, pack, line);

        c.save();
        c.translate(x, y);
        c.rotate(deg);
        back.setRotate(-deg);
        back.preTranslate(-x, -y);
        wheelShader.setLocalMatrix(back);
        wheelFill.setShader(wheelShader);
        wheelLine.setShader(wheelShader);
        wheelFill.setAlpha(alpha(0.17f, 0.30f));
        c.drawPath(wheel, wheelFill);
        if (light > 0f) {
            wheelLine.setStrokeWidth(6f * u);
            wheelLine.setAlpha(Math.round(255 * 0.16f * light));
            c.drawPath(wheel, wheelLine);
        }
        wheelLine.setStrokeWidth(1.5f * u);
        wheelLine.setAlpha(alpha(0.75f, 1f));
        c.drawPath(wheel, wheelLine);
        flat.setStyle(Paint.Style.FILL);
        flat.setColor(0x5906040C);
        c.drawCircle(0, 0, r * 0.215f, flat);
        wheelLine.setStrokeWidth(1.1f * u);
        c.drawCircle(0, 0, r * 0.215f, wheelLine);
        wheelFill.setAlpha(alpha(0.75f, 1f));
        for (int i = 0; i < 3; i++) {
            double a = Math.PI / 3 + i * Math.PI * 2 / 3;
            c.drawCircle((float) Math.cos(a) * r * 0.155f, (float) Math.sin(a) * r * 0.155f, r * 0.022f, wheelFill);
        }
        c.restore();

        // the light on the glass stays where the light is
        flat.setStyle(Paint.Style.STROKE);
        flat.setStrokeCap(Paint.Cap.ROUND);
        flat.setStrokeWidth(2f * u);
        flat.setColor(tone(0xFFFFFFFF, 0.28f + 0.28f * light));
        float s = r * 0.92f;
        c.drawArc(x - s, y - s, x + s, y + s, -157f, 45f, false, flat);
        flat.setStrokeWidth(0.9f * u);
        flat.setColor(tone(FAINT, 0.28f));
        c.drawCircle(x, y, r + 4.5f * u, flat);
    }

    /** The marks round a reel: on the left the minutes left, on the right how loud it is, tallest at the top. */
    private void ring(Canvas c, float x, boolean time) {
        float u = deck.u, from = deck.r + 9f * u;
        int n = 0, m = 0;
        float reach = 0.10f + 0.34f * loud;
        for (int i = 0; i < MARKS; i++) {
            float q = i / (float) MARKS, k;
            if (time) {
                k = i < minutesLeft ? 0.25f + 0.75f * (float) Math.sin(q * Math.PI * 0.5) : 0f;
            } else {
                float off = Math.min(q, 1f - q);
                k = loud > 0.02f && off < reach ? (float) Math.pow(1f - off / reach, 0.8) * (0.35f + 0.65f * loud) : 0f;
            }
            double a = -Math.PI / 2 + q * Math.PI * 2;
            float cos = (float) Math.cos(a), sin = (float) Math.sin(a), to = from + (2.5f + 7f * k) * u;
            float[] into = k > 0f ? lit : unlit;
            int at = k > 0f ? n : m;
            into[at] = x + from * cos;
            into[at + 1] = deck.cy + from * sin;
            into[at + 2] = x + to * cos;
            into[at + 3] = deck.cy + to * sin;
            if (k > 0f) n += 4; else m += 4;
        }
        flat.setStyle(Paint.Style.STROKE);
        flat.setStrokeWidth(u);
        flat.setColor(tone(FAINT, 0.22f));
        c.drawLines(unlit, 0, m, flat);
        stroke(line, 1.7f * u, 0.5f, 0.95f);
        c.drawLines(lit, 0, n, line);
    }

    private void stroke(Paint p, float width, float dim, float bright) {
        p.setStrokeWidth(width);
        p.setAlpha(alpha(dim, bright));
    }

    private int alpha(float dim, float bright) { return Math.round(255 * (dim + (bright - dim) * light)); }

    private static int tone(int colour, float a) { return colour & 0xFFFFFF | Math.round(255 * Math.max(0f, Math.min(1f, a))) << 24; }
}
