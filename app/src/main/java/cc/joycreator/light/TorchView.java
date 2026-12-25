package cc.joycreator.light;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.appcompat.content.res.AppCompatResources;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;

/** The torch as a thing to press: dark and grey while it is off; lit, its beam fills the picture above it. */
@SuppressLint("ViewConstructor")
public final class TorchView extends View {

    /** The home-screen button's own yellow, and the light it gives. */
    private static final int YELLOW = 0xFFFFD93D, ORANGE = 0xFFFAA03D, WARM = 0xFFFFF1C2;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path beam = new Path();
    private final Drawable mark;
    private Shader button, rays, glow;
    private float cx, cy, r, light;
    private boolean lit;
    private ValueAnimator fade;

    public TorchView(@NonNull Context c) {
        super(c);
        mark = AppCompatResources.getDrawable(c, R.drawable.flashlight_shortcut_mark);
        if (mark != null) mark.mutate();
    }

    /** @param quick follow a blinking light at once instead of gliding */
    public void lit(boolean now, boolean quick) {
        if (now == lit) return;
        lit = now;
        if (fade != null) fade.cancel();
        fade = ValueAnimator.ofFloat(light, now ? 1f : 0f);
        fade.setDuration(quick ? 60 : 260);
        fade.addUpdateListener(a -> {
            light = (float) a.getAnimatedValue();
            invalidate();
        });
        fade.start();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        r = Math.min(w, h) * 0.2f;
        cx = w / 2f;
        cy = h * 0.6f;
        button = new LinearGradient(cx - r, cy - r, cx + r, cy + r, YELLOW, ORANGE, Shader.TileMode.CLAMP);
        rays = new LinearGradient(0, cy, 0, 0, WARM & 0xFFFFFF | 0xB0000000, WARM & 0xFFFFFF | 0x18000000, Shader.TileMode.CLAMP);
        glow = new RadialGradient(cx, cy, Math.max(1f, r * 2.6f), new int[]{0x99FFD93D, 0x33FAA03D, 0x00FAA03D},
                new float[]{0.3f, 0.6f, 1f}, Shader.TileMode.CLAMP);
        beam.reset();
        beam.moveTo(cx - r * 0.7f, cy);
        beam.lineTo(cx - r * 2.6f, 0);
        beam.lineTo(cx + r * 2.6f, 0);
        beam.lineTo(cx + r * 0.7f, cy);
        beam.close();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (light > 0f) {
            shade(canvas, rays);
            canvas.drawPath(beam, paint);
            shade(canvas, glow);
            canvas.drawCircle(cx, cy, r * 2.6f, paint);
        }
        paint.setShader(null);
        paint.setAlpha(255);
        paint.setColor(isPressed() ? Studio.PRESSED : Studio.RAISED);
        canvas.drawCircle(cx, cy, r, paint);
        shade(canvas, button);
        canvas.drawCircle(cx, cy, r, paint);
        paint.setShader(null);
        if (mark == null) return;
        int half = Math.round(r * 1.5f);         // the mark keeps an app icon's empty border
        mark.setBounds(Math.round(cx) - half, Math.round(cy) - half, Math.round(cx) + half, Math.round(cy) + half);
        mark.setTint(light > 0.5f ? Studio.ON_GO : Studio.INK_DIM);
        mark.draw(canvas);
    }

    private void shade(Canvas canvas, Shader with) {
        paint.setColor(0xFFFFFFFF);
        paint.setShader(with);
        paint.setAlpha(Math.round(255 * light));
    }

    @Override
    protected void drawableStateChanged() {
        super.drawableStateChanged();
        invalidate();
    }
}
