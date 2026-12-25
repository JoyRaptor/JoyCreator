package cc.joycreator.torch;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.type.Type;
import com.fadcam.ui.livepage.LivePage;

/** The torch on its page: one big button, easy to hit in the dark, that shines and blinks as the lamp does. */
@SuppressLint("ViewConstructor")
public final class TorchLook extends View {

    private final Lamp lamp;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), icon = new Paint(Paint.ANTI_ALIAS_FLAG),
            words = new Paint(Paint.ANTI_ALIAS_FLAG), time = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface plain, strong;
    private boolean on;
    private Shader glow;
    private float glowFor;

    public TorchLook(@NonNull Context c) {
        super(c);
        lamp = Lamp.of(c);
        icon.setTypeface(SheetKit.icons(c));
        for (Paint p : new Paint[]{icon, words, time}) p.setTextAlign(Paint.Align.CENTER);
        TextView t = new TextView(c);                                       // the app's own letters
        Type.body(t, Type.MEDIUM);
        plain = t.getTypeface();
        Type.body(t, Type.BOLD);
        strong = t.getTypeface();
        Type.mono(t, Type.SEMIBOLD);
        time.setTypeface(t.getTypeface());
        time.setColor(Studio.INK);
        setClickable(true);
        setFocusable(true);
        SheetKit.press(this);
        setOnClickListener(v -> lamp.toggle());
        changed();
    }

    /** Look at the lamp again. */
    public void changed() {
        on = lamp.on();
        SheetKit.label(this, getContext().getString(on ? R.string.torch_press_off : R.string.torch_press_on));
        setSelected(on);
        invalidate();
    }

    private float dp(float v) { return SheetKit.dp(getContext(), v); }

    @Override protected void onDraw(@NonNull Canvas c) {
        LivePage.print(this, c);
        float x = getWidth() / 2f, y = getHeight() * 0.42f, r = Math.min(dp(56), getHeight() * 0.24f);
        boolean shines = on && (lamp.lit() || !lamp.burning());
        if (shines) {
            float far = Math.min(getHeight() * 0.62f, getWidth() * 0.5f);
            if (glow == null || glowFor != far) {
                glow = new RadialGradient(0, 0, far, new int[]{0xB3FFFFFF, 0x40FFFFFF, 0x00FFFFFF}, new float[]{0.2f, 0.5f, 1f}, Shader.TileMode.CLAMP);
                glowFor = far;
            }
            c.save();
            c.translate(x, y);
            paint.setShader(glow);
            c.drawCircle(0, 0, far, paint);
            paint.setShader(null);
            c.restore();
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(on ? Studio.ARMED : Studio.RAISED);
        c.drawCircle(x, y, r, paint);
        icon.setTextSize(r);
        icon.setColor(on ? Studio.ON_GO : Studio.INK_DIM);
        c.drawText(on ? "flashlight_on" : "flashlight_off", x, y + r / 2f, icon);

        long left = on ? lamp.left() : 0;
        words.setTypeface(on ? strong : plain);
        words.setTextSize(dp(14));
        words.setColor(on ? Studio.INK : Studio.INK_DIM);
        String said = getContext().getString(on ? R.string.torch_status_on : R.string.torch_tap_to_enable);
        c.drawText(said, x, y + r + dp(28), words);
        if (left > 0) {
            time.setTextSize(dp(15));
            c.drawText(TorchRun.clock(left), x, y + r + dp(50), time);
        }
        if (!on || !lamp.burning()) return;
        if (lamp.beat() != TorchBeat.STEADY) postInvalidateOnAnimation();
        else if (left > 0) postInvalidateDelayed(200);
    }
}
