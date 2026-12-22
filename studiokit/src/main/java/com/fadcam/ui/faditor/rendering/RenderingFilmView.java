package com.fadcam.ui.faditor.rendering;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.PathParser;

import com.fadcam.ui.faditor.Studio;

/**
 * The picture people watch while a film is being made (VOX-3f, the owner's sketch of 12-22): loose pieces fly into
 * the curling mouth of a film strip, and each turns up in the next frame as the strip runs right.
 * One view for every place that renders a video, so it is the same everywhere.
 *
 * <p>It costs little on purpose, because the phone is encoding while it plays: every part is a ready path that only
 * slides, turns or scales, and it redraws {@link #setFramesPerSecond a few times a second} (film-like), not at the
 * screen's rate. It moves only while {@link #setPlaying playing}, on screen, and while the phone's animations are
 * switched on; otherwise it shows the still picture and schedules nothing.</p>
 *
 * <p>Width decides the size; height follows the picture's shape (padding is kept clear, for a backing).
 * One colour, {@link #setInk}.</p>
 */
public final class RenderingFilmView extends View {

    private static final int DEFAULT_FPS = 20;

    /** The parsed shapes, shared by every instance (they never change). */
    private static final class Art {
        final Path strip = parse(RenderingFilmArt.STRIP);
        final Path lane = evenOdd(RenderingFilmArt.LANE);
        final Path inFrames = parse(RenderingFilmArt.IN_FRAMES);
        final Path laneWindow = parse(RenderingFilmArt.LANE_WINDOW);
        final Path bands = parse(RenderingFilmArt.BANDS);
        final Path[] holes = new Path[RenderingFilmArt.HOLES.length];
        final Path still = parse(RenderingFilmArt.STILL);
        final Path[] pieces = new Path[RenderingFilmArt.PIECES.length];

        Art() {
            for (int i = 0; i < pieces.length; i++) pieces[i] = parse(RenderingFilmArt.PIECES[i]);
            for (int i = 0; i < holes.length; i++) holes[i] = parse(RenderingFilmArt.HOLES[i]);
        }

        private static Path parse(String data) {
            return PathParser.createPathFromPathData(data);
        }

        private static Path evenOdd(String data) {
            Path p = parse(data);
            p.setFillType(Path.FillType.EVEN_ODD);
            return p;
        }
    }

    @Nullable private static Art shared;

    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix place = new Matrix();
    private final Path placed = new Path();
    private final Path rows = new Path();
    private final float[] now = new float[5];
    private final Runnable tick = this::invalidate;

    private boolean playing = true;
    private boolean moving;
    private boolean evenWhenOff;
    private int frameMs = 1000 / DEFAULT_FPS;
    private long startedAt;
    /** Debug look screen only: frames drawn and the time spent recording them. */
    private long drawnFrames;
    private long drawnNanos;

    public RenderingFilmView(@NonNull Context context) {
        this(context, null);
    }

