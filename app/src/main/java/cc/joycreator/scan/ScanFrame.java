package cc.joycreator.scan;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;

/** Where to hold the code: clear in the middle, dim about it, a light going up and down while it looks. */
public final class ScanFrame extends View {

    private static final long ROUND_MS = 2600;

    private final Paint dim = new Paint(), edge = new Paint(Paint.ANTI_ALIAS_FLAG), beam = new Paint();
    private final Path around = new Path(), corners = new Path();
    private final RectF box = new RectF();
    private boolean looking;

    public ScanFrame(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        dim.setColor(0x8C000000);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(dp(4));
        edge.setStrokeCap(Paint.Cap.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    private float dp(float v) { return SheetKit.dp(getContext(), v); }

    public void look(boolean on) {
        looking = on;
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        float side = Math.min(w * 0.72f, h * 0.5f), x = (w - side) / 2f, y = h * 0.42f - side / 2f, r = dp(22), arm = dp(30);
        box.set(x, y, x + side, y + side);
        around.reset();
        around.setFillType(Path.FillType.EVEN_ODD);
        around.addRect(0, 0, w, h, Path.Direction.CW);
        around.addRoundRect(box, r, r, Path.Direction.CW);
        corners.reset();
        for (int i = 0; i < 4; i++) {
            boolean right = i % 2 == 1, low = i > 1;
            float cx = right ? box.right : box.left, cy = low ? box.bottom : box.top, sx = right ? -1 : 1, sy = low ? -1 : 1;
            corners.moveTo(cx, cy + sy * (r + arm));
            corners.lineTo(cx, cy + sy * r);
            corners.quadTo(cx, cy, cx + sx * r, cy);
            corners.lineTo(cx + sx * (r + arm), cy);
        }
        beam.setShader(new LinearGradient(box.left, 0, box.right, 0, new int[]{Studio.ARMED & 0x00FFFFFF, Studio.ARMED, Studio.ARMED & 0x00FFFFFF},
                null, Shader.TileMode.CLAMP));
    }

    @Override protected void onDraw(@NonNull Canvas c) {
        c.drawPath(around, dim);
        edge.setColor(looking ? Studio.INK : Studio.ARMED);         // found: the frame says so too
        c.drawPath(corners, edge);
        if (!looking) return;
        double turn = SystemClock.uptimeMillis() % ROUND_MS / (double) ROUND_MS * 2 * Math.PI;
        float y = box.centerY() - (float) Math.cos(turn) * (box.height() / 2f - dp(18));
        c.drawRect(box.left + dp(8), y - dp(1), box.right - dp(8), y + dp(1), beam);
        postInvalidateOnAnimation();
    }
}
