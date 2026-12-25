package cc.joycreator.scan;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.OvershootInterpolator;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;

/** Four corners that show where to look, a slow light passing between them; found, they close in and turn green. */
final class ScanFrame extends View {

    private static final int GREEN = 0xFF4ADE80;
    private static final long PASS_MS = 2600;

    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), sweep = new Paint();
    private final Path corner = new Path();
    private final float len, r;
    private float snap;
    private boolean looking;
    private ValueAnimator closing;

    ScanFrame(@NonNull Context c) {
        super(c);
        len = SheetKit.dp(c, 34);
        r = SheetKit.dp(c, 18);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeWidth(SheetKit.dp(c, 4));
        corner.moveTo(0, len);
        corner.lineTo(0, r);
        corner.quadTo(0, 0, r, 0);
        corner.lineTo(len, 0);
        int glow = Studio.ARMED & 0xFFFFFF;
        sweep.setShader(new LinearGradient(0, 0, 0, SheetKit.dp(c, 70), glow, glow | 0x38000000, Shader.TileMode.CLAMP));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void looking(boolean now) {
        looking = now;
        if (closing != null) closing.cancel();
        if (now) snap = 0;
        invalidate();
    }

    void found() {
        looking = false;
        closing = ValueAnimator.ofFloat(0, 1);
        closing.setDuration(280);
        closing.setInterpolator(new OvershootInterpolator(2.2f));
        closing.addUpdateListener(a -> {
            snap = (float) a.getAnimatedValue();
            invalidate();
        });
        closing.start();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        float side = Math.min(Math.min(getWidth(), getHeight()) * 0.72f, SheetKit.dp(getContext(), 340)) * (1 - 0.1f * snap);
        float x = (getWidth() - side) / 2, y = (getHeight() - side) * 0.45f;
        line.setColor(snap > 0 ? GREEN : Studio.ARMED);
        canvas.save();
        canvas.translate(x, y);
        if (looking) {
            float h = SheetKit.dp(getContext(), 70), at = (getDrawingTime() % PASS_MS) / (float) PASS_MS;
            canvas.save();
            canvas.clipRect(r / 2, r / 2, side - r / 2, side - r / 2);
            canvas.translate(0, at * (side + h) - h);
            canvas.drawRect(0, 0, side, h, sweep);
            canvas.restore();
            postInvalidateDelayed(33);
        }
        for (int i = 0; i < 4; i++) {
            canvas.drawPath(corner, line);
            canvas.rotate(90, side / 2, side / 2);
        }
        canvas.restore();
    }
}