    public RenderingFilmView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        ink.setColor(Studio.INK);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);   // decoration: the percentage beside it speaks
    }

    /** The one colour it is drawn in. */
    public void setInk(@ColorInt int argb) {
        ink.setColor(argb);
        invalidate();
    }

    /** False holds the still picture (the export ended, or was never started). True moves it when it can. */
    public void setPlaying(boolean play) {
        if (playing == play) return;
        playing = play;
        sync();
    }

    /** How often it redraws while moving, 5 to 60. Fewer is cheaper; 20 reads as hand-made film. */
    public void setFramesPerSecond(int fps) {
        frameMs = 1000 / Math.max(5, Math.min(60, fps));
    }

    /** Measuring only (debug screens): move even though the phone's animations are switched off, as the test
     *  phone's are, so its cost can be read there. Never set this on a screen people use. */
    public void setMoveEvenWhenAnimationsOff(boolean on) {
        evenWhenOff = on;
        sync();
    }

    /** Whether it is moving right now (playing, on screen, and the phone's animations are on). */
    public boolean isMoving() {
        return moving;
    }

    /** Debug look screen: {frames drawn, nanoseconds spent in onDraw} since the view was made. */
    public long[] drawStats() {
        return new long[] {drawnFrames, drawnNanos};
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int padW = getPaddingLeft() + getPaddingRight(), padH = getPaddingTop() + getPaddingBottom();
        int w = MeasureSpec.getSize(widthSpec) - padW;
        if (MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED) {
            w = Math.round(200 * getResources().getDisplayMetrics().density);
        }
        int h = Math.round(w * RenderingFilmArt.HEIGHT / RenderingFilmArt.WIDTH);
        if (MeasureSpec.getMode(heightSpec) != MeasureSpec.UNSPECIFIED && h > MeasureSpec.getSize(heightSpec) - padH) {
            h = Math.max(0, MeasureSpec.getSize(heightSpec) - padH);     // short of room: keep the shape, get narrower
            w = Math.round(h * RenderingFilmArt.WIDTH / RenderingFilmArt.HEIGHT);
        }
        setMeasuredDimension(w + padW, h + padH);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        sync();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        sync();
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changed, int visibility) {
        super.onVisibilityChanged(changed, visibility);
        sync();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        sync();
    }

    /** Starts or stops the motion to match what is true now. Stopping drops the pending frame at once. */
    private void sync() {
        boolean should = playing && isAttachedToWindow() && getWindowVisibility() == VISIBLE && isShown()
                && (evenWhenOff || animationsOn());
        if (should == moving) return;
        moving = should;
        removeCallbacks(tick);
        if (moving) startedAt = SystemClock.uptimeMillis();
        invalidate();
    }

    private boolean animationsOn() {
        if (Build.VERSION.SDK_INT >= 26) return ValueAnimator.areAnimatorsEnabled();
        return Settings.Global.getFloat(getContext().getContentResolver(),
                Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f;
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        long t0 = System.nanoTime();
        Art art = shared;
        if (art == null) shared = art = new Art();
        float scale = (getWidth() - getPaddingLeft() - getPaddingRight()) / RenderingFilmArt.WIDTH;
        canvas.save();
        canvas.translate(getPaddingLeft(), getPaddingTop());
        canvas.scale(scale, scale);
        if (!moving) {
            canvas.drawPath(art.still, ink);
            canvas.restore();
            return;
        }
        long elapsed = SystemClock.uptimeMillis() - startedAt;
        float t = (elapsed % RenderingFilmArt.LOOP_MS) / (float) RenderingFilmArt.LOOP_MS;

        for (int i = 0; i < art.pieces.length; i++) {
            at(RenderingFilmArt.KEYS[i], t);
            if (now[2] <= 0.002f || now[3] <= 0.002f) continue;
            place.reset();
            place.postRotate(now[4]);
            place.postScale(now[2], now[3]);
            place.postTranslate(now[0], now[1]);
            art.pieces[i].transform(place, placed);
            canvas.drawPath(placed, ink);
        }

        float slide = RenderingFilmArt.TRAVEL * t;
        canvas.save();
        canvas.clipPath(art.laneWindow);
        canvas.translate(slide, 0f);
        canvas.drawPath(art.lane, ink);
        canvas.drawPath(art.inFrames, ink);
        canvas.restore();

        // The sprocket holes, each whole: the rows' ink with the holes cut in it (even-odd), never a clipped hole.
        rows.rewind();
        rows.setFillType(Path.FillType.EVEN_ODD);
        rows.addPath(art.bands);
        for (int i = 0; i < art.holes.length; i++) {
            at(RenderingFilmArt.HOLE_KEYS[i], t);
            if (now[2] <= 0.02f) continue;
            place.reset();
            place.postRotate(now[4]);
            place.postScale(now[2], now[3]);
            place.postTranslate(now[0], now[1]);
            rows.addPath(art.holes[i], place);
        }
        canvas.drawPath(rows, ink);

        canvas.drawPath(art.strip, ink);
        canvas.restore();

        drawnFrames++;
        drawnNanos += System.nanoTime() - t0;
        postOnAnimationDelayed(tick, frameMs);
    }

    /** Fills {@link #now} with x, y, scale x, scale y, degrees at time t: straight lines between the rows. */
    private void at(float[] keys, float t) {
        int rows = keys.length / 6;
        int hi = 1;
        while (hi < rows - 1 && keys[hi * 6] < t) hi++;
        int a = (hi - 1) * 6, b = hi * 6;
        float span = keys[b] - keys[a];
        float k = span <= 0f ? 1f : Math.max(0f, Math.min(1f, (t - keys[a]) / span));
        for (int i = 0; i < 5; i++) now[i] = keys[a + 1 + i] + (keys[b + 1 + i] - keys[a + 1 + i]) * k;
    }
}
