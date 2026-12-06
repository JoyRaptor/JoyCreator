package cc.joycreator.avatar.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;

import com.fadcam.ui.faditor.Studio;

/**
 * The take bar's record button, as the pilot's {@code .recb} (al-perform.js, index.html): a 44 px ring in the raised grey with
 * an 18 px pink dot in it. Recording, the ring fills pink and the dot becomes a 14 px white square with 4 px corners, easing
 * over .15 s as the pilot's {@code transition: all .15s}.
 */
public final class RecordRing extends View {
    public static final int SIZE_DP = RoomLook.RECORD_DP;
    static final float DOT_DP = 18, SQUARE_DP = 14, SQUARE_CORNER_DP = 4;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    private boolean recording;
    private float t;                                                     // 0 = the dot, 1 = the square (eased between)
    private ValueAnimator anim;

    public RecordRing(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        setClickable(true);
        setFocusable(true);
        com.fadcam.ui.faditor.SheetKit.press(this);
    }

    public boolean recording() {
        return recording;
    }

    /** Called every frame by the panel: only a change moves anything. */
    public void setRecording(boolean on) {
        if (on == recording) return;
        recording = on;
        setSelected(on);
        if (anim != null) anim.cancel();
        if (!isAttachedToWindow()) {
            t = on ? 1 : 0;
            invalidate();
            return;
        }
        anim = ValueAnimator.ofFloat(t, on ? 1 : 0);
        anim.setDuration(RoomMotion.STATE_MS);
        anim.addUpdateListener(a -> {
            t = (float) a.getAnimatedValue();
            invalidate();
        });
        anim.start();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), cx = w / 2f, cy = h / 2f, r = Math.min(w, h) / 2f;
        p.setColor(blend(Studio.RAISED, Studio.LIVE, t));
        c.drawCircle(cx, cy, r, p);
        float half = (DOT_DP + (SQUARE_DP - DOT_DP) * t) * dp / 2f;
        float corner = (DOT_DP / 2f + (SQUARE_CORNER_DP - DOT_DP / 2f) * t) * dp;
        p.setColor(blend(Studio.LIVE, Color.WHITE, t));
        c.drawRoundRect(cx - half, cy - half, cx + half, cy + half, corner, corner, p);
    }

    private static int blend(int a, int b, float f) {
        return Color.argb(Math.round(Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * f),
                Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * f),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * f),
                Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f));
    }
}
