package com.fadcam.ui.faditor.player;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.Transition;

/**
 * The incoming clip of a plain dissolve, laid over the outgoing one at the blend's strength. Every other transition is
 * drawn by the film's own shader (Transition.drawsWithShader), so its painters here went (12-25).
 */
public class TransitionPreviewOverlayView extends View {

    private static final int DEFAULT_W = 1080;
    private static final int DEFAULT_H = 1920;

    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint colorPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private Bitmap bitmap;
    private Transition transition;
    private float progress;
    private boolean useColor;
    private int color = Color.BLACK;

    public TransitionPreviewOverlayView(Context context) {
        super(context);
        init();
    }

    public TransitionPreviewOverlayView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public TransitionPreviewOverlayView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        setVisibility(View.GONE);
        setLayerType(View.LAYER_TYPE_HARDWARE, null);
    }

    public void renderColor(int color, float progress) {
        this.useColor = true;
        this.bitmap = null;
        this.transition = null;
        this.color = color;
        this.progress = clamp(progress);
        colorPaint.setAlpha((int) (255f * this.progress));
        // The view defaults to GONE; without flipping it VISIBLE here, onDraw()
        // early-returns and the veil never paints. Hide again at ~0 alpha so a
        // transparent reset doesn't leave an invisible-but-VISIBLE layer around.
        setVisibility(this.progress > 0.001f ? View.VISIBLE : View.GONE);
        invalidate();
    }

    public void renderBitmap(@NonNull Bitmap source, @NonNull Transition transition, float progress) {
        this.useColor = false;
        this.bitmap = source;
        this.transition = transition;
        this.progress = clamp(progress);
        setVisibility(View.VISIBLE);
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        recycleBitmap();
    }

    private void recycleBitmap() {
        if (bitmap != null) {
            bitmap.recycle();
            bitmap = null;
        }
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        if (getVisibility() != View.VISIBLE) return;
        if (useColor) {
            canvas.drawColor(withAlpha(color, progress));
            return;
        }
        Bitmap source = bitmap;
        if (source == null || source.isRecycled() || transition == null) return;
        bitmapPaint.setAlpha((int) (255f * progress));
        canvas.drawBitmap(source, null, fitRect(source.getWidth(), source.getHeight(), getWidth(), getHeight()), bitmapPaint);
    }

    private static RectF fitRect(int srcW, int srcH, int viewW, int viewH) {
        float w = Math.max(1, viewW);
        float h = Math.max(1, viewH);
        float scale = Math.min(w / Math.max(1, srcW), h / Math.max(1, srcH));
        float drawnW = srcW * scale;
        float drawnH = srcH * scale;
        return new RectF((w - drawnW) / 2f, (h - drawnH) / 2f,
                (w - drawnW) / 2f + drawnW, (h - drawnH) / 2f + drawnH);
    }

    private static int withAlpha(int color, float alpha) {
        return Color.argb((int) (255f * clamp(alpha)), Color.red(color), Color.green(color), Color.blue(color));
    }

    private static float clamp(float value) {
        return Math.max(0f, Math.min(1f, value));
    }
}
