package cc.joycreator.avatar.ui;

import android.animation.ValueAnimator;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.animation.PathInterpolator;
import android.widget.TextView;
import com.fadcam.R;

/**
 * Plays {@link RoomMotion}'s numbers on views (audit item 3: the room never moved). View properties only, so it costs no frame
 * time; with the system's animations off (Developer options or Remove animations) every change lands at once.
 */
public final class RoomAnim {
    private RoomAnim() {}

    private static PathInterpolator ease(float[] cb) {
        return new PathInterpolator(cb[0], cb[1], cb[2], cb[3]);
    }

    private static boolean on() {
        return ValueAnimator.areAnimatorsEnabled();
    }

    private static float dp(View v, float d) {
        return d * v.getResources().getDisplayMetrics().density;
    }

    /** A path tab arriving: from 26 dp to the left at 30% width, faded, to its place ({@code crumbIn}). */
    public static void crumbIn(View v) {
        if (!on()) return;
        boolean rtl = v.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        v.setPivotX(0f);
        if (rtl) v.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View w, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                w.removeOnLayoutChangeListener(this);
                w.setPivotX(w.getWidth());
            }
        });
        v.setTranslationX((rtl ? 1 : -1) * dp(v, RoomMotion.CRUMB_DX_DP));
        v.setScaleX(RoomMotion.CRUMB_IN_SCALE);
        v.setAlpha(0f);
        v.animate().translationX(0f).scaleX(1f).alpha(1f).setDuration(RoomMotion.CRUMB_IN_MS)
                .setInterpolator(ease(RoomMotion.EASE_OUT)).start();
    }

    /** A path tab folding away into the one tapped ({@code crumbOut}); {@code then} runs when it has gone (the pilot's 150 ms). */
    public static void crumbOut(View v, Runnable then) {
        if (!on()) {
            if (then != null) then.run();
            return;
        }
        boolean rtl = v.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        v.setPivotX(rtl ? v.getWidth() : 0f);
        v.animate().translationX((rtl ? 1 : -1) * dp(v, RoomMotion.CRUMB_DX_DP)).scaleX(RoomMotion.CRUMB_OUT_SCALE).alpha(0f)
                .setDuration(RoomMotion.CRUMB_OUT_MS).setInterpolator(ease(RoomMotion.EASE_IN)).start();
        if (then != null) v.postDelayed(then, RoomMotion.CRUMB_OUT_MS);
    }

    /** A panel or line coming in: it fades up over {@code ms} rather than jump-cutting. */
    public static void fadeIn(View v, int ms) {
        if (!on()) {
            v.setAlpha(1f);
            return;
        }
        v.animate().cancel();
        v.setAlpha(0f);
        v.animate().alpha(1f).setDuration(ms).setInterpolator(ease(RoomMotion.EASE_OUT)).start();
    }

    /** A bottom sheet's content rising from below the screen's edge (ease-out). */
    public static void sheetUp(View content) {
        if (!on()) return;
        content.setAlpha(0f);
        content.post(() -> {
            content.setTranslationY(Math.max(content.getHeight(), dp(content, 120)));
            content.setAlpha(1f);
            content.animate().translationY(0f).setDuration(RoomMotion.SHEET_UP_MS).setInterpolator(ease(RoomMotion.EASE_OUT)).start();
        });
    }

    /**
     * A pill's fill and ink, easing from the colours it had over .15 s ({@code transition: all .15s}); the first paint lands at
     * once. {@code radius} in px.
     */
    public static void pill(TextView t, float radius, int fill, int ink) {
        Object was = t.getTag(R.id.avatar_anim_fill);
        Object anim = t.getTag(R.id.avatar_anim_run);
        String key = ink + "/" + radius;
        // item 43 (lane O): chips are painted every frame; the same paint again (its own pill still on, or easing there) is no change,
        // so it neither makes a new pill nor stops the ease (a new background each frame redrew the room's window on every vsync)
        if (was instanceof Integer && (Integer) was == fill && key.equals(t.getTag(R.id.avatar_anim_ink))
                && t.getBackground() != null && t.getBackground() == t.getTag(R.id.avatar_anim_bg)) return;
        if (anim instanceof ValueAnimator) ((ValueAnimator) anim).cancel();
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(radius);
        t.setTag(R.id.avatar_anim_fill, fill);
        t.setTag(R.id.avatar_anim_ink, key);
        t.setTag(R.id.avatar_anim_bg, g);
        if (!(was instanceof Integer) || (Integer) was == fill || !on()) {
            g.setColor(fill);
            t.setBackground(g);
            t.setTextColor(ink);
            return;
        }
        int fill0 = (Integer) was, ink0 = t.getCurrentTextColor();
        g.setColor(fill0);
        t.setBackground(g);
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(RoomMotion.STATE_MS);
        a.setInterpolator(ease(RoomMotion.EASE_OUT));
        android.animation.ArgbEvaluator mix = new android.animation.ArgbEvaluator();
        a.addUpdateListener(u -> {
            float f = (float) u.getAnimatedValue();
            g.setColor((int) mix.evaluate(f, fill0, fill));
            t.setTextColor((int) mix.evaluate(f, ink0, ink));
        });
        t.setTag(R.id.avatar_anim_run, a);
        a.start();
    }
}
